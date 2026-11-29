package com.hollow.app.isolation.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.mount.MountManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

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
    val isUpdateAvailable: Boolean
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
                    return@runCatching upToDateFallback()
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").trim()
                if (tagName.isBlank()) {
                    return@runCatching upToDateFallback()
                }
                val cleanRemote = normalizeVersion(tagName)
                val cleanLocal = normalizeVersion(BuildConfig.VERSION_NAME)
                val releaseName = json.optString("name", "HollowX $tagName").ifBlank { "HollowX $tagName" }
                val releaseNotes = cleanPlainNotes(json.optString("body", "").trim())
                val publishedAt = json.optString("published_at", "").take(10)
                val htmlUrl = json.optString("html_url", PUBLIC_RELEASES_URL).ifBlank { PUBLIC_RELEASES_URL }

                var apkUrl = ""
                var apkName = ""
                var apkSize = 0L
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "")
                            apkName = name
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }

                val isNewer = compareVersions(cleanRemote, cleanLocal) > 0
                GithubReleaseInfo(
                    tagName = tagName,
                    cleanVersion = cleanRemote,
                    releaseName = releaseName,
                    releaseNotes = releaseNotes,
                    publishedAt = publishedAt,
                    htmlUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName.ifBlank { "HollowX-$tagName.apk" },
                    apkSizeBytes = apkSize,
                    isUpdateAvailable = isNewer
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        info: GithubReleaseInfo,
        onProgress: (Int) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = info.apkDownloadUrl
            if (downloadUrl.isBlank()) {
                throw IllegalStateException("No APK asset attached to release ${info.tagName}")
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(updatesDir, info.apkFileName.ifBlank { "HollowX-update.apk" })
            if (outFile.exists()) outFile.delete()

            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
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

            // If Root is available, perform seamless root pm install -r
            if (MountManager.isRootAvailable()) {
                val tmpRootApk = "/data/local/tmp/hollowx_update.apk"
                val res = MountManager.runAsRoot(
                    "cp '${outFile.absolutePath}' '$tmpRootApk' && chmod 644 '$tmpRootApk' && pm install -r '$tmpRootApk'; rm -f '$tmpRootApk'"
                )
                if (res.exitCode == 0 && res.output.contains("Success", ignoreCase = true)) {
                    return@runCatching "Installed ${info.tagName} via Root Package Manager"
                }
            }

            // Fallback: open browser download URL directly so Android system installer handles it
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            "Opened ${info.apkFileName} installer"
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
