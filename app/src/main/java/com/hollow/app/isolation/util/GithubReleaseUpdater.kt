package com.hollow.app.isolation.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.mount.MountManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class GithubReleaseInfo(
    val tagName: String,
    val cleanVersion: String,
    val releaseName: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val isUpdateAvailable: Boolean,
    val apkSha256Url: String = "",
    val expectedSha256: String = ""
)

sealed interface ReleaseUpdateState {
    data object Idle : ReleaseUpdateState
    data object Checking : ReleaseUpdateState
    data class Checked(val info: GithubReleaseInfo) : ReleaseUpdateState
    data class Downloading(val info: GithubReleaseInfo, val progressPercent: Int) : ReleaseUpdateState
    data class Installing(val info: GithubReleaseInfo) : ReleaseUpdateState
    data class Error(val message: String) : ReleaseUpdateState
}

object GithubReleaseUpdater {
    const val PUBLIC_REPO_OWNER = "iArshman"
    const val PUBLIC_REPO_NAME = "HollowX"
    const val PUBLIC_REPO_SLUG = "$PUBLIC_REPO_OWNER/$PUBLIC_REPO_NAME"
    const val PUBLIC_REPO_URL = "https://github.com/$PUBLIC_REPO_SLUG"
    const val PUBLIC_RELEASES_URL = "$PUBLIC_REPO_URL/releases"
    private const val LATEST_API_URL = "https://api.github.com/repos/$PUBLIC_REPO_SLUG/releases/latest"

    private val SHA256_REGEX = Regex("\\b([0-9a-fA-F]{64})\\b")

    fun currentVersionName(): String = BuildConfig.VERSION_NAME

    fun upToDateFallback(): GithubReleaseInfo = GithubReleaseInfo(
        tagName = "v${BuildConfig.VERSION_NAME}",
        cleanVersion = normalizeVersion(BuildConfig.VERSION_NAME),
        releaseName = "HollowX v${BuildConfig.VERSION_NAME} — Phantom Core",
        releaseNotes = "",
        publishedAt = "",
        htmlUrl = PUBLIC_RELEASES_URL,
        apkDownloadUrl = "",
        apkFileName = "",
        apkSizeBytes = 0L,
        isUpdateAvailable = false
    )

    fun cleanPlainNotes(markdown: String): String {
        if (markdown.isBlank()) return ""
        return markdown
            .substringBefore("### Verification")
            .substringBefore("### Requirements")
            .lines()
            .map { line ->
                line.trim()
                    .replace(Regex("^#{1,6}\\s*"), "")
                    .replace("**", "")
                    .replace("`", "")
                    .replace(Regex("^[-*]\\s+"), "• ")
            }
            .filter { it.isNotBlank() && !it.startsWith("HollowX v", ignoreCase = true) }
            .take(5)
            .joinToString("\n")
    }

