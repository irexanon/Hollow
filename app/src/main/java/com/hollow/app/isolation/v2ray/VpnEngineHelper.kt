package com.hollow.app.isolation.v2ray

import android.content.Context
import android.util.Base64
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.util.ShellUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * DPI-resilient protocol tier ranking and node deduplication ported from HollowVPN.
 * Keeps VLESS Reality / XHTTP / Trojan ahead of basic or unencrypted nodes.
 */
object ProtocolRanker {
    fun protocolTier(server: VpnProxyServer): Int {
        val net = server.network.lowercase(Locale.US)
        val sec = server.security.lowercase(Locale.US)
        val raw = server.rawOutboundJson.lowercase(Locale.US)
        return when {
            server.protocol == VpnProtocol.VLESS && (
                sec == "reality" ||
                    server.pbk.isNotBlank() ||
                    server.flow.contains("vision", ignoreCase = true) ||
                    raw.contains("xtls-rprx-vision")
                ) -> 0
            server.protocol == VpnProtocol.VLESS && (net == "xhttp" || net == "splithttp") -> 1
            server.protocol == VpnProtocol.VLESS -> 2
            server.protocol == VpnProtocol.TROJAN -> 3
            server.protocol == VpnProtocol.VMESS || server.protocol == VpnProtocol.SHADOWSOCKS -> 4
            else -> 5
        }
    }

    fun dedupKey(server: VpnProxyServer): String {
        return "${server.protocol.name}:${server.host.trim().lowercase(Locale.US)}:${server.port}:${server.usernameOrUuid.trim()}:${server.sni.trim().lowercase(Locale.US)}"
    }

    /**
     * Groups candidates by protocol tier and shuffles within each tier so every fetch explores fresh endpoints.
     */
    fun prioritizeCandidates(
        servers: List<VpnProxyServer>,
        random: Random = Random.Default
    ): List<VpnProxyServer> {
        return servers
            .distinctBy { dedupKey(it) }
            .shuffled(random)
            .sortedBy { protocolTier(it) }
    }
}

/**
 * Resilient subscription feed downloader with HTML block-page filtering,
 * jsDelivr/GitHub mirror fallback, and Root curl/wget recovery.
 */
object ResilientFeedFetcher {

    private val HTML_BLOCK_MARKERS = listOf(
        "<!doctype html",
        "<html",
        "<title>just a moment",
        "cf-browser-verification",
        "attention required! | cloudflare"
    )

    fun looksLikeHtmlBlockPage(body: String): Boolean {
        val head = body.trimStart().take(600).lowercase(Locale.US)
        if (head.isEmpty()) return false
        return HTML_BLOCK_MARKERS.any { head.contains(it) }
    }

    fun buildRouteCandidates(rawUrl: String): List<String> {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return emptyList()
        val routes = LinkedHashSet<String>()
        routes.add(clean)

        // Convert GitHub raw URLs into fast jsDelivr CDN mirrors as backup routes
        val rawGhPrefix = "https://raw.githubusercontent.com/"
        if (clean.startsWith(rawGhPrefix, ignoreCase = true)) {
            val rest = clean.substring(rawGhPrefix.length)
            val cleanedRest = rest.replace("/refs/heads/", "/")
            val parts = cleanedRest.split("/", limit = 4)
            if (parts.size == 4) {
                val user = parts[0]
                val repo = parts[1]
                val branch = parts[2]
                val path = parts[3]
                routes.add("https://cdn.jsdelivr.net/gh/$user/$repo@$branch/$path")
            }
        }
        return routes.toList()
    }

    fun downloadResilientText(urlStr: String): String {
        val candidates = buildRouteCandidates(urlStr)
        for (candidate in candidates) {
            try {
                val conn = (URL(candidate).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 16000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Android 15; Mobile; HollowX/1.5)")
                    setRequestProperty("Accept", "*/*")
                }
                val code = conn.responseCode
                val text = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }
                } else ""
                conn.disconnect()
                if (text.isNotBlank() && !looksLikeHtmlBlockPage(text)) {
                    return text
                }
            } catch (_: Throwable) {
            }
        }

        // Root curl/wget fallback if Android network stack/DNS blocked the feed
        if (MountManager.isRootAvailable()) {
            for (candidate in candidates) {
                val qCandidate = ShellUtils.quoteSingle(candidate)
                val res = MountManager.runAsRoot(
                    "curl -sL --connect-timeout 8 --max-time 16 $qCandidate 2>/dev/null || wget -qO- -T 12 $qCandidate 2>/dev/null",
                    timeoutSeconds = 18
                )
                if (res.exitCode == 0 && res.output.isNotBlank() && !looksLikeHtmlBlockPage(res.output)) {
                    return res.output
                }
            }
        }
        return ""
    }
}

