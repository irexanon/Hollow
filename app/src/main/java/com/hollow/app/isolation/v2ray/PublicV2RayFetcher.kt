package com.hollow.app.isolation.v2ray

import android.util.Base64
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.model.VpnProxyServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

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
        val totalTested: Int
    ) : PublicFetchState()
    data class Error(val message: String) : PublicFetchState()
}

/**
 * 2dust/v2rayNG-grade Subscription & Public V2Ray Server Fetcher + Multi-Sample Concurrent Ping Engine:
 *  - Fetches ALL servers from EbraSha's repository (and backup mirrors or custom subscription URLs)
 *  - Parses Plaintext URI lists, Base64 subscriptions, and JSON outbound arrays/objects
 *  - Pre-resolves host -> IP outside the latency stopwatch (with thread-safe DNS caching)
 *    so Android's DNS resolver never inflates TCP RTT measurements
 *  - Pings ALL parsed servers concurrently using a dedicated 48-thread worker pool (v2rayNG RealPingWorker style)
 *    with multiple TCP handshake samples per server for accurate RTT
 *  - Sorts by lowest latency and lists the Top 150 fastest working servers in real time
 */
object PublicV2RayFetcher {

    const val DEFAULT_EBRASHA_URL =
        "https://raw.githubusercontent.com/EbraSha/Free-V2Ray-Public-Lists/refs/heads/main/V2Ray-Config-By-EbraSha.txt"

    private val BACKUP_PUBLIC_URLS = listOf(
        "https://raw.githubusercontent.com/EbraSha/Free-V2Ray-Public-Lists/main/V2Ray-Config-By-EbraSha.txt",
        "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/All_Configs_Sub.txt",
        "https://raw.githubusercontent.com/mahdibland/V2RayAggregator/master/sub/sub_merge.txt"
    )

    /** Top N fastest servers to list after pinging all fetched servers. */
    const val TOP_SERVERS_LIMIT = 150

    /** Maximum ping threshold (ms) for Clean Dead / Slow Proxies. */
    const val DEFAULT_MAX_PING_MS = 950

    /** Number of TCP handshake samples per server to compute accurate, jitter-free ping. */
    const val DEFAULT_PING_SAMPLES = 3

    private val _fetchState = MutableStateFlow<PublicFetchState>(PublicFetchState.Idle)
    val fetchState: StateFlow<PublicFetchState> = _fetchState.asStateFlow()

    /** Dedicated high-concurrency thread pool (v2rayNG RealPingWorkerService style) so DNS/socket I/O never starves Dispatchers.IO. */
    private val pingThreadPool = Executors.newFixedThreadPool(48) { runnable ->
        Thread(runnable, "HollowV2RayPingWorker").apply { isDaemon = true }
    }
    private val pingDispatcher = pingThreadPool.asCoroutineDispatcher()

    /** In-memory DNS cache so multiple ping samples or shared CDN hosts never block on repeated DNS resolution. */
    private val dnsCache = ConcurrentHashMap<String, InetAddress>()

    data class CleanServersResult(
        val survivingServers: List<VpnProxyServer>,
        val removedDeadCount: Int,
        val removedSlowCount: Int,
        val bestPingMs: Int
    )

    fun resetState() {
        _fetchState.value = PublicFetchState.Idle
    }

    /**
     * Resolves a hostname or IP literal to [InetAddress] outside of the ping timer.
     * Prefers IPv4 addresses to avoid broken mobile IPv6 blackholes.
     */
    fun resolveHostInetAddress(host: String): InetAddress? {
        val clean = host.trim().removeSurrounding("[", "]")
        if (clean.isEmpty()) return null
        dnsCache[clean]?.let { return it }
        return try {
            val all = InetAddress.getAllByName(clean)
            if (all.isNullOrEmpty()) return null
            val chosen = all.firstOrNull { it is Inet4Address } ?: all.first()
            dnsCache[clean] = chosen
            chosen
        } catch (_: Throwable) {
            null
        }
    }

    fun resolveHostIpCached(host: String): String? {
        return resolveHostInetAddress(host)?.hostAddress
    }

