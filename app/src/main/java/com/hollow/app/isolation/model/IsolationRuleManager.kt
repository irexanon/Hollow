package com.hollow.app.isolation.model

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.Base64
import com.hollow.app.IsoVaultApp
import com.hollow.app.R
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Isolation & System-Wide Stealth rule storage and path helpers.
 *
 * Rules are published to hooked apps, SystemUI, Settings, Play Store, and Android System Framework
 * through two channels that only the manager can write:
 * the [com.hollow.app.isolation.provider.IsoVaultConfigProvider] (live, caller-authenticated) and a
 * world-readable SharedPreferences file read via XSharedPreferences.
 */
object IsolationRuleManager {

    const val MODULE_PKG = "com.hollow.app"
    const val PREFS_NAME = "isovault_rules"

    fun instanceKey(packageName: String, userId: Int): String =
        if (userId <= 0) packageName else "$packageName@$userId"

    fun splitInstanceKey(rawKey: String): Pair<String, Int> {
        val atIdx = rawKey.lastIndexOf('@')
        if (atIdx > 0) {
            val uid = rawKey.substring(atIdx + 1).toIntOrNull()
            if (uid != null && uid >= 0) {
                return Pair(rawKey.substring(0, atIdx), uid)
            }
        }
        return Pair(rawKey, 0)
    }

    /**
     * System-wide stealth rule read by Android System Framework (`android`), `com.android.systemui`,
     * `com.android.settings`, `com.android.vending`, and any existing or newly installed launcher.
     */
    data class StealthRule(
        val packageName: String,
        val userId: Int = 0,
        val instanceKey: String = instanceKey(packageName, userId),
        val visibilityMode: LauncherVisibilityMode,
        val customLabel: String,
        val iconPreset: DisguiseIconPreset,
        val hideInRecents: Boolean = true,
        val hideFromPlayStore: Boolean = false,
        val spoofInSettings: Boolean = true,
        val donorPkg: String = "",
        val donorSourceDir: String = "",
        val donorIconRes: Int = 0,
        val customIconBase64: String = "",
        val hideScopesMask: Int = HideScope.DEFAULT_HIDDEN_MASK,
        val changedAt: Long = 0L
    ) {
        fun shouldHideInScope(scope: Int): Boolean {
            if (visibilityMode != LauncherVisibilityMode.HIDDEN) return false
            return HideScope.hasScope(hideScopesMask, scope)
        }
    }

    /**
     * Per-App Device Identity, Chrome/WebView Footprint & VPN/Proxy rule read by hooked target apps.
     */
    data class IdentitySpoofRule(
        val packageName: String,
        val userId: Int = 0,
        val instanceKey: String = instanceKey(packageName, userId),
        val preset: DeviceProfilePreset = DeviceProfilePreset.REAL_HARDWARE,
        val brand: String,
        val manufacturer: String,
        val model: String,
        val device: String,
        val product: String,
        val board: String,
        val fingerprint: String,
        val androidId: String,
        val imei: String,
        val advertisingId: String,
        val macAddress: String,
        val carrierName: String,
        val simOperator: String,
        val serial: String,
        val hideRootAndXposed: Boolean = true,
        val hideAdbAndDevOptions: Boolean = true,
        val hideVpnAndProxy: Boolean = true,
        val blockClipboardRead: Boolean = false,
        // Modular Features
        val isIdentitySpoofed: Boolean = false,
        val spoofLocationEnabled: Boolean = false,
        val spoofLatitude: Double = 37.7749,
        val spoofLongitude: Double = -122.4194,
        val hideMockLocation: Boolean = true,
        val preventScreenshots: Boolean = false,
        val hideOtherApps: Boolean = false,
        val disableLogcatLogging: Boolean = false,
        val fakeBatteryEnabled: Boolean = false,
        val fakeBatteryLevel: Int = 100,
        val knoxWarrantyBitSpoof: Boolean = false,
        val disableAllNetworking: Boolean = false,
        // Digital Footprint & Anti-Tracking Shield (Snap, Meta, Chrome & Browsers)
        val spoofGpuFingerprint: Boolean = true,
        val spoofBrowserUserAgent: Boolean = true,
        val anonymizeSensors: Boolean = true,
        val blockCellTowerTracking: Boolean = true,
        val autoSyncTimezone: Boolean = true,
        // Extended Real-First Editable Hardware & Build Fields
        val hardware: String = "",
        val bootloader: String = "",
        val gpuVendor: String = "Qualcomm",
        val gpuRenderer: String = "Adreno (TM) 750",
        val cpuCores: Int = 8,
        val ramGb: Int = 8,
        val screenResolution: String = "1080x2400",
        val screenDpi: Int = 420,
        val timezoneId: String = "America/New_York",
        val localeTag: String = "en-US",
        val customUserAgent: String = "",
        // Chrome / Browser & WebView Deep Fingerprint Spoofing
        val spoofWebRtc: Boolean = true,
        val spoofCanvasNoise: Boolean = true,
        val spoofAudioContext: Boolean = true,
        val spoofClientHints: Boolean = true,
        val spoofFontEnumeration: Boolean = true,
        // Per-App VPN / Proxy (V2Ray / SOCKS5 / HTTP) & VPN-Gated Controls
        val vpnProxyEnabled: Boolean = false,
        val proxyHost: String = "127.0.0.1",
        val proxyPort: Int = 10808,
        val proxyProtocol: String = "VLESS",
        val proxyExitIp: String = "104.244.72.119",
        val proxyTimezoneId: String = "America/New_York",
        val requireVpnForNetwork: Boolean = false,
        val matchTimezoneWithIp: Boolean = true,
        val webViewProxyEnabled: Boolean = true,
        val trustAllCerts: Boolean = false,
        // Reusable Privacy Profiles & Anti-Fingerprint Shields
        val privacyProfileId: String = "",
        val deadmanSwitchEnabled: Boolean = true,
        val spoofDrmWidevine: Boolean = true,
        val sensorBiasNeutralizer: Boolean = true,
        val spoofWifiBssid: Boolean = true,
        // Network & Wi-Fi Spoofing Suite
        val spoofNetworkType: String = "REAL",
        val spoofWifiSsid: String = "",
        val spoofWifiBssidValue: String = "",
        val spoofWifiRssi: Int = -45,
        val spoofWifiLinkSpeed: Int = 866,
        val spoofNetworkCountryIso: String = "us",
        val spoofNetworkOperatorNumeric: String = "310260",
        val hideCloneEnvironment: Boolean = true
    ) {
        /**
         * Returns true if ANY spoofing, proxying, mock location, or privacy shield feature
         * is explicitly enabled for this package instance. If false, LSPosed MUST NOT hook this app!
         */
        fun hasAnyActiveFeature(): Boolean {
            val myUserId = android.os.Process.myUid() / 100_000
            return isIdentitySpoofed ||
                    spoofLocationEnabled ||
                    vpnProxyEnabled ||
                    preventScreenshots ||
                    hideOtherApps ||
                    disableLogcatLogging ||
                    fakeBatteryEnabled ||
                    disableAllNetworking ||
                    requireVpnForNetwork ||
                    spoofNetworkType != "REAL" ||
                    (hideRootAndXposed && preset != DeviceProfilePreset.REAL_HARDWARE) ||
                    (hideCloneEnvironment && myUserId > 0)
        }
    }

