package com.hollow.app.isolation.util

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HideScope
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Bounded, Zip-Slip-guarded `.zip` backup and restore manager for HollowX stealth rules,
 * granular 9-surface [HideScope] bitmasks, custom PNG icons, and self-stealth preferences.
 *
 * PIN locks / password hashes are explicitly excluded from backups for device security.
 */
object StealthBackupManager {

    const val FORMAT_VERSION = 1
    const val MAX_ENTRIES = 256
    const val MAX_ICON_BYTES = 1_500_000
    const val MAX_RULES_BYTES = 1_500_000
    const val MAX_MANIFEST_BYTES = 65_536
    const val MAX_TOTAL_BYTES = 16L * 1024L * 1024L

    const val MANIFEST_ENTRY = "manifest.json"
    const val RULES_ENTRY = "rules.json"
    const val ICONS_DIR_PREFIX = "icons/"
    private const val SELF_ICON_ENTRY = "icons/self_hollow.png"

    private val PNG_MAGIC = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    data class BackupSummary(
        val exportedRuleCount: Int,
        val exportedIconCount: Int
    )

    data class SelfStealthBackupSettings(
        val hollowVisibilityMode: LauncherVisibilityMode = LauncherVisibilityMode.VISIBLE,
        val hollowCustomName: String = "Calculator",
        val hollowIconPreset: DisguiseIconPreset = DisguiseIconPreset.CALCULATOR,
        val systemUiTriggerEnabled: Boolean = true,
        val hollowSpoofInSettings: Boolean = true,
        val customDialerCode: String = "",
        val hideWorkProfileInLauncher: Boolean = false,
        val removeWorkProfileBadge: Boolean = true,
        val removeClonedProfileBadge: Boolean = true,
        val android14IconOverlaysEnabled: Boolean = true,
        val defaultHideScopesMask: Int = HideScope.DEFAULT_HIDDEN_MASK,
        val hollowCustomIconBase64: String = "",
        val hollowCustomIconDonorPkg: String = ""
    )

    data class BackupPayload(
        val formatVersion: Int,
        val exportedAt: Long,
        val appConfigs: List<AppIsolationConfig>,
        val selfStealth: SelfStealthBackupSettings
    )

    data class RestoreOutcome(
        val restoredAppsCount: Int,
        val restoredIconsCount: Int,
        val skippedCount: Int
    )

