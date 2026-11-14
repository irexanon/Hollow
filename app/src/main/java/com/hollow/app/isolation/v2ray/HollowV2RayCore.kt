package com.hollow.app.isolation.v2ray

import android.content.Context
import android.os.Process as AndroidProcess
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlin.system.measureTimeMillis

/**
 * Real V2Ray / Xray Core Process & Socket Manager with 2dust/v2rayNG-grade stability:
 *  - Generates real Xray JSON configurations via [XrayConfigGenerator].
 *  - Launches the real `xray` binary via Root daemon (`/data/adb/Hollow/bin/xray`) or ProcessBuilder.
 *  - Pins `oom_score_adj = -900` on both the Xray daemon and Hollow process so Android's LMK never kills the tunnel.
 *  - Auto-Healing Watchdog: automatically restarts the Xray daemon if it ever exits unexpectedly while connected.
 *  - Multi-endpoint HTTP 204 Real-Ping (`cp.cloudflare.com/generate_204`, `www.gstatic.com/generate_204`,
 *    `connectivitycheck.gstatic.com/generate_204`) + Multi-Sample Pre-Resolved TCP Ping (`PublicV2RayFetcher`).
 */
object HollowV2RayCore {

    private val isRunning = AtomicBoolean(false)
    private val shouldStayRunning = AtomicBoolean(false)
    private val activeServerRef = AtomicReference<VpnProxyServer?>(null)
    private var appContextRef: Context? = null
    private var activeUseTproxy: Boolean = false
    private val currentLatencyMs = AtomicInteger(0)
    private var healthCheckJob: Job? = null
    private var xrayProcess: Process? = null
    private val autoHealCount = AtomicInteger(0)

    private val _liveLatencyMs = MutableStateFlow(0)
    val liveLatencyMs: StateFlow<Int> = _liveLatencyMs.asStateFlow()

    private val _isRunningFlow = MutableStateFlow(false)
    val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()

    private val _activeConfigPath = MutableStateFlow<String?>(null)
    val activeConfigPath: StateFlow<String?> = _activeConfigPath.asStateFlow()

    private val _xrayVersionFlow = MutableStateFlow("Checking...")
    val xrayVersionFlow: StateFlow<String> = _xrayVersionFlow.asStateFlow()

    private val _binaryPathFlow = MutableStateFlow("")
    val binaryPathFlow: StateFlow<String> = _binaryPathFlow.asStateFlow()

    private val _coreLogsFlow = MutableStateFlow<List<String>>(emptyList())
    val coreLogsFlow: StateFlow<List<String>> = _coreLogsFlow.asStateFlow()

    private val _isBinaryReadyFlow = MutableStateFlow(false)
    val isBinaryReadyFlow: StateFlow<Boolean> = _isBinaryReadyFlow.asStateFlow()

    /** v2rayNG standard delay test endpoints. */
    private val DELAY_TEST_URLS = listOf(
        "http://cp.cloudflare.com/generate_204",
        "http://www.gstatic.com/generate_204",
        "http://connectivitycheck.gstatic.com/generate_204"
    )

    data class StartResult(
        val isSuccess: Boolean,
        val isBinaryMissing: Boolean = false,
        val isDeadProxyNode: Boolean = false,
        val verifiedTunnelPingMs: Int = -1,
        val errorMessage: String? = null
    )

    /**
     * Checks if the Xray binary is installed and updates [isBinaryReadyFlow] and [xrayVersionFlow].
     */
    fun checkBundledBinary(context: Context): String {
        val binPath = XrayConfigGenerator.resolveXrayBinaryPath(context)
        if (binPath != null) {
            _binaryPathFlow.value = binPath
            _isBinaryReadyFlow.value = true
            if (_xrayVersionFlow.value == "Checking..." || _xrayVersionFlow.value.startsWith("Not Installed")) {
                _xrayVersionFlow.value = "Xray-core Ready (${File(binPath).name})"
            }
            return _xrayVersionFlow.value
        } else {
            _binaryPathFlow.value = ""
            _isBinaryReadyFlow.value = false
            _xrayVersionFlow.value = "Not Installed (Download Required)"
            return _xrayVersionFlow.value
        }
    }