    const val KEY_STEALTH_TABLE = "global_stealth_table_v1"
    const val KEY_IDENTITY_TABLE = "global_identity_table_v1"
    const val KEY_SYSTEMUI_TRIGGER = "systemui_trigger_enabled"
    const val KEY_CUSTOM_DIALER_CODE = "custom_dialer_code"
    const val KEY_HIDE_WORK_PROFILE_TAB = "hide_work_profile_in_launcher"
    const val KEY_REMOVE_WORK_BADGE = "remove_work_profile_badge"
    const val KEY_REMOVE_CLONED_BADGE = "remove_cloned_profile_badge"
    const val KEY_WORK_USER_IDS = "detected_work_user_ids"
    const val KEY_CLONED_USER_IDS = "detected_cloned_user_ids"
    const val KEY_PRIVATE_USER_IDS = "detected_private_user_ids"
    const val KEY_A14_OVERLAYS_ENABLED = "android14_icon_overlays_enabled"
    private const val PREFIX_CUSTOM_ICON = "stealth_icon_b64_"

    fun publishSystemUiTrigger(enabled: Boolean, customDialerCode: String = "") {
        val app = IsoVaultApp.instanceOrNull() ?: return
        try {
            getReadableSharedPrefs(app).edit()
                .putBoolean(KEY_SYSTEMUI_TRIGGER, enabled)
                .putString(KEY_CUSTOM_DIALER_CODE, customDialerCode.filter { it.isDigit() })
                .commit()
            ensureWorldReadable(app)
        } catch (_: Throwable) {
        }
    }

    fun publishWorkAndLauncherSettings(
        hideWorkTab: Boolean,
        removeWorkBadge: Boolean,
        removeClonedBadge: Boolean = true,
        android14IconOverlaysEnabled: Boolean = true
    ) {
        val app = IsoVaultApp.instanceOrNull() ?: return
        try {
            getReadableSharedPrefs(app).edit()
                .putBoolean(KEY_HIDE_WORK_PROFILE_TAB, hideWorkTab)
                .putBoolean(KEY_REMOVE_WORK_BADGE, removeWorkBadge)
                .putBoolean(KEY_REMOVE_CLONED_BADGE, removeClonedBadge)
                .putBoolean(KEY_A14_OVERLAYS_ENABLED, android14IconOverlaysEnabled)
                .commit()
            ensureWorldReadable(app)
        } catch (_: Throwable) {
        }
    }

    fun publishDetectedProfiles(
        workUids: Set<Int>,
        clonedUids: Set<Int>,
        privateUids: Set<Int> = emptySet()
    ) {
        val app = IsoVaultApp.instanceOrNull() ?: return
        try {
            getReadableSharedPrefs(app).edit()
                .putString(KEY_WORK_USER_IDS, workUids.joinToString(","))
                .putString(KEY_CLONED_USER_IDS, clonedUids.joinToString(","))
                .putString(KEY_PRIVATE_USER_IDS, privateUids.joinToString(","))
                .commit()
            ensureWorldReadable(app)
        } catch (_: Throwable) {
        }
    }

    fun customIconKey(instanceOrPkgKey: String): String = "$PREFIX_CUSTOM_ICON$instanceOrPkgKey"