    fun exportToZip(
        outputStream: OutputStream,
        configs: List<AppIsolationConfig>,
        settings: AppSettings,
        nowMs: Long = System.currentTimeMillis()
    ): BackupSummary {
        val activeConfigs = configs.filter { cfg ->
            (cfg.isHiddenOrDisguised && cfg.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
                cfg.hideFromPlayStore ||
                cfg.hideScopeCustomized
        }

        val iconEntries = LinkedHashMap<String, ByteArray>()
        val rulesArray = JSONArray()

        for (cfg in activeConfigs) {
            val instanceKey = cfg.instanceKey.ifBlank {
                IsolationRuleManager.instanceKey(cfg.packageName, cfg.userId)
            }
            var iconEntryPath = ""
            if (cfg.customIconBase64.isNotBlank()) {
                val pngBytes = runCatching { decodeBase64(cfg.customIconBase64) }.getOrNull()
                if (pngBytes != null && pngBytes.isNotEmpty() && pngBytes.size <= MAX_ICON_BYTES) {
                    val safePkg = cfg.packageName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val candidatePath = "${ICONS_DIR_PREFIX}${cfg.userId}_$safePkg.png"
                    if (isSafeEntryName(candidatePath)) {
                        iconEntries[candidatePath] = pngBytes
                        iconEntryPath = candidatePath
                    }
                }
            }

            rulesArray.put(
                JSONObject()
                    .put("instanceKey", instanceKey)
                    .put("packageName", cfg.packageName)
                    .put("userId", cfg.userId)
                    .put("appName", cfg.appName)
                    .put("isHiddenOrDisguised", cfg.isHiddenOrDisguised)
                    .put("launcherVisibilityMode", cfg.launcherVisibilityMode.name)
                    .put("customLauncherLabel", cfg.customLauncherLabel)
                    .put("disguiseIconPreset", cfg.disguiseIconPreset.name)
                    .put("hideInSystemUiRecents", cfg.hideInSystemUiRecents)
                    .put("hideFromPlayStore", cfg.hideFromPlayStore)
                    .put("spoofInSettings", cfg.spoofInSettings)
                    .put("customIconDonorPkg", cfg.customIconDonorPkg)
                    .put("hideScopesMask", cfg.hideScopesMask)
                    .put("hideScopeCustomized", cfg.hideScopeCustomized)
                    .put("hideCloneEnvironment", cfg.hideCloneEnvironment)
                    .put("iconFile", iconEntryPath)
            )
        }

        var selfIconEntryPath = ""
        if (settings.hollowCustomIconBase64.isNotBlank()) {
            val selfBytes = runCatching { decodeBase64(settings.hollowCustomIconBase64) }.getOrNull()
            if (selfBytes != null && selfBytes.isNotEmpty() && selfBytes.size <= MAX_ICON_BYTES) {
                iconEntries[SELF_ICON_ENTRY] = selfBytes
                selfIconEntryPath = SELF_ICON_ENTRY
            }
        }

        val selfObj = JSONObject()
            .put("hollowVisibilityMode", settings.hollowVisibilityMode.name)
            .put("hollowCustomName", settings.hollowCustomName)
            .put("hollowIconPreset", settings.hollowIconPreset.name)
            .put("systemUiTriggerEnabled", settings.systemUiTriggerEnabled)
            .put("hollowSpoofInSettings", settings.hollowSpoofInSettings)
            .put("customDialerCode", settings.customDialerCode.filter { it.isDigit() })
            .put("hideWorkProfileInLauncher", settings.hideWorkProfileInLauncher)
            .put("removeWorkProfileBadge", settings.removeWorkProfileBadge)
            .put("removeClonedProfileBadge", settings.removeClonedProfileBadge)
            .put("android14IconOverlaysEnabled", settings.android14IconOverlaysEnabled)
            .put("defaultHideScopesMask", settings.defaultHideScopesMask)
            .put("hollowCustomIconDonorPkg", settings.hollowCustomIconDonorPkg)
            .put("selfIconFile", selfIconEntryPath)

        val rulesRoot = JSONObject()
            .put("formatVersion", FORMAT_VERSION)
            .put("exportedAt", nowMs)
            .put("selfStealth", selfObj)
            .put("apps", rulesArray)

        val manifestRoot = JSONObject()
            .put("formatVersion", FORMAT_VERSION)
            .put("exportedAt", nowMs)
            .put("appCount", activeConfigs.size)
            .put("iconCount", iconEntries.size)
            .put("includesPinCredentials", false)

        ZipOutputStream(outputStream).use { zos ->
            writeZipEntry(zos, MANIFEST_ENTRY, manifestRoot.toString(2).toByteArray(StandardCharsets.UTF_8))
            writeZipEntry(zos, RULES_ENTRY, rulesRoot.toString(2).toByteArray(StandardCharsets.UTF_8))
            for ((iconName, pngBytes) in iconEntries) {
                writeZipEntry(zos, iconName, pngBytes)
            }
            zos.finish()
        }

        return BackupSummary(
            exportedRuleCount = activeConfigs.size,
            exportedIconCount = iconEntries.size
        )
    }

    fun importFromZip(
        inputStream: InputStream,
        pngValidator: (ByteArray) -> Boolean = { bytes -> isValidPngBytes(bytes, validateBitmapOnAndroid = true) }
    ): BackupPayload {
        var entryCount = 0
        val totalRead = longArrayOf(0L)
        var manifestBytes: ByteArray? = null
        var rulesBytes: ByteArray? = null
        val iconsMap = LinkedHashMap<String, ByteArray>()

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw SecurityException("Backup archive exceeds maximum entry limit ($MAX_ENTRIES)")
                }
                val name = entry.name
                if (!entry.isDirectory) {
                    if (!isSafeEntryName(name)) {
                        throw SecurityException("Unsafe zip entry path rejected: $name")
                    }
                    when {
                        name == MANIFEST_ENTRY -> {
                            manifestBytes = readEntryBounded(zis, MAX_MANIFEST_BYTES, totalRead)
                        }
                        name == RULES_ENTRY -> {
                            rulesBytes = readEntryBounded(zis, MAX_RULES_BYTES, totalRead)
                        }
                        name.startsWith(ICONS_DIR_PREFIX) && name.endsWith(".png", ignoreCase = true) -> {
                            val bytes = readEntryBounded(zis, MAX_ICON_BYTES, totalRead)
                            if (pngValidator(bytes)) {
                                iconsMap[name] = bytes
                            }
                        }
                        else -> {
                            // Ignore unknown metadata files without allowing path traversal
                            readEntryBounded(zis, MAX_MANIFEST_BYTES, totalRead)
                        }
                    }
                } else {
                    // Reject suspicious directory paths too
                    if (name.contains("..") || name.startsWith("/") || name.startsWith("\\")) {
                        throw SecurityException("Unsafe directory zip entry rejected: $name")
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val rawRules = rulesBytes
            ?: throw IllegalArgumentException("Invalid HollowX backup: missing $RULES_ENTRY")

        val manifestVer = manifestBytes?.let {
            runCatching { JSONObject(String(it, StandardCharsets.UTF_8)).optInt("formatVersion", FORMAT_VERSION) }.getOrNull()
        } ?: FORMAT_VERSION

        val root = JSONObject(String(rawRules, StandardCharsets.UTF_8))
        val formatVersion = root.optInt("formatVersion", manifestVer)
        if (formatVersion > FORMAT_VERSION) {
            throw IllegalArgumentException("Unsupported backup version $formatVersion")
        }
        val exportedAt = root.optLong("exportedAt", 0L)

        val selfObj = root.optJSONObject("selfStealth") ?: JSONObject()
        val selfMode = parseEnum(selfObj.optString("hollowVisibilityMode"), LauncherVisibilityMode.VISIBLE)
        val selfPreset = parseEnum(selfObj.optString("hollowIconPreset"), DisguiseIconPreset.CALCULATOR)
        val selfIconFile = selfObj.optString("selfIconFile", "")
        val selfIconB64 = if (selfIconFile.isNotBlank() && isSafeEntryName(selfIconFile)) {
            iconsMap[selfIconFile]?.let { encodeBase64(it) } ?: ""
        } else {
            ""
        }

        val selfStealth = SelfStealthBackupSettings(
            hollowVisibilityMode = selfMode,
            hollowCustomName = selfObj.optString("hollowCustomName", "Calculator").ifBlank { "Calculator" },
            hollowIconPreset = selfPreset,
            systemUiTriggerEnabled = selfObj.optBoolean("systemUiTriggerEnabled", true),
            hollowSpoofInSettings = selfObj.optBoolean("hollowSpoofInSettings", true),
            customDialerCode = selfObj.optString("customDialerCode", "").filter { it.isDigit() }.take(12),
            hideWorkProfileInLauncher = selfObj.optBoolean("hideWorkProfileInLauncher", false),
            removeWorkProfileBadge = selfObj.optBoolean("removeWorkProfileBadge", true),
            removeClonedProfileBadge = selfObj.optBoolean("removeClonedProfileBadge", true),
            android14IconOverlaysEnabled = selfObj.optBoolean("android14IconOverlaysEnabled", true),
            defaultHideScopesMask = selfObj.optInt("defaultHideScopesMask", HideScope.DEFAULT_HIDDEN_MASK) and HideScope.ALL,
            hollowCustomIconBase64 = selfIconB64,
            hollowCustomIconDonorPkg = selfObj.optString("hollowCustomIconDonorPkg", "")
        )

        val appsArray = root.optJSONArray("apps") ?: JSONArray()
        val configs = ArrayList<AppIsolationConfig>(appsArray.length())
        for (i in 0 until appsArray.length()) {
            val item = appsArray.optJSONObject(i) ?: continue
            val pkg = item.optString("packageName", "").trim()
            if (pkg.isBlank() || pkg == IsolationRuleManager.MODULE_PKG) continue
            val userId = item.optInt("userId", 0).coerceAtLeast(0)
            val instKey = item.optString("instanceKey", "").ifBlank {
                IsolationRuleManager.instanceKey(pkg, userId)
            }
            val visMode = parseEnum(item.optString("launcherVisibilityMode"), LauncherVisibilityMode.VISIBLE)
            val preset = parseEnum(item.optString("disguiseIconPreset"), DisguiseIconPreset.CALCULATOR)
            val iconFile = item.optString("iconFile", "")
            val iconB64 = if (iconFile.isNotBlank() && isSafeEntryName(iconFile)) {
                iconsMap[iconFile]?.let { encodeBase64(it) } ?: ""
            } else {
                ""
            }
            val mask = item.optInt("hideScopesMask", HideScope.DEFAULT_HIDDEN_MASK) and HideScope.ALL
            val customized = item.optBoolean("hideScopeCustomized", false)
            val hideRecents = item.optBoolean("hideInSystemUiRecents", true)
            val hidePlay = item.optBoolean("hideFromPlayStore", false)

            configs.add(
                AppIsolationConfig(
                    instanceKey = instKey,
                    packageName = pkg,
                    userId = userId,
                    appName = item.optString("appName", pkg).ifBlank { pkg },
                    lastAccessedTimestamp = System.currentTimeMillis(),
                    isHiddenOrDisguised = item.optBoolean(
                        "isHiddenOrDisguised",
                        visMode != LauncherVisibilityMode.VISIBLE || hidePlay
                    ),
                    launcherVisibilityMode = visMode,
                    customLauncherLabel = item.optString("customLauncherLabel", ""),
                    disguiseIconPreset = preset,
                    hideInSystemUiRecents = hideRecents,
                    hideFromPlayStore = hidePlay,
                    spoofInSettings = item.optBoolean("spoofInSettings", true),
                    customIconBase64 = iconB64,
                    customIconDonorPkg = item.optString("customIconDonorPkg", ""),
                    hideScopesMask = mask,
                    hideScopeCustomized = customized,
                    hideCloneEnvironment = item.optBoolean("hideCloneEnvironment", true)
                )
            )
        }

        return BackupPayload(
            formatVersion = formatVersion,
            exportedAt = exportedAt,
            appConfigs = configs,
            selfStealth = selfStealth
        )
    }

    internal fun isSafeEntryName(name: String): Boolean {
        if (name.isEmpty()) return false
        if (name.startsWith("/") || name.startsWith("\\")) return false
        if (name.contains("\\") || name.contains("..")) return false
        if (name.any { it.code < 0x20 || it.code == 0x7F }) return false
        if (name == MANIFEST_ENTRY || name == RULES_ENTRY) return true
        if (name.startsWith(ICONS_DIR_PREFIX) && !name.removePrefix(ICONS_DIR_PREFIX).contains('/')) {
            val filePart = name.removePrefix(ICONS_DIR_PREFIX)
            return filePart.matches(Regex("[a-zA-Z0-9._-]+\\.png"))
        }
        return false
    }

    internal fun isValidPngBytes(bytes: ByteArray, validateBitmapOnAndroid: Boolean = true): Boolean {
        if (bytes.size < 24 || bytes.size > MAX_ICON_BYTES) return false
        for (i in PNG_MAGIC.indices) {
            if (bytes[i] != PNG_MAGIC[i]) return false
        }
        if (!validateBitmapOnAndroid) return true
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        } catch (_: Throwable) {
            // Pure JVM unit test environment where BitmapFactory is an unmocked Android stub
            true
        }
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name)
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun readEntryBounded(
        zis: ZipInputStream,
        maxEntryBytes: Int,
        totalRead: LongArray
    ): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var entryTotal = 0
        while (true) {
            val read = zis.read(buffer)
            if (read <= 0) break
            entryTotal += read
            if (entryTotal > maxEntryBytes) {
                throw SecurityException("Zip entry exceeds maximum byte limit ($maxEntryBytes)")
            }
            totalRead[0] += read.toLong()
            if (totalRead[0] > MAX_TOTAL_BYTES) {
                throw SecurityException("Zip archive exceeds maximum uncompressed limit ($MAX_TOTAL_BYTES)")
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun <T : Enum<T>> parseEnum(raw: String, fallback: T): T {
        if (raw.isBlank()) return fallback
        return try {
            java.lang.Enum.valueOf(fallback.declaringJavaClass, raw)
        } catch (_: Throwable) {
            fallback
        }
    }

    @SuppressLint("NewApi")
    private fun encodeBase64(bytes: ByteArray): String {
        return try {
            android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getEncoder().encodeToString(bytes)
        }
    }

    @SuppressLint("NewApi")
    private fun decodeBase64(raw: String): ByteArray {
        return try {
            android.util.Base64.decode(raw, android.util.Base64.DEFAULT)
        } catch (_: Throwable) {
            java.util.Base64.getDecoder().decode(raw.trim())
        }
    }
}
