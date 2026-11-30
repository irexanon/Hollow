package com.hollow.app.isolation.v2ray

import android.content.Context
import android.util.Base64
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.model.VpnProxyServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Collections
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
 * ranks by DPI-resilient protocol tiers, runs fast TCP drop-filtering + real Xray end-to-end generate_204 probes,
 * enriches country GeoIP metadata, and returns working servers sorted by lowest latency.
 */
object PublicV2RayFetcher {

    const val DEFAULT_EBRASHA_URL =
        "https://raw.githubusercontent.com/mirrorrepomagic/free-v2ray-public-list/refs/heads/main/V2Ray-Config-By-EbraSha.txt"

    const val DEFAULT_MAX_PING_MS = 3000

    @OptIn(ExperimentalCoroutinesApi::class)
    private val tcpDispatcher = Dispatchers.IO.limitedParallelism(12)

    private val _fetchState = MutableStateFlow<PublicFetchState>(PublicFetchState.Idle)
    val fetchState: StateFlow<PublicFetchState> = _fetchState.asStateFlow()

    fun resetState() {
        _fetchState.value = PublicFetchState.Idle
    }

    fun updateTestingProgress(
        tested: Int,
        total: Int,
        workingFound: Int,
        bestPingMs: Int
    ) {
        _fetchState.value = PublicFetchState.TestingPings(
            tested = tested,
            total = total,
            workingFound = workingFound,
            bestPingMs = bestPingMs
        )
    }

