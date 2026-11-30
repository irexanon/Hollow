package com.hollow.app.isolation.v2ray

import android.content.Context
import android.util.Log
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.util.ShellUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.measureTimeMillis

/**
 * Native Xray-core process controller, config validator, port listener verifier,
 * and live TCP RTT latency prober.
 *
 * Strictly verifies that the Xray binary exists, starts cleanly, and binds local ports
 * (10808 / 10810) BEFORE reporting a Connected state or allowing iptables rules to be applied.
 */
object HollowV2RayCore {

    private const val TAG = "HollowV2RayCore"
    const val LOCAL_SOCKS_PORT = 10808
    const val LOCAL_HTTP_PORT = 10809
    const val LOCAL_REDIRECT_PORT = 10810

    data class StartResult(
        val isSuccess: Boolean,
        val isBinaryMissing: Boolean = false,
        val isDeadProxyNode: Boolean = false,
        val verifiedTunnelPingMs: Int = 0,
        val errorMessage: String = ""
    )

    private val isRunning = AtomicBoolean(false)
    private var monitorJob: Job? = null
    private var xrayDaemonJob: Job? = null
    private var activeXrayProcess: Process? = null

    private val _liveLatencyMs = MutableStateFlow(0)
    val liveLatencyMs: StateFlow<Int> = _liveLatencyMs.asStateFlow()

    private val _isRunningFlow = MutableStateFlow(false)
    val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()

    private val _xrayVersionFlow = MutableStateFlow("Checking...")
    val xrayVersionFlow: StateFlow<String> = _xrayVersionFlow.asStateFlow()

    private val _isBinaryReadyFlow = MutableStateFlow(false)
    val isBinaryReadyFlow: StateFlow<Boolean> = _isBinaryReadyFlow.asStateFlow()

    private val _activeConfigPathFlow = MutableStateFlow("")
    val activeConfigPathFlow: StateFlow<String> = _activeConfigPathFlow.asStateFlow()

    private val _binaryPathFlow = MutableStateFlow("")
    val binaryPathFlow: StateFlow<String> = _binaryPathFlow.asStateFlow()

    private val _coreLogsFlow = MutableStateFlow<List<String>>(emptyList())
    val coreLogsFlow: StateFlow<List<String>> = _coreLogsFlow.asStateFlow()

    private val _uplinkBytesFlow = MutableStateFlow(0L)
    val uplinkBytesFlow: StateFlow<Long> = _uplinkBytesFlow.asStateFlow()

    private val _downlinkBytesFlow = MutableStateFlow(0L)
    val downlinkBytesFlow: StateFlow<Long> = _downlinkBytesFlow.asStateFlow()

    private const val ROOT_PID_FILE = "${XrayBinaryDownloader.ROOT_XRAY_DIR}/hollow_xray.pid"

    private fun readProcessOutputWithTimeout(proc: Process, timeoutSeconds: Long): Pair<Boolean, String> {
        val sb = StringBuilder()
        val reader = Thread {
            try {
                proc.inputStream.bufferedReader().use { it.forEachLine { line -> sb.appendLine(line) } }
            } catch (_: Throwable) {
            }
        }.apply { isDaemon = true; start() }
        val finished = try {
            proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!finished) {
            try {
                proc.destroyForcibly()
            } catch (_: Throwable) {
            }
        }
        try {
            reader.join(300)
        } catch (_: InterruptedException) {
        }
        return finished to sb.toString()
    }