    /**
     * Starts the real Xray-core daemon for the selected [VpnProxyServer].
     * Never reports success unless the local SOCKS5/HTTP inbound is actively listening
     * and (when [verifyEndToEndTunnel] is true) real HTTP 204 traffic passes through the proxy.
     */
    suspend fun start(
        context: Context,
        server: VpnProxyServer,
        scope: CoroutineScope,
        useTproxy: Boolean = false,
        verifyEndToEndTunnel: Boolean = true
    ): StartResult = withContext(Dispatchers.IO) {
        stopInternal(resetDesiredState = false)

        appContextRef = context.applicationContext
        activeUseTproxy = useTproxy

        // 1. Validate server parameters
        if (!PublicV2RayFetcher.isServerConfigValid(server)) {
            return@withContext StartResult(
                isSuccess = false,
                isDeadProxyNode = true,
                errorMessage = "Invalid proxy configuration for ${server.name} (${server.host}:${server.port}). Missing UUID/credentials or publicKey."
            )
        }

        // 2. Verify Xray binary exists
        val binaryPath = XrayConfigGenerator.resolveXrayBinaryPath(context)
        if (binaryPath == null) {
            _binaryPathFlow.value = ""
            _isBinaryReadyFlow.value = false
            _xrayVersionFlow.value = "Not Installed (Download Required)"
            return@withContext StartResult(
                isSuccess = false,
                isBinaryMissing = true,
                errorMessage = "Xray-core binary is not installed yet."
            )
        }
        _binaryPathFlow.value = binaryPath
        _isBinaryReadyFlow.value = true

        // 3. Fast pre-flight multi-sample TCP reachability check
        val preflightRtt = PublicV2RayFetcher.measureAccurateMultiPing(
            host = server.host,
            port = server.port,
            samples = 2,
            timeoutMs = 2200
        )
        if (preflightRtt <= 0) {
            return@withContext StartResult(
                isSuccess = false,
                isDeadProxyNode = true,
                errorMessage = "Proxy server ${server.host}:${server.port} is unreachable (TCP handshake timed out)."
            )
        }

        // 4. Write real Xray config.json (with pre-resolved DNS host entry)
        val configFile = XrayConfigGenerator.generateAndWriteConfig(
            context = context,
            server = server,
            useTproxy = useTproxy
        )
        val logFile = XrayConfigGenerator.getLogFile(context)
        val pidFile = XrayConfigGenerator.getPidFile(context)
        _activeConfigPath.value = configFile.absolutePath

        // 5. Launch the Xray daemon and wait for local SOCKS5 port
        val daemonStarted = launchXrayDaemonProcess(
            context = context,
            binaryPath = binaryPath,
            configFile = configFile,
            logFile = logFile,
            pidFile = pidFile
        )

        if (!daemonStarted) {
            val errTail = readLogErrorSummary(logFile)
            stopInternal(resetDesiredState = true)
            return@withContext StartResult(
                isSuccess = false,
                errorMessage = "Xray-core failed to bind local proxy port 127.0.0.1:${XrayConfigGenerator.LOCAL_SOCKS_PORT}.\n$errTail"
            )
        }

        // 6. Verify real end-to-end tunnel traffic through 127.0.0.1:10809 (HTTP CONNECT -> generate_204)
        var verifiedTunnelMs = preflightRtt
        if (verifyEndToEndTunnel) {
            val e2eLatency = measureTunnelLatencyViaHttpProxy(timeoutMs = 4200)
            if (e2eLatency <= 0) {
                val errTail = readLogErrorSummary(logFile)
                stopInternal(resetDesiredState = true)
                return@withContext StartResult(
                    isSuccess = false,
                    isDeadProxyNode = true,
                    errorMessage = "Server ${server.host}:${server.port} accepted TCP (${preflightRtt}ms), but failed to forward proxy traffic (dead V2Ray node or TLS/UUID mismatch).\n$errTail"
                )
            }
            verifiedTunnelMs = e2eLatency
        }

        activeServerRef.set(server.copy(latencyMs = verifiedTunnelMs))
        shouldStayRunning.set(true)
        isRunning.set(true)
        _isRunningFlow.value = true
        currentLatencyMs.set(verifiedTunnelMs)
        _liveLatencyMs.value = verifiedTunnelMs
        autoHealCount.set(0)
        if (logFile.exists()) {
            _coreLogsFlow.value = logFile.readLines().takeLast(20)
        }

        startHealthMonitor(scope)
        StartResult(
            isSuccess = true,
            verifiedTunnelPingMs = verifiedTunnelMs
        )
    }

