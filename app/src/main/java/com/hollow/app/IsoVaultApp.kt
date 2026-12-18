package com.hollow.app

import android.app.Application
import com.hollow.app.isolation.data.IsoVaultDatabase
import com.hollow.app.isolation.data.repository.AuditRepository
import com.hollow.app.isolation.data.repository.IsolationConfigRepository
import com.hollow.app.isolation.data.repository.SettingsRepository
import com.hollow.app.isolation.pkg.AppPackageRepository
import com.hollow.app.isolation.service.RootDeadmanWatchdog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class IsoVaultApp : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database by lazy { IsoVaultDatabase.getDatabase(this) }
    val packageRepository by lazy { AppPackageRepository(this) }

    // Repository layer (DI container singletons)
    val settingsRepository by lazy {
        SettingsRepository(this, applicationScope)
    }
    val auditRepository by lazy {
        AuditRepository(database.isolationDao())
    }
    val configRepository by lazy {
        IsolationConfigRepository(
            context = this,
            dao = database.isolationDao(),
            pkgRepo = packageRepository,
            settingsRepository = settingsRepository,
            appScope = applicationScope
        )
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        applicationScope.launch {
            com.hollow.app.isolation.service.LauncherAliasGuard.ensureVisibleAliasIfNeeded(this@IsoVaultApp)
            RootDeadmanWatchdog.init(this@IsoVaultApp)
        }
    }

    companion object {
        lateinit var instance: IsoVaultApp
            private set

        fun instanceOrNull(): IsoVaultApp? = if (::instance.isInitialized) instance else null
    }
}