/**
 * Real end-to-end Xray proxy prober using temporary isolated Xray instances on ephemeral localhost ports.
 * Verifies real HTTP/SOCKS5h generate_204 responses through the remote node without touching the active VPN daemon.
 */
object XrayEndToEndProber {

    private const val PROBE_HOST = "cp.cloudflare.com"
    private const val PROBE_PATH = "/generate_204"
    private const val PROBE_BACKUP_HOST = "connectivitycheck.gstatic.com"

    @OptIn(ExperimentalCoroutinesApi::class)
    private val probeDispatcher = Dispatchers.IO.limitedParallelism(6)

    /**
     * Tests a single [server] end-to-end through Xray `generate_204`.
     * Returns positive RTT in ms on success, or -1 on timeout/failure.
     * Falls back to TCP ping only when Xray binary is not yet installed.
     */
    suspend fun probeSingleServerRealDelay(
        context: Context,
        server: VpnProxyServer,
        timeoutMs: Int = 3200
    ): Int = withContext(probeDispatcher) {
        if (!PublicV2RayFetcher.isServerConfigValid(server)) return@withContext -1

        // Quick TCP pre-check drops dead hosts before spawning Xray
        val tcpRtt = PublicV2RayFetcher.measureTcpPing(server.host, server.port, minOf(timeoutMs, 1400))
        if (tcpRtt <= 0) return@withContext -1

        val xrayBinPath = XrayConfigGenerator.resolveXrayBinaryPath(context)
        if (xrayBinPath.isNullOrBlank()) {
            return@withContext tcpRtt
        }

        val results = probeServersBatchViaXray(
            context = context,
            servers = listOf(server),
            batchSize = 1,
            timeoutMs = timeoutMs
        )
        results[server.id] ?: -1
    }

    /**
     * Tests a list of TCP-reachable [servers] in multi-inbound/multi-outbound batches via temporary Xray processes.
     * Streams per-batch results immediately via [onBatchComplete] so UI can resolve and display servers progressively.
     */
    suspend fun probeServersBatchViaXray(
        context: Context,
        servers: List<VpnProxyServer>,
        batchSize: Int = 8,
        timeoutMs: Int = 2500,
        onEachTested: ((VpnProxyServer, Int) -> Unit)? = null,
        onBatchComplete: (suspend (List<VpnProxyServer>, Map<String, Int>) -> Unit)? = null
    ): Map<String, Int> = withContext(probeDispatcher) {
        if (servers.isEmpty()) return@withContext emptyMap()
        val xrayBinPath = XrayConfigGenerator.resolveXrayBinaryPath(context)
        if (xrayBinPath.isNullOrBlank()) {
            val out = LinkedHashMap<String, Int>(servers.size)
            for (chunk in servers.chunked(batchSize.coerceAtLeast(1))) {
                val chunkRes = LinkedHashMap<String, Int>(chunk.size)
                for (srv in chunk) {
                    val rtt = PublicV2RayFetcher.measureTcpPing(srv.host, srv.port, minOf(timeoutMs, 1300))
                    val normalized = if (rtt > 0) rtt else -1
                    out[srv.id] = normalized
                    chunkRes[srv.id] = normalized
                    onEachTested?.invoke(srv, normalized)
                }
                onBatchComplete?.invoke(chunk, chunkRes)
                delay(15)
            }
            return@withContext out
        }

        val allResults = ConcurrentHashMap<String, Int>()
        val chunks = servers.chunked(batchSize.coerceAtLeast(1))
        for ((index, chunk) in chunks.withIndex()) {
            val chunkRes = runBatchWithBisectFallback(
                context = context,
                xrayBinPath = xrayBinPath,
                batch = chunk,
                timeoutMs = timeoutMs
            )
            chunk.forEach { srv ->
                val rtt = chunkRes[srv.id] ?: -1
                allResults[srv.id] = rtt
                onEachTested?.invoke(srv, rtt)
            }
            onBatchComplete?.invoke(chunk, chunkRes)
            if (index < chunks.lastIndex) {
                delay(20)
            }
        }
        allResults
    }

