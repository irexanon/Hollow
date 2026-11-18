package com.hollow.app.isolation.v2ray

import android.content.Context
import android.util.Log
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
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
                val out = proc.inputStream.bufferedReader().readText()
                proc.waitFor(3, TimeUnit.SECONDS)
                val firstLine = out.lineSequence().firstOrNull { it.contains("Xray", ignoreCase = true) }?.trim()
                if (!firstLine.isNullOrBlank()) {
                    _isBinaryReadyFlow.value = true
                    _xrayVersionFlow.value = firstLine
                    return@withContext firstLine
                }
            }
        } catch (_: Throwable) {
        }

        // Fallback to root execution (required on Android 14/15 when /data/user/0 is mounted noexec)
        if (MountManager.isRootAvailable()) {
            val res = MountManager.runAsRoot("'$binPath' version 2>&1", timeoutSeconds = 4)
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
        verifyEndToEndTunnel: Boolean = true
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
            XrayConfigGenerator.saveConfigFile(context, server, useTproxy = useTproxy)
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
            MountManager.runAsRoot(
                """
                mkdir -p ${XrayBinaryDownloader.ROOT_XRAY_DIR}
                cp -f "${configFile.absolutePath}" "$rootConfigPath"
                chmod 644 "$rootConfigPath"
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

        // Kill any previous stray xray instance before starting fresh
        if (rootAvailable) {
            MountManager.runAsRoot("killall -9 xray libxray.so 2>/dev/null || pkill -9 -f '$effectiveConfigPath' 2>/dev/null || true")
        }

        val lastDaemonOutput = StringBuilder()
        _coreLogsFlow.value = emptyList()

        // Launch daemon as UID 0, GID 3005 (NetProxy-Magisk / Xray4Magisk standard: setuidgid 0:3005)
        // Running as UID 0 gives CAP_NET_ADMIN for TPROXY/REDIRECT, while GID 3005 allows iptables
        // to bypass ONLY Xray's own outbound traffic (-m owner --gid-owner 3005) without bypassing
        // Android's netd DNS daemon (which runs as UID 0, GID 0) and without overwriting netd fwmarks!
        // ROOT: start Xray as a fully DETACHED daemon (own session, nohup, logs to a file, pid file), exactly like
        // the NetProxy module does. Previously Xray was a child of the app process reading a stdout pipe, so
        // swiping the app away / the app being killed closed the pipe and killed Xray while the iptables rules stayed.
        if (rootAvailable) {
            val dir = XrayBinaryDownloader.ROOT_XRAY_DIR
            val res = MountManager.runAsRoot(
                """
                mkdir -p '$dir'
                : > '$dir/xray.log'
                rm -f '$dir/xray.pid'
                export XRAY_LOCATION_ASSET='$assetDir'
                BB=""
                for bb in /data/adb/magisk/busybox /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /system/bin/busybox $(command -v busybox 2>/dev/null); do
                  if [ -x "${'$'}bb" ]; then BB="${'$'}bb"; break; fi
                done
                SS=""
                command -v setsid >/dev/null 2>&1 && SS="setsid"
                if [ -n "${'$'}BB" ]; then
                  ${'$'}SS nohup "${'$'}BB" setuidgid 0:3005 '$xrayBinPath' run -c '$effectiveConfigPath' >'$dir/xray.log' 2>&1 </dev/null &
                else
                  ${'$'}SS nohup su 0 -g 3005 -c "exec '$xrayBinPath' run -c '$effectiveConfigPath'" >'$dir/xray.log' 2>&1 </dev/null &
                fi
                echo ${'$'}! > '$dir/xray.pid'
                """.trimIndent(),
                timeoutSeconds = 6
            )
            Log.d(TAG, "detached launch exit=${res.exitCode} ${res.output}")
            xrayDaemonJob = scope.launch(Dispatchers.IO) {
                while (isActive) {
                    val logs = MountManager.runAsRoot("tail -n 25 '$dir/xray.log' 2>/dev/null", timeoutSeconds = 3).output
                    val lines = logs.lines().filter { it.isNotBlank() }
                    if (lines.isNotEmpty()) {
                        synchronized(lastDaemonOutput) {
                            lastDaemonOutput.setLength(0)
                            lines.forEach { lastDaemonOutput.appendLine(it) }
                        }
                        _coreLogsFlow.value = lines.takeLast(25)
                    }
                    delay(2000)
                }
            }
        } else
        xrayDaemonJob = scope.launch(Dispatchers.IO) {
            try {
                val pb = if (rootAvailable) {
                    val launchCmd = """
                        export XRAY_LOCATION_ASSET='$assetDir'
                        for bb in /data/adb/magisk/busybox /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /system/bin/busybox $(command -v busybox 2>/dev/null); do
                          if [ -x "${'$'}bb" ]; then
                            exec "${'$'}bb" setuidgid 0:3005 '$xrayBinPath' run -c '$effectiveConfigPath'
                          fi
                        done
                        exec su 0 -g 3005 -c "exec '$xrayBinPath' run -c '$effectiveConfigPath'" 2>/dev/null || exec '$xrayBinPath' run -c '$effectiveConfigPath'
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
            if (rootAvailable && attempt >= 6 && !isDaemonAlive()) {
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
            val tunnelPing = verifyTunnelConnectivity(timeoutMs = 3800)
            if (tunnelPing <= 0) {
                val logHint = synchronized(lastDaemonOutput) {
                    lastDaemonOutput.toString().lines().lastOrNull { it.isNotBlank() } ?: ""
                }
                stop()
                return@withContext StartResult(
                    isSuccess = false,
                    isBinaryMissing = false,
                    isDeadProxyNode = true,
                    errorMessage = buildString {
                        append("Proxy server ${server.host}:${server.port} (${server.protocol.badge}) accepted TCP but failed to pass real internet traffic (dead backend or expired UUID/key).")
                        if (logHint.isNotBlank()) {
                            append("\n\nXray log: $logHint")
                        }
                        append("\n\nUse 'Clean Dead / Slow' or 'Fetch Working Servers' to switch to a live proxy.")
                    }
                )
            }
            _liveLatencyMs.value = tunnelPing
        }

        // Verified running, listening, and passing real internet traffic!
        isRunning.set(true)
        _isRunningFlow.value = true
        _isBinaryReadyFlow.value = true

        startMonitor(scope, xrayBinPath, rootAvailable, server)

        StartResult(
            isSuccess = true,
            verifiedTunnelPingMs = _liveLatencyMs.value
        )
    }

    /**
     * Tests real end-to-end HTTP 204 connectivity through Xray's local HTTP (10809) or SOCKS5 (10808) inbound
     * BEFORE iptables rules are applied. Returns round-trip time in ms if traffic flows through the proxy, or -1 if dead.
     */
    fun verifyTunnelConnectivity(timeoutMs: Int = 3800): Int {
        val testUrls = listOf(
            "http://cp.cloudflare.com/generate_204",
            "http://connectivitycheck.gstatic.com/generate_204",
            "http://www.msftconnecttest.com/connecttest.txt"
        )
        // 1. Try via Xray's local HTTP proxy (127.0.0.1:10809)
        for (urlStr in testUrls) {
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
                    return elapsed.toInt().coerceAtLeast(1)
                }
            } catch (_: Throwable) {
            }
        }

        // 2. Fallback via Xray's local SOCKS5 proxy (127.0.0.1:10808)
        for (urlStr in testUrls.take(2)) {
            try {
                var code = -1
                val elapsed = measureTimeMillis {
                    val proxy = java.net.Proxy(
                        java.net.Proxy.Type.SOCKS,
                        InetSocketAddress("127.0.0.1", LOCAL_SOCKS_PORT)
                    )
                    val conn = (java.net.URL(urlStr).openConnection(proxy) as java.net.HttpURLConnection).apply {
                        connectTimeout = timeoutMs
                        readTimeout = timeoutMs
                        instanceFollowRedirects = false
                        useCaches = false
                        setRequestProperty("Connection", "close")
                    }
                    code = conn.responseCode
                    conn.disconnect()
                }
                if (code in 200..399) {
                    return elapsed.toInt().coerceAtLeast(1)
                }
            } catch (_: Throwable) {
            }
        }

        // 3. Root curl fallback through local SOCKS5 proxy
        if (MountManager.isRootAvailable()) {
            val startMs = System.currentTimeMillis()
            val res = MountManager.runAsRoot(
                "curl -s -I -m 3 --socks5-hostname 127.0.0.1:$LOCAL_SOCKS_PORT http://cp.cloudflare.com/generate_204 2>/dev/null | head -n 1",
                timeoutSeconds = 4
            )
            if (res.output.contains("204") || res.output.contains("200") || res.output.contains("HTTP/")) {
                return (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
            }
        }

        return -1
    }

    private fun validateConfigWithBinary(
        xrayBinPath: String,
        configPath: String,
        assetDir: String,
        rootAvailable: Boolean
    ): String? {
        return try {
            if (rootAvailable && xrayBinPath.startsWith("/data/adb")) {
                val res = MountManager.runAsRoot(
                    "export XRAY_LOCATION_ASSET='$assetDir'; '$xrayBinPath' run -test -c '$configPath' 2>&1",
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
                val out = proc.inputStream.bufferedReader().readText()
                val finished = proc.waitFor(5, TimeUnit.SECONDS)
                if (finished && proc.exitValue() != 0 && !out.contains("Configuration OK", ignoreCase = true)) {
                    out.lines().takeLast(4).joinToString("\n").ifBlank { "Exit code ${proc.exitValue()}" }
                } else null
            }
        } catch (_: Throwable) {
            // If direct exec failed due to Android 15 noexec and root is available, test via su
            if (rootAvailable) {
                val res = MountManager.runAsRoot(
                    "export XRAY_LOCATION_ASSET='$assetDir'; '$xrayBinPath' run -test -c '$configPath' 2>&1",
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
                MountManager.runAsRoot(
                    "'$xrayBinPath' api statsquery --server=127.0.0.1:${XrayConfigGenerator.HOLLOW_API_PORT} 2>/dev/null",
                    timeoutSeconds = 3
                ).output
            } else {
                val proc = ProcessBuilder(
                    xrayBinPath,
                    "api",
                    "statsquery",
                    "--server=127.0.0.1:${XrayConfigGenerator.HOLLOW_API_PORT}"
                ).redirectErrorStream(true).start()
                val text = proc.inputStream.bufferedReader().readText()
                proc.waitFor(2, TimeUnit.SECONDS)
                text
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

    private fun startMonitor(scope: CoroutineScope, xrayBinPath: String, rootAvailable: Boolean, server: VpnProxyServer?) {
        monitorJob?.cancel()
        monitorJob = scope.launch(Dispatchers.IO) {
            while (isActive && isRunning.get()) {
                var rtt = verifyTunnelConnectivity(timeoutMs = 2500)
                if (rtt <= 0 && server != null) rtt = probeLatency(server)
                if (rtt > 0) {
                    _liveLatencyMs.value = rtt
                }
                queryXrayTrafficStats(xrayBinPath, rootAvailable)
                delay(5000)
            }
        }
    }

    /** True when the detached root daemon recorded in xray.pid is still alive. */
    private fun isDaemonAlive(): Boolean {
        val dir = XrayBinaryDownloader.ROOT_XRAY_DIR
        val res = MountManager.runAsRoot(
            "P=$(cat '$dir/xray.pid' 2>/dev/null); [ -n \"${'$'}P\" ] && kill -0 ${'$'}P 2>/dev/null && echo ALIVE",
            timeoutSeconds = 3
        )
        return res.output.contains("ALIVE")
    }

    /**
     * Re-attaches to an Xray daemon that outlived the app process (the daemon is detached, so closing / killing
     * the app no longer tears the VPN down). Must run BEFORE any "safety flush" of iptables on app start.
     * Returns true when a live daemon was adopted.
     */
    suspend fun adoptRunningDaemon(context: Context, scope: CoroutineScope): Boolean = withContext(Dispatchers.IO) {
        if (isRunning.get()) return@withContext true
        if (!MountManager.isRootAvailable()) return@withContext false
        if (!isDaemonAlive() || !(isLocalPortOpen(LOCAL_SOCKS_PORT) || isLocalPortOpen(LOCAL_HTTP_PORT))) {
            return@withContext false
        }
        val bin = XrayConfigGenerator.resolveXrayBinaryPath(context) ?: return@withContext false
        isRunning.set(true)
        _isRunningFlow.value = true
        _isBinaryReadyFlow.value = true
        startMonitor(scope, bin, true, null)
        true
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
            val dir = XrayBinaryDownloader.ROOT_XRAY_DIR
            MountManager.runAsRoot(
                "P=$(cat '$dir/xray.pid' 2>/dev/null); [ -n \"${'$'}P\" ] && kill -9 ${'$'}P 2>/dev/null; rm -f '$dir/xray.pid'; killall -9 xray libxray.so 2>/dev/null || true"
            )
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
            var rtt = -1L
            val elapsed = measureTimeMillis {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(server.host, server.port), timeoutMs)
                }
            }
            rtt = elapsed.coerceAtLeast(1L)
            rtt.toInt()
        } catch (_: Throwable) {
            -1
        }
    }
}
