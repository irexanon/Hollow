package com.hollow.app.isolation.v2ray

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.mount.MountManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * v2rayNG-style "real delay" tester.
 *
 * A plain TCP connect only proves that something is listening on host:port. Many public VLESS/VMess/Trojan
 * nodes (especially behind a CDN) accept TCP while the backend is dead or the UUID has been revoked, so TCP
 * "ping" reports them as healthy. This tester instead pushes a real HTTPS request (`generate_204`) THROUGH each
 * server and times it, exactly like v2rayNG's "Real delay test".
 *
 * Implementation: a single short-lived Xray process per batch of servers, with one loopback SOCKS5 inbound per
 * server routed to that server's outbound. The batch is then probed concurrently and the process is killed.
 * It never touches the live tunnel, iptables, or the 10808/10809/10810 ports.
 */
object ServerDelayTester {

    private const val TAG = "ServerDelayTester"

    /** v2rayNG's default delay-test URL. */
    const val DEFAULT_TEST_URL = "https://www.gstatic.com/generate_204"
    const val DEFAULT_TIMEOUT_MS = 5000

    private const val BATCH_SIZE = 40
    private const val CONCURRENCY = 20

    private val runCounter = AtomicInteger(0)

    // Only one test Xray at a time: avoids overlapping port allocations and kill races.
    private val mutex = Mutex()

    fun isAvailable(context: Context): Boolean =
        !XrayConfigGenerator.resolveXrayBinaryPath(context).isNullOrBlank()

    /**
     * Returns serverId -> real delay in ms, or -1 when the server did not pass real traffic in time.
     * Every input server has an entry in the result.
     */
    suspend fun measure(
        context: Context,
        servers: List<VpnProxyServer>,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        testUrl: String = DEFAULT_TEST_URL,
        onProgress: ((done: Int, total: Int) -> Unit)? = null
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        val result = ConcurrentHashMap<String, Int>()
        val binPath = XrayConfigGenerator.resolveXrayBinaryPath(context)
        if (binPath.isNullOrBlank() || servers.isEmpty()) {
            servers.forEach { result[it.id] = -1 }
            return@withContext result
        }
        val done = AtomicInteger(0)
        mutex.withLock {
            for (chunk in servers.chunked(BATCH_SIZE)) {
                runBatch(context, binPath, chunk, timeoutMs, testUrl, result, done, servers.size, onProgress)
            }
        }
        servers.forEach { result.putIfAbsent(it.id, -1) }
        result
    }