    private suspend fun runBatchWithBisectFallback(
        context: Context,
        xrayBinPath: String,
        batch: List<VpnProxyServer>,
        timeoutMs: Int
    ): Map<String, Int> {
        if (batch.isEmpty()) return emptyMap()
        val directResult = executeSingleBatchProbe(context, xrayBinPath, batch, timeoutMs)
        if (directResult != null) return directResult

        // If batch Xray failed to start/validate (e.g. one malformed rawOutboundJson), bisect safely
        if (batch.size == 1) {
            return mapOf(batch.first().id to -1)
        }
        val mid = batch.size / 2
        val left = runBatchWithBisectFallback(context, xrayBinPath, batch.subList(0, mid), timeoutMs)
        val right = runBatchWithBisectFallback(context, xrayBinPath, batch.subList(mid, batch.size), timeoutMs)
        return left + right
    }

    private suspend fun executeSingleBatchProbe(
        context: Context,
        xrayBinPath: String,
        batch: List<VpnProxyServer>,
        timeoutMs: Int
    ): Map<String, Int>? = withContext(probeDispatcher) {
        val ports = allocateFreePorts(batch.size) ?: return@withContext null
        val rootAvailable = MountManager.isRootAvailable()
        val assetDir = File(xrayBinPath).parentFile?.absolutePath ?: context.filesDir.absolutePath
        val stamp = "${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}"
        val appConfigFile = File(
            File(context.filesDir, "xray").apply { mkdirs() },
            "probe_$stamp.json"
        )
        val rootConfigPath = "${XrayBinaryDownloader.ROOT_XRAY_DIR}/probe_$stamp.json"
        val rootPidPath = "${XrayBinaryDownloader.ROOT_XRAY_DIR}/probe_$stamp.pid"
        val useRootConfigCopy = rootAvailable && xrayBinPath.startsWith("/data/adb")
        val effectiveConfigPath = if (useRootConfigCopy) rootConfigPath else appConfigFile.absolutePath

        var proc: Process? = null
        try {
            val configJson = buildBatchProbeConfigJson(batch, ports)
            appConfigFile.writeText(configJson)

            val pb = if (rootAvailable) {
                val qRootDir = ShellUtils.quoteSingle(XrayBinaryDownloader.ROOT_XRAY_DIR)
                val qAppCfg = ShellUtils.quoteSingle(appConfigFile.absolutePath)
                val qRootCfg = ShellUtils.quoteSingle(rootConfigPath)
                val qRootPid = ShellUtils.quoteSingle(rootPidPath)
                val qAsset = ShellUtils.quoteSingle(assetDir)
                val qBin = ShellUtils.quoteSingle(xrayBinPath)
                val qEffCfg = ShellUtils.quoteSingle(effectiveConfigPath)
                val prepCmd = if (useRootConfigCopy) {
                    "mkdir -p $qRootDir && cp -f $qAppCfg $qRootCfg && chmod 644 $qRootCfg"
                } else {
                    "mkdir -p $qRootDir"
                }
                val launchCmd = """
                    $prepCmd
                    export XRAY_LOCATION_ASSET=$qAsset
                    echo ${'$'}${'$'} > $qRootPid
                    for bb in /data/adb/magisk/busybox /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /system/bin/busybox $(command -v busybox 2>/dev/null); do
                      if [ -x "${'$'}bb" ]; then
                        exec "${'$'}bb" setuidgid 0:3005 $qBin run -c $qEffCfg
                      fi
                    done
                    if su 0 -g 3005 -c "true" >/dev/null 2>&1; then
                      exec su 0 -g 3005 -c "exec $qBin run -c $qEffCfg"
                    fi
                    exec $qBin run -c $qEffCfg
                """.trimIndent()
                ProcessBuilder("su", "-c", launchCmd)
            } else {
                ProcessBuilder(xrayBinPath, "run", "-c", effectiveConfigPath).apply {
                    environment()["XRAY_LOCATION_ASSET"] = assetDir
                }
            }
            pb.redirectErrorStream(true)
            proc = pb.start()

            // Wait up to ~2.0s for the first local probe port to start listening
            val firstPort = ports.first()
            var bound = false
            for (attempt in 1..25) {
                delay(if (attempt <= 5) 55L else 85L)
                if (HollowV2RayCore.isLocalPortOpen(firstPort, timeoutMs = 100)) {
                    bound = true
                    break
                }
                if (!proc.isAlive) break
            }
            if (!bound) {
                return@withContext null
            }

            // Probe local ports with bounded concurrency so CPU & sockets stay smooth
            val results = ConcurrentHashMap<String, Int>()
            val probeSem = Semaphore(4)
            coroutineScope {
                batch.mapIndexed { idx, server ->
                    async(probeDispatcher) {
                        probeSem.withPermit {
                            val port = ports[idx]
                            val primary = HollowV2RayCore.probeSocks5hOnLocalPort(
                                localSocksPort = port,
                                targetHost = PROBE_HOST,
                                targetPort = 80,
                                path = PROBE_PATH,
                                timeoutMs = timeoutMs
                            )
                            val rtt = if (primary.pingMs > 0) {
                                primary.pingMs
                            } else {
                                val backup = HollowV2RayCore.probeSocks5hOnLocalPort(
                                    localSocksPort = port,
                                    targetHost = PROBE_BACKUP_HOST,
                                    targetPort = 80,
                                    path = PROBE_PATH,
                                    timeoutMs = minOf(timeoutMs, 1800)
                                )
                                if (backup.pingMs > 0) backup.pingMs else -1
                            }
                            results[server.id] = rtt
                        }
                    }
                }.awaitAll()
            }
            results
        } catch (_: Throwable) {
            null
        } finally {
            try {
                proc?.destroy()
                proc?.destroyForcibly()
            } catch (_: Throwable) {
            }
            if (rootAvailable && proc != null) {
                val qRootCfg = ShellUtils.quoteSingle(rootConfigPath)
                val qRootPid = ShellUtils.quoteSingle(rootPidPath)
                MountManager.runAsRoot(
                    """
                    if [ -f $qRootPid ]; then
                      P_PID=$(cat $qRootPid 2>/dev/null)
                      if [ -n "${'$'}P_PID" ]; then
                        kill -9 "${'$'}P_PID" 2>/dev/null || true
                      fi
                      rm -f $qRootPid 2>/dev/null || true
                    fi
                    rm -f $qRootCfg 2>/dev/null || true
                    """.trimIndent(),
                    timeoutSeconds = 2
                )
            }
            try {
                appConfigFile.delete()
            } catch (_: Throwable) {
            }
        }
    }

