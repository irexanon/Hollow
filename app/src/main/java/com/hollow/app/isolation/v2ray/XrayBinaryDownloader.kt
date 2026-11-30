package com.hollow.app.isolation.v2ray

import android.content.Context
import android.os.Build
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.util.ShellUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

sealed class BinaryDownloadState {
    data object Idle : BinaryDownloadState()
    data class Downloading(
        val progressPercent: Int,
        val downloadedMb: Float,
        val totalMb: Float,
        val statusText: String
    ) : BinaryDownloadState()
    data class Extracting(val statusText: String) : BinaryDownloadState()
    data class Completed(val versionText: String, val binaryPath: String) : BinaryDownloadState()
    data class Error(val message: String) : BinaryDownloadState()
}

/**
 * On-demand downloader and SHA-256 verifier for the official Xray-core Android native binary.
 */
object XrayBinaryDownloader {

    const val ROOT_XRAY_DIR = "/data/adb/hollow/bin"
    const val ROOT_XRAY_BIN = "/data/adb/hollow/bin/xray"

    private val SHA256_HEX_REGEX = Regex("\\b([0-9a-fA-F]{64})\\b")

    private val _downloadState = MutableStateFlow<BinaryDownloadState>(BinaryDownloadState.Idle)
    val downloadState: StateFlow<BinaryDownloadState> = _downloadState.asStateFlow()

    fun resetState() {
        _downloadState.value = BinaryDownloadState.Idle
    }

    fun getLocalBinDir(context: Context): File {
        return File(context.filesDir, "bin").apply { mkdirs() }
    }

    fun getLocalXrayFile(context: Context): File {
        return File(getLocalBinDir(context), "xray")
    }

    fun resolveZipAssetName(): String {
        val abi = Build.SUPPORTED_ABIS.firstOrNull()?.lowercase() ?: "arm64-v8a"
        return when {
            abi.contains("arm64") || abi.contains("aarch64") -> "Xray-android-arm64-v8a.zip"
            abi.contains("armeabi") || abi.contains("armv7") -> "Xray-android-arm32-v7a.zip"
            abi.contains("x86_64") -> "Xray-android-64.zip"
            abi.contains("x86") -> "Xray-android-32.zip"
            else -> "Xray-android-arm64-v8a.zip"
        }
    }