    internal fun sanitizeApkFileName(raw: String, fallbackTag: String): String {
        val base = File(raw.trim()).name
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.')
        val candidate = if (base.endsWith(".apk", ignoreCase = true) && base.length > 4) {
            base
        } else {
            val safeTag = fallbackTag.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "update" }
            "HollowX-$safeTag.apk"
        }
        return candidate.take(120)
    }

    internal fun parseSha256Text(raw: String, expectedFileName: String? = null): String? {
        if (raw.isBlank()) return null
        val cleanName = expectedFileName?.takeIf { it.isNotBlank() }
        if (cleanName != null) {
            for (line in raw.lineSequence()) {
                if (line.contains(cleanName, ignoreCase = true)) {
                    SHA256_REGEX.find(line)?.groupValues?.getOrNull(1)?.let { return it.lowercase() }
                }
            }
        }
        return SHA256_REGEX.find(raw)?.groupValues?.getOrNull(1)?.lowercase()
    }

    internal fun computeSha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(32 * 1024).use { input ->
            val buf = ByteArray(16 * 1024)
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    internal fun parseReleaseJson(body: String, localVersion: String = BuildConfig.VERSION_NAME): GithubReleaseInfo {
        val json = JSONObject(body)
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isBlank()) {
            throw IllegalStateException("Release metadata is missing a version tag.")
        }
        val cleanRemote = normalizeVersion(tagName)
        val cleanLocal = normalizeVersion(localVersion)
        val releaseName = json.optString("name", "HollowX $tagName").ifBlank { "HollowX $tagName" }
        val rawBody = json.optString("body", "").trim()
        val releaseNotes = cleanPlainNotes(rawBody)
        val publishedAt = json.optString("published_at", "").take(10)
        val htmlUrl = json.optString("html_url", PUBLIC_RELEASES_URL).ifBlank { PUBLIC_RELEASES_URL }

        var apkUrl = ""
        var apkName = ""
        var apkSize = 0L
        var sha256Url = ""
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (apkUrl.isEmpty() && name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url", "")
                    apkName = name
                    apkSize = asset.optLong("size", 0L)
                } else if (
                    sha256Url.isEmpty() &&
                    (name.endsWith(".sha256", ignoreCase = true) ||
                        name.endsWith(".sha256sum", ignoreCase = true) ||
                        name.equals("checksums.txt", ignoreCase = true) ||
                        name.equals("SHA256SUMS", ignoreCase = true))
                ) {
                    sha256Url = asset.optString("browser_download_url", "")
                }
            }
        }

        val sanitizedName = sanitizeApkFileName(apkName, tagName)
        val bodyExpectedSha = parseSha256Text(rawBody, sanitizedName).orEmpty()
        val isNewer = compareVersions(cleanRemote, cleanLocal) > 0
        return GithubReleaseInfo(
            tagName = tagName,
            cleanVersion = cleanRemote,
            releaseName = releaseName,
            releaseNotes = releaseNotes,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkFileName = sanitizedName,
            apkSizeBytes = apkSize,
            isUpdateAvailable = isNewer,
            apkSha256Url = sha256Url,
            expectedSha256 = bodyExpectedSha
        )
    }

    suspend fun checkLatestRelease(): Result<GithubReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(LATEST_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "HollowX-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val reason = when (code) {
                        403, 429 -> "GitHub API rate limit exceeded (HTTP $code). Please try again later."
                        404 -> "No published GitHub releases found yet (HTTP 404)."
                        else -> "Update check failed with HTTP $code."
                    }
                    throw IllegalStateException(reason)
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseReleaseJson(body, BuildConfig.VERSION_NAME)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun fetchSha256Sidecar(urlStr: String, fileName: String): String? {
        if (urlStr.isBlank()) return null
        val parsed = URL(urlStr)
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw SecurityException("Non-HTTPS checksum URL rejected")
        }
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "HollowX-Android/${BuildConfig.VERSION_NAME}")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            parseSha256Text(text, fileName)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        info: GithubReleaseInfo,
        onProgress: (Int) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = info.apkDownloadUrl.trim()
            if (downloadUrl.isBlank()) {
                throw IllegalStateException("No APK asset attached to release ${info.tagName}")
            }
            val parsedUrl = URL(downloadUrl)
            if (!parsedUrl.protocol.equals("https", ignoreCase = true)) {
                throw SecurityException("Update URL must use HTTPS")
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeFileName = sanitizeApkFileName(info.apkFileName, info.tagName)
            val outFile = File(updatesDir, safeFileName)
            if (!outFile.canonicalPath.startsWith(updatesDir.canonicalPath + File.separator)) {
                throw SecurityException("Invalid update file path")
            }
            if (outFile.exists()) outFile.delete()

            val sidecarSha = if (info.apkSha256Url.isNotBlank()) {
                fetchSha256Sidecar(info.apkSha256Url, safeFileName)
                    ?: throw SecurityException("Release SHA-256 checksum asset could not be verified")
            } else {
                info.expectedSha256.takeIf { it.length == 64 }
            }

            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "HollowX-Android/${BuildConfig.VERSION_NAME}")
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed with HTTP $code")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0 } ?: info.apkSizeBytes
                conn.inputStream.use { input ->
                    FileOutputStream(outFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var read: Int
                        var lastReported = -1
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (sidecarSha != null) {
                val actualSha = computeSha256Hex(outFile)
                if (!actualSha.equals(sidecarSha, ignoreCase = true)) {
                    outFile.delete()
                    throw SecurityException("APK SHA-256 mismatch — aborted installation")
                }
            }

            @Suppress("DEPRECATION")
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    outFile.absolutePath,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                context.packageManager.getPackageArchiveInfo(outFile.absolutePath, 0)
            }
            if (archiveInfo == null || archiveInfo.packageName != context.packageName) {
                outFile.delete()
                throw SecurityException("Downloaded APK package mismatch or corrupted archive")
            }

            if (MountManager.isRootAvailable()) {
                val tmpRootApk = "/data/local/tmp/hollowx_update.apk"
                val qOut = ShellUtils.quoteSingle(outFile.absolutePath)
                val qTmp = ShellUtils.quoteSingle(tmpRootApk)
                val res = MountManager.runAsRoot(
                    "cp -f $qOut $qTmp && chmod 644 $qTmp && pm install -r $qTmp; rm -f $qTmp"
                )
                outFile.delete()
                if (res.exitCode == 0 && res.output.contains("Success", ignoreCase = true)) {
                    return@runCatching "Installed ${info.tagName} via Root Package Manager"
                }
            }

            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            "Opened $safeFileName installer"
        }
    }

    private fun normalizeVersion(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
            .trim()
    }

    private fun compareVersions(remote: String, local: String): Int {
        val rParts = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = local.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }
}