    fun presetDrawableResId(preset: DisguiseIconPreset): Int {
        return when (preset) {
            DisguiseIconPreset.CALCULATOR -> R.drawable.ic_disguise_calculator
            DisguiseIconPreset.NOTES -> R.drawable.ic_disguise_notes
            DisguiseIconPreset.CALENDAR -> R.drawable.ic_disguise_calendar
            DisguiseIconPreset.CLOCK -> R.drawable.ic_disguise_clock
            DisguiseIconPreset.WEATHER -> R.drawable.ic_disguise_weather
            DisguiseIconPreset.SYSTEM_UTILITY -> R.drawable.ic_disguise_system
            else -> R.drawable.ic_disguise_calculator
        }
    }

    private fun resolveDonorResourceInfo(
        context: Context,
        preset: DisguiseIconPreset,
        donorPkg: String
    ): Pair<String, Int> {
        val pm = context.packageManager
        if (preset == DisguiseIconPreset.CLONED_APP && donorPkg.isNotBlank()) {
            try {
                val donorAppInfo = pm.getApplicationInfo(donorPkg, 0)
                val srcDir = donorAppInfo.publicSourceDir ?: donorAppInfo.sourceDir ?: ""
                val iconRes = if (donorAppInfo.icon != 0) donorAppInfo.icon else donorAppInfo.logo
                if (srcDir.isNotBlank() && iconRes != 0) {
                    return Pair(srcDir, iconRes)
                }
            } catch (_: Throwable) {
            }
        }
        if (preset != DisguiseIconPreset.DEFAULT) {
            val hollowSrc = context.applicationInfo?.publicSourceDir
                ?: context.applicationInfo?.sourceDir
                ?: ""
            val resId = presetDrawableResId(preset)
            if (hollowSrc.isNotBlank() && resId != 0) {
                return Pair(hollowSrc, resId)
            }
        }
        return Pair("", 0)
    }

    fun drawableToBase64Png(drawable: Drawable?, sizePx: Int = 144): String {
        if (drawable == null) return ""
        return try {
            val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            if (drawable is BitmapDrawable && drawable.bitmap != null) {
                val scaled = Bitmap.createScaledBitmap(drawable.bitmap, sizePx, sizePx, true)
                canvas.drawBitmap(scaled, 0f, 0f, null)
            } else {
                drawable.setBounds(0, 0, sizePx, sizePx)
                drawable.draw(canvas)
            }
            bitmapToBase64Png(bitmap)
        } catch (_: Throwable) {
            ""
        }
    }

