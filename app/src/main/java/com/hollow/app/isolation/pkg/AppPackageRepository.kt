package com.hollow.app.isolation.pkg

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.content.ContextCompat
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.model.DeviceProfilePreset
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HideScope
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.mount.SecondaryProfileDiscovery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean,
    val targetSdkVersion: Int,
    val icon: Drawable? = null,
    val isWorkProfileApp: Boolean = false,
    val isClonedApp: Boolean = false,
    val isPrivateSpaceApp: Boolean = false,
    val userId: Int = 0,
    val hideCloneEnvironment: Boolean = true,
    // Independent App Hider & Disguise fields
    val isHiddenOrDisguised: Boolean = false,
    val launcherVisibilityMode: LauncherVisibilityMode = LauncherVisibilityMode.VISIBLE,
    val customLauncherLabel: String = "",
    val disguiseIconPreset: DisguiseIconPreset = DisguiseIconPreset.CALCULATOR,
    val hideInSystemUiRecents: Boolean = true,
    val hideFromPlayStore: Boolean = false,
    val spoofInSettings: Boolean = true,
    val customIconBase64: String = "",
    val customIconDonorPkg: String = "",
    val hideScopesMask: Int = HideScope.DEFAULT_HIDDEN_MASK,
    val hideScopeCustomized: Boolean = false,
    // Independent Per-App Device Identity & Privacy Spoofing fields
    val isIdentitySpoofed: Boolean = false,
    val deviceProfilePreset: DeviceProfilePreset = DeviceProfilePreset.REAL_HARDWARE,
    val spoofBrand: String = "",
    val spoofModel: String = "",
    val spoofDevice: String = "",
    val spoofAndroidId: String = "",
    val spoofImei: String = "",
    val spoofAdvertisingId: String = "",
    val spoofMacAddress: String = "",
    val spoofCarrierName: String = "",
    val spoofSimOperator: String = "",
    val spoofSerial: String = "",
    // Location / GPS Mocking
    val spoofLocationEnabled: Boolean = false,
    val spoofLatitude: Double = 37.7749,
    val spoofLongitude: Double = -122.4194,
    val hideMockLocation: Boolean = true,
    // Privacy & System Guards
    val preventScreenshots: Boolean = false,
    val hideOtherApps: Boolean = false,
    val disableLogcatLogging: Boolean = false,
    val fakeBatteryEnabled: Boolean = false,
    val fakeBatteryLevel: Int = 100,
    val knoxWarrantyBitSpoof: Boolean = false,
    // Environment & Security Shields
    val hideRootAndXposed: Boolean = true,
    val hideAdbAndDevOptions: Boolean = true,
    val hideVpnAndProxy: Boolean = true,
    val blockClipboardRead: Boolean = false,
    // Digital Footprint & Anti-Tracking Shield
    val spoofGpuFingerprint: Boolean = false,
    val spoofBrowserUserAgent: Boolean = false,
    val anonymizeSensors: Boolean = false,
    val blockCellTowerTracking: Boolean = false,
    val autoSyncTimezone: Boolean = false,
    // Networking
    val disableAllNetworking: Boolean = false,
    // Extended Real-First Editable Hardware & Build Fields
    val spoofManufacturer: String = "",
    val spoofProduct: String = "",
    val spoofBoard: String = "",
    val spoofHardware: String = "",
    val spoofBootloader: String = "",
    val spoofFingerprint: String = "",
    val spoofGpuVendor: String = "",
    val spoofGpuRenderer: String = "",
    val spoofCpuCores: Int = 0,
    val spoofRamGb: Int = 0,
    val spoofScreenResolution: String = "",
    val spoofScreenDpi: Int = 0,
    val spoofTimezoneId: String = "",
    val spoofLocaleTag: String = "",
    val customUserAgent: String = "",
    // Chrome / Browser & WebView Deep Fingerprint Spoofing
    val spoofWebRtc: Boolean = false,
    val spoofCanvasNoise: Boolean = false,
    val spoofAudioContext: Boolean = false,
    val spoofClientHints: Boolean = false,
    val spoofFontEnumeration: Boolean = false,
    // Per-App VPN / Proxy (V2Ray / SOCKS5 / HTTP) & VPN-Gated Controls
    val vpnProxyEnabled: Boolean = false,
    val proxyServerId: String = "us_ny_vless",
    val requireVpnForNetwork: Boolean = false,
    val matchTimezoneWithIp: Boolean = true,
    val webViewProxyEnabled: Boolean = true,
    val trustAllCerts: Boolean = false,
    // Reusable Privacy Profiles & Anonymity Suite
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
    val spoofNetworkOperatorNumeric: String = "310260"
) {
    val instanceKey: String
        get() = IsolationRuleManager.instanceKey(packageName, userId)
}