    /**
     * Strict configuration validator before/after pinging.
     */
    fun isServerConfigValid(server: VpnProxyServer): Boolean {
        val cleanHost = server.host.trim().removeSurrounding("[", "]")
        if (cleanHost.isEmpty() || cleanHost.contains(" ") || cleanHost.equals("localhost", ignoreCase = true) || cleanHost == "127.0.0.1" || cleanHost == "0.0.0.0") {
            return false
        }
        if (server.port !in 1..65535) return false

        return when (server.protocol) {
            VpnProtocol.VLESS, VpnProtocol.VMESS -> {
                val id = server.usernameOrUuid.trim()
                if (id.length < 8) return false
                if (server.security.equals("reality", ignoreCase = true) && server.pbk.isBlank()) {
                    return false
                }
                true
            }
            VpnProtocol.TROJAN -> server.usernameOrUuid.trim().isNotEmpty()
            VpnProtocol.SHADOWSOCKS -> server.usernameOrUuid.trim().isNotEmpty()
            VpnProtocol.SOCKS5, VpnProtocol.HTTP -> true
        }
    }

    /**
     * Accurate v2rayNG-style multi-sample TCP ping (`tcping`):
     *  1. Pre-resolves DNS *before* starting the stopwatch so DNS lookup delay never inflates RTT.
     *  2. Performs [samples] sequential TCP connect probes using `System.nanoTime()` for sub-ms precision.
     *  3. Returns the best/median RTT in milliseconds, or -1 if unreachable.
     */
    fun measureAccurateMultiPing(
        host: String,
        port: Int,
        samples: Int = DEFAULT_PING_SAMPLES,
        timeoutMs: Int = 1100
    ): Int {
        val inetAddr = resolveHostInetAddress(host) ?: return -1
        val rtts = IntArray(samples.coerceAtLeast(1))
        var successCount = 0

        for (i in 0 until samples.coerceAtLeast(1)) {
            val singleRtt = measureSingleSocketConnect(inetAddr, port, timeoutMs)
            if (singleRtt in 1..timeoutMs) {
                rtts[successCount++] = singleRtt
            } else if (i == 0 && successCount == 0) {
                // Fast fail on first sample timeout after one quick retry with slightly tighter timeout
                val retryRtt = measureSingleSocketConnect(inetAddr, port, (timeoutMs * 0.75).toInt().coerceAtLeast(500))
                if (retryRtt in 1..timeoutMs) {
                    rtts[successCount++] = retryRtt
                } else {
                    return -1
                }
            }
        }

        if (successCount == 0) return -1
        if (successCount == 1) return rtts[0]

        // Sort successful samples and return the average of the lowest 2 samples (eliminates first-packet route warmup spike)
        val valid = rtts.copyOf(successCount).sortedArray()
        return ((valid[0] + valid[1]) / 2.0).roundToInt().coerceAtLeast(1)
    }