    private suspend fun runBatch(
        context: Context,
        binPath: String,
        chunk: List<VpnProxyServer>,
        timeoutMs: Int,
        testUrl: String,
        result: ConcurrentHashMap<String, Int>,
        done: AtomicInteger,
        total: Int,
        onProgress: ((Int, Int) -> Unit)?
    ) {
        val instance = startInstance(context, binPath, chunk)
        if (instance == null) {
            // One malformed outbound makes Xray reject the WHOLE config, so bisect to isolate it
            // instead of failing every server in the batch.
            if (chunk.size > 1) {
                val mid = chunk.size / 2
                runBatch(context, binPath, chunk.subList(0, mid), timeoutMs, testUrl, result, done, total, onProgress)
                runBatch(context, binPath, chunk.subList(mid, chunk.size), timeoutMs, testUrl, result, done, total, onProgress)
            } else {
                result[chunk[0].id] = -1
                onProgress?.invoke(done.incrementAndGet(), total)
            }
            return
        }
        try {
            val semaphore = Semaphore(CONCURRENCY)
            coroutineScope {
                chunk.mapIndexed { i, server ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            result[server.id] = requestViaSocks(instance.ports[i], testUrl, timeoutMs)
                            onProgress?.invoke(done.incrementAndGet(), total)
                        }
                    }
                }.awaitAll()
            }
        } finally {
            instance.stop()
        }
    }

    /**
     * HTTP(S) GET through the loopback SOCKS5 inbound. Success = HTTP 204 (or an empty 200), which rejects
     * captive-portal / error pages that answer 200 with a body.
     */
    private fun requestViaSocks(port: Int, url: String, timeoutMs: Int): Int {
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        val start = SystemClock.elapsedRealtime()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection(proxy) as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Connection", "close")
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            val code = conn.responseCode
            val ok = code == 204 || (code == 200 && conn.contentLengthLong == 0L)
            if (ok) (SystemClock.elapsedRealtime() - start).toInt().coerceAtLeast(1) else -1
        } catch (_: Throwable) {
            -1
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
        }
    }

    private class Instance(
        val ports: List<Int>,
        private val process: Process,
        private val rootAvailable: Boolean,
        private val marker: String,
        private val files: List<File>
    ) {
        fun stop() {
            try { process.destroy() } catch (_: Throwable) {}
            if (rootAvailable) {
                // [x] bracket trick: the pattern must not match the pkill command's own shell.
                val pattern = marker.dropLast(1) + "[" + marker.last() + "]"
                MountManager.runAsRoot("pkill -9 -f '$pattern.json' 2>/dev/null || true", timeoutSeconds = 3)
            }
            try { process.destroyForcibly() } catch (_: Throwable) {}
            files.forEach { f ->
                try { f.delete() } catch (_: Throwable) {}
            }
            if (rootAvailable) {
                MountManager.runAsRoot("rm -f '${XrayBinaryDownloader.ROOT_XRAY_DIR}/$marker.json'", timeoutSeconds = 3)
            }
        }
    }

    private suspend fun startInstance(
        context: Context,
        binPath: String,
        chunk: List<VpnProxyServer>
    ): Instance? {
        val marker = "hollow_delay_${runCounter.incrementAndGet()}"
        val ports = allocatePorts(chunk.size) ?: return null

        val dir = File(context.cacheDir, "xray_delay").apply { mkdirs() }
        val cfg = File(dir, "$marker.json")
        try {
            cfg.writeText(XrayConfigGenerator.generateDelayTestConfigJson(chunk.zip(ports)))
        } catch (t: Throwable) {
            Log.w(TAG, "config write failed: ${t.message}")
            return null
        }

        val rootAvailable = MountManager.isRootAvailable()
        val assetDir = File(binPath).parentFile?.absolutePath ?: context.filesDir.absolutePath
        val effectiveCfg = if (rootAvailable && binPath.startsWith("/data/adb")) {
            val rootCfg = "${XrayBinaryDownloader.ROOT_XRAY_DIR}/$marker.json"
            MountManager.runAsRoot(
                """
                mkdir -p ${XrayBinaryDownloader.ROOT_XRAY_DIR}
                cp -f "${cfg.absolutePath}" "$rootCfg"
                chmod 644 "$rootCfg"
                """.trimIndent()
            )
            rootCfg
        } else {
            cfg.absolutePath
        }

        val process = try {
            val pb = if (rootAvailable) {
                // Same identity as the live tunnel (uid 0, gid 3005) so that, while the VPN is up, this test
                // Xray's own outbound traffic is exempted from the iptables redirect instead of looping back
                // into the live tunnel (which would make every server look like the live server's result).
                val launchCmd = """
                    export XRAY_LOCATION_ASSET='$assetDir'
                    for bb in /data/adb/magisk/busybox /data/adb/ksu/bin/busybox /data/adb/ap/bin/busybox /system/bin/busybox $(command -v busybox 2>/dev/null); do
                      if [ -x "${'$'}bb" ]; then
                        exec "${'$'}bb" setuidgid 0:3005 '$binPath' run -c '$effectiveCfg'
                      fi
                    done
                    exec su 0 -g 3005 -c "exec '$binPath' run -c '$effectiveCfg'" 2>/dev/null || exec '$binPath' run -c '$effectiveCfg'
                """.trimIndent()
                ProcessBuilder("su", "-c", launchCmd)
            } else {
                ProcessBuilder(binPath, "run", "-c", effectiveCfg).apply {
                    environment()["XRAY_LOCATION_ASSET"] = assetDir
                }
            }
            pb.redirectErrorStream(true).start()
        } catch (t: Throwable) {
            Log.w(TAG, "xray launch failed: ${t.message}")
            cfg.delete()
            return null
        }

        // Drain output so Xray can never block on a full pipe.
        Thread {
            try {
                val buf = ByteArray(1024)
                val ins = process.inputStream
                while (ins.read(buf) >= 0) { /* discard */ }
            } catch (_: Throwable) {}
        }.apply { isDaemon = true }.start()

        val instance = Instance(ports, process, rootAvailable, marker, listOf(cfg))

        // Wait (max ~3.6 s) for the last inbound to bind; bail out early if Xray exited (bad config).
        var bound = false
        for (attempt in 1..30) {
            delay(120)
            if (HollowV2RayCore.isLocalPortOpen(ports.last(), timeoutMs = 150)) {
                bound = true
                break
            }
            if (!process.isAlive) break
        }
        if (!bound) {
            instance.stop()
            return null
        }
        return instance
    }

    /** Reserves [n] distinct free loopback ports by holding them all open at once, then releasing. */
    private fun allocatePorts(n: Int): List<Int>? {
        val sockets = ArrayList<ServerSocket>(n)
        return try {
            val lo = InetAddress.getByName("127.0.0.1")
            repeat(n) { sockets += ServerSocket(0, 1, lo) }
            sockets.map { it.localPort }
        } catch (_: Throwable) {
            null
        } finally {
            sockets.forEach { try { it.close() } catch (_: Throwable) {} }
        }
    }
}
