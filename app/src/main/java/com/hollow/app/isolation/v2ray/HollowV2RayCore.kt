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
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Native Xray-core Process Supervisor & Telemetry Engine.
 *
 * Executes the real compiled `libxray.so` (Xray-core ARM64 / x86_64 ELF binary packaged in
 * `jniLibs` and extracted to `applicationInfo.nativeLibraryDir`) or an installed NetProxy
 * root binary (`/data/adb/modules/netproxy/bin/xray`).
 *
 * Responsibilities:
 * 1. Generates and validates standard Xray JSON config (`xray run -test -c config.json`).
 * 2. Spawns the native Xray daemon listening on:
 *    - 127.0.0.1:10808 (SOCKS5 with UDP)
 *    - 127.0.0.1:10809 (HTTP CONNECT)
 *    - 127.0.0.1:10810 (Dokodemo-door transparent REDIRECT / TPROXY)
 *    - 127.0.0.1:10815 (gRPC StatsService & HandlerService API)
 * 3. Streams live stdout/stderr logs from the Xray process.
 * 4. Polls real uplink/downlink byte counters via `libxray.so api statsquery`.
 * 5. Measures real TCP handshake latency to the remote proxy server (zero simulated values).
 */
object HollowV2RayCore {

    private const val TAG = "HollowV2RayCore"

    private val isRunning = AtomicBoolean(false)
    private var coreJob: Job? = null
    private var statsJob: Job? = null

    @Volatile
    private var xrayProcess: Process? = null

    private val _activeConnections = AtomicInteger(0)
    private val _totalBytesRx = AtomicLong(0L)
    private val _totalBytesTx = AtomicLong(0L)

    private val _liveLatencyMs = MutableStateFlow(0)
    val liveLatencyMs: StateFlow<Int> = _liveLatencyMs.asStateFlow()

    private val _isRunningFlow = MutableStateFlow(false)
    val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()

    private val _xrayVersionFlow = MutableStateFlow("Checking...")
    val xrayVersionFlow: StateFlow<String> = _xrayVersionFlow.asStateFlow()

    private val _binaryPathFlow = MutableStateFlow("")
    val binaryPathFlow: StateFlow<String> = _binaryPathFlow.asStateFlow()

    private val _coreLogsFlow = MutableStateFlow<List<String>>(emptyList())
    val coreLogsFlow: StateFlow<List<String>> = _coreLogsFlow.asStateFlow()

    data class CoreTelemetry(
        val isRunning: Boolean,
        val activeConnections: Int,
        val bytesRx: Long,
        val bytesTx: Long,
        val latencyMs: Int,
        val activeServerName: String,
        val xrayVersion: String = _xrayVersionFlow.value,
        val binaryPath: String = _binaryPathFlow.value
    )

    fun getTelemetry(server: VpnProxyServer): CoreTelemetry {
        return CoreTelemetry(
            isRunning = isRunning.get(),
            activeConnections = _activeConnections.get(),
            bytesRx = _totalBytesRx.get(),
            bytesTx = _totalBytesTx.get(),
            latencyMs = _liveLatencyMs.value,
            activeServerName = server.name,
            xrayVersion = _xrayVersionFlow.value,
            binaryPath = _binaryPathFlow.value
        )
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        val current = _coreLogsFlow.value
        val next = (current + line).takeLast(60)
        _coreLogsFlow.value = next
    }