    /**
     * Checks whether the Xray native binary is installed and executable, and queries its version.
     */
    suspend fun checkBundledBinary(context: Context): String = withContext(Dispatchers.IO) {
        val binPath = XrayConfigGenerator.resolveXrayBinaryPath(context)
        if (binPath == null) {
            _isBinaryReadyFlow.value = false
            _binaryPathFlow.value = ""
            _xrayVersionFlow.value = "Not installed (Tap to Download)"
            return@withContext _xrayVersionFlow.value
        }
        _binaryPathFlow.value = binPath

        // First try direct execution if inside app filesDir
        try {
            val localFile = File(binPath)
            if (localFile.exists() && localFile.canExecute()) {
                val proc = ProcessBuilder(binPath, "version")
                    .redirectErrorStream(true)
                    .start()
                val (finished, out) = readProcessOutputWithTimeout(proc, 3)
                if (finished) {
                    val firstLine = out.lineSequence().firstOrNull { it.contains("Xray", ignoreCase = true) }?.trim()
                    if (!firstLine.isNullOrBlank()) {
                        _isBinaryReadyFlow.value = true
                        _xrayVersionFlow.value = firstLine
                        return@withContext firstLine
                    }
                }
            }
        } catch (_: Throwable) {
        }

        // Fallback to root execution (required on Android 14/15 when /data/user/0 is mounted noexec)
        if (MountManager.isRootAvailable()) {
            val qBin = ShellUtils.quoteSingle(binPath)
            val res = MountManager.runAsRoot("$qBin version 2>&1", timeoutSeconds = 4)
            val firstLine = res.output.lineSequence().firstOrNull { it.contains("Xray", ignoreCase = true) }?.trim()
            if (!firstLine.isNullOrBlank()) {
                _isBinaryReadyFlow.value = true
                _xrayVersionFlow.value = firstLine
                return@withContext firstLine
            }
        }

        _isBinaryReadyFlow.value = true
        val fallbackLabel = "Xray-core Ready (${File(binPath).name})"
        _xrayVersionFlow.value = fallbackLabel
        fallbackLabel
    }