    fun bitmapToBase64Png(bitmap: Bitmap, sizePx: Int = 144): String {
        return try {
            val scaled = if (bitmap.width != sizePx || bitmap.height != sizePx) {
                Bitmap.createScaledBitmap(bitmap, sizePx, sizePx, true)
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 90, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Throwable) {
            ""
        }
    }

    internal fun sanitizeField(value: String, replacement: String = " "): String =
        value.replace("\r\n", "\n")
            .replace("|", replacement)
            .replace("\r", replacement)
            .replace("\n", replacement)
            .trim()

    /**
     * Serializes all active app stealth rules + Hollow's own stealth settings + Device Identity & VPN rules
     * into world-readable SharedPreferences.
     */
    fun publishStealthTable(
        configs: List<AppIsolationConfig>,
        settings: AppSettings
    ) {
        val app = IsoVaultApp.instanceOrNull() ?: return
        val realHw = RealDeviceHardware.read(app)
        val prefs = getReadableSharedPrefs(app)
        val editor = prefs.edit()
        val entries = mutableListOf<String>()

        // 1. Hollow itself if disguised or hidden
        if (settings.hollowVisibilityMode != LauncherVisibilityMode.VISIBLE) {
            val rawLabel = settings.hollowCustomName.ifBlank {
                settings.hollowIconPreset.suggestedName.ifBlank { "Calculator" }
            }
            val safeLabel = sanitizeField(rawLabel)
            val (donorSrc, donorRes) = resolveDonorResourceInfo(
                app,
                settings.hollowIconPreset,
                settings.hollowCustomIconDonorPkg
            )
            val hollowMask = HideScope.withScope(
                settings.defaultHideScopesMask,
                HideScope.NOTIFICATIONS,
                false
            )
            entries.add(
                listOf(
                    MODULE_PKG,
                    settings.hollowVisibilityMode.name,
                    settings.hollowIconPreset.name,
                    "1",
                    safeLabel,
                    "0",
                    if (settings.hollowSpoofInSettings) "1" else "0",
                    sanitizeField(settings.hollowCustomIconDonorPkg, ""),
                    sanitizeField(donorSrc, ""),
                    donorRes.toString(),
                    hollowMask.toString(),
                    System.currentTimeMillis().toString()
                ).joinToString("|")
            )
            if (settings.hollowCustomIconBase64.isNotBlank()) {
                editor.putString(customIconKey(MODULE_PKG), settings.hollowCustomIconBase64)
            } else {
                editor.remove(customIconKey(MODULE_PKG))
            }
        } else {
            editor.remove(customIconKey(MODULE_PKG))
        }

        // 2. All apps enrolled in Hide App (strictly keyed by instanceKey: packageName@userId)
        val activeIconKeys = HashSet<String>()
        if (settings.hollowVisibilityMode != LauncherVisibilityMode.VISIBLE &&
            settings.hollowCustomIconBase64.isNotBlank()
        ) {
            activeIconKeys.add(customIconKey(MODULE_PKG))
        }
        for (cfg in configs) {
            val active = (cfg.isHiddenOrDisguised && cfg.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
                    cfg.hideFromPlayStore
            val key = sanitizeField(cfg.instanceKey.ifBlank { instanceKey(cfg.packageName, cfg.userId) }, "")
            val iconKey = customIconKey(key)
            if (active) {
                val safeLabel = sanitizeField(cfg.customLauncherLabel)
                val (donorSrc, donorRes) = resolveDonorResourceInfo(
                    app,
                    cfg.disguiseIconPreset,
                    cfg.customIconDonorPkg
                )
                val resolvedMask = if (cfg.hideScopeCustomized) {
                    cfg.hideScopesMask
                } else {
                    HideScope.withScope(
                        cfg.hideScopesMask,
                        HideScope.NOTIFICATIONS,
                        cfg.hideInSystemUiRecents || cfg.launcherVisibilityMode == LauncherVisibilityMode.HIDDEN
                    )
                }
                entries.add(
                    listOf(
                        key,
                        cfg.launcherVisibilityMode.name,
                        cfg.disguiseIconPreset.name,
                        if (cfg.hideInSystemUiRecents) "1" else "0",
                        safeLabel,
                        if (cfg.hideFromPlayStore) "1" else "0",
                        if (cfg.spoofInSettings) "1" else "0",
                        sanitizeField(cfg.customIconDonorPkg, ""),
                        sanitizeField(donorSrc, ""),
                        donorRes.toString(),
                        resolvedMask.toString(),
                        cfg.lastAccessedTimestamp.coerceAtLeast(cfg.createdAt).toString()
                    ).joinToString("|")
                )
                if (cfg.customIconBase64.isNotBlank()) {
                    editor.putString(iconKey, cfg.customIconBase64)
                    activeIconKeys.add(iconKey)
                } else {
                    editor.remove(iconKey)
                }
            } else {
                editor.remove(iconKey)
            }
        }
        // Clean up any stale custom icon entries for deleted/uncloned instances
        for (existingKey in prefs.all.keys) {
            if (existingKey.startsWith(PREFIX_CUSTOM_ICON) && existingKey !in activeIconKeys) {
                editor.remove(existingKey)
            }
        }

        // 3. All apps enrolled in Device Identity, Chrome/WebView Footprint & VPN/Proxy
        val identityEntries = mutableListOf<String>()
        for (cfg in configs) {
            val hasActivePrivacy = cfg.isIdentitySpoofed ||
                    cfg.vpnProxyEnabled ||
                    cfg.spoofLocationEnabled ||
                    cfg.preventScreenshots ||
                    cfg.hideOtherApps ||
                    cfg.disableLogcatLogging ||
                    cfg.fakeBatteryEnabled ||
                    cfg.knoxWarrantyBitSpoof ||
                    cfg.disableAllNetworking ||
                    !cfg.hideRootAndXposed ||
                    !cfg.hideAdbAndDevOptions ||
                    !cfg.hideVpnAndProxy ||
                    cfg.blockClipboardRead ||
                    (cfg.userId > 0 && cfg.hideCloneEnvironment)

            if (hasActivePrivacy) {
                val preset = cfg.deviceProfilePreset
                val useRealBase = preset == DeviceProfilePreset.REAL_HARDWARE
                val brand = sanitizeField(cfg.spoofBrand.ifBlank { if (useRealBase) realHw.brand else preset.brand })
                val manufacturer = sanitizeField(cfg.spoofManufacturer.ifBlank {
                    if (cfg.spoofBrand.isNotBlank()) cfg.spoofBrand else if (useRealBase) realHw.manufacturer else preset.manufacturer
                })
                val model = sanitizeField(cfg.spoofModel.ifBlank { if (useRealBase) realHw.model else preset.model })
                val device = sanitizeField(cfg.spoofDevice.ifBlank { if (useRealBase) realHw.device else preset.device })
                val product = sanitizeField(cfg.spoofProduct.ifBlank { if (useRealBase) realHw.product else preset.product })
                val board = sanitizeField(cfg.spoofBoard.ifBlank { if (useRealBase) realHw.board else preset.board })
                val fingerprint = sanitizeField(cfg.spoofFingerprint.ifBlank { if (useRealBase) realHw.fingerprint else preset.fingerprint })
                val androidId = sanitizeField(cfg.spoofAndroidId.ifBlank { realHw.androidId }, "")
                val imei = sanitizeField(cfg.spoofImei.ifBlank { generateLuhnImei() }, "")
                val adId = sanitizeField(cfg.spoofAdvertisingId.ifBlank { generateAdvertisingId() }, "")
                val mac = sanitizeField(cfg.spoofMacAddress.ifBlank { generateMacAddress() }, "")
                val carrier = sanitizeField(cfg.spoofCarrierName.ifBlank { realHw.carrierName })
                val simOp = sanitizeField(cfg.spoofSimOperator.ifBlank { realHw.simOperator }, "")
                val serial = sanitizeField(cfg.spoofSerial.ifBlank { realHw.serial }, "")

                val hardware = sanitizeField(cfg.spoofHardware.ifBlank { if (useRealBase) realHw.hardware else board })
                val bootloader = sanitizeField(cfg.spoofBootloader.ifBlank { realHw.bootloader })
                val gpuVendor = sanitizeField(cfg.spoofGpuVendor.ifBlank { if (useRealBase) realHw.glVendor else preset.glVendor })
                val gpuRenderer = sanitizeField(cfg.spoofGpuRenderer.ifBlank { if (useRealBase) realHw.glRenderer else preset.glRenderer })
                val cpuCores = if (cfg.spoofCpuCores > 0) cfg.spoofCpuCores else realHw.cpuCores
                val ramGb = if (cfg.spoofRamGb > 0) cfg.spoofRamGb else realHw.ramGb
                val screenRes = sanitizeField(cfg.spoofScreenResolution.ifBlank { realHw.screenResolution }, "")
                val screenDpi = if (cfg.spoofScreenDpi > 0) cfg.spoofScreenDpi else realHw.screenDpi

                val server = VpnProxyPresets.findById(
                    cfg.proxyServerId.ifBlank { settings.activeProxyServerId },
                    settings.customProxyServers
                )
                val effectiveVpnActive = cfg.vpnProxyEnabled && settings.vpnTunnelEnabled && server != null
                val tzId = sanitizeField(when {
                    effectiveVpnActive && cfg.matchTimezoneWithIp && server != null -> server.timezoneId
                    cfg.spoofTimezoneId.isNotBlank() -> cfg.spoofTimezoneId
                    else -> realHw.timezoneId
                }, "")
                val localeTag = sanitizeField(when {
                    effectiveVpnActive && cfg.matchTimezoneWithIp && server != null -> server.localeTag
                    cfg.spoofLocaleTag.isNotBlank() -> cfg.spoofLocaleTag
                    else -> realHw.localeTag
                }, "")

                val instKey = sanitizeField(cfg.instanceKey.ifBlank { instanceKey(cfg.packageName, cfg.userId) }, "")
                identityEntries.add(
                    listOf(
                        instKey,                                            // 0
                        preset.name,                                        // 1
                        brand,                                              // 2
                        manufacturer,                                       // 3
                        model,                                              // 4
                        device,                                             // 5
                        product,                                            // 6
                        board,                                              // 7
                        fingerprint,                                        // 8
                        androidId,                                          // 9
                        imei,                                               // 10
                        adId,                                               // 11
                        mac,                                                // 12
                        carrier,                                            // 13
                        simOp,                                              // 14
                        serial,                                             // 15
                        if (cfg.hideRootAndXposed) "1" else "0",            // 16
                        if (cfg.hideAdbAndDevOptions) "1" else "0",         // 17
                        if (cfg.hideVpnAndProxy || settings.hideVpnConnection) "1" else "0", // 18
                        if (cfg.blockClipboardRead) "1" else "0",           // 19
                        if (cfg.isIdentitySpoofed) "1" else "0",            // 20
                        if (cfg.spoofLocationEnabled) "1" else "0",         // 21
                        cfg.spoofLatitude.toString(),                       // 22
                        cfg.spoofLongitude.toString(),                      // 23
                        if (cfg.hideMockLocation) "1" else "0",             // 24
                        if (cfg.preventScreenshots) "1" else "0",           // 25
                        if (cfg.hideOtherApps) "1" else "0",                // 26
                        if (cfg.disableLogcatLogging) "1" else "0",         // 27
                        if (cfg.fakeBatteryEnabled) "1" else "0",           // 28
                        cfg.fakeBatteryLevel.toString(),                    // 29
                        if (cfg.knoxWarrantyBitSpoof) "1" else "0",         // 30
                        if (cfg.disableAllNetworking) "1" else "0",         // 31
                        if (cfg.spoofGpuFingerprint) "1" else "0",          // 32
                        if (cfg.spoofBrowserUserAgent) "1" else "0",        // 33
                        if (cfg.anonymizeSensors) "1" else "0",             // 34
                        if (cfg.blockCellTowerTracking) "1" else "0",       // 35
                        if (cfg.autoSyncTimezone) "1" else "0",             // 36
                        hardware,                                           // 37
                        bootloader,                                         // 38
                        gpuVendor,                                          // 39
                        gpuRenderer,                                        // 40
                        cpuCores.toString(),                                // 41
                        ramGb.toString(),                                   // 42
                        screenRes,                                          // 43
                        screenDpi.toString(),                               // 44
                        tzId,                                               // 45
                        localeTag,                                          // 46
                        sanitizeField(cfg.customUserAgent),                 // 47
                        if (cfg.spoofWebRtc) "1" else "0",                  // 48
                        if (cfg.spoofCanvasNoise) "1" else "0",             // 49
                        if (cfg.spoofAudioContext) "1" else "0",            // 50
                        if (cfg.spoofClientHints) "1" else "0",             // 51
                        if (cfg.spoofFontEnumeration) "1" else "0",         // 52
                        if (effectiveVpnActive) "1" else "0",               // 53
                        "127.0.0.1",                                        // 54 (Local Xray SOCKS5/HTTP host)
                        "10808",                                            // 55 (Local Xray SOCKS5 port)
                        "SOCKS5",                                           // 56 (Local Xray inbound protocol)
                        sanitizeField(server?.exitIp ?: "", ""),            // 57
                        sanitizeField(server?.timezoneId ?: "", ""),        // 58
                        if (cfg.requireVpnForNetwork || (cfg.vpnProxyEnabled && settings.vpnKillSwitchEnabled && !settings.vpnTunnelEnabled)) "1" else "0", // 59
                        if (cfg.matchTimezoneWithIp) "1" else "0",          // 60
                        if (cfg.webViewProxyEnabled && settings.webViewProxyEnabled) "1" else "0", // 61
                        if (cfg.trustAllCerts || settings.trustAllCertificates) "1" else "0",      // 62
                        sanitizeField(cfg.privacyProfileId, ""),                                   // 63
                        if (cfg.deadmanSwitchEnabled) "1" else "0",                                // 64
                        if (cfg.spoofDrmWidevine) "1" else "0",                                    // 65
                        if (cfg.sensorBiasNeutralizer) "1" else "0",                               // 66
                        if (cfg.spoofWifiBssid) "1" else "0",                                      // 67
                        sanitizeField(cfg.spoofNetworkType.ifBlank { "REAL" }, ""),                // 68
                        sanitizeField(cfg.spoofWifiSsid),                                          // 69
                        sanitizeField(cfg.spoofWifiBssidValue, ""),                                // 70
                        cfg.spoofWifiRssi.toString(),                                              // 71
                        cfg.spoofWifiLinkSpeed.toString(),                                         // 72
                        sanitizeField(cfg.spoofNetworkCountryIso.ifBlank { "us" }, ""),            // 73
                        sanitizeField(cfg.spoofNetworkOperatorNumeric.ifBlank { "310260" }, ""),   // 74
                        if (cfg.hideCloneEnvironment) "1" else "0"                                 // 75
                    ).joinToString("|")
                )
            }
        }

        val serialized = entries.joinToString("\n")
        val serializedIdentity = identityEntries.joinToString("\n")
        try {
            editor
                .putString(KEY_STEALTH_TABLE, serialized)
                .putString(KEY_IDENTITY_TABLE, serializedIdentity)
                .putBoolean(KEY_SYSTEMUI_TRIGGER, settings.systemUiTriggerEnabled)
                .putString(KEY_CUSTOM_DIALER_CODE, settings.customDialerCode.filter { it.isDigit() })
                .putBoolean(KEY_HIDE_WORK_PROFILE_TAB, settings.hideWorkProfileInLauncher)
                .putBoolean(KEY_REMOVE_WORK_BADGE, settings.removeWorkProfileBadge)
                .putBoolean(KEY_REMOVE_CLONED_BADGE, settings.removeClonedProfileBadge)
                .putBoolean(KEY_A14_OVERLAYS_ENABLED, settings.android14IconOverlaysEnabled)
                .commit()
            ensureWorldReadable(app)
        } catch (_: Throwable) {
        }
    }

    fun parseIdentityTable(raw: String?): Map<String, IdentitySpoofRule> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = HashMap<String, IdentitySpoofRule>()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val p = trimmed.split("|")
            if (p.size < 20) continue
            val rawKey = p[0]
            val (pkg, uid) = splitInstanceKey(rawKey)
            val preset = try {
                DeviceProfilePreset.valueOf(p[1])
            } catch (_: Exception) {
                DeviceProfilePreset.REAL_HARDWARE
            }
            out[rawKey] = IdentitySpoofRule(
                packageName = pkg,
                userId = uid,
                instanceKey = rawKey,
                preset = preset,
                brand = p[2].ifBlank { preset.brand },
                manufacturer = p[3].ifBlank { preset.manufacturer },
                model = p[4].ifBlank { preset.model },
                device = p[5].ifBlank { preset.device },
                product = p[6].ifBlank { preset.product },
                board = p[7].ifBlank { preset.board },
                fingerprint = p[8].ifBlank { preset.fingerprint },
                androidId = p[9],
                imei = p[10],
                advertisingId = p[11],
                macAddress = p[12],
                carrierName = p[13],
                simOperator = p[14],
                serial = p[15],
                hideRootAndXposed = p[16] == "1",
                hideAdbAndDevOptions = p[17] == "1",
                hideVpnAndProxy = p[18] == "1",
                blockClipboardRead = p[19] == "1",
                isIdentitySpoofed = if (p.size > 20) p[20] == "1" else false,
                spoofLocationEnabled = if (p.size > 21) p[21] == "1" else false,
                spoofLatitude = if (p.size > 22) p[22].toDoubleOrNull() ?: 37.7749 else 37.7749,
                spoofLongitude = if (p.size > 23) p[23].toDoubleOrNull() ?: -122.4194 else -122.4194,
                hideMockLocation = if (p.size > 24) p[24] == "1" else true,
                preventScreenshots = if (p.size > 25) p[25] == "1" else false,
                hideOtherApps = if (p.size > 26) p[26] == "1" else false,
                disableLogcatLogging = if (p.size > 27) p[27] == "1" else false,
                fakeBatteryEnabled = if (p.size > 28) p[28] == "1" else false,
                fakeBatteryLevel = if (p.size > 29) p[29].toIntOrNull() ?: 100 else 100,
                knoxWarrantyBitSpoof = if (p.size > 30) p[30] == "1" else false,
                disableAllNetworking = if (p.size > 31) p[31] == "1" else false,
                spoofGpuFingerprint = if (p.size > 32) p[32] == "1" else true,
                spoofBrowserUserAgent = if (p.size > 33) p[33] == "1" else true,
                anonymizeSensors = if (p.size > 34) p[34] == "1" else true,
                blockCellTowerTracking = if (p.size > 35) p[35] == "1" else true,
                autoSyncTimezone = if (p.size > 36) p[36] == "1" else true,
                hardware = if (p.size > 37) p[37].ifBlank { preset.board } else preset.board,
                bootloader = if (p.size > 38) p[38] else "unknown",
                gpuVendor = if (p.size > 39) p[39].ifBlank { preset.glVendor } else preset.glVendor,
                gpuRenderer = if (p.size > 40) p[40].ifBlank { preset.glRenderer } else preset.glRenderer,
                cpuCores = if (p.size > 41) p[41].toIntOrNull() ?: 8 else 8,
                ramGb = if (p.size > 42) p[42].toIntOrNull() ?: 8 else 8,
                screenResolution = if (p.size > 43) p[43].ifBlank { "1080x2400" } else "1080x2400",
                screenDpi = if (p.size > 44) p[44].toIntOrNull() ?: 420 else 420,
                timezoneId = if (p.size > 45) p[45].ifBlank { "America/New_York" } else "America/New_York",
                localeTag = if (p.size > 46) p[46].ifBlank { "en-US" } else "en-US",
                customUserAgent = if (p.size > 47) p[47] else "",
                spoofWebRtc = if (p.size > 48) p[48] == "1" else true,
                spoofCanvasNoise = if (p.size > 49) p[49] == "1" else true,
                spoofAudioContext = if (p.size > 50) p[50] == "1" else true,
                spoofClientHints = if (p.size > 51) p[51] == "1" else true,
                spoofFontEnumeration = if (p.size > 52) p[52] == "1" else true,
                vpnProxyEnabled = if (p.size > 53) p[53] == "1" else false,
                proxyHost = if (p.size > 54) p[54].ifBlank { "127.0.0.1" } else "127.0.0.1",
                proxyPort = if (p.size > 55) p[55].toIntOrNull() ?: 10808 else 10808,
                proxyProtocol = if (p.size > 56) p[56].ifBlank { "VLESS" } else "VLESS",
                proxyExitIp = if (p.size > 57) p[57].ifBlank { "104.244.72.119" } else "104.244.72.119",
                proxyTimezoneId = if (p.size > 58) p[58].ifBlank { "America/New_York" } else "America/New_York",
                requireVpnForNetwork = if (p.size > 59) p[59] == "1" else false,
                matchTimezoneWithIp = if (p.size > 60) p[60] == "1" else true,
                webViewProxyEnabled = if (p.size > 61) p[61] == "1" else true,
                trustAllCerts = if (p.size > 62) p[62] == "1" else false,
                privacyProfileId = if (p.size > 63) p[63] else "",
                deadmanSwitchEnabled = if (p.size > 64) p[64] == "1" else true,
                spoofDrmWidevine = if (p.size > 65) p[65] == "1" else true,
                sensorBiasNeutralizer = if (p.size > 66) p[66] == "1" else true,
                spoofWifiBssid = if (p.size > 67) p[67] == "1" else true,
                spoofNetworkType = if (p.size > 68) p[68] else "REAL",
                spoofWifiSsid = if (p.size > 69) p[69] else "",
                spoofWifiBssidValue = if (p.size > 70) p[70] else "",
                spoofWifiRssi = if (p.size > 71) p[71].toIntOrNull() ?: -45 else -45,
                spoofWifiLinkSpeed = if (p.size > 72) p[72].toIntOrNull() ?: 866 else 866,
                spoofNetworkCountryIso = if (p.size > 73) p[73] else "us",
                spoofNetworkOperatorNumeric = if (p.size > 74) p[74] else "310260",
                hideCloneEnvironment = if (p.size > 75) p[75] == "1" else true
            )
        }
        return out
    }

