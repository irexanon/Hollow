package com.hollow.app.isolation.feature.cloner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.data.repository.IsolationConfigRepository
import com.hollow.app.isolation.data.repository.SettingsRepository
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.pkg.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppClonerViewModel(
    private val configRepository: IsolationConfigRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val allInstalledApps: StateFlow<List<InstalledAppInfo>> = configRepository.allInstalledApps
    val settings: StateFlow<AppSettings> = settingsRepository.settings

    private val _sandboxSlots = MutableStateFlow<List<MountManager.SecondaryUserInfo>>(emptyList())
    val sandboxSlots: StateFlow<List<MountManager.SecondaryUserInfo>> = _sandboxSlots.asStateFlow()

    private val _selectedSandboxUserId = MutableStateFlow<Int?>(null)
    val selectedSandboxUserId: StateFlow<Int?> = _selectedSandboxUserId.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isRootAvailable = MutableStateFlow(true)
    val isRootAvailable: StateFlow<Boolean> = _isRootAvailable.asStateFlow()

    init {
        refreshSandboxEnvironment()
    }

    fun refreshSandboxEnvironment() {
        viewModelScope.launch(Dispatchers.IO) {
            val rootOk = MountManager.isRootAvailable()
            _isRootAvailable.value = rootOk
            if (!rootOk) {
                _sandboxSlots.value = emptyList()
                return@launch
            }
            val currentKnown = settingsRepository.settings.value.hollowSandboxUsers
            val allUsers = MountManager.detectDetailedSecondaryUsers(currentKnown)
            val slots = allUsers
                .filter { it.type == MountManager.SecondaryUserType.HOLLOW_SANDBOX }
                .sortedBy { it.userId }
            _sandboxSlots.value = slots

            val slotIds = slots.map { it.userId }.toSet()
            if (slotIds != currentKnown) {
                settingsRepository.updateSettings { it.copy(hollowSandboxUsers = slotIds) }
                configRepository.syncStealthRulesToHooksNow()
            }

            val selected = _selectedSandboxUserId.value
            if (selected == null || selected !in slotIds) {
                _selectedSandboxUserId.value = slots.firstOrNull()?.userId
            }

            configRepository.loadInstalledApps()
        }
    }

    fun selectSandboxSlot(userId: Int) {
        _selectedSandboxUserId.value = userId
    }

    fun createSandboxSlot(preferredName: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            if (_isBusy.value) return@launch
            _isBusy.value = true
            try {
                val res = MountManager.createHollowSandboxUser(
                    preferredName = preferredName.trim(),
                    knownSandboxIds = settingsRepository.settings.value.hollowSandboxUsers
                )
                res.onSuccess { created ->
                    settingsRepository.updateSettings { cur ->
                        cur.copy(hollowSandboxUsers = cur.hollowSandboxUsers + created.userId)
                    }
                    configRepository.syncStealthRulesToHooksNow()
                    _selectedSandboxUserId.value = created.userId
                    val refreshed = MountManager.detectDetailedSecondaryUsers(
                        settingsRepository.settings.value.hollowSandboxUsers
                    ).filter { it.type == MountManager.SecondaryUserType.HOLLOW_SANDBOX }
                        .sortedBy { it.userId }
                    _sandboxSlots.value = refreshed
                    configRepository.loadInstalledApps()
                    settingsRepository.postStatusMessage("Created ${created.name} (User ${created.userId})")
                }.onFailure { err ->
                    settingsRepository.postStatusMessage("Sandbox creation failed: ${err.message ?: "Unknown error"}")
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun removeSandboxSlot(userId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_isBusy.value) return@launch
            _isBusy.value = true
            try {
                val removed = MountManager.removeHollowSandboxUser(
                    userId = userId,
                    knownSandboxIds = settingsRepository.settings.value.hollowSandboxUsers
                )
                if (removed) {
                    settingsRepository.updateSettings { cur ->
                        cur.copy(hollowSandboxUsers = cur.hollowSandboxUsers - userId)
                    }
                    configRepository.deleteConfigsForUser(userId)
                    configRepository.syncStealthRulesToHooksNow()
                    val remaining = MountManager.detectDetailedSecondaryUsers(
                        settingsRepository.settings.value.hollowSandboxUsers
                    ).filter { it.type == MountManager.SecondaryUserType.HOLLOW_SANDBOX }
                        .sortedBy { it.userId }
                    _sandboxSlots.value = remaining
                    if (_selectedSandboxUserId.value == userId) {
                        _selectedSandboxUserId.value = remaining.firstOrNull()?.userId
                    }
                    configRepository.loadInstalledApps()
                    settingsRepository.postStatusMessage("Removed Hollow Sandbox User $userId")
                } else {
                    settingsRepository.postStatusMessage("Could not remove Sandbox User $userId")
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun cloneAppToSelectedSlot(appInfo: InstalledAppInfo) {
        val targetUserId = _selectedSandboxUserId.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            if (_isBusy.value) return@launch
            _isBusy.value = true
            try {
                val res = MountManager.clonePackageToUser(appInfo.packageName, targetUserId)
                res.onSuccess {
                    val existing = configRepository.getConfigForInstance(appInfo.packageName, targetUserId)
                    if (existing == null) {
                        configRepository.insertOrUpdateConfig(
                            AppIsolationConfig(
                                instanceKey = IsolationRuleManager.instanceKey(appInfo.packageName, targetUserId),
                                packageName = appInfo.packageName,
                                userId = targetUserId,
                                appName = appInfo.appName,
                                hideCloneEnvironment = true
                            )
                        )
                    }
                    configRepository.syncStealthRulesToHooksNow()
                    configRepository.loadInstalledApps()
                    settingsRepository.postStatusMessage("Cloned ${appInfo.appName} into Sandbox User $targetUserId")
                }.onFailure { err ->
                    settingsRepository.postStatusMessage("Clone failed: ${err.message ?: "Unknown error"}")
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun uncloneApp(appInfo: InstalledAppInfo) {
        if (!appInfo.isHollowSandboxApp || appInfo.userId <= 0) return
        viewModelScope.launch(Dispatchers.IO) {
            if (_isBusy.value) return@launch
            _isBusy.value = true
            try {
                val ok = MountManager.unclonePackageFromUser(appInfo.packageName, appInfo.userId)
                if (ok) {
                    configRepository.deleteConfigForInstance(appInfo.packageName, appInfo.userId)
                    configRepository.syncStealthRulesToHooksNow()
                    configRepository.loadInstalledApps()
                    settingsRepository.postStatusMessage("Removed ${appInfo.appName} from Sandbox User ${appInfo.userId}")
                } else {
                    settingsRepository.postStatusMessage("Failed to uninstall ${appInfo.appName} from User ${appInfo.userId}")
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun wipeAppData(appInfo: InstalledAppInfo) {
        if (!appInfo.isHollowSandboxApp || appInfo.userId <= 0) return
        viewModelScope.launch(Dispatchers.IO) {
            if (_isBusy.value) return@launch
            _isBusy.value = true
            try {
                val ok = MountManager.wipePackageDataInUser(appInfo.packageName, appInfo.userId)
                settingsRepository.postStatusMessage(
                    if (ok) "Wiped isolated data for ${appInfo.appName} (User ${appInfo.userId})"
                    else "Could not wipe data for ${appInfo.appName}"
                )
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun launchSandboxedApp(appInfo: InstalledAppInfo) {
        if (appInfo.userId <= 0) return
        viewModelScope.launch(Dispatchers.IO) {
            val ok = MountManager.launchAppAsRoot(appInfo.packageName, appInfo.userId)
            settingsRepository.postStatusMessage(
                if (ok) "Launched ${appInfo.appName} in Sandbox (User ${appInfo.userId})"
                else "Could not launch ${appInfo.appName} in User ${appInfo.userId}"
            )
        }
    }
}