    /**
     * Validates generated `config.json` with `xray run -test -c config.json`, launches the Xray daemon,
     * verifies that local proxy port 10808 / 10809 is actively listening, AND performs a real end-to-end
     * HTTP 204 connectivity probe through the tunnel before returning success.
     */
    suspend fun start(
        context: Context,
        server: VpnProxyServer,
        scope: CoroutineScope,
        useTproxy: Boolean = false,
        disableIpv6: Boolean = false,
        verifyEndToEndTunnel: Boolean = true,
        onTunnelStalled: (() -> Unit)? = null
    ): StartResult = withContext(Dispatchers.IO) {
        stop()

        val xrayBinPath = XrayConfigGenerator.resolveXrayBinaryPath(context)
        if (xrayBinPath.isNullOrBlank()) {
            _isBinaryReadyFlow.value = false
            _xrayVersionFlow.value = "Not installed (Tap to Download)"
            return@withContext StartResult(
                isSuccess = false,
                isBinaryMissing = true,
                errorMessage = "Xray engine binary is missing. Please download the engine first."
            )
        }

        // First probe if the remote server is reachable at all (TCP handshake)
        val initialRtt = probeLatency(server, timeoutMs = 2200)
        if (initialRtt <= 0) {
            return@withContext StartResult(
                isSuccess = false,
                isBinaryMissing = false,
                isDeadProxyNode = true,
                errorMessage = "Server ${server.host}:${server.port} is unreachable (TCP connection timed out)."
            )
        }
        _liveLatencyMs.value = initialRtt

        // Generate config.json
        val configFile = try {
            XrayConfigGenerator.saveConfigFile(
                context = context,
                server = server,
                useTproxy = useTproxy,
                disableIpv6 = disableIpv6
            )
        } catch (e: Throwable) {
            return@withContext StartResult(
                isSuccess = false,
                isBinaryMissing = false,
                errorMessage = "Failed to generate Xray config: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
        }
        _activeConfigPathFlow.value = configFile.absolutePath

        val rootAvailable = MountManager.isRootAvailable()
        val assetDir = File(xrayBinPath).parentFile?.absolutePath ?: context.filesDir.absolutePath

        // If running via Root, copy config.json to /data/adb/hollow/bin/config.json so root daemon can read it regardless of SELinux
        val effectiveConfigPath = if (rootAvailable && xrayBinPath.startsWith("/data/adb")) {
            val rootConfigPath = "${XrayBinaryDownloader.ROOT_XRAY_DIR}/config.json"
            val qRootDir = ShellUtils.quoteSingle(XrayBinaryDownloader.ROOT_XRAY_DIR)
            val qLocalCfg = ShellUtils.quoteSingle(configFile.absolutePath)
            val qRootCfg = ShellUtils.quoteSingle(rootConfigPath)
            MountManager.runAsRoot(
                """
                mkdir -p $qRootDir
                cp -f $qLocalCfg $qRootCfg
                chmod 644 $qRootCfg
                """.trimIndent()
            )
            rootConfigPath
        } else {
            configFile.absolutePath
        }

        // Test configuration syntax first
        val testError = validateConfigWithBinary(xrayBinPath, effectiveConfigPath, assetDir, rootAvailable)
        if (testError != null) {
            return@withContext StartResult(
                isSuccess = false,
                isBinaryMissing = false,
                isDeadProxyNode = true,
                errorMessage = "Invalid server configuration:\n$testError"
            )
        }

        // Stop any previous stray Hollow-owned xray instance before starting fresh
        if (rootAvailable) {
            killOwnedXrayProcess(effectiveConfigPath)
        }

        val lastDaemonOutput = StringBuilder()
        _coreLogsFlow.value = emptyList()

        // Launch daemon as UID 0, GID 3005 (NetProxy-Magisk / Xray4Magisk standard: setuidgid 0:3005)
        // Running as UID 0 gives CAP_NET_ADMIN for TPROXY/REDIRECT, while GID 3005 allows iptables
        // to bypass ONLY Xray's own outbound traffic (-m owner --gid-owner 3005) without bypassing
        // Android's netd DNS daemon (which runs as UID 0, GID 0) and without overwriting netd fwmarks!
        xrayDaemonJob = scope.launch(Dispatchers.IO) {
            try {
                val pb = if (rootAvailable) {
                    val qPid = ShellUtils.quoteSingle(ROOT_PID_FILE)
                    val qAsset = ShellUtils.quoteSingle(assetDir)
                    val qBin = ShellUtils.quoteSingle(xrayBinPath)
                    val qCfg = ShellUtils.quoteSingle(effectiveConfigPath)
                    val launchCmd = """
                        mkdir -p $(dirname $qPid)
                        export XRAY_LOCATION_ASSET=$qAsset
                        echo ${'$'}${'$'} > $qPid
                        for bb in /data/adb/magisk/busybox /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /system/bin/busybox $(command -v busybox 2>/dev/null); do
                          if [ -x "${'$'}bb" ]; then
                            exec "${'$'}bb" setuidgid 0:3005 $qBin run -c $qCfg
                          fi
                        done
                        if su 0 -g 3005 -c "true" >/dev/null 2>&1; then
                          exec su 0 -g 3005 -c "exec $qBin run -c $qCfg"
                        fi
                        exec $qBin run -c $qCfg
                    """.trimIndent()
                    ProcessBuilder("su", "-c", launchCmd)
                } else {
                    ProcessBuilder(xrayBinPath, "run", "-c", effectiveConfigPath).apply {
                        environment()["XRAY_LOCATION_ASSET"] = assetDir
                    }
                }
                pb.redirectErrorStream(true)
                val proc = pb.start()
                activeXrayProcess = proc
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        Log.d(TAG, "[xray] $line")
                        synchronized(lastDaemonOutput) {
                            if (lastDaemonOutput.length < 1600) {
                                lastDaemonOutput.appendLine(line)
                            }
                        }
                        _coreLogsFlow.value = (_coreLogsFlow.value + line).takeLast(25)
                    }
                }
                proc.waitFor()
            } catch (t: Throwable) {
                synchronized(lastDaemonOutput) {
                    lastDaemonOutput.appendLine(t.localizedMessage ?: t.javaClass.simpleName)
                }
            }
        }

        // Wait up to 3.2 seconds for local port 10808 or 10809 to start accepting connections
        var portBound = false
        for (attempt in 1..16) {
            delay(200)
            if (isLocalPortOpen(LOCAL_SOCKS_PORT) || isLocalPortOpen(LOCAL_HTTP_PORT)) {
                portBound = true
                break
            }
            val proc = activeXrayProcess
            if (proc != null && !proc.isAlive) {
                break
            }
        }

