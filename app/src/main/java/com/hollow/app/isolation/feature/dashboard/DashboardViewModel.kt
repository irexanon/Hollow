package com.hollow.app.isolation.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hollow.app.isolation.data.entity.AccessAuditLog
import com.hollow.app.isolation.data.repository.AuditRepository
import com.hollow.app.isolation.data.repository.IsolationConfigRepository
import com.hollow.app.isolation.data.repository.SettingsRepository
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.pkg.InstalledAppInfo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DashboardViewModel(
    private val configRepository: IsolationConfigRepository,
    private val auditRepository: AuditRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    val isLsposedActive: StateFlow<Boolean> = settingsRepository.isLsposedActive
    val isRootActive: StateFlow<Boolean> = settingsRepository.isRootActive
    val isCheckingDiagnostics: StateFlow<Boolean> = settingsRepository.isCheckingDiagnostics
    val settings: StateFlow<AppSettings> = settingsRepository.settings
    val statusMessage: StateFlow<String?> = settingsRepository.statusMessage
    val allInstalledApps: StateFlow<List<InstalledAppInfo>> = configRepository.allInstalledApps
    val rootStatus: StateFlow<String> = settingsRepository.rootStatus
    val hookStatus = settingsRepository.hookStatus
    val selinuxStatus: StateFlow<String> = settingsRepository.selinuxStatus
    val systemMounts = settingsRepository.systemMounts

    fun testRootAccess() {
        viewModelScope.launch {
            settingsRepository.checkRoot()
        }
    }

    val hiddenOrDisguisedCount: StateFlow<Int> = configRepository.hiddenOrDisguisedCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    val identitySpoofedCount: StateFlow<Int> = configRepository.identitySpoofedCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    val locationSpoofedCount: StateFlow<Int> = configRepository.locationSpoofedCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        0
    )

    val sandboxAppsCount: StateFlow<Int> = allInstalledApps
        .map { apps -> apps.count { it.isHollowSandboxApp } }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            0
        )

    val recentAuditLogs: StateFlow<List<AccessAuditLog>> = auditRepository.recentAuditLogs.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyList()
    )

    fun refreshDiagnostics() {
        viewModelScope.launch {
            settingsRepository.refreshDiagnostics()
        }
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            auditRepository.clearAuditLogs()
            settingsRepository.postStatusMessage("Cleared all audit logs")
        }
    }

    fun clearStatusMessage() {
        settingsRepository.clearStatusMessage()
    }
}