    fun generateAndroidId(): String {
        val hex = "0123456789abcdef"
        val rnd = java.security.SecureRandom()
        return buildString(16) {
            repeat(16) { append(hex[rnd.nextInt(hex.length)]) }
        }
    }

    fun generateLuhnImei(): String {
        val tacs = listOf("35489111", "35842010", "35290411", "86740205", "35918210")
        val rnd = java.security.SecureRandom()
        val base = buildString(14) {
            append(tacs[rnd.nextInt(tacs.size)])
            repeat(6) { append(rnd.nextInt(10)) }
        }
        var sum = 0
        for (i in base.indices) {
            var d = base[i] - '0'
            if (i % 2 == 1) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
        }
        val checkDigit = (10 - (sum % 10)) % 10
        return base + checkDigit
    }

    fun generateAdvertisingId(): String = java.util.UUID.randomUUID().toString()

    fun generateMacAddress(): String {
        val rnd = java.security.SecureRandom()
        val bytes = ByteArray(6)
        rnd.nextBytes(bytes)
        // Set locally administered unicast bit (0x02)
        bytes[0] = ((bytes[0].toInt() and 0xFC) or 0x02).toByte()
        return bytes.joinToString(":") { "%02X".format(it) }
    }

    fun generateSerial(): String {
        val chars = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ"
        val rnd = java.security.SecureRandom()
        return buildString(12) {
            repeat(12) { append(chars[rnd.nextInt(chars.length)]) }
        }
    }