    private fun measureSingleSocketConnect(
        inetAddr: InetAddress,
        port: Int,
        timeoutMs: Int
    ): Int {
        var socket: Socket? = null
        val startNs = System.nanoTime()
        return try {
            socket = Socket()
            socket.reuseAddress = true
            socket.tcpNoDelay = true
            socket.soTimeout = timeoutMs
            socket.connect(InetSocketAddress(inetAddr, port), timeoutMs)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
            elapsedMs
        } catch (_: Throwable) {
            -1
        } finally {
            try {
                socket?.close()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Fetches ALL servers from [feedUrl] (no premature truncation before pinging!),
     * pings ALL of them concurrently using multiple TCP samples per server,
     * streams live Top-150 updates via [onTopServersUpdated], and returns the Top 150 fastest servers.
     */
    suspend fun fetchAndPingServers(
        feedUrl: String = DEFAULT_EBRASHA_URL,
        maxKeepServers: Int = TOP_SERVERS_LIMIT,
        pingTimeoutMs: Int = 1100,
        pingSamples: Int = DEFAULT_PING_SAMPLES,
        onTopServersUpdated: (List<VpnProxyServer>) -> Unit = {}
    ): List<VpnProxyServer> = withContext(Dispatchers.IO) {
        try {
            _fetchState.value = PublicFetchState.Fetching("Downloading server list...")
            val rawContent = downloadTextWithFallback(feedUrl.trim().ifBlank { DEFAULT_EBRASHA_URL })
            if (rawContent.isBlank()) {
                _fetchState.value = PublicFetchState.Error("Server list returned empty response. Check URL or internet connection.")
                return@withContext emptyList()
            }

            _fetchState.value = PublicFetchState.Fetching("Parsing all V2Ray servers...")
            val parsedServers = parseAnyFormat(rawContent)
                .filter { isServerConfigValid(it) }
                .distinctBy {
                    "${it.protocol.name}:${it.host.lowercase(Locale.US)}:${it.port}:${it.usernameOrUuid}:${it.path}:${it.sni}"
                }

            if (parsedServers.isEmpty()) {
                _fetchState.value = PublicFetchState.Error("No valid V2Ray / Xray servers found in the provided URL.")
                return@withContext emptyList()
            }

            val total = parsedServers.size
            val testedCounter = AtomicInteger(0)
            val workingCounter = AtomicInteger(0)
            val bestPingAtom = AtomicInteger(Int.MAX_VALUE)
            val lastEmitTimeMs = AtomicLong(0L)
            val workingServersSync = Collections.synchronizedList(mutableListOf<VpnProxyServer>())

            _fetchState.value = PublicFetchState.TestingPings(
                tested = 0,
                total = total,
                workingFound = 0,
                bestPingMs = 0
            )

            coroutineScope {
                parsedServers.map { server ->
                    async(pingDispatcher) {
                        val rtt = measureAccurateMultiPing(
                            host = server.host,
                            port = server.port,
                            samples = pingSamples,
                            timeoutMs = pingTimeoutMs
                        )
                        val done = testedCounter.incrementAndGet()
                        if (rtt > 0) {
                            val updatedNode = server.copy(latencyMs = rtt)
                            workingServersSync.add(updatedNode)
                            val found = workingCounter.incrementAndGet()
                            bestPingAtom.updateAndGet { prev -> if (rtt < prev) rtt else prev }
                            val best = bestPingAtom.get()
                            _fetchState.value = PublicFetchState.TestingPings(
                                tested = done,
                                total = total,
                                workingFound = found,
                                bestPingMs = if (best == Int.MAX_VALUE) 0 else best
                            )
                            val now = System.currentTimeMillis()
                            val prevEmit = lastEmitTimeMs.get()
                            if (now - prevEmit >= 350L && lastEmitTimeMs.compareAndSet(prevEmit, now)) {
                                val snapshotTop = synchronized(workingServersSync) {
                                    workingServersSync
                                        .sortedBy { it.latencyMs }
                                        .take(maxKeepServers)
                                }
                                if (snapshotTop.isNotEmpty()) {
                                    onTopServersUpdated(snapshotTop)
                                }
                            }
                        } else {
                            val found = workingCounter.get()
                            val best = bestPingAtom.get()
                            if (done % 5 == 0 || done == total) {
                                _fetchState.value = PublicFetchState.TestingPings(
                                    tested = done,
                                    total = total,
                                    workingFound = found,
                                    bestPingMs = if (best == Int.MAX_VALUE) 0 else best
                                )
                            }
                        }
                    }
                }.awaitAll()
            }

            val top150Working = synchronized(workingServersSync) {
                workingServersSync
                    .filter { it.latencyMs > 0 }
                    .sortedBy { it.latencyMs }
                    .take(maxKeepServers)
            }

            if (top150Working.isEmpty()) {
                _fetchState.value = PublicFetchState.Error(
                    "Tested $total servers, but none responded in time. Try fetching again or check your network."
                )
                return@withContext emptyList()
            }

            onTopServersUpdated(top150Working)
            _fetchState.value = PublicFetchState.Completed(
                workingServers = top150Working,
                totalTested = total
            )
            top150Working
        } catch (t: Throwable) {
            _fetchState.value = PublicFetchState.Error(
                "Failed to fetch servers: ${t.localizedMessage ?: t.javaClass.simpleName}"
            )
            emptyList()
        }
    }

    /**
     * Pings all given [servers] concurrently using multiple TCP samples per server,
     * updates [fetchState] with live progress, and returns the sorted Top 150 working servers
     * (followed by any custom user-added servers if applicable).
     */
    suspend fun pingAllServersConcurrently(
        servers: List<VpnProxyServer>,
        maxKeepServers: Int = TOP_SERVERS_LIMIT,
        pingTimeoutMs: Int = 1200,
        pingSamples: Int = DEFAULT_PING_SAMPLES,
        onPartialUpdate: (List<VpnProxyServer>) -> Unit = {}
    ): List<VpnProxyServer> = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) return@withContext emptyList()

        val total = servers.size
        val testedCounter = AtomicInteger(0)
        val workingCounter = AtomicInteger(0)
        val bestPingAtom = AtomicInteger(Int.MAX_VALUE)
        val lastEmitMs = AtomicLong(0L)
        val resultsMap = ConcurrentHashMap<String, VpnProxyServer>()

        servers.forEach { resultsMap[it.id] = it }

        _fetchState.value = PublicFetchState.TestingPings(
            tested = 0,
            total = total,
            workingFound = 0,
            bestPingMs = 0
        )

        coroutineScope {
            servers.map { srv ->
                async(pingDispatcher) {
                    val rtt = if (isServerConfigValid(srv)) {
                        measureAccurateMultiPing(
                            host = srv.host,
                            port = srv.port,
                            samples = pingSamples,
                            timeoutMs = pingTimeoutMs
                        )
                    } else {
                        -1
                    }
                    val updated = srv.copy(latencyMs = if (rtt > 0) rtt else 0)
                    resultsMap[srv.id] = updated

                    val done = testedCounter.incrementAndGet()
                    val found = if (rtt > 0) {
                        bestPingAtom.updateAndGet { prev -> if (rtt < prev) rtt else prev }
                        workingCounter.incrementAndGet()
                    } else {
                        workingCounter.get()
                    }
                    val best = bestPingAtom.get()
                    _fetchState.value = PublicFetchState.TestingPings(
                        tested = done,
                        total = total,
                        workingFound = found,
                        bestPingMs = if (best == Int.MAX_VALUE) 0 else best
                    )

                    val now = System.currentTimeMillis()
                    val prev = lastEmitMs.get()
                    if (now - prev >= 350L && lastEmitMs.compareAndSet(prev, now)) {
                        val currentSorted = resultsMap.values
                            .sortedWith(compareBy<VpnProxyServer> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE })
                            .take(maxKeepServers)
                        onPartialUpdate(currentSorted)
                    }
                }
            }.awaitAll()
        }

        // Keep top 150 working servers sorted by fastest ping (or if none responded, keep existing list sorted)
        val allEvaluated = resultsMap.values.toList()
        val workingSorted = allEvaluated
            .filter { it.latencyMs > 0 }
            .sortedBy { it.latencyMs }
            .take(maxKeepServers)

        val finalResult = if (workingSorted.isNotEmpty()) {
            workingSorted
        } else {
            allEvaluated.take(maxKeepServers)
        }

        onPartialUpdate(finalResult)
        _fetchState.value = PublicFetchState.Completed(
            workingServers = finalResult,
            totalTested = total
        )
        finalResult
    }

