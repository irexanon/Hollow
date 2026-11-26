package com.hollow.app.isolation.v2ray

import android.util.Base64
import com.hollow.app.IsoVaultApp
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureTimeMillis

sealed class PublicFetchState {
    data object Idle : PublicFetchState()
    data class Fetching(val message: String) : PublicFetchState()
    data class TestingPings(
        val tested: Int,
        val total: Int,
        val workingFound: Int,
        val bestPingMs: Int
    ) : PublicFetchState()
    data class Completed(
        val workingServers: List<VpnProxyServer>,
        val totalParsed: Int
    ) : PublicFetchState()
    data class Error(val message: String) : PublicFetchState()
}

data class CleanProxiesResult(
    val survivingServers: List<VpnProxyServer>,
    val removedDeadCount: Int,
    val removedSlowCount: Int,
    val bestPingMs: Int
)

/**
 * Fetches public V2Ray servers from EbraSha's list (or any custom subscription URL),
 * parses both JSON V2Ray/Xray configs and URI share links (vless://, vmess://, trojan://, ss://, socks://),
 * tests real TCP handshake pings concurrently, and returns working servers sorted by lowest latency.
 */
object PublicV2RayFetcher {

    const val DEFAULT_EBRASHA_URL =
        "https://raw.githubusercontent.com/mirrorrepomagic/free-v2ray-public-list/refs/heads/main/V2Ray-Config-By-EbraSha.txt"

    const val DEFAULT_MAX_PING_MS = 800
    const val MAX_LISTED_SERVERS = 150

    /**
     * Upper bound for the v2rayNG-style real delay (HTTPS generate_204 THROUGH the proxy). This is much
     * larger than a bare TCP RTT because it includes the proxy handshake and the remote round trip.
     */
    const val DEFAULT_MAX_REAL_DELAY_MS = 2500

    private data class RealDelayOutcome(
        val servers: List<VpnProxyServer>,
        val deadCount: Int,
        val slowCount: Int
    )

    /**
     * Second-stage filter: keeps only servers that actually pass real HTTPS traffic. Returns null when the
     * Xray engine is not installed yet, in which case callers keep the TCP-only result.
     */
    private suspend fun realDelayFilter(
        servers: List<VpnProxyServer>,
        maxRealDelayMs: Int,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): RealDelayOutcome? {
        val app = IsoVaultApp.instanceOrNull() ?: return null
        if (!ServerDelayTester.isAvailable(app)) return null
        val delays = ServerDelayTester.measure(app, servers, onProgress = onProgress)
        var dead = 0
        var slow = 0
        val ok = servers.mapNotNull { srv ->
            val d = delays[srv.id] ?: -1
            when {
                d <= 0 -> { dead++; null }
                d > maxRealDelayMs -> { slow++; null }
                else -> srv.copy(latencyMs = d)
            }
        }
        return RealDelayOutcome(ok, dead, slow)
    }

    private val _fetchState = MutableStateFlow<PublicFetchState>(PublicFetchState.Idle)
    val fetchState: StateFlow<PublicFetchState> = _fetchState.asStateFlow()

    fun resetState() {
        _fetchState.value = PublicFetchState.Idle
    }

    fun isServerConfigValid(server: VpnProxyServer): Boolean {
        if (server.host.isBlank() || server.port !in 1..65535) return false
        if (server.host == "127.0.0.1" || server.host == "0.0.0.0" || server.host == "localhost") return false
        when (server.protocol) {
            VpnProtocol.VLESS, VpnProtocol.VMESS, VpnProtocol.TROJAN -> {
                if (server.usernameOrUuid.isBlank() && server.rawOutboundJson.isBlank()) return false
                val isReality = server.security.equals("reality", true) || server.passwordOrSecurity.equals("reality", true)
                if (isReality && server.pbk.isBlank() && server.rawOutboundJson.isBlank()) return false
            }
            VpnProtocol.SHADOWSOCKS -> {
                if (server.rawOutboundJson.isBlank()) {
                    if (server.usernameOrUuid.isBlank() && server.passwordOrSecurity.isBlank()) return false
                    val method = XrayConfigGenerator.normalizeShadowsocksMethod(server.security)
                        ?: XrayConfigGenerator.normalizeShadowsocksMethod(server.passwordOrSecurity)
                    if (method == null) return false
                }
            }
            else -> {}
        }
        return true
    }