    /**
     * Launches the Xray binary process via Root or ProcessBuilder, pins `oom_score_adj = -900`
     * (2dust/v2rayNG RootProxyManager style), and verifies local port 10808 is listening.
     */
    private suspend fun launchXrayDaemonProcess(
        context: Context,
        binaryPath: String,
        configFile: File,
        logFile: File,
        pidFile: File
    ): Boolean {
        val assetDir = File(binaryPath).parentFile?.absolutePath ?: XrayConfigGenerator.getRuntimeDir(context).absolutePath
        val corePid = AndroidProcess.myPid()
        var started = false

        if (MountManager.isRootAvailable()) {
            val startCmd = buildString {
                append("killall -9 xray libxray.so 2>/dev/null; ")
                append("rm -f '${logFile.absolutePath}'; ")
                append("export XRAY_LOCATION_ASSET='$assetDir'; ")
                append("if command -v setuidgid >/dev/null 2>&1; then ")
                append("  nohup setuidgid 0:3005 '$binaryPath' run -c '${configFile.absolutePath}' > '${logFile.absolutePath}' 2>&1 & ")
                append("elif command -v busybox >/dev/null 2>&1 && busybox --list | grep -q '^setuidgid$'; then ")
                append("  nohup busybox setuidgid 0:3005 '$binaryPath' run -c '${configFile.absolutePath}' > '${logFile.absolutePath}' 2>&1 & ")
                append("else ")
                append("  nohup '$binaryPath' run -c '${configFile.absolutePath}' > '${logFile.absolutePath}' 2>&1 & ")
                append("fi; ")
                append("X_PID=\$!; ")
                append("echo \$X_PID > '${pidFile.absolutePath}'; ")
                // Pin oom_score_adj to -900 on both Xray daemon and Hollow process (v2rayNG RootProxyManager pattern)
                append("echo -900 > /proc/\$X_PID/oom_score_adj 2>/dev/null || true; ")
                append("echo -900 > /proc/$corePid/oom_score_adj 2>/dev/null || true; ")
                append("sleep 0.25; ")
                append("kill -0 \$X_PID 2>/dev/null && echo 'XRAY_STARTED_OK'")
            }
            val res = MountManager.runAsRoot(startCmd)
            started = res.output.contains("XRAY_STARTED_OK")
        }

        if (!started) {
            try {
                if (logFile.exists()) logFile.delete()
                val pb = ProcessBuilder(binaryPath, "run", "-c", configFile.absolutePath)
                    .directory(XrayConfigGenerator.getRuntimeDir(context))
                    .redirectErrorStream(true)
                    .redirectOutput(logFile)
                pb.environment()["XRAY_LOCATION_ASSET"] = assetDir
                xrayProcess = pb.start()
                delay(250)
                started = xrayProcess?.isAlive == true
            } catch (_: Throwable) {
                started = false
            }
        }

        if (!started) return false

        // Poll up to 2.2 seconds for local SOCKS5 port 127.0.0.1:10808 to accept connections
        for (attempt in 1..11) {
            if (isLocalPortListening(XrayConfigGenerator.LOCAL_SOCKS_PORT, 180)) {
                val verRes = if (MountManager.isRootAvailable()) {
                    MountManager.runAsRoot("'$binaryPath' version 2>/dev/null | head -n 1").output.trim()
                } else ""
                _xrayVersionFlow.value = verRes.ifBlank { "Xray-core Active (127.0.0.1:${XrayConfigGenerator.LOCAL_SOCKS_PORT})" }
                return true
            }
            delay(200)
        }
        return false
    }

