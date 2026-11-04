package com.hollow.app.isolation.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.hollow.app.IsoVaultApp
import com.hollow.app.isolation.data.repository.AuditRepository
import com.hollow.app.isolation.data.repository.IsolationConfigRepository
import com.hollow.app.isolation.data.repository.SettingsRepository

/**
 * Thin compatibility shell delegating to domain-specific repositories.
 */
class IsoVaultViewModel(application: Application) : AndroidViewModel(application) {
    private val isoApp: IsoVaultApp = application as IsoVaultApp

    val settingsRepository: SettingsRepository get() = isoApp.settingsRepository
    val configRepository: IsolationConfigRepository get() = isoApp.configRepository
    val auditRepository: AuditRepository get() = isoApp.auditRepository
}