    /**
     * Probes all servers in [servers] concurrently, removing dead/unreachable nodes (rtt <= 0),
     * malformed configs, and high-ping / slow nodes (rtt > [maxPingMs]).
     */
    suspend fun cleanDeadAndHighPingServers(
        servers: List<VpnProxyServer>,
        maxPingMs: Int = DEFAULT_MAX_PING_MS,
        pingTimeoutMs: Int = 1200,
        maxRealDelayMs: Int = DEFAULT_MAX_REAL_DELAY_MS
    ): CleanProxiesResult = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) {
            return@withContext CleanProxiesResult(emptyList(), 0, 0, 0)
        }
        val semaphore = Semaphore(100)
        val deadCount = AtomicInteger(0)
        val slowCount = AtomicInteger(0)

        val probed = coroutineScope {
            servers.map { srv ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        if (!isServerConfigValid(srv)) {
                            deadCount.incrementAndGet()
                            return@withPermit null
                        }
                        val rtt = measureTcpPing(srv.host, srv.port, pingTimeoutMs)
                        when {
                            rtt <= 0 -> {
                                deadCount.incrementAndGet()
                                null
                            }
                            rtt > maxPingMs -> {
                                slowCount.incrementAndGet()
                                null
                            }
                            else -> srv.copy(latencyMs = rtt)
                        }
                    }
                }
            }.awaitAll()
        }

        var surviving = probed
            .filterNotNull()
            .distinctBy { "${it.protocol.name}:${it.host.lowercase()}:${it.port}:${it.usernameOrUuid}" }
            .sortedBy { it.latencyMs }
            .take(150)

        // Stage 2 (v2rayNG "real delay"): a TCP connect does not prove the backend/UUID is alive.
        // Push real HTTPS traffic through every TCP survivor and drop the ones that pass nothing.
        realDelayFilter(surviving, maxRealDelayMs)?.let { verified ->
            deadCount.addAndGet(verified.deadCount)
            slowCount.addAndGet(verified.slowCount)
            surviving = verified.servers.sortedBy { it.latencyMs }
        }

        val bestPing = surviving.firstOrNull()?.latencyMs ?: 0

        CleanProxiesResult(
            survivingServers = surviving,
            removedDeadCount = deadCount.get(),
            removedSlowCount = slowCount.get(),
            bestPingMs = bestPing
        )
    }

    suspend fun fetchAndPingServers(
        sourceUrl: String = DEFAULT_EBRASHA_URL,
        maxResults: Int = MAX_LISTED_SERVERS,
        pingTimeoutMs: Int = 1500,
        maxAllowedPingMs: Int = DEFAULT_MAX_PING_MS
    ): List<VpnProxyServer> = withContext(Dispatchers.IO) {
        try {
            _fetchState.value = PublicFetchState.Fetching("Downloading server list from repository...")
            val rawContent = downloadTextContent(sourceUrl.trim().ifBlank { DEFAULT_EBRASHA_URL })
            if (rawContent.isBlank()) {
                _fetchState.value = PublicFetchState.Error("Server list response was empty. Check your internet connection.")
                return@withContext emptyList()
            }

            _fetchState.value = PublicFetchState.Fetching("Parsing V2Ray JSON & URI configurations...")
            val parsedServers = parseAnyFormat(rawContent)
                .filter { isServerConfigValid(it) }
                .distinctBy { "${it.protocol.name}:${it.host.lowercase()}:${it.port}:${it.usernameOrUuid}" }

            if (parsedServers.isEmpty()) {
                _fetchState.value = PublicFetchState.Error("No valid V2Ray servers found in the fetched data.")
                return@withContext emptyList()
            }

            val total = parsedServers.size
            val testedCounter = AtomicInteger(0)
            val workingCounter = AtomicInteger(0)
            val bestPing = AtomicInteger(Int.MAX_VALUE)
            val semaphore = Semaphore(64)

            _fetchState.value = PublicFetchState.TestingPings(
                tested = 0,
                total = total,
                workingFound = 0,
                bestPingMs = 0
            )

            val results = coroutineScope {
                parsedServers.map { server ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val rtt = measureTcpPing(server.host, server.port, pingTimeoutMs)
                            val done = testedCounter.incrementAndGet()
                            val working = if (rtt in 1..maxAllowedPingMs) {
                                workingCounter.incrementAndGet()
                                bestPing.updateAndGet { cur -> minOf(cur, rtt) }
                                server.copy(latencyMs = rtt)
                            } else {
                                null
                            }
                            if (done % 3 == 0 || done == total) {
                                val curBest = bestPing.get()
                                _fetchState.value = PublicFetchState.TestingPings(
                                    tested = done,
                                    total = total,
                                    workingFound = workingCounter.get(),
                                    bestPingMs = if (curBest == Int.MAX_VALUE) 0 else curBest
                                )
                            }
                            working
                        }
                    }
                }.awaitAll()
            }

            var workingSorted = results.filterNotNull().sortedBy { it.latencyMs }.take(maxResults)
            if (workingSorted.isEmpty()) {
                _fetchState.value = PublicFetchState.Error("All $total tested servers timed out or had high ping (> ${maxAllowedPingMs}ms). Try again.")
                return@withContext emptyList()
            }

            // Stage 2 (v2rayNG "real delay"): TCP-reachable is not the same as working. Verify each server
            // by pushing a real HTTPS request through it so dead backends / expired UUIDs never get listed.
            val tcpSurvivors = workingSorted.size
            _fetchState.value = PublicFetchState.Fetching("Verifying $tcpSurvivors servers with real traffic test...")
            val verified = realDelayFilter(workingSorted, DEFAULT_MAX_REAL_DELAY_MS) { done, all ->
                _fetchState.value = PublicFetchState.Fetching("Real-delay test: $done/$all servers checked")
            }
            if (verified != null) {
                workingSorted = verified.servers.sortedBy { it.latencyMs }
                if (workingSorted.isEmpty()) {
                    _fetchState.value = PublicFetchState.Error("$tcpSurvivors servers accepted TCP but none passed real internet traffic. Try again later.")
                    return@withContext emptyList()
                }
            }

            _fetchState.value = PublicFetchState.Completed(
                workingServers = workingSorted,
                totalParsed = total
            )
            workingSorted
        } catch (e: Throwable) {
            _fetchState.value = PublicFetchState.Error(
                "Failed to fetch servers: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
            emptyList()
        }
    }

    private fun downloadTextContent(urlStr: String): String {
        try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 18000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android 15; Mobile; HollowV2Ray/2.0)")
                setRequestProperty("Accept", "*/*")
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                if (text.isNotBlank()) return text
            }
            conn.disconnect()
        } catch (_: Throwable) {
        }

        // Fallback via root curl/wget if app-level DNS or ISP interfered
        if (MountManager.isRootAvailable()) {
            val res = MountManager.runAsRoot("curl -sL --connect-timeout 10 '$urlStr' 2>/dev/null || wget -qO- '$urlStr' 2>/dev/null")
            if (res.exitCode == 0 && res.output.isNotBlank()) {
                return res.output
            }
        }
        return ""
    }

    /**
     * Parses any V2Ray list format:
     * 1. JSON Array of V2Ray/Xray full configs or outbound objects
     * 2. Single JSON Object (or wrapper object with `configs`/`servers`/`data`/`outbounds`)
     * 3. Multiple concatenated JSON objects (`{...}\n{...}`)
     * 4. Raw or Base64-encoded URI share links (`vless://`, `vmess://`, `trojan://`, `ss://`, `socks://`)
     */
    fun parseAnyFormat(raw: String): List<VpnProxyServer> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val results = mutableListOf<VpnProxyServer>()

        // 1. Try standard JSON Array or JSON Object
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            try {
                val token = JSONTokener(trimmed).nextValue()
                when (token) {
                    is JSONArray -> {
                        for (i in 0 until token.length()) {
                            val item = token.opt(i)
                            parseJsonElement(item, i, results)
                        }
                    }
                    is JSONObject -> {
                        parseJsonElement(token, 0, results)
                    }
                }
            } catch (_: Throwable) {
                // Could be multiple JSON objects separated by newlines or mixed content
            }
        }

        // 2. If not parsed yet or mixed JSON objects, extract top-level {...} JSON blocks
        if (results.isEmpty() && trimmed.contains("\"outbounds\"")) {
            val blocks = extractTopLevelJsonObjects(trimmed)
            blocks.forEachIndexed { idx, blockStr ->
                try {
                    val obj = JSONObject(blockStr)
                    parseJsonElement(obj, idx, results)
                } catch (_: Throwable) {
                }
            }
        }

        // 3. Extract any URI links present directly in the text (even inside JSON strings or comments)
        val uriRegex = Regex("""(vless|vmess|trojan|ss|socks5|socks)://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
        uriRegex.findAll(trimmed).forEachIndexed { idx, match ->
            VpnProxyPresets.parseUri(match.value)?.let { srv ->
                results.add(srv.copy(id = "${srv.id}_$idx"))
            }
        }

        // 4. Try line-by-line or Base64 subscription decoding if still empty
        if (results.isEmpty()) {
            val decodedText = if (!trimmed.contains("://") && !trimmed.startsWith("{")) {
                VpnProxyPresets.decodeBase64Flex(trimmed) ?: trimmed
            } else {
                trimmed
            }

            decodedText.lineSequence().forEachIndexed { idx, line ->
                val clean = line.trim()
                if (clean.startsWith("{") && clean.endsWith("}")) {
                    try {
                        parseJsonElement(JSONObject(clean), idx, results)
                    } catch (_: Throwable) {
                    }
                } else if (clean.contains("://")) {
                    VpnProxyPresets.parseUri(clean)?.let { srv ->
                        results.add(srv.copy(id = "${srv.id}_L$idx"))
                    }
                }
            }
        }

        return results
    }

    private fun parseJsonElement(element: Any?, index: Int, out: MutableList<VpnProxyServer>) {
        when (element) {
            is String -> {
                if (element.contains("://")) {
                    VpnProxyPresets.parseUri(element)?.let { out.add(it.copy(id = "${it.id}_s$index")) }
                }
            }
            is JSONArray -> {
                for (i in 0 until element.length()) {
                    parseJsonElement(element.opt(i), i, out)
                }
            }
            is JSONObject -> {
                // Case A: Full V2Ray / Xray config object containing "outbounds"
                val outbounds = element.optJSONArray("outbounds")
                if (outbounds != null) {
                    val topRemark = element.optString("remarks", "")
                        .ifBlank { element.optString("ps", "") }
                        .ifBlank { element.optString("name", "") }
                        .ifBlank { element.optJSONObject("meta")?.optString("name", "") ?: "" }

                    for (i in 0 until outbounds.length()) {
                        val ob = outbounds.optJSONObject(i) ?: continue
                        val protoStr = ob.optString("protocol", "").lowercase()
                        if (protoStr in setOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http")) {
                            parseOutboundObject(ob, topRemark, "$index-$i")?.let { out.add(it) }
                            break
                        }
                    }
                    return
                }

                // Case B: Direct outbound JSON object
                val directProto = element.optString("protocol", "").lowercase()
                if (directProto in setOf("vless", "vmess", "trojan", "shadowsocks", "socks", "http") &&
                    element.has("settings")
                ) {
                    val remark = element.optString("remarks", "")
                        .ifBlank { element.optString("ps", "") }
                        .ifBlank { element.optString("tag", "") }
                    parseOutboundObject(element, remark, "ob_$index")?.let { out.add(it) }
                    return
                }

                // Case C: Simple flat JSON server object (e.g., {"address"/"host", "port", "id"/"uuid", ...})
                val flatHost = element.optString("address", "")
                    .ifBlank { element.optString("add", "") }
                    .ifBlank { element.optString("host", "") }
                    .ifBlank { element.optString("server", "") }
                if (flatHost.isNotBlank()) {
                    val port = element.optInt("port", 443)
                    val uuid = element.optString("id", "")
                        .ifBlank { element.optString("uuid", "") }
                        .ifBlank { element.optString("password", "") }
                    val remark = element.optString("ps", "")
                        .ifBlank { element.optString("remarks", "") }
                        .ifBlank { element.optString("name", "") }
                    val proto = when (directProto) {
                        "vmess" -> VpnProtocol.VMESS
                        "trojan" -> VpnProtocol.TROJAN
                        "shadowsocks", "ss" -> VpnProtocol.SHADOWSOCKS
                        "socks", "socks5" -> VpnProtocol.SOCKS5
                        "http" -> VpnProtocol.HTTP
                        else -> VpnProtocol.VLESS
                    }
                    val net = element.optString("net", element.optString("network", "tcp")).ifBlank { "tcp" }
                    val tls = element.optString("tls", element.optString("security", "none")).ifBlank { "none" }
                    val sni = element.optString("sni", element.optString("servername", "")).trim()
                    val path = element.optString("path", "").trim()
                    out.add(
                        VpnProxyPresets.buildServerNode(
                            protocol = proto,
                            host = flatHost.trim(),
                            port = port,
                            userPart = uuid.trim(),
                            remark = remark.trim(),
                            securityParam = tls,
                            flowParam = element.optString("flow", ""),
                            sniParam = sni,
                            pbkParam = element.optString("pbk", element.optString("publicKey", "")),
                            sidParam = element.optString("sid", element.optString("shortId", "")),
                            fpParam = element.optString("fp", element.optString("fingerprint", "chrome")),
                            networkParam = net,
                            pathParam = path,
                            hostHeaderParam = element.optString("host", ""),
                            uniqueSuffix = "flat_$index"
                        )
                    )
                    return
                }

                // Case D: Wrapper JSON object containing an array field ("configs", "servers", "data", "nodes")
                val keys = element.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val child = element.opt(k)
                    if (child is JSONArray || child is JSONObject || child is String) {
                        parseJsonElement(child, index, out)
                    }
                }
            }
        }
    }

    private fun parseOutboundObject(
        ob: JSONObject,
        topRemark: String,
        suffix: String
    ): VpnProxyServer? {
        val protoStr = ob.optString("protocol", "").lowercase()
        val protocol = when (protoStr) {
            "vless" -> VpnProtocol.VLESS
            "vmess" -> VpnProtocol.VMESS
            "trojan" -> VpnProtocol.TROJAN
            "shadowsocks" -> VpnProtocol.SHADOWSOCKS
            "socks" -> VpnProtocol.SOCKS5
            "http" -> VpnProtocol.HTTP
            else -> return null
        }

        val settings = ob.optJSONObject("settings") ?: return null
        var host = ""
        var port = protocol.defaultPort
        var userOrPass = ""
        var flow = ""
        var ssMethod = ""

        val vnext = settings.optJSONArray("vnext")
        val servers = settings.optJSONArray("servers")
        if (vnext != null && vnext.length() > 0) {
            val node = vnext.optJSONObject(0) ?: return null
            host = node.optString("address", "").trim()
            port = node.optInt("port", protocol.defaultPort)
            val users = node.optJSONArray("users")
            if (users != null && users.length() > 0) {
                val u = users.optJSONObject(0)
                if (u != null) {
                    userOrPass = u.optString("id", "").trim()
                    flow = u.optString("flow", "").trim()
                }
            }
        } else if (servers != null && servers.length() > 0) {
            val srv = servers.optJSONObject(0) ?: return null
            host = srv.optString("address", "").trim()
            port = srv.optInt("port", protocol.defaultPort)
            userOrPass = srv.optString("password", "").trim()
            ssMethod = srv.optString("method", "chacha20-ietf-poly1305").trim()
        } else {
            host = settings.optString("address", "").trim()
            port = settings.optInt("port", protocol.defaultPort)
            userOrPass = settings.optString("id", settings.optString("password", "")).trim()
        }

        if (host.isBlank() || host == "127.0.0.1" || host == "0.0.0.0") return null

        val stream = ob.optJSONObject("streamSettings")
        val network = stream?.optString("network", "tcp")?.ifBlank { "tcp" } ?: "tcp"
        val security = stream?.optString("security", "none")?.ifBlank { "none" } ?: "none"

        val tlsSettings = stream?.optJSONObject("tlsSettings")
        val realitySettings = stream?.optJSONObject("realitySettings")
        val wsSettings = stream?.optJSONObject("wsSettings")
        val grpcSettings = stream?.optJSONObject("grpcSettings")
        val httpUpgradeSettings = stream?.optJSONObject("httpupgradeSettings")
        val xhttpSettings = stream?.optJSONObject("xhttpSettings")

        val sni = realitySettings?.optString("serverName", "")
            ?.ifBlank { tlsSettings?.optString("serverName", "") ?: "" }
            ?: tlsSettings?.optString("serverName", "")
            ?: ""
        val pbk = realitySettings?.optString("publicKey", "") ?: ""
        val sid = realitySettings?.optString("shortId", "") ?: ""
        val fp = realitySettings?.optString("fingerprint", "")
            ?.ifBlank { tlsSettings?.optString("fingerprint", "chrome") ?: "chrome" }
            ?: "chrome"

        val path = wsSettings?.optString("path", "")
            ?.ifBlank { grpcSettings?.optString("serviceName", "") ?: "" }
            ?.ifBlank { httpUpgradeSettings?.optString("path", "") ?: "" }
            ?.ifBlank { xhttpSettings?.optString("path", "") ?: "" }
            ?: ""
        val hostHeader = wsSettings?.optJSONObject("headers")?.optString("Host", "")
            ?.ifBlank { wsSettings.optString("host", "") }
            ?.ifBlank { httpUpgradeSettings?.optString("host", "") ?: "" }
            ?: ""

        val cleanOutbound = JSONObject(ob.toString()).apply {
            put("tag", "proxy")
        }

        val remark = topRemark
            .ifBlank { ob.optString("remarks", "") }
            .ifBlank { ob.optString("ps", "") }
            .ifBlank {
                val tag = ob.optString("tag", "")
                if (tag.isNotBlank() && tag != "proxy" && tag != "outbound") tag else ""
            }
            .ifBlank { "${protocol.badge} (${network.uppercase()}) • $host:$port" }

        return VpnProxyPresets.buildServerNode(
            protocol = protocol,
            host = host,
            port = port,
            userPart = userOrPass,
            remark = remark,
            securityParam = if (protocol == VpnProtocol.SHADOWSOCKS && ssMethod.isNotBlank()) ssMethod else security,
            flowParam = flow,
            sniParam = sni,
            pbkParam = pbk,
            sidParam = sid,
            fpParam = fp,
            networkParam = network,
            pathParam = path,
            hostHeaderParam = hostHeader,
            rawOutboundJson = cleanOutbound.toString(),
            uniqueSuffix = suffix
        )
    }

    private fun extractTopLevelJsonObjects(input: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var startIdx = -1
        var inQuotes = false
        var escape = false

        for (i in input.indices) {
            val c = input[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inQuotes) {
                escape = true
                continue
            }
            if (c == '"') {
                inQuotes = !inQuotes
                continue
            }
            if (!inQuotes) {
                if (c == '{') {
                    if (depth == 0) startIdx = i
                    depth++
                } else if (c == '}') {
                    depth--
                    if (depth == 0 && startIdx >= 0) {
                        result.add(input.substring(startIdx, i + 1))
                        startIdx = -1
                    }
                }
            }
        }
        return result
    }

    private fun measureTcpPing(host: String, port: Int, timeoutMs: Int): Int {
        return try {
            val resolved = java.net.InetAddress.getByName(host)
            val addr = InetSocketAddress(resolved, port)
            val elapsed = measureTimeMillis {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(addr, timeoutMs)
                }
            }
            elapsed.toInt().coerceAtLeast(1)
        } catch (_: Throwable) {
            -1
        }
    }
}
