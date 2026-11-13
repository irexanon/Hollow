package com.hollow.app.isolation.ui.viewmodel

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hollow.app.IsoVaultApp
import com.hollow.app.isolation.feature.apphider.AppHiderViewModel
import com.hollow.app.isolation.feature.cloner.AppClonerViewModel
import com.hollow.app.isolation.feature.dashboard.DashboardViewModel
import com.hollow.app.isolation.feature.devicespoofer.DeviceSpooferViewModel
import com.hollow.app.isolation.feature.settings.SettingsViewModel

object AppViewModelProvider {
    val Factory = viewModelFactory {
        initializer {
            val app = isoVaultApplication()
            DashboardViewModel(
                configRepository = app.configRepository,
                auditRepository = app.auditRepository,
                settingsRepository = app.settingsRepository
            )
        }
        initializer {
            val app = isoVaultApplication()
            AppHiderViewModel(
                app = app,
                configRepository = app.configRepository,
                settingsRepository = app.settingsRepository
            )
        }
        initializer {
            val app = isoVaultApplication()
            DeviceSpooferViewModel(
                app = app,
                configRepository = app.configRepository,
                settingsRepository = app.settingsRepository
            )
        }
        initializer {
            val app = isoVaultApplication()
            com.hollow.app.isolation.feature.gps.GpsSpooferViewModel(
                app = app,
                configRepository = app.configRepository,
                settingsRepository = app.settingsRepository
            )
        }
        initializer {
            val app = isoVaultApplication()
            AppClonerViewModel(
                configRepository = app.configRepository,
                settingsRepository = app.settingsRepository
            )
        }
        initializer {
            val app = isoVaultApplication()
            SettingsViewModel(
                app = app,
                settingsRepository = app.settingsRepository,
                configRepository = app.configRepository
            )
        }
    }
}

fun CreationExtras.isoVaultApplication(): IsoVaultApp =
    (this[APPLICATION_KEY] as IsoVaultApp)
