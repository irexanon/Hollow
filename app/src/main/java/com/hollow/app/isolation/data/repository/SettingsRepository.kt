package com.hollow.app.isolation.data.repository

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import com.hollow.app.MainActivity
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HollowIconTheme
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.model.PrivacyProfile
import com.hollow.app.isolation.model.PrivacyProfileStore
import com.hollow.app.isolation.model.RealDeviceHardware
import com.hollow.app.isolation.model.RealHardwareSnapshot
import com.hollow.app.isolation.model.SettingsStore
import com.hollow.app.isolation.mount.MountEntry
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.util.runHollowCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Shared reactive repository for application settings, diagnostics, root status,
 * privacy profiles, status messages, and terminal logs across all focused ViewModels.
 */
class SettingsRepository(
    private val context: Context,
    private val appScope: CoroutineScope
) {
    private val _settings = MutableStateFlow(SettingsStore.load(context))
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _terminalLogs = MutableStateFlow<List<String>>(emptyList())
    val terminalLogs: StateFlow<List<String>> = _terminalLogs.asStateFlow()

    private val _systemMounts = MutableStateFlow<List<MountEntry>>(emptyList())
    val systemMounts: StateFlow<List<MountEntry>> = _systemMounts.asStateFlow()

    private val _selinuxStatus = MutableStateFlow("Unknown")
    val selinuxStatus: StateFlow<String> = _selinuxStatus.asStateFlow()

    private val _hookStatus = MutableStateFlow(
        com.hollow.app.isolation.hook.IsoVaultHookBridge.FrameworkStatus(
            isHookActive = false,
            isSharedPrefsHooked = false,
            isProviderAlive = true,
            hookVersion = 0,
            lastHeartbeatMs = 0L,
            summary = "Checking..."
        )
    )
    val hookStatus: StateFlow<com.hollow.app.isolation.hook.IsoVaultHookBridge.FrameworkStatus> = _hookStatus.asStateFlow()

    private val _isLsposedActive = MutableStateFlow(false)
    val isLsposedActive: StateFlow<Boolean> = _isLsposedActive.asStateFlow()

    private val _isRootActive = MutableStateFlow(false)
    val isRootActive: StateFlow<Boolean> = _isRootActive.asStateFlow()

    private val _rootStatus = MutableStateFlow("Checking...")
    val rootStatus: StateFlow<String> = _rootStatus.asStateFlow()

    private val _isCheckingDiagnostics = MutableStateFlow(true)
    val isCheckingDiagnostics: StateFlow<Boolean> = _isCheckingDiagnostics.asStateFlow()

    private val _privacyProfiles = MutableStateFlow<List<PrivacyProfile>>(emptyList())
    val privacyProfiles: StateFlow<List<PrivacyProfile>> = _privacyProfiles.asStateFlow()

    val realHardware: RealHardwareSnapshot by lazy { RealDeviceHardware.read(context) }

    init {
        refreshDiagnostics(forceRefresh = true)
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun postStatusMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun appendTerminalLog(log: String) {
        val stamp = android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis())
        _terminalLogs.update { (it + "[$stamp] $log").takeLast(150) }
    }

    private val saveMutex = Mutex()

    fun completeOnboarding() {
        SettingsStore.markOnboardingCompleted(context)
        updateSettings(persist = true) { it.copy(hasCompletedOnboarding = true) }
    }

    fun updateSettings(
        persist: Boolean = true,
        transform: (AppSettings) -> AppSettings
    ): AppSettings {
        val next = _settings.updateAndGet(transform)
        if (persist) {
            appScope.launch(Dispatchers.IO) {
                saveMutex.withLock {
                    runHollowCatching("SettingsRepository") {
                        SettingsStore.save(context, _settings.value)
                    }
                }
            }
        }
        return next
    }

    fun refreshDiagnostics(forceRefresh: Boolean = true) {
        appScope.launch(Dispatchers.IO) {
            _isCheckingDiagnostics.value = true
            runHollowCatching("SettingsRepository") {
                if (_privacyProfiles.value.isEmpty()) {
                    _privacyProfiles.value = PrivacyProfileStore.loadProfiles(context)
                }
                val status = com.hollow.app.isolation.hook.IsoVaultHookBridge.checkStatus(context)
                _hookStatus.value = status
                _isLsposedActive.value = status.isHookActive ||
                    MainActivity.isLsposedModuleActiveReal() ||
                    IsolationRuleManager.isXSharedPrefsHooked(context)
                val rootOk = MountManager.isRootAvailable(forceRefresh = forceRefresh)
                _isRootActive.value = rootOk
                _rootStatus.value = if (rootOk) {
                    "Root UID 0 verified"
                } else {
                    "No root access (Grant in Magisk / KernelSU)"
                }
                _systemMounts.value = MountManager.readSystemMounts()
                _selinuxStatus.value = MountManager.getSelinuxStatus()
            }
            _isCheckingDiagnostics.value = false
        }
    }

    suspend fun checkRoot(): Boolean = withContext(Dispatchers.IO) {
        _rootStatus.value = "Checking..."
        val diag = runHollowCatching("SettingsRepository") {
            MountManager.getDetailedRootDiagnostics()
        }.getOrNull()
        val granted = diag?.isRootAvailable ?: false
        _isRootActive.value = granted
        _rootStatus.value = if (granted) "Root UID 0 verified (${diag?.suVersion})" else "No root access"
        if (diag != null) {
            appendTerminalLog("Root Diagnostic:\n${diag.details}")
        }
        granted
    }

    suspend fun decodeImageUriToBase64(uri: Uri): String? = withContext(Dispatchers.IO) {
        runHollowCatching("SettingsRepository") {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val rawBmp = BitmapFactory.decodeStream(stream)
                if (rawBmp != null) {
                    IsolationRuleManager.bitmapToBase64Png(rawBmp, 144)
                } else null
            }
        }.getOrNull()
    }

    fun applyNativeHollowAlias(
        visibilityMode: LauncherVisibilityMode,
        iconPreset: DisguiseIconPreset,
        @Suppress("UNUSED_PARAMETER") iconTheme: HollowIconTheme = _settings.value.hollowIconTheme
    ) {
        runHollowCatching("SettingsRepository") {
            val pm = context.packageManager
            val mainComp = ComponentName(context, "com.hollow.app.MainActivity")
            val launcherAlias = ComponentName(context, "com.hollow.app.MainActivityLauncherAlias")
            val cyberAlias = ComponentName(context, "com.hollow.app.MainActivityCyberAlias")
            val crimsonAlias = ComponentName(context, "com.hollow.app.MainActivityCrimsonAlias")
            val minimalAlias = ComponentName(context, "com.hollow.app.MainActivityMinimalAlias")

            val calcAlias = ComponentName(context, "com.hollow.app.MainActivityCalculatorAlias")
            val notesAlias = ComponentName(context, "com.hollow.app.MainActivityNotesAlias")
            val calendarAlias = ComponentName(context, "com.hollow.app.MainActivityCalendarAlias")
            val clockAlias = ComponentName(context, "com.hollow.app.MainActivityClockAlias")
            val weatherAlias = ComponentName(context, "com.hollow.app.MainActivityWeatherAlias")
            val systemAlias = ComponentName(context, "com.hollow.app.MainActivitySystemAlias")

            val allThemeAliases = listOf(cyberAlias, crimsonAlias, minimalAlias)
            val allDisguiseAliases = listOf(
                calcAlias,
                notesAlias,
                calendarAlias,
                clockAlias,
                weatherAlias,
                systemAlias
            )

            // Always keep MainActivity enabled so LSPosed Manager (MODULE_SETTINGS),
            // Secret Dialer (*#*#465569#*#*), and SystemUI triggers can always open Hollow!
            pm.setComponentEnabledSetting(
                mainComp,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            allThemeAliases.forEach {
                pm.setComponentEnabledSetting(
                    it,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP
                )
            }

            when (visibilityMode) {
                LauncherVisibilityMode.VISIBLE -> {
                    allDisguiseAliases.forEach {
                        pm.setComponentEnabledSetting(
                            it,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                    pm.setComponentEnabledSetting(
                        launcherAlias,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
                LauncherVisibilityMode.DISGUISED -> {
                    val useCustomHookIcon = iconPreset == DisguiseIconPreset.CUSTOM_IMAGE ||
                        iconPreset == DisguiseIconPreset.CLONED_APP ||
                        iconPreset == DisguiseIconPreset.DEFAULT
                    if (useCustomHookIcon) {
                        pm.setComponentEnabledSetting(
                            launcherAlias,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            PackageManager.DONT_KILL_APP
                        )
                        allDisguiseAliases.forEach {
                            pm.setComponentEnabledSetting(
                                it,
                                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                                PackageManager.DONT_KILL_APP
                            )
                        }
                    } else {
                        pm.setComponentEnabledSetting(
                            launcherAlias,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                        val activeDisguise = when (iconPreset) {
                            DisguiseIconPreset.CALCULATOR -> calcAlias
                            DisguiseIconPreset.NOTES -> notesAlias
                            DisguiseIconPreset.CALENDAR -> calendarAlias
                            DisguiseIconPreset.CLOCK -> clockAlias
                            DisguiseIconPreset.WEATHER -> weatherAlias
                            DisguiseIconPreset.SYSTEM_UTILITY -> systemAlias
                            else -> calcAlias
                        }
                        allDisguiseAliases.forEach { alias ->
                            pm.setComponentEnabledSetting(
                                alias,
                                if (alias == activeDisguise) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                                PackageManager.DONT_KILL_APP
                            )
                        }
                    }
                }
                LauncherVisibilityMode.HIDDEN -> {
                    // Disable both the normal launcher alias and all disguise launcher aliases.
                    // MainActivity itself remains enabled with MODULE_SETTINGS so LSPosed Manager can always launch it!
                    pm.setComponentEnabledSetting(
                        launcherAlias,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                    allDisguiseAliases.forEach {
                        pm.setComponentEnabledSetting(
                            it,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }
            }
        }
    }

    fun savePrivacyProfile(profile: PrivacyProfile) {
        val current = _privacyProfiles.value.toMutableList()
        val index = current.indexOfFirst { it.id == profile.id }
        if (index >= 0) {
            current[index] = profile
        } else {
            current.add(profile)
        }
        _privacyProfiles.value = current
        PrivacyProfileStore.saveProfiles(context, current)
        postStatusMessage("Privacy Profile '${profile.name}' saved.")
    }

    fun deletePrivacyProfile(profileId: String) {
        val current = _privacyProfiles.value.filterNot { it.id == profileId && !it.isBuiltIn }
        _privacyProfiles.value = current
        PrivacyProfileStore.saveProfiles(context, current)
        postStatusMessage("Profile removed.")
    }

    fun resetPrivacyProfilesToDefaults() {
        val defaults = PrivacyProfileStore.resetToDefaults(context)
        _privacyProfiles.value = defaults
        postStatusMessage("Reset all Privacy Profiles to default presets.")
    }
}