    /**
     * Re-tests all given servers concurrently with multiple samples and removes dead or high-ping nodes,
     * keeping up to [TOP_SERVERS_LIMIT] fastest working servers.
     */
    suspend fun cleanDeadAndHighPingServers(
        servers: List<VpnProxyServer>,
        maxPingMs: Int = DEFAULT_MAX_PING_MS,
        pingTimeoutMs: Int = 1100
    ): CleanServersResult = withContext(Dispatchers.IO) {
        if (servers.isEmpty()) {
            return@withContext CleanServersResult(emptyList(), 0, 0, 0)
        }

        val validFormatServers = servers.filter { isServerConfigValid(it) }
        val invalidFormatCount = servers.size - validFormatServers.size
        val deadCount = AtomicInteger(invalidFormatCount)
        val slowCount = AtomicInteger(0)

        val tested = coroutineScope {
            validFormatServers.map { srv ->
                async(pingDispatcher) {
                    val rtt = measureAccurateMultiPing(
                        host = srv.host,
                        port = srv.port,
                        samples = DEFAULT_PING_SAMPLES,
                        timeoutMs = pingTimeoutMs
                    )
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
            }.awaitAll()
        }.filterNotNull()
            .distinctBy { "${it.protocol.name}:${it.host.lowercase(Locale.US)}:${it.port}:${it.usernameOrUuid}" }
            .sortedBy { it.latencyMs }
            .take(TOP_SERVERS_LIMIT)

        val bestPing = tested.firstOrNull()?.latencyMs ?: 0
        CleanServersResult(
            survivingServers = tested,
            removedDeadCount = deadCount.get(),
            removedSlowCount = slowCount.get(),
            bestPingMs = bestPing
        )
    }

    /**
     * Parses any V2Ray / Xray server list format:
     *  1. JSON config (`{ "outbounds": [...] }` or `[ { "protocol": ... } ]`)
     *  2. Base64-encoded subscription text
     *  3. Multi-line `vless://`, `vmess://`, `trojan://`, `ss://`, `socks://` URI list
     */
    fun parseAnyFormat(rawInput: String): List<VpnProxyServer> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return emptyList()

        val results = mutableListOf<VpnProxyServer>()

        // 1. Check if JSON object or JSON array
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            results.addAll(parseJsonConfigs(trimmed))
            if (results.isNotEmpty()) return results
        }