    /**
     * Checks whether a server configuration is structurally valid (independent of transient network timeouts).
     */
    fun isServerConfigValid(server: VpnProxyServer): Boolean {
        val cleanHost = server.host.trim()
        if (cleanHost.isBlank() || server.port !in 1..65535) return false
        if (cleanHost == "127.0.0.1" || cleanHost == "0.0.0.0" || cleanHost.equals("localhost", ignoreCase = true)) {
            return false
        }
        if (cleanHost.any { it.isWhitespace() || it == '"' || it == '\'' } || cleanHost.contains("://")) {
            return false
        }
        if (server.rawOutboundJson.isNotBlank()) {
            try {
                val obj = JSONObject(server.rawOutboundJson)
                val proto = obj.optString("protocol", "").trim()
                val settings = obj.optJSONObject("settings")
                if (proto.isBlank() || settings == null) return false
            } catch (_: Throwable) {
                return false
            }
        }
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
     * Ported from HollowVPN: selects a subnet-diverse, protocol-tier-prioritized pool so large
     * feeds with hundreds of identical CDN IPs don't crowd out diverse working endpoints.
     */
    private fun selectDiverseCandidatePool(
        servers: List<VpnProxyServer>,
        maxCandidates: Int = 360
    ): List<VpnProxyServer> {
        val prioritized = ProtocolRanker.prioritizeCandidates(servers)
        if (prioritized.size <= maxCandidates) return prioritized

        val subnetCounts = HashMap<String, Int>()
        val selected = ArrayList<VpnProxyServer>(maxCandidates)
        val overflow = ArrayList<VpnProxyServer>()
        for (srv in prioritized) {
            val h = srv.host.trim().lowercase()
            val prefix = h.split('.').take(2).joinToString(".")
            val key = "${srv.protocol.name}:$prefix"
            val count = subnetCounts[key] ?: 0
            if (count < 4) {
                subnetCounts[key] = count + 1
                selected.add(srv)
                if (selected.size >= maxCandidates) break
            } else {
                overflow.add(srv)
            }
        }
        if (selected.size < maxCandidates && overflow.isNotEmpty()) {
            for (srv in overflow) {
                selected.add(srv)
                if (selected.size >= maxCandidates) break
            }
        }
        return selected
    }

    suspend fun fetchAndPingServers(
        sourceUrl: String = DEFAULT_EBRASHA_URL,
        context: Context? = null,
        pingTimeoutMs: Int = 900,
        maxAllowedPingMs: Int = DEFAULT_MAX_PING_MS,
        onBatchVerified: (suspend (List<VpnProxyServer>) -> Unit)? = null
    ): List<VpnProxyServer> = withContext(tcpDispatcher) {
        try {
            _fetchState.value = PublicFetchState.Fetching("Downloading server feed (with mirror fallback)...")
            val rawContent = downloadTextContent(sourceUrl.trim().ifBlank { DEFAULT_EBRASHA_URL })
            if (rawContent.isBlank()) {
                _fetchState.value = PublicFetchState.Error("Server list was empty or blocked. Check your internet connection.")
                return@withContext emptyList()
            }

            _fetchState.value = PublicFetchState.Fetching("Ranking protocols & removing duplicates...")
            val validParsed = parseAnyFormat(rawContent).filter { isServerConfigValid(it) }
            val candidatePool = selectDiverseCandidatePool(validParsed, maxCandidates = 360)

            if (candidatePool.isEmpty()) {
                _fetchState.value = PublicFetchState.Error("No valid V2Ray servers found in the fetched feed.")
                return@withContext emptyList()
            }

            // Stage 1: Smooth bounded TCP reachability pre-filter across diverse candidates
            val totalPool = candidatePool.size
            val tcpTested = AtomicInteger(0)
            val tcpAlive = AtomicInteger(0)
            val tcpBest = AtomicInteger(Int.MAX_VALUE)
            val semaphore = Semaphore(12)

            _fetchState.value = PublicFetchState.TestingPings(
                tested = 0,
                total = totalPool,
                workingFound = 0,
                bestPingMs = 0
            )

            val tcpSurvivors = coroutineScope {
                candidatePool.map { server ->
                    async(tcpDispatcher) {
                        semaphore.withPermit {
                            val rtt = measureTcpPing(server.host, server.port, pingTimeoutMs)
                            val done = tcpTested.incrementAndGet()
                            val survivor = if (rtt > 0) {
                                tcpAlive.incrementAndGet()
                                tcpBest.updateAndGet { cur -> minOf(cur, rtt) }
                                server.copy(latencyMs = rtt)
                            } else null

                            if (done % 12 == 0 || done == totalPool) {
                                val curBest = tcpBest.get()
                                _fetchState.value = PublicFetchState.TestingPings(
                                    tested = done,
                                    total = totalPool,
                                    workingFound = tcpAlive.get(),
                                    bestPingMs = if (curBest == Int.MAX_VALUE) 0 else curBest
                                )
                                delay(8)
                            }
                            survivor
                        }
                    }
                }.awaitAll().filterNotNull()
            }

            if (tcpSurvivors.isEmpty()) {
                _fetchState.value = PublicFetchState.Error("All $totalPool tested servers timed out on TCP check. Try again.")
                return@withContext emptyList()
            }

            // Keep tier priority ordering for Stage 2 Xray end-to-end verification
            val stage2Candidates = tcpSurvivors
                .sortedWith(compareBy<VpnProxyServer> { ProtocolRanker.protocolTier(it) }.thenBy { it.latencyMs })
                .take(160)

            // Stage 2: Streaming Xray generate_204 + GeoIP country resolution in small batches
            val hasXrayBinary = context != null && !XrayConfigGenerator.resolveXrayBinaryPath(context).isNullOrBlank()
            val verifiedEnriched = Collections.synchronizedList(mutableListOf<VpnProxyServer>())

            if (hasXrayBinary && context != null) {
                val xTested = AtomicInteger(0)
                val xWorking = AtomicInteger(0)
                val xBest = AtomicInteger(Int.MAX_VALUE)
                val stage2Total = stage2Candidates.size
                _fetchState.value = PublicFetchState.TestingPings(
                    tested = 0,
                    total = stage2Total,
                    workingFound = 0,
                    bestPingMs = 0
                )
                XrayEndToEndProber.probeServersBatchViaXray(
                    context = context,
                    servers = stage2Candidates,
                    batchSize = 8,
                    timeoutMs = minOf(maxAllowedPingMs, 2600),
                    onEachTested = { _, rtt ->
                        val d = xTested.incrementAndGet()
                        if (rtt > 0) {
                            xWorking.incrementAndGet()
                            xBest.updateAndGet { cur -> minOf(cur, rtt) }
                        }
                        if (d % 4 == 0 || d == stage2Total) {
                            val b = xBest.get()
                            _fetchState.value = PublicFetchState.TestingPings(
                                tested = d,
                                total = stage2Total,
                                workingFound = xWorking.get(),
                                bestPingMs = if (b == Int.MAX_VALUE) 0 else b
                            )
                        }
                    },
                    onBatchComplete = { chunk, chunkRes ->
                        val workingChunk = chunk.mapNotNull { srv ->
                            val rtt = chunkRes[srv.id] ?: -1
                            if (rtt > 0) srv.copy(latencyMs = rtt) else null
                        }
                        if (workingChunk.isNotEmpty()) {
                            val enrichedChunk = GeoIpBatchEnricher.enrichCountries(workingChunk)
                            verifiedEnriched.addAll(enrichedChunk)
                            onBatchVerified?.invoke(enrichedChunk)
                        }
                    }
                )
            } else {
                stage2Candidates.chunked(12).forEach { chunk ->
                    val enrichedChunk = GeoIpBatchEnricher.enrichCountries(chunk)
                    verifiedEnriched.addAll(enrichedChunk)
                    onBatchVerified?.invoke(enrichedChunk)
                    delay(12)
                }
            }

            if (verifiedEnriched.isEmpty()) {
                _fetchState.value = PublicFetchState.Error(
                    "Reachable hosts failed end-to-end proxy verification. Try again or adjust list URL."
                )
                return@withContext emptyList()
            }

            val workingSorted = balanceByCountryAndTier(verifiedEnriched.toList(), maxPerCountry = 6)

            _fetchState.value = PublicFetchState.Completed(
                workingServers = workingSorted,
                totalParsed = validParsed.size
            )
            workingSorted
        } catch (c: CancellationException) {
            throw c
        } catch (e: Throwable) {
            _fetchState.value = PublicFetchState.Error(
                "Failed to fetch servers: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
            emptyList()
        }
    }

    private fun balanceByCountryAndTier(
        servers: List<VpnProxyServer>,
        maxPerCountry: Int
    ): List<VpnProxyServer> {
        return servers
            .groupBy { it.countryCode.uppercase().ifBlank { "GL" } }
            .values
            .flatMap { group ->
                group.sortedWith(
                    compareBy<VpnProxyServer> { it.latencyMs }
                        .thenBy { ProtocolRanker.protocolTier(it) }
                ).take(maxPerCountry.coerceAtLeast(1))
            }
            .sortedWith(
                compareBy<VpnProxyServer> { it.latencyMs }
                    .thenBy { ProtocolRanker.protocolTier(it) }
            )
    }

    private fun downloadTextContent(urlStr: String): String {
        return ResilientFeedFetcher.downloadResilientText(urlStr)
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

        // 3. Extract any URI links present directly in plaintext/comment feeds when JSON parsing yielded nothing
        if (results.isEmpty()) {
            val uriRegex = Regex("""(vless|vmess|trojan|ss|socks5|socks)://[^\s"'<>\\]+""", RegexOption.IGNORE_CASE)
            uriRegex.findAll(trimmed).forEachIndexed { idx, match ->
                VpnProxyPresets.parseUri(match.value)?.let { srv ->
                    results.add(srv.copy(id = "${srv.id}_$idx"))
                }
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

        return results.distinctBy { ProtocolRanker.dedupKey(it) }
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

    fun measureTcpPing(host: String, port: Int, timeoutMs: Int): Int {
        return try {
            val cachedIp = GeoIpBatchEnricher.resolveIpCached(host)
            if (cachedIp.isBlank()) return -1
            val resolved = InetAddress.getByName(cachedIp)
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