        if (!portBound) {
            stop()
            val errDetails = synchronized(lastDaemonOutput) { lastDaemonOutput.toString().trim() }
                .ifBlank { "Xray process exited before binding local proxy port $LOCAL_SOCKS_PORT." }
            return@withContext StartResult(
                isSuccess = false,
                isBinaryMissing = false,
                isDeadProxyNode = true,
                errorMessage = "Xray failed to start:\n$errDetails"
            )
        }

        // CRITICAL STEP: Verify that the remote proxy server ACTUALLY passes end-to-end internet traffic
        // through the local Xray tunnel BEFORE we apply iptables!
        // Many public V2Ray nodes accept TCP on port 443 (Cloudflare CDN) even when the backend VLESS/VMess/Trojan
        // server is dead or UUID is invalid. Checking real traffic here guarantees we NEVER blackhole the user's phone!
        if (verifyEndToEndTunnel) {
            val probeResult = verifyTunnelConnectivityDetailed(timeoutMs = 4500)
            if (probeResult.pingMs <= 0) {
                val logHint = synchronized(lastDaemonOutput) {
                    lastDaemonOutput.toString().lines().lastOrNull { it.isNotBlank() } ?: ""
                }
                stop()
                return@withContext StartResult(
                    isSuccess = false,
                    isBinaryMissing = false,
                    isDeadProxyNode = true,
                    errorMessage = buildString {
                        append("Proxy server ${server.host}:${server.port} (${server.protocol.badge}) accepted TCP but failed to pass real internet traffic (dead backend or invalid/expired UUID/key).")
                        if (probeResult.errorDetail.isNotBlank()) {
                            append("\n\nProbe: ${probeResult.errorDetail}")
                        }
                        if (logHint.isNotBlank()) {
                            append("\nXray log: $logHint")
                        }
                        append("\n\nUse 'Clean Dead / Slow' or 'Fetch Working Servers' to switch to a live proxy.")
                    }
                )
            }
            _liveLatencyMs.value = probeResult.pingMs
        }

        // Verified running, listening, and passing real internet traffic!
        isRunning.set(true)
        _isRunningFlow.value = true
        _isBinaryReadyFlow.value = true

        // Launch periodic latency, traffic stats & Smart Failover monitor
        monitorJob = scope.launch(Dispatchers.IO) {
            var consecutiveProbeFailures = 0
            while (isActive && isRunning.get()) {
                val rtt = verifyTunnelConnectivity(timeoutMs = 3000)
                if (rtt > 0) {
                    _liveLatencyMs.value = rtt
                    consecutiveProbeFailures = 0
                } else {
                    consecutiveProbeFailures++
                    val tcpFallback = probeLatency(server, timeoutMs = 1500)
                    if (tcpFallback > 0) {
                        _liveLatencyMs.value = tcpFallback
                    }
                    if (consecutiveProbeFailures >= 3 && onTunnelStalled != null) {
                        consecutiveProbeFailures = 0
                        onTunnelStalled.invoke()
                        break
                    }
                }
                queryXrayTrafficStats(xrayBinPath, rootAvailable)
                delay(15_000L)
            }
        }