        // 2. Try parsing directly as multi-line URIs
        results.addAll(parseUriLines(trimmed))
        if (results.isNotEmpty()) return results

        // 3. Try Base64 decoding (standard V2Ray subscription format)
        val decoded = tryDecodeBase64Subscription(trimmed)
        if (decoded.isNotBlank()) {
            if (decoded.startsWith("{") || decoded.startsWith("[")) {
                results.addAll(parseJsonConfigs(decoded))
            }
            if (results.isEmpty()) {
                results.addAll(parseUriLines(decoded))
            }
        }

        return results
    }

    private fun parseUriLines(text: String): List<VpnProxyServer> {
        val list = mutableListOf<VpnProxyServer>()
        val uriRegex = Regex("""(vless|vmess|trojan|ss|socks5?|https?)://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

        text.lineSequence().forEachIndexed { idx, rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) return@forEachIndexed

            if (line.startsWith("{") && line.endsWith("}")) {
                list.addAll(parseJsonConfigs(line, "line_$idx"))
                return@forEachIndexed
            }

            val matches = uriRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                matches.forEachIndexed { mIdx, matchResult ->
                    val candidateUri = matchResult.value.trim()
                    VpnProxyPresets.parseUri(candidateUri)?.let { parsed ->
                        list.add(parsed.copy(id = "${parsed.id}_${idx}_$mIdx"))
                    }
                }
            }
        }
        return list
    }

    private fun tryDecodeBase64Subscription(raw: String): String {
        val clean = raw.replace("\r", "").replace("\n", "").trim()
        if (clean.contains("://")) return ""
        val flagsToTry = intArrayOf(
            Base64.DEFAULT,
            Base64.URL_SAFE or Base64.NO_WRAP,
            Base64.NO_WRAP
        )
        for (flag in flagsToTry) {
            try {
                val padded = when (clean.length % 4) {
                    2 -> "$clean=="
                    3 -> "$clean="
                    else -> clean
                }
                val bytes = Base64.decode(padded, flag)
                val str = String(bytes, Charsets.UTF_8).trim()
                if (str.contains("://") || str.startsWith("{") || str.startsWith("[")) {
                    return str
                }
            } catch (_: Throwable) {
            }
        }
        return ""
    }

    /**
     * Parses Xray / V2Ray JSON configurations:
     *  - Full client config `{ "outbounds": [ ... ] }`
     *  - Array of configs or array of outbounds `[ ... ]`
     *  - Single outbound JSON `{ "protocol": "vless", "settings": { ... }, "streamSettings": { ... } }`
     */
    fun parseJsonConfigs(jsonText: String, suffixHint: String = "json"): List<VpnProxyServer> {
        val list = mutableListOf<VpnProxyServer>()
        try {
            val trimmed = jsonText.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    list.addAll(extractServersFromJsonObject(item, "${suffixHint}_$i"))
                }
            } else if (trimmed.startsWith("{")) {
                val obj = JSONObject(trimmed)
                list.addAll(extractServersFromJsonObject(obj, suffixHint))
            }
        } catch (_: Throwable) {
        }
        return list
    }

    private fun extractServersFromJsonObject(obj: JSONObject, suffix: String): List<VpnProxyServer> {
        val out = mutableListOf<VpnProxyServer>()
        val remarkTop = obj.optString("remarks", obj.optString("ps", obj.optString("name", ""))).trim()

        val outbounds = obj.optJSONArray("outbounds")
        if (outbounds != null) {
            for (i in 0 until outbounds.length()) {
                val ob = outbounds.optJSONObject(i) ?: continue
                parseSingleOutboundJson(ob, remarkTop, "${suffix}_ob$i")?.let { out.add(it) }
            }
            return out
        }

        if (obj.has("protocol") && obj.has("settings")) {
            parseSingleOutboundJson(obj, remarkTop, suffix)?.let { out.add(it) }
            return out
        }

        if (obj.has("add") && obj.has("id")) {
            val host = obj.optString("add", "").trim()
            val port = obj.optString("port", "443").toIntOrNull() ?: obj.optInt("port", 443)
            val uuid = obj.optString("id", "").trim()
            val net = obj.optString("net", "tcp").ifBlank { "tcp" }
            val tls = obj.optString("tls", "none").ifBlank { "none" }
            val sni = obj.optString("sni", obj.optString("host", "")).trim()
            val fp = obj.optString("fp", "chrome").ifBlank { "chrome" }
            val path = obj.optString("path", "").trim()
            val hostHeader = obj.optString("host", "").trim()
            val headerType = obj.optString("type", "none").ifBlank { "none" }
            if (host.isNotEmpty() && uuid.isNotEmpty()) {
                out.add(
                    VpnProxyPresets.buildServerNode(
                        protocol = VpnProtocol.VMESS,
                        host = host,
                        port = port,
                        userPart = uuid,
                        remark = remarkTop,
                        securityParam = tls,
                        flowParam = "",
                        sniParam = sni,
                        pbkParam = "",
                        sidParam = "",
                        fpParam = fp,
                        networkParam = net,
                        pathParam = path,
                        hostHeaderParam = hostHeader,
                        headerTypeParam = headerType,
                        uniqueSuffix = suffix
                    )
                )
            }
        }

        return out
    }

    private fun parseSingleOutboundJson(
        ob: JSONObject,
        fallbackRemark: String,
        suffix: String
    ): VpnProxyServer? {
        val protoStr = ob.optString("protocol", "").lowercase(Locale.US).trim()
        if (protoStr in listOf("freedom", "blackhole", "dns", "dokodemo-door", "loopback", "")) {
            return null
        }

        val protocol = when (protoStr) {
            "vless" -> VpnProtocol.VLESS
            "vmess" -> VpnProtocol.VMESS
            "trojan" -> VpnProtocol.TROJAN
            "shadowsocks", "ss" -> VpnProtocol.SHADOWSOCKS
            "socks", "socks5" -> VpnProtocol.SOCKS5
            "http" -> VpnProtocol.HTTP
            else -> return null
        }

        val settings = ob.optJSONObject("settings") ?: return null
        val stream = ob.optJSONObject("streamSettings")
        val network = stream?.optString("network", "tcp")?.ifBlank { "tcp" } ?: "tcp"
        val security = stream?.optString("security", "none")?.ifBlank { "none" } ?: "none"

        val tlsSettings = stream?.optJSONObject("tlsSettings")
        val realitySettings = stream?.optJSONObject("realitySettings")
        val wsSettings = stream?.optJSONObject("wsSettings")
        val grpcSettings = stream?.optJSONObject("grpcSettings")
        val httpupgradeSettings = stream?.optJSONObject("httpupgradeSettings")
        val xhttpSettings = stream?.optJSONObject("xhttpSettings") ?: stream?.optJSONObject("splithttpSettings")
        val tcpSettings = stream?.optJSONObject("tcpSettings")

        val sni = realitySettings?.optString("serverName", "")
            ?.ifBlank { tlsSettings?.optString("serverName", "") ?: "" }
            ?: tlsSettings?.optString("serverName", "")
            ?: ""
        val pbk = realitySettings?.optString("publicKey", "") ?: ""
        val sid = realitySettings?.optString("shortId", "") ?: ""
        val fp = realitySettings?.optString("fingerprint", "")
            ?.ifBlank { tlsSettings?.optString("fingerprint", "chrome") ?: "chrome" }
            ?: "chrome"
        val allowInsecure = tlsSettings?.optBoolean("allowInsecure", false) ?: false

        val path = when (network.lowercase(Locale.US)) {
            "ws", "websocket" -> wsSettings?.optString("path", "/") ?: "/"
            "grpc", "gun" -> grpcSettings?.optString("serviceName", "") ?: ""
            "httpupgrade" -> httpupgradeSettings?.optString("path", "/") ?: "/"
            "xhttp", "splithttp" -> xhttpSettings?.optString("path", "/") ?: "/"
            else -> ""
        }
        val hostHeader = wsSettings?.optJSONObject("headers")?.optString("Host", "")
            ?.ifBlank { wsSettings.optString("host", "") }
            ?: httpupgradeSettings?.optString("host", "")
            ?: xhttpSettings?.optString("host", "")
            ?: ""
        val headerType = tcpSettings?.optJSONObject("header")?.optString("type", "none") ?: "none"
        val authority = grpcSettings?.optString("authority", "") ?: ""
        val xhttpMode = xhttpSettings?.optString("mode", "") ?: ""

        var host = ""
        var port = protocol.defaultPort
        var userPart = ""
        var flow = ""
        var secOverride = security

        when (protocol) {
            VpnProtocol.VLESS, VpnProtocol.VMESS -> {
                val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: return null
                host = vnext.optString("address", "").trim()
                port = vnext.optInt("port", 443)
                val userObj = vnext.optJSONArray("users")?.optJSONObject(0) ?: return null
                userPart = userObj.optString("id", "").trim()
                flow = userObj.optString("flow", "").trim()
                if (protocol == VpnProtocol.VMESS) {
                    secOverride = userObj.optString("security", "auto")
                }
            }
            VpnProtocol.TROJAN, VpnProtocol.SHADOWSOCKS, VpnProtocol.SOCKS5, VpnProtocol.HTTP -> {
                val srvObj = settings.optJSONArray("servers")?.optJSONObject(0) ?: settings
                host = srvObj.optString("address", "").trim()
                port = srvObj.optInt("port", protocol.defaultPort)
                userPart = srvObj.optString("password", "").trim()
                if (protocol == VpnProtocol.SHADOWSOCKS) {
                    secOverride = srvObj.optString("method", "chacha20-ietf-poly1305")
                } else if (userPart.isEmpty()) {
                    val uObj = srvObj.optJSONArray("users")?.optJSONObject(0)
                    if (uObj != null) {
                        userPart = "${uObj.optString("user", "")}:${uObj.optString("pass", "")}"
                    }
                }
            }
        }

        if (host.isEmpty()) return null
        val remark = fallbackRemark.ifBlank { ob.optString("tag", "") }

        return VpnProxyPresets.buildServerNode(
            protocol = protocol,
            host = host,
            port = port,
            userPart = userPart,
            remark = remark,
            securityParam = security,
            flowParam = flow,
            sniParam = sni,
            pbkParam = pbk,
            sidParam = sid,
            fpParam = fp,
            networkParam = network,
            pathParam = path,
            hostHeaderParam = hostHeader,
            headerTypeParam = headerType,
            allowInsecureParam = allowInsecure,
            authorityParam = authority,
            xhttpModeParam = xhttpMode,
            passwordOrSecurityOverride = secOverride,
            rawOutboundJson = ob.toString(),
            uniqueSuffix = suffix
        )
    }

    private fun downloadTextWithFallback(primaryUrl: String): String {
        val primaryText = downloadSingleUrl(primaryUrl)
        if (primaryText.isNotBlank()) return primaryText
        if (primaryUrl == DEFAULT_EBRASHA_URL) {
            for (backup in BACKUP_PUBLIC_URLS) {
                val text = downloadSingleUrl(backup)
                if (text.isNotBlank()) return text
            }
        }
        return ""
    }

    private fun downloadSingleUrl(urlStr: String): String {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(urlStr)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 15000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "v2rayNG/1.9.30")
                setRequestProperty("Accept", "*/*")
            }
            if (conn.responseCode !in 200..299) return ""
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } catch (_: Throwable) {
            ""
        } finally {
            conn?.disconnect()
        }
    }
}