    fun generateRandomCarrier(): Pair<String, String> {
        val carriers = listOf(
            "T-Mobile" to "310260",
            "Verizon" to "311480",
            "AT&T" to "310410",
            "Vodafone" to "23415",
            "Jio 5G" to "405854",
            "Deutsche Telekom" to "26201"
        )
        return carriers[java.security.SecureRandom().nextInt(carriers.size)]
    }

    fun generateRandomGpu(): Pair<String, String> {
        val gpus = listOf(
            "Qualcomm" to "Adreno (TM) 750",
            "Qualcomm" to "Adreno (TM) 740",
            "ARM" to "Mali-G715-Immortalis MC11",
            "ARM" to "Mali-G710 MC10",
            "Samsung" to "Xclipse 940"
        )
        return gpus[java.security.SecureRandom().nextInt(gpus.size)]
    }

    fun generateRandomScreen(): Pair<String, Int> {
        val screens = listOf(
            "1080x2400" to 420,
            "1344x2992" to 480,
            "1440x3120" to 560,
            "1264x2780" to 450
        )
        return screens[java.security.SecureRandom().nextInt(screens.size)]
    }

    fun parseStealthTable(
        raw: String?,
        customIconLookup: ((String) -> String?)? = null
    ): Map<String, StealthRule> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = HashMap<String, StealthRule>()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split("|")
            if (parts.size < 4) continue
            val rawKey = parts[0]
            val (pkg, uid) = splitInstanceKey(rawKey)
            val visMode = try {
                LauncherVisibilityMode.valueOf(parts[1])
            } catch (_: Exception) {
                LauncherVisibilityMode.VISIBLE
            }
            val preset = try {
                DisguiseIconPreset.valueOf(parts[2])
            } catch (_: Exception) {
                DisguiseIconPreset.CALCULATOR
            }
            val hideRecents = parts[3] == "1"