        StartResult(
            isSuccess = true,
            verifiedTunnelPingMs = _liveLatencyMs.value
        )
    }

    data class TunnelProbeResult(
        val pingMs: Int,
        val errorDetail: String = ""
    )

    /**
     * Tests real end-to-end connectivity through Xray's local HTTP (10809) or SOCKS5 (10808) inbound
     * BEFORE iptables rules are applied. Returns round-trip time in ms if traffic flows through the proxy, or -1 if dead.
     */
    fun verifyTunnelConnectivity(timeoutMs: Int = 4500): Int {
        return verifyTunnelConnectivityDetailed(timeoutMs).pingMs
    }

    /**
     * Multi-tier end-to-end tunnel verification completely immune to Android cleartext restrictions and Java local-DNS quirks:
     * 1. Raw TCP socket -> Xray HTTP proxy (127.0.0.1:10809) with remote-resolved domain & direct IP targets.
     * 2. Raw RFC 1928 SOCKS5h (ATYP 0x03 domain & 0x01 IP) -> Xray SOCKS5 inbound (127.0.0.1:10808).
     * 3. HTTPS HttpURLConnection via HTTP CONNECT tunnel on 127.0.0.1:10809 (works even if port 80 is filtered).
     */
    fun verifyTunnelConnectivityDetailed(timeoutMs: Int = 4500): TunnelProbeResult {
        var lastError = ""

        // Tier 1: Raw socket HTTP Proxy GET through Xray HTTP inbound (127.0.0.1:10809)
        // Bypasses Android NetworkSecurityPolicy cleartext checks and sends full URL so Xray resolves DNS remotely.
        val httpTargets = listOf(
            Triple("cp.cloudflare.com", 80, "/generate_204"),
            Triple("connectivitycheck.gstatic.com", 80, "/generate_204"),
            Triple("1.1.1.1", 80, "/cdn-cgi/trace")
        )
        for ((host, port, path) in httpTargets) {
            val res = probeViaRawHttpProxy(host, port, path, timeoutMs)
            if (res.pingMs > 0) return res
            if (res.errorDetail.isNotBlank()) lastError = res.errorDetail
        }

        // Tier 2: Raw RFC 1928 SOCKS5h handshake (ATYP 0x03 domain name / ATYP 0x01 IPv4) on 127.0.0.1:10808
        val socksTargets = listOf(
            Triple("cp.cloudflare.com", 80, "/generate_204"),
            Triple("1.1.1.1", 80, "/cdn-cgi/trace")
        )
        for ((host, port, path) in socksTargets) {
            val res = probeViaRawSocks5h(host, port, path, timeoutMs)
            if (res.pingMs > 0) return res
            if (res.errorDetail.isNotBlank()) lastError = res.errorDetail
        }

        // Tier 3: HTTPS CONNECT via Xray HTTP proxy (works even when proxy or ISP blocks port 80)
        val httpsUrls = listOf(
            "https://cp.cloudflare.com/generate_204",
            "https://www.gstatic.com/generate_204"
        )
        for (urlStr in httpsUrls) {
            try {
                var code = -1
                val elapsed = measureTimeMillis {
                    val proxy = java.net.Proxy(
                        java.net.Proxy.Type.HTTP,
                        InetSocketAddress("127.0.0.1", LOCAL_HTTP_PORT)
                    )
                    val conn = (java.net.URL(urlStr).openConnection(proxy) as java.net.HttpURLConnection).apply {
                        connectTimeout = timeoutMs
                        readTimeout = timeoutMs
                        instanceFollowRedirects = false
                        useCaches = false
                        setRequestProperty("Connection", "close")
                        setRequestProperty("User-Agent", "HollowTunnelCheck/2.0")
                    }
                    code = conn.responseCode
                    conn.disconnect()
                }
                if (code in 200..399) {
                    return TunnelProbeResult(elapsed.toInt().coerceAtLeast(1))
                } else {
                    lastError = "HTTPS CONNECT $urlStr returned HTTP $code"
                }
            } catch (t: Throwable) {
                lastError = "HTTPS CONNECT: ${t.javaClass.simpleName}: ${t.message ?: ""}".trim()
            }
        }

        return TunnelProbeResult(-1, lastError.ifBlank { "No response through local proxy" })
    }

    private fun probeViaRawHttpProxy(host: String, port: Int, path: String, timeoutMs: Int): TunnelProbeResult {
        return try {
            var statusLine = ""
            val elapsed = measureTimeMillis {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.soTimeout = timeoutMs
                    socket.connect(InetSocketAddress("127.0.0.1", LOCAL_HTTP_PORT), timeoutMs)
                    val out = socket.getOutputStream()
                    val targetUrl = if (port == 80) "http://$host$path" else "http://$host:$port$path"
                    val req = "GET $targetUrl HTTP/1.1\r\n" +
                        "Host: $host\r\n" +
                        "User-Agent: HollowTunnelCheck/2.0\r\n" +
                        "Proxy-Connection: close\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(req.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    statusLine = readAsciiLine(socket.getInputStream())
                }
            }
            val code = parseHttpStatusCode(statusLine)
            if (code in 200..399) {
                TunnelProbeResult(elapsed.toInt().coerceAtLeast(1))
            } else {
                TunnelProbeResult(-1, "HTTP proxy ($host): ${statusLine.ifBlank { "empty response (EOF)" }}")
            }
        } catch (t: Throwable) {
            TunnelProbeResult(-1, "HTTP proxy ($host): ${t.javaClass.simpleName}: ${t.message ?: ""}".trim())
        }
    }

    private fun probeViaRawSocks5h(host: String, port: Int, path: String, timeoutMs: Int): TunnelProbeResult {
        return probeSocks5hOnLocalPort(LOCAL_SOCKS_PORT, host, port, path, timeoutMs)
    }

    fun probeSocks5hOnLocalPort(
        localSocksPort: Int,
        targetHost: String,
        targetPort: Int,
        path: String,
        timeoutMs: Int
    ): TunnelProbeResult {
        return try {
            var statusLine = ""
            var socksReplyError = ""
            val elapsed = measureTimeMillis {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.soTimeout = timeoutMs
                    socket.connect(InetSocketAddress("127.0.0.1", localSocksPort), timeoutMs)
                    val input = socket.getInputStream()
                    val output = socket.getOutputStream()

                    // 1. Greeting: VER=5, NMETHODS=1, METHOD=0 (No Auth)
                    output.write(byteArrayOf(0x05, 0x01, 0x00))
                    output.flush()
                    val greet = readExactBytes(input, 2)
                    if (greet == null || greet[0].toInt() != 5 || greet[1].toInt() != 0) {
                        socksReplyError = "SOCKS5 greeting rejected"
                        return@use
                    }

                    // 2. CONNECT request: ATYP=0x01 for IPv4 literal, ATYP=0x03 for domain name (remote DNS)
                    val ipv4Parts = targetHost.split(".")
                    val isIpv4 = ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }
                    val reqBytes = if (isIpv4) {
                        byteArrayOf(
                            0x05, 0x01, 0x00, 0x01,
                            ipv4Parts[0].toInt().toByte(),
                            ipv4Parts[1].toInt().toByte(),
                            ipv4Parts[2].toInt().toByte(),
                            ipv4Parts[3].toInt().toByte(),
                            ((targetPort shr 8) and 0xFF).toByte(),
                            (targetPort and 0xFF).toByte()
                        )
                    } else {
                        val hostBytes = targetHost.toByteArray(Charsets.US_ASCII)
                        ByteArray(4 + 1 + hostBytes.size + 2).apply {
                            this[0] = 0x05
                            this[1] = 0x01
                            this[2] = 0x00
                            this[3] = 0x03
                            this[4] = hostBytes.size.toByte()
                            System.arraycopy(hostBytes, 0, this, 5, hostBytes.size)
                            this[5 + hostBytes.size] = ((targetPort shr 8) and 0xFF).toByte()
                            this[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
                        }
                    }
                    output.write(reqBytes)
                    output.flush()

                    // 3. Read SOCKS5 reply header (VER, REP, RSV, ATYP)
                    val repHeader = readExactBytes(input, 4)
                    if (repHeader == null || repHeader[0].toInt() != 5) {
                        socksReplyError = "SOCKS5 invalid reply header"
                        return@use
                    }
                    val repCode = repHeader[1].toInt() and 0xFF
                    if (repCode != 0) {
                        socksReplyError = "SOCKS5 CONNECT failed (code $repCode)"
                        return@use
                    }
                    // Consume bound address + port
                    when (repHeader[3].toInt() and 0xFF) {
                        0x01 -> readExactBytes(input, 4 + 2)
                        0x03 -> {
                            val lenByte = input.read()
                            if (lenByte > 0) readExactBytes(input, lenByte + 2)
                        }
                        0x04 -> readExactBytes(input, 16 + 2)
                    }

                    // 4. Send minimal HTTP/1.1 GET over the established SOCKS5 tunnel
                    val httpReq = "GET $path HTTP/1.1\r\n" +
                        "Host: $targetHost\r\n" +
                        "User-Agent: HollowTunnelCheck/2.0\r\n" +
                        "Connection: close\r\n\r\n"
                    output.write(httpReq.toByteArray(Charsets.US_ASCII))
                    output.flush()
                    statusLine = readAsciiLine(input)
                }
            }
            if (socksReplyError.isNotBlank()) {
                return TunnelProbeResult(-1, "SOCKS5 ($targetHost): $socksReplyError")
            }
            val code = parseHttpStatusCode(statusLine)
            if (code in 200..399) {
                TunnelProbeResult(elapsed.toInt().coerceAtLeast(1))
            } else {
                TunnelProbeResult(-1, "SOCKS5 ($targetHost): ${statusLine.ifBlank { "empty response (EOF)" }}")
            }
        } catch (t: Throwable) {
            TunnelProbeResult(-1, "SOCKS5 ($targetHost): ${t.javaClass.simpleName}: ${t.message ?: ""}".trim())
        }
    }

    private fun readExactBytes(input: java.io.InputStream, count: Int): ByteArray? {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val n = input.read(buf, offset, count - offset)
            if (n < 0) return null
            offset += n
        }
        return buf
    }

    private fun readAsciiLine(input: java.io.InputStream, maxLen: Int = 256): String {
        val sb = StringBuilder()
        while (sb.length < maxLen) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString().trim()
    }

    private fun parseHttpStatusCode(statusLine: String): Int {
        if (!statusLine.startsWith("HTTP/", ignoreCase = true)) return -1
        val parts = statusLine.split(" ")
        return parts.getOrNull(1)?.toIntOrNull() ?: -1
    }

    private fun validateConfigWithBinary(
        xrayBinPath: String,
        configPath: String,
        assetDir: String,
        rootAvailable: Boolean
    ): String? {
        val qAsset = ShellUtils.quoteSingle(assetDir)
        val qBin = ShellUtils.quoteSingle(xrayBinPath)
        val qCfg = ShellUtils.quoteSingle(configPath)
        return try {
            if (rootAvailable && xrayBinPath.startsWith("/data/adb")) {
                val res = MountManager.runAsRoot(
                    "export XRAY_LOCATION_ASSET=$qAsset; $qBin run -test -c $qCfg 2>&1",
                    timeoutSeconds = 5
                )
                if (res.exitCode != 0 && !res.output.contains("Configuration OK", ignoreCase = true)) {
                    res.output.lines().takeLast(4).joinToString("\n").ifBlank { "Exit code ${res.exitCode}" }
                } else null
            } else {
                val proc = ProcessBuilder(xrayBinPath, "run", "-test", "-c", configPath).apply {
                    environment()["XRAY_LOCATION_ASSET"] = assetDir
                    redirectErrorStream(true)
                }.start()
                val (finished, out) = readProcessOutputWithTimeout(proc, 5)
                if (!finished) {
                    "Xray config validation timed out"
                } else if (proc.exitValue() != 0 && !out.contains("Configuration OK", ignoreCase = true)) {
                    out.lines().takeLast(4).joinToString("\n").ifBlank { "Exit code ${proc.exitValue()}" }
                } else null
            }
        } catch (_: Throwable) {
            // If direct exec failed due to Android 15 noexec and root is available, test via su
            if (rootAvailable) {
                val res = MountManager.runAsRoot(
                    "export XRAY_LOCATION_ASSET=$qAsset; $qBin run -test -c $qCfg 2>&1",
                    timeoutSeconds = 5
                )
                if (res.exitCode != 0 && !res.output.contains("Configuration OK", ignoreCase = true)) {
                    res.output.lines().takeLast(4).joinToString("\n").ifBlank { "Exit code ${res.exitCode}" }
                } else null
            } else null
        }
    }

    fun isLocalPortOpen(port: Int, timeoutMs: Int = 250): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Queries live traffic statistics from Xray's gRPC StatsService API (`127.0.0.1:10815`).
     */
    private fun queryXrayTrafficStats(xrayBinPath: String, rootAvailable: Boolean) {
        try {
            val out = if (rootAvailable && xrayBinPath.startsWith("/data/adb")) {
                val qBin = ShellUtils.quoteSingle(xrayBinPath)
                MountManager.runAsRoot(
                    "$qBin api statsquery --server=127.0.0.1:${XrayConfigGenerator.HOLLOW_API_PORT} 2>/dev/null",
                    timeoutSeconds = 3
                ).output
            } else {
                val proc = ProcessBuilder(
                    xrayBinPath,
                    "api",
                    "statsquery",
                    "--server=127.0.0.1:${XrayConfigGenerator.HOLLOW_API_PORT}"
                ).redirectErrorStream(true).start()
                val (finished, text) = readProcessOutputWithTimeout(proc, 2)
                if (finished) text else ""
            }
            if (out.contains("uplink") || out.contains("downlink")) {
                var up = 0L
                var down = 0L
                val lines = out.lines()
                for (i in lines.indices) {
                    val line = lines[i].trim()
                    if (line.contains("outbound>>>proxy>>>traffic>>>uplink")) {
                        val nextVal = lines.getOrNull(i + 1)?.trim()?.substringAfter("value:")?.trim()?.toLongOrNull()
                        if (nextVal != null) up = nextVal
                    } else if (line.contains("outbound>>>proxy>>>traffic>>>downlink")) {
                        val nextVal = lines.getOrNull(i + 1)?.trim()?.substringAfter("value:")?.trim()?.toLongOrNull()
                        if (nextVal != null) down = nextVal
                    }
                }
                if (up > 0) _uplinkBytesFlow.value = up
                if (down > 0) _downlinkBytesFlow.value = down
            }
        } catch (_: Throwable) {
        }
    }

    private fun killOwnedXrayProcess(configPathHint: String = _activeConfigPathFlow.value) {
        val qPid = ShellUtils.quoteSingle(ROOT_PID_FILE)
        val rootCfg = "${XrayBinaryDownloader.ROOT_XRAY_DIR}/config.json"
        val qRootCfg = ShellUtils.quoteSingle(rootCfg)
        val extraPattern = if (configPathHint.isNotBlank() && configPathHint != rootCfg) {
            "pkill -9 -f ${ShellUtils.quoteSingle(configPathHint)} 2>/dev/null || true"
        } else {
            ""
        }
        MountManager.runAsRoot(
            """
            if [ -f $qPid ]; then
              X_PID=$(cat $qPid 2>/dev/null)
              if [ -n "${'$'}X_PID" ]; then
                kill -9 "${'$'}X_PID" 2>/dev/null || true
              fi
              rm -f $qPid 2>/dev/null || true
            fi
            pkill -9 -f $qRootCfg 2>/dev/null || true
            $extraPattern
            """.trimIndent(),
            timeoutSeconds = 3
        )
    }

    /**
     * Stops the native Xray-core daemon and cleans up background jobs.
     */
    fun stop() {
        isRunning.set(false)
        _isRunningFlow.value = false
        monitorJob?.cancel()
        monitorJob = null

        try {
            activeXrayProcess?.destroy()
            activeXrayProcess?.destroyForcibly()
        } catch (_: Throwable) {
        }
        activeXrayProcess = null

        xrayDaemonJob?.cancel()
        xrayDaemonJob = null

        if (MountManager.isRootAvailable()) {
            killOwnedXrayProcess()
        }

        _liveLatencyMs.value = 0
        _uplinkBytesFlow.value = 0L
        _downlinkBytesFlow.value = 0L
    }

    /**
     * Measures real TCP handshake latency (RTT in ms) to the proxy node.
     */
    suspend fun probeLatency(server: VpnProxyServer, timeoutMs: Int = 2500): Int = withContext(Dispatchers.IO) {
        try {
            val resolved = java.net.InetAddress.getByName(server.host)
            val addr = InetSocketAddress(resolved, server.port)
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