    private fun buildBatchProbeConfigJson(batch: List<VpnProxyServer>, ports: List<Int>): String {
        val root = JSONObject()
        root.put("log", JSONObject().apply { put("loglevel", "none") })

        val inbounds = JSONArray()
        val outbounds = JSONArray()
        val rules = JSONArray()

        batch.forEachIndexed { idx, server ->
            val inTag = "in-$idx"
            val outTag = "out-$idx"

            inbounds.put(JSONObject().apply {
                put("tag", inTag)
                put("port", ports[idx])
                put("listen", "127.0.0.1")
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth")
                    put("udp", true)
                })
            })

            val outbound = XrayConfigGenerator.buildProxyOutbound(server).apply {
                put("tag", outTag)
            }
            outbounds.put(outbound)

            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply { put(inTag) })
                put("outboundTag", outTag)
            })
        }

        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
        })

        root.put("inbounds", inbounds)
        root.put("outbounds", outbounds)
        root.put("routing", JSONObject().apply {
            put("domainStrategy", "AsIs")
            put("rules", rules)
        })
        return root.toString()
    }

    private fun allocateFreePorts(count: Int): List<Int>? {
        val sockets = mutableListOf<ServerSocket>()
        return try {
            val ports = mutableListOf<Int>()
            repeat(count) {
                val ss = ServerSocket(0)
                sockets.add(ss)
                ports.add(ss.localPort)
            }
            ports
        } catch (_: Throwable) {
            null
        } finally {
            sockets.forEach { try { it.close() } catch (_: Throwable) {} }
        }
    }
}

/**
 * Resolves server hostnames to IPv4 and enriches real country codes via batch GeoIP lookup.
 */
object GeoIpBatchEnricher {

    private const val MAX_CACHE_ENTRIES = 500