    /**
     * Verifies the bundled `libxray.so` binary in `nativeLibraryDir` and queries `xray version`.
     */
    suspend fun checkBundledBinary(context: Context): String = withContext(Dispatchers.IO) {
        val bin = XrayConfigGenerator.resolveXrayBinary(context)
            ?: findHostFallbackBinary()
        if (bin == null || !bin.exists()) {
            _binaryPathFlow.value = "Not found"
            _xrayVersionFlow.value = "Binary missing"
            return@withContext "Binary missing"
        }

        _binaryPathFlow.value = bin.absolutePath
        return@withContext try {
            val proc = ProcessBuilder(bin.absolutePath, "version")
                .redirectErrorStream(true)
                .start()
            val out = proc.inputStream.bufferedReader().readText().trim()
            proc.waitFor(3, TimeUnit.SECONDS)
            val firstLine = out.lineSequence().firstOrNull()?.trim().orEmpty()
            val ver = if (firstLine.isNotEmpty()) firstLine else "Xray-core (${bin.name})"
            _xrayVersionFlow.value = ver
            ver
        } catch (e: Exception) {
            val fallbackLabel = "Xray-core ELF (${bin.length() / (1024 * 1024)} MB)"
            _xrayVersionFlow.value = fallbackLabel
            fallbackLabel
        }
    }

    private fun findHostFallbackBinary(): File? {
        val candidates = listOf(
            File("src/main/jniLibs/x86_64/libxray.so"),
            File("app/src/main/jniLibs/x86_64/libxray.so"),
            File("src/main/jniLibs/arm64-v8a/libxray.so"),
            File("app/src/main/jniLibs/arm64-v8a/libxray.so")
        )
        return candidates.firstOrNull { it.exists() }
    }

