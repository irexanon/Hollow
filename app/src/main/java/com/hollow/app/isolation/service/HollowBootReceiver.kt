package com.hollow.app.isolation.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.hollow.app.isolation.data.IsoVaultDatabase
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.SettingsStore
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.provider.IsoVaultConfigProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores HollowX's launcher alias and re-publishes stealth rules to world-readable
 * preferences and /data/system/isovault_rules.xml after device boot or package update.
 */
class HollowBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                LauncherAliasGuard.ensureVisibleAliasIfNeeded(context)

                val um = context.getSystemService(UserManager::class.java)
                val unlocked = um?.isUserUnlocked != false
                if (unlocked && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
                    val settings = SettingsStore.load(context)
                    val configs = IsoVaultDatabase.getDatabase(context)
                        .isolationDao()
                        .getAllConfigsSync()
                    IsolationRuleManager.publishSystemUiTrigger(
                        enabled = settings.systemUiTriggerEnabled,
                        customDialerCode = settings.customDialerCode
                    )
                    IsolationRuleManager.publishWorkAndLauncherSettings(
                        hideWorkTab = settings.hideWorkProfileInLauncher,
                        removeWorkBadge = settings.removeWorkProfileBadge,
                        removeClonedBadge = settings.removeClonedProfileBadge,
                        android14IconOverlaysEnabled = settings.android14IconOverlaysEnabled
                    )
                    IsolationRuleManager.publishStealthTable(configs, settings)
                    MountManager.syncRulesToSystemMirrorsAsync(context)
                    IsoVaultConfigProvider.notifyRuleChanged(context, context.packageName)
                }
            } catch (_: Throwable) {
            } finally {
                try {
                    pendingResult.finish()
                } catch (_: Throwable) {}
            }
        }
    }
}