    private fun <V> newLruCache(): MutableMap<String, V> = Collections.synchronizedMap(
        object : LinkedHashMap<String, V>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean =
                size > MAX_CACHE_ENTRIES
        }
    )

    private val dnsCache = newLruCache<String>()
    private val failedDnsCache = newLruCache<Long>()
    private val geoCache = newLruCache<String>() // IP -> 2-letter ISO country code

    @OptIn(ExperimentalCoroutinesApi::class)
    private val geoDispatcher = Dispatchers.IO.limitedParallelism(8)

    fun isIpV4Literal(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            val n = part.toIntOrNull()
            n != null && n in 0..255
        }
    }

    fun resolveIpCached(host: String): String {
        val clean = host.trim()
        if (clean.isBlank()) return ""
        if (isIpV4Literal(clean)) return clean
        dnsCache[clean]?.let { return it }
        val failedAt = failedDnsCache[clean]
        if (failedAt != null && (System.currentTimeMillis() - failedAt) < 60_000L) {
            return ""
        }
        return try {
            val ipv4 = InetAddress.getAllByName(clean)
                .firstOrNull { it.hostAddress?.contains('.') == true }
                ?.hostAddress ?: clean
            dnsCache[clean] = ipv4
            failedDnsCache.remove(clean)
            ipv4
        } catch (_: Throwable) {
            failedDnsCache[clean] = System.currentTimeMillis()
            ""
        }
    }

    suspend fun enrichCountries(servers: List<VpnProxyServer>): List<VpnProxyServer> = withContext(geoDispatcher) {
        if (servers.isEmpty()) return@withContext servers

        val dnsSem = Semaphore(8)
        val resolvedList = coroutineScope {
            servers.map { srv ->
                async(geoDispatcher) {
                    val alreadyHasCountry = srv.countryCode.length == 2 &&
                        !srv.countryCode.equals("GL", ignoreCase = true) &&
                        !srv.countryCode.equals("UN", ignoreCase = true) &&
                        !srv.countryCode.equals("XX", ignoreCase = true) &&
                        srv.exitIp.isNotBlank()
                    if (alreadyHasCountry) {
                        srv to srv.exitIp
                    } else {
                        dnsSem.withPermit {
                            val ip = resolveIpCached(srv.host)
                            srv to ip
                        }
                    }
                }
            }.awaitAll()
        }

        val unknownIps = resolvedList
            .map { it.second }
            .filter { it.isNotBlank() && !geoCache.containsKey(it) }
            .distinct()
            .take(100)

        if (unknownIps.isNotEmpty()) {
            queryBatchIpApi(unknownIps)
        }

        resolvedList.map { (srv, ip) ->
            val geoCode = geoCache[ip]
            if (!geoCode.isNullOrBlank() && geoCode.length == 2) {
                srv.copy(
                    exitIp = ip.ifBlank { srv.exitIp },
                    countryCode = geoCode,
                    city = VpnProxyPresets.resolveCountryName(geoCode)
                )
            } else if (ip.isNotBlank() && ip != srv.exitIp) {
                srv.copy(exitIp = ip)
            } else {
                srv
            }
        }
    }

    private fun queryBatchIpApi(ips: List<String>) {
        ips.chunked(40).forEach { chunk ->
            try {
                val joined = URLEncoder.encode(chunk.joinToString(","), "UTF-8")
                val conn = (URL("https://get.geojs.io/v1/ip/country.json?ip=$joined").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 4000
                    readTimeout = 5000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "HollowX-Android/2.1")
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                    if (body.startsWith("[")) {
                        val arr = JSONArray(body)
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val q = obj.optString("ip", "").trim()
                            val cc = obj.optString("country", "").trim().uppercase(Locale.US)
                            if (q.isNotBlank() && cc.length == 2) {
                                geoCache[q] = cc
                            }
                        }
                    } else if (body.startsWith("{")) {
                        val obj = JSONObject(body)
                        val q = obj.optString("ip", "").trim()
                        val cc = obj.optString("country", "").trim().uppercase(Locale.US)
                        if (q.isNotBlank() && cc.length == 2) {
                            geoCache[q] = cc
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}

/**
 * Generates clean shareable proxy URIs or pretty Xray outbound JSON for copy/share/inspection.
 */
object VpnShareUriBuilder {

    fun buildSharePayload(server: VpnProxyServer): String {
        if (server.rawOutboundJson.isNotBlank()) {
            return prettyJson(server.rawOutboundJson)
        }
        val tag = URLEncoder.encode(server.name.ifBlank { "${server.countryName}-${server.port}" }, "UTF-8")
            .replace("+", "%20")
        return when (server.protocol) {
            VpnProtocol.VLESS -> {
                val params = buildList {
                    if (server.network.isNotBlank()) add("type=${enc(server.network)}")
                    if (server.security.isNotBlank()) add("security=${enc(server.security)}")
                    if (server.sni.isNotBlank()) add("sni=${enc(server.sni)}")
                    if (server.pbk.isNotBlank()) add("pbk=${enc(server.pbk)}")
                    if (server.sid.isNotBlank()) add("sid=${enc(server.sid)}")
                    if (server.fp.isNotBlank()) add("fp=${enc(server.fp)}")
                    if (server.flow.isNotBlank()) add("flow=${enc(server.flow)}")
                    if (server.path.isNotBlank()) add("path=${enc(server.path)}")
                    if (server.hostHeader.isNotBlank()) add("host=${enc(server.hostHeader)}")
                }.joinToString("&")
                val q = if (params.isNotBlank()) "?$params" else ""
                "vless://${server.usernameOrUuid}@${server.host}:${server.port}$q#$tag"
            }
            VpnProtocol.VMESS -> {
                val json = JSONObject().apply {
                    put("v", "2")
                    put("ps", server.name)
                    put("add", server.host)
                    put("port", server.port.toString())
                    put("id", server.usernameOrUuid)
                    put("aid", "0")
                    put("net", server.network.ifBlank { "tcp" })
                    put("type", server.headerType.ifBlank { "none" })
                    put("host", server.hostHeader)
                    put("path", server.path)
                    put("tls", if (server.security.equals("tls", true)) "tls" else "")
                    put("sni", server.sni)
                }.toString()
                "vmess://${Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)}"
            }
            VpnProtocol.TROJAN -> {
                val params = buildList {
                    if (server.network.isNotBlank()) add("type=${enc(server.network)}")
                    if (server.security.isNotBlank()) add("security=${enc(server.security)}")
                    if (server.sni.isNotBlank()) add("sni=${enc(server.sni)}")
                    if (server.fp.isNotBlank()) add("fp=${enc(server.fp)}")
                    if (server.path.isNotBlank()) add("path=${enc(server.path)}")
                }.joinToString("&")
                val q = if (params.isNotBlank()) "?$params" else ""
                "trojan://${enc(server.usernameOrUuid)}@${server.host}:${server.port}$q#$tag"
            }
            VpnProtocol.SHADOWSOCKS -> {
                val method = XrayConfigGenerator.normalizeShadowsocksMethod(server.security)
                    ?: XrayConfigGenerator.normalizeShadowsocksMethod(server.passwordOrSecurity)
                    ?: "chacha20-ietf-poly1305"
                val cred = Base64.encodeToString(
                    "$method:${server.usernameOrUuid}".toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                )
                "ss://$cred@${server.host}:${server.port}#$tag"
            }
            VpnProtocol.SOCKS5, VpnProtocol.HTTP -> {
                val scheme = if (server.protocol == VpnProtocol.SOCKS5) "socks" else "http"
                val rawUser = server.usernameOrUuid.trim()
                val rawPass = server.passwordOrSecurity.trim()
                val auth = if (rawUser.contains(":")) {
                    val u = rawUser.substringBefore(":")
                    val p = rawUser.substringAfter(":")
                    "${enc(u)}:${enc(p)}@"
                } else if (rawUser.isNotBlank()) {
                    val pass = if (rawPass.equals("auto", true) || rawPass.equals("none", true) || rawPass.equals("tls", true)) "" else rawPass
                    if (pass.isNotBlank()) "${enc(rawUser)}:${enc(pass)}@" else "${enc(rawUser)}@"
                } else {
                    ""
                }
                "$scheme://$auth${server.host}:${server.port}#$tag"
            }
        }
    }

    fun buildEditableJson(server: VpnProxyServer): String {
        if (server.rawOutboundJson.isNotBlank()) {
            return prettyJson(server.rawOutboundJson)
        }
        return XrayConfigGenerator.buildProxyOutbound(server).toString(2)
    }

    private fun prettyJson(raw: String): String = try {
        JSONObject(raw).toString(2)
    } catch (_: Throwable) {
        raw
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
}