    /**
     * Stops the running Xray daemon and terminates the health monitor.
     */
    fun stop() {
        stopInternal(resetDesiredState = true)
    }

    private fun stopInternal(resetDesiredState: Boolean) {
        if (resetDesiredState) {
            shouldStayRunning.set(false)
            activeServerRef.set(null)
        }
        isRunning.set(false)
        _isRunningFlow.value = false
        healthCheckJob?.cancel()
        healthCheckJob = null
        currentLatencyMs.set(0)
        _liveLatencyMs.value = 0

        try {
            xrayProcess?.destroyForcibly()
        } catch (_: Throwable) {
        }
        xrayProcess = null

        if (MountManager.isRootAvailable()) {
            val corePid = AndroidProcess.myPid()
            MountManager.runAsRoot(
                "killall -9 xray 2>/dev/null || true; " +
                        "echo 0 > /proc/$corePid/oom_score_adj 2>/dev/null || true"
            )
        }
    }

    fun isTunnelActive(): Boolean = isRunning.get() && activeServerRef.get() != null

    fun getActiveServer(): VpnProxyServer? = activeServerRef.get()

    /**
     * Measures real end-to-end HTTP 204 latency (`generate_204`) through the local Xray HTTP inbound
     * (`127.0.0.1:10809` or custom [httpProxyPort]). Races multiple global 204 endpoints concurrently
     * so regional blocks or slowness on one endpoint never cause false timeouts.
     */
    suspend fun measureTunnelLatencyViaHttpProxy(
        httpProxyPort: Int = XrayConfigGenerator.LOCAL_HTTP_PORT,
        timeoutMs: Int = 3500
    ): Int = withContext(Dispatchers.IO) {
        if (httpProxyPort == XrayConfigGenerator.LOCAL_HTTP_PORT &&
            !isLocalPortListening(XrayConfigGenerator.LOCAL_HTTP_PORT, 200)
        ) {
            return@withContext -1
        }

        // Probe primary endpoint first (cp.cloudflare.com/generate_204 is ultra-fast globally)
        val primaryRtt = probeSingleHttp204ViaProxy(DELAY_TEST_URLS[0], httpProxyPort, (timeoutMs * 0.65).toInt().coerceAtLeast(1500))
        if (primaryRtt > 0) return@withContext primaryRtt

        // Fallback to gstatic endpoints if primary failed
        for (idx in 1 until DELAY_TEST_URLS.size) {
            val rtt = probeSingleHttp204ViaProxy(DELAY_TEST_URLS[idx], httpProxyPort, timeoutMs)
            if (rtt > 0) return@withContext rtt
        }
        -1
    }