class AppPackageRepository(private val context: Context) {

    private val packageManager: PackageManager = context.packageManager

    private fun buildInstalledAppInfo(
        pkg: String,
        appName: String,
        isSystem: Boolean,
        targetSdk: Int,
        icon: Drawable?,
        config: AppIsolationConfig?,
        isWorkProfileApp: Boolean = false,
        isClonedApp: Boolean = false,
        isPrivateSpaceApp: Boolean = false,
        userId: Int = 0
    ): InstalledAppInfo {
        return InstalledAppInfo(
            packageName = pkg,
            appName = appName,
            isSystemApp = isSystem,
            targetSdkVersion = targetSdk,
            icon = icon,
            isWorkProfileApp = isWorkProfileApp,
            isClonedApp = isClonedApp,
            isPrivateSpaceApp = isPrivateSpaceApp,
            userId = userId,
            hideCloneEnvironment = config?.hideCloneEnvironment ?: true,
            isHiddenOrDisguised = config?.isHiddenOrDisguised ?: false,
            launcherVisibilityMode = config?.launcherVisibilityMode ?: LauncherVisibilityMode.VISIBLE,
            customLauncherLabel = config?.customLauncherLabel ?: "",
            disguiseIconPreset = config?.disguiseIconPreset ?: DisguiseIconPreset.CALCULATOR,
            hideInSystemUiRecents = config?.hideInSystemUiRecents ?: true,
            hideFromPlayStore = config?.hideFromPlayStore ?: false,
            spoofInSettings = config?.spoofInSettings ?: true,
            customIconBase64 = config?.customIconBase64 ?: "",
            customIconDonorPkg = config?.customIconDonorPkg ?: "",
            hideScopesMask = config?.hideScopesMask ?: HideScope.DEFAULT_HIDDEN_MASK,
            hideScopeCustomized = config?.hideScopeCustomized ?: false,
            isIdentitySpoofed = config?.isIdentitySpoofed ?: false,
            deviceProfilePreset = config?.deviceProfilePreset ?: DeviceProfilePreset.REAL_HARDWARE,
            spoofBrand = config?.spoofBrand ?: "",
            spoofModel = config?.spoofModel ?: "",
            spoofDevice = config?.spoofDevice ?: "",
            spoofAndroidId = config?.spoofAndroidId ?: "",
            spoofImei = config?.spoofImei ?: "",
            spoofAdvertisingId = config?.spoofAdvertisingId ?: "",
            spoofMacAddress = config?.spoofMacAddress ?: "",
            spoofCarrierName = config?.spoofCarrierName ?: "",
            spoofSimOperator = config?.spoofSimOperator ?: "",
            spoofSerial = config?.spoofSerial ?: "",
            spoofLocationEnabled = config?.spoofLocationEnabled ?: false,
            spoofLatitude = config?.spoofLatitude ?: 37.7749,
            spoofLongitude = config?.spoofLongitude ?: -122.4194,
            hideMockLocation = config?.hideMockLocation ?: true,
            preventScreenshots = config?.preventScreenshots ?: false,
            hideOtherApps = config?.hideOtherApps ?: false,
            disableLogcatLogging = config?.disableLogcatLogging ?: false,
            fakeBatteryEnabled = config?.fakeBatteryEnabled ?: false,
            fakeBatteryLevel = config?.fakeBatteryLevel ?: 100,
            knoxWarrantyBitSpoof = config?.knoxWarrantyBitSpoof ?: false,
            hideRootAndXposed = config?.hideRootAndXposed ?: true,
            hideAdbAndDevOptions = config?.hideAdbAndDevOptions ?: true,
            hideVpnAndProxy = config?.hideVpnAndProxy ?: true,
            blockClipboardRead = config?.blockClipboardRead ?: false,
            spoofGpuFingerprint = config?.spoofGpuFingerprint ?: false,
            spoofBrowserUserAgent = config?.spoofBrowserUserAgent ?: false,
            anonymizeSensors = config?.anonymizeSensors ?: false,
            blockCellTowerTracking = config?.blockCellTowerTracking ?: false,
            autoSyncTimezone = config?.autoSyncTimezone ?: false,
            disableAllNetworking = config?.disableAllNetworking ?: false,
            spoofManufacturer = config?.spoofManufacturer ?: "",
            spoofProduct = config?.spoofProduct ?: "",
            spoofBoard = config?.spoofBoard ?: "",
            spoofHardware = config?.spoofHardware ?: "",
            spoofBootloader = config?.spoofBootloader ?: "",
            spoofFingerprint = config?.spoofFingerprint ?: "",
            spoofGpuVendor = config?.spoofGpuVendor ?: "",
            spoofGpuRenderer = config?.spoofGpuRenderer ?: "",
            spoofCpuCores = config?.spoofCpuCores ?: 0,
            spoofRamGb = config?.spoofRamGb ?: 0,
            spoofScreenResolution = config?.spoofScreenResolution ?: "",
            spoofScreenDpi = config?.spoofScreenDpi ?: 0,
            spoofTimezoneId = config?.spoofTimezoneId ?: "",
            spoofLocaleTag = config?.spoofLocaleTag ?: "",
            customUserAgent = config?.customUserAgent ?: "",
            spoofWebRtc = config?.spoofWebRtc ?: false,
            spoofCanvasNoise = config?.spoofCanvasNoise ?: false,
            spoofAudioContext = config?.spoofAudioContext ?: false,
            spoofClientHints = config?.spoofClientHints ?: false,
            spoofFontEnumeration = config?.spoofFontEnumeration ?: false,
            vpnProxyEnabled = config?.vpnProxyEnabled ?: false,
            proxyServerId = config?.proxyServerId ?: "us_ny_vless",
            requireVpnForNetwork = config?.requireVpnForNetwork ?: false,
            matchTimezoneWithIp = config?.matchTimezoneWithIp ?: true,
            webViewProxyEnabled = config?.webViewProxyEnabled ?: true,
            trustAllCerts = config?.trustAllCerts ?: false,
            privacyProfileId = config?.privacyProfileId ?: "",
            deadmanSwitchEnabled = config?.deadmanSwitchEnabled ?: true,
            spoofDrmWidevine = config?.spoofDrmWidevine ?: true,
            sensorBiasNeutralizer = config?.sensorBiasNeutralizer ?: true,
            spoofWifiBssid = config?.spoofWifiBssid ?: true,
            spoofNetworkType = config?.spoofNetworkType ?: "REAL",
            spoofWifiSsid = config?.spoofWifiSsid ?: "",
            spoofWifiBssidValue = config?.spoofWifiBssidValue ?: "",
            spoofWifiRssi = config?.spoofWifiRssi ?: -45,
            spoofWifiLinkSpeed = config?.spoofWifiLinkSpeed ?: 866,
            spoofNetworkCountryIso = config?.spoofNetworkCountryIso ?: "us",
            spoofNetworkOperatorNumeric = config?.spoofNetworkOperatorNumeric ?: "310260"
        )
    }