            val hidePlayStore: Boolean
            val spoofSettings: Boolean
            val donorPkg: String
            val donorSourceDir: String
            val donorIconRes: Int
            val customLabel: String

            val isTransitionalOrder = parts.size >= 10 &&
                    (parts[4] == "0" || parts[4] == "1") &&
                    (parts[5] == "0" || parts[5] == "1") &&
                    (parts[8].toIntOrNull() != null) &&
                    parts[9].toIntOrNull() == null

            if (isTransitionalOrder) {
                hidePlayStore = parts[4] == "1"
                spoofSettings = parts[5] == "1"
                donorPkg = parts[6]
                donorSourceDir = parts[7]
                donorIconRes = parts[8].toIntOrNull() ?: 0
                customLabel = parts.subList(9, parts.size).joinToString(" ").trim()
            } else if (parts.size >= 10) {
                customLabel = parts[4].trim()
                hidePlayStore = parts[5] == "1"
                spoofSettings = parts[6] == "1"
                donorPkg = parts[7]
                donorSourceDir = parts[8]
                donorIconRes = parts[9].toIntOrNull() ?: 0
            } else {
                val rawLabel = if (parts.size >= 5) parts[4].trim() else ""
                customLabel = if (rawLabel == "0" || rawLabel == "1" || (rawLabel.length >= 8 && rawLabel.all { it.isDigit() })) {
                    preset.suggestedName.ifBlank { "Calculator" }
                } else {
                    rawLabel
                }
                hidePlayStore = false
                spoofSettings = true
                donorPkg = ""
                donorSourceDir = ""
                donorIconRes = 0
            }