    internal fun parseExpectedSha256FromDgst(dgstText: String): String? {
        for (line in dgstText.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.contains("SHA2-256", ignoreCase = true) ||
                trimmed.contains("SHA256", ignoreCase = true) ||
                trimmed.startsWith("256")
            ) {
                SHA256_HEX_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let {
                    return it.lowercase()
                }
            }
        }
        return SHA256_HEX_REGEX.find(dgstText)?.groupValues?.getOrNull(1)?.lowercase()
    }

    internal fun computeSha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buf = ByteArray(32 * 1024)
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetchExpectedSha256(dgstUrl: String): String? {
        val conn = openFollowingRedirects(dgstUrl)
        return try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parseExpectedSha256FromDgst(body)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadAndInstall(context: Context): Boolean = withContext(Dispatchers.IO) {
        val zipName = resolveZipAssetName()
        val urls = listOf(
            "https://github.com/XTLS/Xray-core/releases/latest/download/$zipName",
            "https://github.com/XTLS/Xray-core/releases/download/v25.1.30/$zipName",
            "https://github.com/XTLS/Xray-core/releases/download/v24.12.18/$zipName"
        )

        val binDir = getLocalBinDir(context)
        val canonicalBinDir = binDir.canonicalPath
        val tempZip = File(context.cacheDir, "xray_download.zip")
        var downloadedOk = false
        var lastError = "Unable to reach official GitHub release servers"

        for (urlStr in urls) {
            try {
                _downloadState.value = BinaryDownloadState.Downloading(
                    progressPercent = 0,
                    downloadedMb = 0f,
                    totalMb = 0f,
                    statusText = "Fetching Xray SHA-256 checksum..."
                )

                val expectedSha256 = fetchExpectedSha256("$urlStr.dgst")
                if (expectedSha256.isNullOrBlank()) {
                    lastError = "Release checksum (.dgst) unavailable for verification"
                    continue
                }

                val conn = openFollowingRedirects(urlStr)
                val code = conn.responseCode
                if (code !in 200..299) {
                    lastError = "Server returned HTTP $code"
                    conn.disconnect()
                    continue
                }

                val totalBytes = conn.contentLengthLong
                val totalMb = if (totalBytes > 0) totalBytes.toFloat() / (1024f * 1024f) else 22.5f

                BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                    FileOutputStream(tempZip).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var bytesRead: Int
                        var accumulated = 0L
                        var lastEmitTime = 0L

                        while (input.read(buffer).also { bytesRead = it } != -1) {
                            output.write(buffer, 0, bytesRead)
                            accumulated += bytesRead
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 80 || accumulated == totalBytes) {
                                lastEmitTime = now
                                val dlMb = accumulated.toFloat() / (1024f * 1024f)
                                val pct = if (totalBytes > 0) {
                                    ((accumulated * 100L) / totalBytes).toInt().coerceIn(1, 99)
                                } else {
                                    ((dlMb / totalMb) * 100f).toInt().coerceIn(1, 95)
                                }
                                _downloadState.value = BinaryDownloadState.Downloading(
                                    progressPercent = pct,
                                    downloadedMb = dlMb,
                                    totalMb = totalMb,
                                    statusText = "Downloading $zipName..."
                                )
                            }
                        }
                        output.flush()
                    }
                }
                conn.disconnect()

                if (!tempZip.exists() || tempZip.length() <= 1024 * 500) {
                    tempZip.delete()
                    lastError = "Downloaded archive was incomplete"
                    continue
                }

                val actualSha256 = computeSha256Hex(tempZip)
                if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                    tempZip.delete()
                    lastError = "SHA-256 integrity check failed for $zipName"
                    continue
                }

                downloadedOk = true
                break
            } catch (e: Throwable) {
                tempZip.delete()
                lastError = e.localizedMessage ?: e.javaClass.simpleName
            }
        }

        if (!downloadedOk) {
            tempZip.delete()
            _downloadState.value = BinaryDownloadState.Error("Download failed: $lastError")
            return@withContext false
        }

        try {
            _downloadState.value = BinaryDownloadState.Extracting("Extracting verified Xray engine binary...")
            var extractedXray = false

            ZipInputStream(BufferedInputStream(tempZip.inputStream())).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = File(entry.name).name
                        if (name == "xray" || name == "geoip.dat" || name == "geosite.dat") {
                            val outFile = File(binDir, name)
                            if (!outFile.canonicalPath.startsWith(canonicalBinDir + File.separator)) {
                                throw SecurityException("Blocked unsafe archive entry: ${entry.name}")
                            }
                            FileOutputStream(outFile).use { fos ->
                                val buf = ByteArray(32 * 1024)
                                var len: Int
                                while (zis.read(buf).also { len = it } != -1) {
                                    fos.write(buf, 0, len)
                                }
                                fos.flush()
                            }
                            if (name == "xray") {
                                outFile.setExecutable(true, false)
                                outFile.setReadable(true, false)
                                extractedXray = true
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            tempZip.delete()

            val localXray = getLocalXrayFile(context)
            if (!extractedXray || !localXray.exists() || localXray.length() < 1024 * 100) {
                _downloadState.value = BinaryDownloadState.Error("Archive did not contain a valid xray binary")
                return@withContext false
            }

            _downloadState.value = BinaryDownloadState.Extracting("Configuring permissions & root execution...")

            if (MountManager.isRootAvailable()) {
                val qSrcXray = ShellUtils.quoteSingle("${binDir.absolutePath}/xray")
                val qSrcGeoip = ShellUtils.quoteSingle("${binDir.absolutePath}/geoip.dat")
                val qSrcGeosite = ShellUtils.quoteSingle("${binDir.absolutePath}/geosite.dat")
                val qRootDir = ShellUtils.quoteSingle(ROOT_XRAY_DIR)
                val qRootBin = ShellUtils.quoteSingle(ROOT_XRAY_BIN)
                MountManager.runAsRoot(
                    """
                    mkdir -p $qRootDir
                    cp -f $qSrcXray $qRootBin
                    [ -f $qSrcGeoip ] && cp -f $qSrcGeoip ${ShellUtils.quoteSingle("$ROOT_XRAY_DIR/geoip.dat")}
                    [ -f $qSrcGeosite ] && cp -f $qSrcGeosite ${ShellUtils.quoteSingle("$ROOT_XRAY_DIR/geosite.dat")}
                    chmod 755 $qRootBin
                    chmod 644 $qRootDir/*.dat 2>/dev/null || true
                    chcon u:object_r:system_file:s0 $qRootBin 2>/dev/null || true
                    """.trimIndent()
                )
            }

            val ver = HollowV2RayCore.checkBundledBinary(context)
            val resolvedPath = XrayConfigGenerator.resolveXrayBinaryPath(context) ?: localXray.absolutePath
            _downloadState.value = BinaryDownloadState.Completed(
                versionText = ver,
                binaryPath = resolvedPath
            )
            true
        } catch (e: Throwable) {
            tempZip.delete()
            _downloadState.value = BinaryDownloadState.Error(
                "Extraction failed: ${e.localizedMessage ?: e.javaClass.simpleName}"
            )
            false
        }
    }

    private fun openFollowingRedirects(urlStr: String): HttpURLConnection {
        var currentUrl = urlStr
        var redirects = 0
        while (redirects < 6) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw SecurityException("Non-HTTPS URL blocked: ${parsed.protocol}")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Hollow-Android/2.0 (Xray-Downloader)")
                setRequestProperty("Accept", "*/*")
            }
            val status = conn.responseCode
            if (status in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) break
                val nextUrl = URL(parsed, location)
                if (!nextUrl.protocol.equals("https", ignoreCase = true)) {
                    throw SecurityException("Redirect to non-HTTPS URL blocked")
                }
                currentUrl = nextUrl.toString()
                redirects++
            } else {
                return conn
            }
        }
        val finalParsed = URL(currentUrl)
        if (!finalParsed.protocol.equals("https", ignoreCase = true)) {
            throw SecurityException("Non-HTTPS URL blocked")
        }
        return (finalParsed.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = false
        }
    }
}