    suspend fun getInstalledApps(
        configs: List<AppIsolationConfig>,
        includeSystemApps: Boolean = false
    ): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val configMap = configs.associateBy {
            it.instanceKey.ifBlank { IsolationRuleManager.instanceKey(it.packageName, it.userId) }
        }
        val resultMap = mutableMapOf<String, InstalledAppInfo>()

        try {
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = packageManager.queryIntentActivities(mainIntent, 0)
            for (resolveInfo in resolveInfos) {
                val appInfo = resolveInfo.activityInfo?.applicationInfo ?: continue
                val pkg = appInfo.packageName
                if (pkg == context.packageName) continue

                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isBrowser = pkg == "com.android.chrome" || pkg.contains("browser") || pkg.contains("webview")
                if (!includeSystemApps && isSystem && !isBrowser) continue

                val appName = try {
                    packageManager.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    pkg
                }

                val icon = try {
                    packageManager.getApplicationIcon(appInfo)
                } catch (_: Exception) {
                    ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon)
                }

                resultMap["main_$pkg"] = buildInstalledAppInfo(
                    pkg = pkg,
                    appName = appName,
                    isSystem = isSystem,
                    targetSdk = appInfo.targetSdkVersion,
                    icon = icon,
                    config = configMap[IsolationRuleManager.instanceKey(pkg, 0)],
                    isWorkProfileApp = false,
                    isClonedApp = false,
                    userId = 0
                )
            }
        } catch (_: Exception) {}

        try {
            val installedPackages = packageManager.getInstalledPackages(0)
            for (pkgInfo in installedPackages) {
                val appInfo = pkgInfo.applicationInfo ?: continue
                val pkg = pkgInfo.packageName
                if (pkg == context.packageName || resultMap.containsKey("main_$pkg")) continue

                val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isBrowser = pkg == "com.android.chrome" || pkg.contains("browser") || pkg.contains("webview")
                if (!includeSystemApps && isSystem && !isBrowser) continue

                val appName = try {
                    packageManager.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    pkg
                }

                val icon = try {
                    packageManager.getApplicationIcon(appInfo)
                } catch (_: Exception) {
                    ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon)
                }

                resultMap["main_$pkg"] = buildInstalledAppInfo(
                    pkg = pkg,
                    appName = appName,
                    isSystem = isSystem,
                    targetSdk = appInfo.targetSdkVersion,
                    icon = icon,
                    config = configMap[IsolationRuleManager.instanceKey(pkg, 0)],
                    isWorkProfileApp = false,
                    isClonedApp = false,
                    userId = 0
                )
            }
        } catch (_: Exception) {}

        // Discover Managed Work Profile (Island / Shelter) and Phone Cloned Apps in a single root invocation
        val secondaryDiscovery = try {
            MountManager.discoverSecondaryProfilesAndPackages()
        } catch (_: Throwable) {
            SecondaryProfileDiscovery()
        }
        val rootUserKinds = LinkedHashMap<Int, String>().apply {
            secondaryDiscovery.workUids.forEach { put(it, "work") }
            secondaryDiscovery.clonedUids.forEach { put(it, "clone") }
            secondaryDiscovery.privateUids.forEach { put(it, "private") }
        }
        val detectedWorkUids = LinkedHashSet<Int>(secondaryDiscovery.workUids)
        val detectedClonedUids = LinkedHashSet<Int>(secondaryDiscovery.clonedUids)
        val detectedPrivateUids = LinkedHashSet<Int>(secondaryDiscovery.privateUids)

        try {
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            val userManager = context.getSystemService(UserManager::class.java)
            val myHandle = Process.myUserHandle()
            val profiles: List<UserHandle> = try {
                val merged = LinkedHashSet<UserHandle>()
                launcherApps?.profiles?.let { merged.addAll(it) }
                userManager?.userProfiles?.let { merged.addAll(it) }
                merged.toList()
            } catch (_: Exception) {
                emptyList()
            }

            for (profile in profiles) {
                if (profile == myHandle) continue
                val profileUserId = try {
                    profile.hashCode()
                } catch (_: Exception) {
                    10
                }
                if (profileUserId <= 0) continue

                val profileKind = rootUserKinds[profileUserId] ?: detectProfileKind(launcherApps, userManager, profile, profileUserId)
                val isPrivateProfile = profileKind == "private"
                val isClonedProfile = profileKind == "clone"
                val isWorkProfile = !isPrivateProfile && !isClonedProfile

                when {
                    isPrivateProfile -> detectedPrivateUids.add(profileUserId)
                    isClonedProfile -> detectedClonedUids.add(profileUserId)
                    else -> detectedWorkUids.add(profileUserId)
                }

                val activityList = try {
                    launcherApps?.getActivityList(null, profile) ?: emptyList()
                } catch (_: Exception) {
                    emptyList()
                }
                for (info in activityList) {
                    val appInfo = info.applicationInfo ?: continue
                    val pkg = appInfo.packageName ?: continue
                    if (pkg == context.packageName) continue
                    val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    val isBrowser = pkg == "com.android.chrome" || pkg.contains("browser") || pkg.contains("webview")
                    if (!includeSystemApps && isSystem && !isBrowser) continue

                    val keyPrefix = when {
                        isPrivateProfile -> "private"
                        isClonedProfile -> "clone"
                        else -> "work"
                    }
                    val entryKey = "${keyPrefix}_${profileUserId}_$pkg"
                    val existingMain = resultMap["main_$pkg"]
                    val label = try {
                        info.label?.toString()?.takeIf { it.isNotBlank() }
                            ?: packageManager.getApplicationLabel(appInfo).toString()
                    } catch (_: Exception) {
                        existingMain?.appName ?: pkg
                    }
                    val icon = try {
                        info.getIcon(0) ?: packageManager.getApplicationIcon(appInfo)
                    } catch (_: Exception) {
                        existingMain?.icon ?: ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon)
                    }
                    resultMap[entryKey] = buildInstalledAppInfo(
                        pkg = pkg,
                        appName = label,
                        isSystem = isSystem,
                        targetSdk = appInfo.targetSdkVersion,
                        icon = icon,
                        config = configMap[IsolationRuleManager.instanceKey(pkg, profileUserId)],
                        isWorkProfileApp = isWorkProfile,
                        isClonedApp = isClonedProfile,
                        isPrivateSpaceApp = isPrivateProfile,
                        userId = profileUserId
                    )
                }
            }
        } catch (_: Exception) {}

        // Root fallback for Work Profile apps (e.g. when Island profile is paused or cross-profile query is restricted)
        try {
            val rootWorkMap = secondaryDiscovery.workPackages
            for ((pkg, workUserId) in rootWorkMap) {
                detectedWorkUids.add(workUserId)
                if (pkg == context.packageName) continue
                val workKey = "work_${workUserId}_$pkg"
                if (!resultMap.containsKey(workKey)) {
                    val cfg = configMap[IsolationRuleManager.instanceKey(pkg, workUserId)]
                    val existingMain = resultMap["main_$pkg"]
                    val fallbackName = cfg?.appName?.takeIf { it.isNotBlank() }
                        ?: existingMain?.appName
                        ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                    val icon = existingMain?.icon
                        ?: ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon)
                    resultMap[workKey] = buildInstalledAppInfo(
                        pkg = pkg,
                        appName = fallbackName,
                        isSystem = existingMain?.isSystemApp ?: false,
                        targetSdk = existingMain?.targetSdkVersion ?: 35,
                        icon = icon,
                        config = cfg,
                        isWorkProfileApp = true,
                        isClonedApp = false,
                        isPrivateSpaceApp = false,
                        userId = workUserId
                    )
                }
            }
        } catch (_: Exception) {}

        // Root fallback for Cloned / Parallel / Dual Apps (e.g. user 999)
        try {
            val rootCloneMap = secondaryDiscovery.clonedPackages
            for ((pkg, cloneUserId) in rootCloneMap) {
                detectedClonedUids.add(cloneUserId)
                if (pkg == context.packageName) continue
                val cloneKey = "clone_${cloneUserId}_$pkg"
                if (!resultMap.containsKey(cloneKey)) {
                    val cfg = configMap[IsolationRuleManager.instanceKey(pkg, cloneUserId)]
                    val existingMain = resultMap["main_$pkg"]
                    val fallbackName = cfg?.appName?.takeIf { it.isNotBlank() }
                        ?: existingMain?.appName
                        ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                    val icon = existingMain?.icon
                        ?: ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon)
                    resultMap[cloneKey] = buildInstalledAppInfo(
                        pkg = pkg,
                        appName = fallbackName,
                        isSystem = existingMain?.isSystemApp ?: false,
                        targetSdk = existingMain?.targetSdkVersion ?: 35,
                        icon = icon,
                        config = cfg,
                        isWorkProfileApp = false,
                        isClonedApp = true,
                        isPrivateSpaceApp = false,
                        userId = cloneUserId
                    )
                }
            }
        } catch (_: Exception) {}

        // Root fallback for Android 15+ Private Space apps
        try {
            val rootPrivateMap = secondaryDiscovery.privatePackages
            for ((pkg, privateUserId) in rootPrivateMap) {
                detectedPrivateUids.add(privateUserId)
                if (pkg == context.packageName) continue
                val privateKey = "private_${privateUserId}_$pkg"
                if (!resultMap.containsKey(privateKey)) {
                    val cfg = configMap[IsolationRuleManager.instanceKey(pkg, privateUserId)]
                    val existingMain = resultMap["main_$pkg"]
                    val fallbackName = cfg?.appName?.takeIf { it.isNotBlank() }
                        ?: existingMain?.appName
                        ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                    val icon = existingMain?.icon
                        ?: ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon)
                    resultMap[privateKey] = buildInstalledAppInfo(
                        pkg = pkg,
                        appName = fallbackName,
                        isSystem = existingMain?.isSystemApp ?: false,
                        targetSdk = existingMain?.targetSdkVersion ?: 35,
                        icon = icon,
                        config = cfg,
                        isWorkProfileApp = false,
                        isClonedApp = false,
                        isPrivateSpaceApp = true,
                        userId = privateUserId
                    )
                }
            }
        } catch (_: Exception) {}

        // Publish detected profile user IDs so Xposed hooks know Work vs Cloned vs Private Space
        if (detectedWorkUids.isNotEmpty() || detectedClonedUids.isNotEmpty() || detectedPrivateUids.isNotEmpty()) {
            IsolationRuleManager.publishDetectedProfiles(
                workUids = detectedWorkUids,
                clonedUids = detectedClonedUids,
                privateUids = detectedPrivateUids
            )
        }

        configs.forEach { cfg ->
            val instKey = cfg.instanceKey.ifBlank { IsolationRuleManager.instanceKey(cfg.packageName, cfg.userId) }
            val alreadyPresent = resultMap.values.any { it.instanceKey == instKey }
            if (!alreadyPresent) {
                val isPrivate = cfg.userId > 0 && cfg.userId in detectedPrivateUids
                val isWork = cfg.userId > 0 && !isPrivate &&
                    (cfg.userId in detectedWorkUids || cfg.userId !in detectedClonedUids && cfg.userId in 10..899)
                val isClone = cfg.userId > 0 && !isPrivate && !isWork
                resultMap["orphan_$instKey"] = buildInstalledAppInfo(
                    pkg = cfg.packageName,
                    appName = cfg.appName,
                    isSystem = false,
                    targetSdk = 35,
                    icon = ContextCompat.getDrawable(context, android.R.drawable.sym_def_app_icon),
                    config = cfg,
                    isWorkProfileApp = isWork,
                    isClonedApp = isClone,
                    isPrivateSpaceApp = isPrivate,
                    userId = cfg.userId
                )
            }
        }

        resultMap.values.sortedWith(
            compareByDescending<InstalledAppInfo> {
                it.isHiddenOrDisguised || it.isIdentitySpoofed || it.vpnProxyEnabled
            }.thenByDescending { it.isWorkProfileApp || it.isClonedApp || it.isPrivateSpaceApp }
                .thenBy { it.appName.lowercase() }
        )
    }

    private fun detectProfileKind(
        launcherApps: LauncherApps?,
        userManager: UserManager?,
        profile: UserHandle,
        profileUserId: Int
    ): String {
        if (android.os.Build.VERSION.SDK_INT >= 35 && launcherApps != null) {
            try {
                val info = LauncherApps::class.java
                    .getMethod("getLauncherUserInfo", UserHandle::class.java)
                    .invoke(launcherApps, profile)
                if (info != null) {
                    val userType = info.javaClass.getMethod("getUserType").invoke(info) as? String
                    if (userType != null) {
                        when {
                            userType.contains("private", ignoreCase = true) -> return "private"
                            userType.contains("clone", ignoreCase = true) -> return "clone"
                            userType.contains("managed", ignoreCase = true) -> return "work"
                        }
                    }
                }
            } catch (_: Throwable) {}
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && userManager != null) {
            try {
                val checkMethod = UserManager::class.java.getMethod("isManagedProfile", Int::class.javaPrimitiveType)
                val isManaged = checkMethod.invoke(userManager, profileUserId) as? Boolean
                if (isManaged == true) return "work"
                if (isManaged == false) {
                    if (android.os.Build.VERSION.SDK_INT >= 35) {
                        try {
                            val getUserInfo = UserManager::class.java.getMethod("getUserInfo", Int::class.javaPrimitiveType)
                            val ui = getUserInfo.invoke(userManager, profileUserId)
                            val userType = ui?.javaClass?.getField("userType")?.get(ui) as? String
                            if (userType?.contains("private", ignoreCase = true) == true) return "private"
                        } catch (_: Throwable) {}
                    }
                    return "clone"
                }
            } catch (_: Throwable) {}
        }
        return "work"
    }
}