            if (visMode == LauncherVisibilityMode.VISIBLE && !hidePlayStore) continue

            val cleanLabel = if (customLabel == "0" || customLabel == "1" || (customLabel.length >= 8 && customLabel.all { it.isDigit() })) {
                ""
            } else {
                customLabel
            }

            val iconB64 = customIconLookup?.invoke(rawKey).orEmpty()
            val parsedScopeMask = if (!isTransitionalOrder && parts.size >= 11) {
                parts[10].toIntOrNull() ?: HideScope.DEFAULT_HIDDEN_MASK
            } else {
                HideScope.DEFAULT_HIDDEN_MASK
            }
            val parsedChangedAt = if (!isTransitionalOrder && parts.size >= 12) {
                parts[11].toLongOrNull() ?: 0L
            } else {
                0L
            }

            out[rawKey] = StealthRule(
                packageName = pkg,
                userId = uid,
                instanceKey = rawKey,
                visibilityMode = visMode,
                customLabel = cleanLabel,
                iconPreset = preset,
                hideInRecents = hideRecents,
                hideFromPlayStore = hidePlayStore,
                spoofInSettings = spoofSettings,
                donorPkg = donorPkg,
                donorSourceDir = donorSourceDir,
                donorIconRes = donorIconRes,
                customIconBase64 = iconB64,
                hideScopesMask = parsedScopeMask,
                changedAt = parsedChangedAt
            )
        }
        return out
    }

    @SuppressLint("WorldReadableFiles")
    @Suppress("DEPRECATION")
    fun isXSharedPrefsHooked(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_WORLD_READABLE)
            true
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("WorldReadableFiles")
    @Suppress("DEPRECATION")
    fun getReadableSharedPrefs(context: Context): SharedPreferences {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_WORLD_READABLE)
        } catch (_: Throwable) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    @SuppressLint("SetWorldReadable")
    fun ensureWorldReadable(context: Context) {
        try {
            val dataDir = context.dataDir ?: File(context.applicationInfo.dataDir)
            dataDir.setExecutable(true, false)
            dataDir.setReadable(true, false)
            val prefsDir = File(dataDir, "shared_prefs")
            if (prefsDir.exists()) {
                prefsDir.setExecutable(true, false)
                prefsDir.setReadable(true, false)
                val prefsFile = File(prefsDir, "$PREFS_NAME.xml")
                if (prefsFile.exists()) {
                    prefsFile.setReadable(true, false)
                }
            }
            com.hollow.app.isolation.mount.MountManager.syncRulesToSystemMirrorsAsync(context)
        } catch (_: Throwable) {
        }
    }
}