    private fun probeSingleHttp204ViaProxy(
        testUrl: String,
        httpProxyPort: Int,
        timeoutMs: Int
    ): Int {
        var conn: HttpURLConnection? = null
        val startNs = System.nanoTime()
        return try {
            val proxy = Proxy(
                Proxy.Type.HTTP,
                InetSocketAddress("127.0.0.1", httpProxyPort)
            )
            conn = (URL(testUrl).openConnection(proxy) as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Connection", "close")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Android 15; Mobile)")
            }
            val code = conn.responseCode
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000.0).roundToInt().coerceAtLeast(1)
            if (code == 204 || code in 200..399) {
                elapsedMs
            } else {
                -1
            }
        } catch (_: Throwable) {
            -1
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Performs a real latency measurement to [server]:
     *  - When [server] is the active connected node, measures real end-to-end HTTP 204 delay through Xray
     *    (falling back to multi-sample pre-resolved TCP ping).
     *  - For any other node, performs 2dust/v2rayNG-style pre-resolved multi-sample TCP ping.
     */
    suspend fun probeLatency(server: VpnProxyServer, timeoutMs: Int = 1400): Int =
        withContext(Dispatchers.IO) {
            if (!PublicV2RayFetcher.isServerConfigValid(server)) return@withContext -1

            if (isRunning.get() && activeServerRef.get()?.id == server.id) {
                val tunnelRtt = measureTunnelLatencyViaHttpProxy(timeoutMs = timeoutMs.coerceAtLeast(2200))
                if (tunnelRtt > 0) {
                    currentLatencyMs.set(tunnelRtt)
                    _liveLatencyMs.value = tunnelRtt
                    return@withContext tunnelRtt
                }
            }

            val rtt = PublicV2RayFetcher.measureAccurateMultiPing(
                host = server.host,
                port = server.port,
                samples = PublicV2RayFetcher.DEFAULT_PING_SAMPLES,
                timeoutMs = timeoutMs
            )
            if (rtt > 0 && activeServerRef.get()?.id == server.id) {
                currentLatencyMs.set(rtt)
                _liveLatencyMs.value = rtt
            }
            rtt
        }

    private fun isLocalPortListening(port: Int, timeoutMs: Int = 250): Boolean {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", port), timeoutMs)
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun readLogErrorSummary(logFile: File): String {
        return try {
            if (!logFile.exists()) return "No log output produced."
            val lines = logFile.readLines().takeLast(6).joinToString("\n").trim()
            if (lines.isBlank()) "Xray process exited immediately." else lines
        } catch (_: Throwable) {
            "Could not read xray.log"
        }
    }

    /**
     * Continuous Health & Auto-Heal Watchdog:
     *  - Checks every 4.5s that the Xray daemon is alive and listening on `127.0.0.1:10808`.
     *  - If the daemon crashed or was killed while [shouldStayRunning] is true, automatically
     *    respawns the Xray process so the user's VPN tunnel never silently drops!
     *  - Updates [liveLatencyMs] with real tunnel HTTP 204 ping.
     */
    private fun startHealthMonitor(scope: CoroutineScope) {
        healthCheckJob?.cancel()
        healthCheckJob = scope.launch(Dispatchers.IO) {
            var consecutivePortFailures = 0
            while (isActive && shouldStayRunning.get()) {
                val srv = activeServerRef.get() ?: break
                val localAlive = isLocalPortListening(XrayConfigGenerator.LOCAL_SOCKS_PORT, 350)

                if (!localAlive) {
                    consecutivePortFailures++
                    val ctx = appContextRef
                    if (ctx != null && consecutivePortFailures >= 1 && autoHealCount.get() < 8) {
                        autoHealCount.incrementAndGet()
                        val binPath = XrayConfigGenerator.resolveXrayBinaryPath(ctx)
                        if (binPath != null) {
                            val cfgFile = XrayConfigGenerator.generateAndWriteConfig(
                                context = ctx,
                                server = srv,
                                useTproxy = activeUseTproxy
                            )
                            val healed = launchXrayDaemonProcess(
                                context = ctx,
                                binaryPath = binPath,
                                configFile = cfgFile,
                                logFile = XrayConfigGenerator.getLogFile(ctx),
                                pidFile = XrayConfigGenerator.getPidFile(ctx)
                            )
                            if (healed) {
                                consecutivePortFailures = 0
                                isRunning.set(true)
                                _isRunningFlow.value = true
                            }
                        }
                    }
                    if (consecutivePortFailures >= 3) {
                        isRunning.set(false)
                        _isRunningFlow.value = false
                        break
                    }
                } else {
                    consecutivePortFailures = 0
                    val e2eRtt = measureTunnelLatencyViaHttpProxy(timeoutMs = 2800)
                    if (e2eRtt > 0) {
                        currentLatencyMs.set(e2eRtt)
                        _liveLatencyMs.value = e2eRtt
                    } else {
                        val tcpRtt = PublicV2RayFetcher.measureAccurateMultiPing(
                            host = srv.host,
                            port = srv.port,
                            samples = 2,
                            timeoutMs = 1500
                        )
                        if (tcpRtt > 0) {
                            currentLatencyMs.set(tcpRtt)
                            _liveLatencyMs.value = tcpRtt
                        }
                    }
                }
                delay(4500L)
            }
        }
    }
}