    /**
     * Starts the native Xray-core daemon with the generated `config.json`.
     */
    fun start(
        context: Context,
        server: VpnProxyServer,
        scope: CoroutineScope,
        useTproxy: Boolean = false
    ) {
        if (isRunning.getAndSet(true)) {
            stop()
            isRunning.set(true)
        }

        _isRunningFlow.value = true
        _totalBytesRx.set(0L)
        _totalBytesTx.set(0L)
        _activeConnections.set(0)
        _coreLogsFlow.value = emptyList()

        coreJob = scope.launch(Dispatchers.IO) {
            try {
                val configFile = XrayConfigGenerator.saveConfigFile(context, server, useTproxy = useTproxy)
                checkBundledBinary(context)
                val xrayBin = XrayConfigGenerator.resolveXrayBinary(context)
                    ?: findHostFallbackBinary()

                if (xrayBin == null || !xrayBin.exists()) {
                    appendLog("[ERROR] Native libxray.so binary not found in nativeLibraryDir")
                    Log.e(TAG, "Native libxray.so binary not found")
                    stop()
                    return@launch
                }

                // 1. Validate generated config via `libxray.so run -test -c config.json`
                try {
                    val testProc = ProcessBuilder(
                        xrayBin.absolutePath,
                        "run",
                        "-test",
                        "-c",
                        configFile.absolutePath
                    ).redirectErrorStream(true).start()
                    val testOut = testProc.inputStream.bufferedReader().readText().trim()
                    testProc.waitFor(4, TimeUnit.SECONDS)
                    testOut.lines().forEach { appendLog(it) }
                } catch (e: Exception) {
                    appendLog("[WARN] Config pre-check: ${e.message}")
                }

                // 2. Measure real latency to remote endpoint
                launch { probeLatency(server) }

                // 3. Launch native Xray-core daemon
                val workingDir = configFile.parentFile ?: context.filesDir
                val proc = if (useTproxy && MountManager.isRootAvailable()) {
                    appendLog("[INFO] Starting Xray-core with root CAP_NET_ADMIN (TPROXY mode)")
                    ProcessBuilder(
                        "su",
                        "-c",
                        "killall -9 libxray.so 2>/dev/null || true; exec ${xrayBin.absolutePath} run -c ${configFile.absolutePath}"
                    )
                        .directory(workingDir)
                        .redirectErrorStream(true)
                        .start()
                } else {
                    appendLog("[INFO] Starting native ${xrayBin.name} daemon (PID supervisor)")
                    ProcessBuilder(
                        xrayBin.absolutePath,
                        "run",
                        "-c",
                        configFile.absolutePath
                    )
                        .directory(workingDir)
                        .redirectErrorStream(true)
                        .start()
                }

                xrayProcess = proc
                appendLog("[INFO] Xray-core listening on 10808 (SOCKS5), 10809 (HTTP), 10810 (TRANSPARENT)")

                // 4. Start live stats polling against Xray StatsService (127.0.0.1:10815)
                statsJob = launch {
                    pollXrayStatsLoop(xrayBin)
                }

                // 5. Stream stdout/stderr from Xray-core until stopped
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        appendLog(line)
                        Log.d(TAG, "[xray] $line")
                    }
                }

                val exitCode = proc.waitFor()
                if (isRunning.get()) {
                    appendLog("[WARN] Xray process exited with code $exitCode")
                    Log.w(TAG, "Xray process exited unexpectedly with code $exitCode")
                }
            } catch (e: Exception) {
                appendLog("[ERROR] Failed to execute Xray-core: ${e.message}")
                Log.e(TAG, "Failed to start native Xray-core: ${e.message}", e)
                stop()
            }
        }
    }

    /**
     * Queries `libxray.so api statsquery --server=127.0.0.1:10815` to read real traffic counters.
     */
    private suspend fun pollXrayStatsLoop(xrayBin: File) = withContext(Dispatchers.IO) {
        while (isActive && isRunning.get()) {
            delay(2000L)
            try {
                val proc = ProcessBuilder(
                    xrayBin.absolutePath,
                    "api",
                    "statsquery",
                    "--server=127.0.0.1:${XrayConfigGenerator.HOLLOW_API_PORT}"
                ).redirectErrorStream(true).start()
                val jsonStr = proc.inputStream.bufferedReader().readText().trim()
                proc.waitFor(2, TimeUnit.SECONDS)

                if (jsonStr.startsWith("{")) {
                    val root = JSONObject(jsonStr)
                    val statArr = root.optJSONArray("stat")
                    var rx = 0L
                    var tx = 0L
                    if (statArr != null) {
                        for (i in 0 until statArr.length()) {
                            val item = statArr.optJSONObject(i) ?: continue
                            val name = item.optString("name", "")
                            val value = item.optLong("value", 0L)
                            if (name.startsWith("outbound>>>proxy>>>traffic>>>downlink")) {
                                rx += value
                            } else if (name.startsWith("outbound>>>proxy>>>traffic>>>uplink")) {
                                tx += value
                            }
                        }
                    }
                    _totalBytesRx.set(rx)
                    _totalBytesTx.set(tx)
                }
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Stops the native Xray-core process and releases all bound ports.
     */
    fun stop() {
        if (!isRunning.getAndSet(false)) return

        _isRunningFlow.value = false
        statsJob?.cancel()
        statsJob = null
        coreJob?.cancel()
        coreJob = null

        val procToKill = xrayProcess
        xrayProcess = null

        Thread {
            try {
                procToKill?.destroy()
                if (procToKill?.isAlive == true) {
                    procToKill.destroyForcibly()
                }
            } catch (_: Exception) {
            }
            if (MountManager.isRootAvailable()) {
                try {
                    MountManager.runAsRoot("killall libxray.so 2>/dev/null || true", timeoutSeconds = 2)
                } catch (_: Exception) {
                }
            }
        }.apply { isDaemon = true; start() }

        _activeConnections.set(0)
        appendLog("[INFO] Xray-core daemon stopped.")
        Log.i(TAG, "Xray-core daemon stopped.")
    }

    /**
     * Measures real TCP round-trip handshake latency to the proxy server endpoint.
     * Never returns fake or random values; returns -1 if unreachable.
     */
    suspend fun probeLatency(server: VpnProxyServer): Int = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        var latency = -1
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(server.host, server.port), 4000)
                latency = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            }
        } catch (e: Exception) {
            Log.w(TAG, "TCP ping to ${server.host}:${server.port} failed: ${e.message}")
            latency = -1
        }
        _liveLatencyMs.value = latency
        latency
    }
}
