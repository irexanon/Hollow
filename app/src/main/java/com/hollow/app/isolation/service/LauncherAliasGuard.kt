package com.hollow.app.isolation.service

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.UserManager
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.model.SettingsStore

/**
 * Ensures HollowX's MainActivity and configured launcher alias remain consistent across
 * reboots, app updates (MY_PACKAGE_REPLACED), and system package-manager restores.
 * Always keeps MainActivity enabled so LSPosed Manager, dialer secret code, and QS tile work.
 * Respects intentional [LauncherVisibilityMode.HIDDEN] when set by the user.
 */
object LauncherAliasGuard {

    private const val DIRECT_BOOT_PREFS = "hollow_alias_guard_de"
    private const val KEY_VISIBILITY_MODE = "visibility_mode"
    private const val KEY_DISGUISE_PRESET = "disguise_preset"

    private const val MAIN_ACTIVITY = "com.hollow.app.MainActivity"
    private const val LAUNCHER_ALIAS = "com.hollow.app.MainActivityLauncherAlias"

    private val LEGACY_THEME_ALIASES = listOf(
        "com.hollow.app.MainActivityCyberAlias",
        "com.hollow.app.MainActivityCrimsonAlias",
        "com.hollow.app.MainActivityMinimalAlias"
    )

    private val DISGUISE_ALIASES = mapOf(
        DisguiseIconPreset.CALCULATOR to "com.hollow.app.MainActivityCalculatorAlias",
        DisguiseIconPreset.NOTES to "com.hollow.app.MainActivityNotesAlias",
        DisguiseIconPreset.CALENDAR to "com.hollow.app.MainActivityCalendarAlias",
        DisguiseIconPreset.CLOCK to "com.hollow.app.MainActivityClockAlias",
        DisguiseIconPreset.WEATHER to "com.hollow.app.MainActivityWeatherAlias",
        DisguiseIconPreset.SYSTEM_UTILITY to "com.hollow.app.MainActivitySystemAlias"
    )

    private val ALL_LAUNCHER_ALIASES: List<String> =
        listOf(LAUNCHER_ALIAS) + DISGUISE_ALIASES.values

    fun syncDirectBootMirror(
        context: Context,
        visibilityMode: LauncherVisibilityMode,
        iconPreset: DisguiseIconPreset
    ) {
        try {
            val deCtx = context.createDeviceProtectedStorageContext() ?: context
            deCtx.getSharedPreferences(DIRECT_BOOT_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_VISIBILITY_MODE, visibilityMode.name)
                .putString(KEY_DISGUISE_PRESET, iconPreset.name)
                .apply()
        } catch (_: Throwable) {}
    }

    fun applyVisibilityAliases(
        context: Context,
        visibilityMode: LauncherVisibilityMode,
        iconPreset: DisguiseIconPreset
    ) {
        syncDirectBootMirror(context, visibilityMode, iconPreset)
        try {
            val pm = context.packageManager
            val mainComp = ComponentName(context, MAIN_ACTIVITY)
            val launcherAlias = ComponentName(context, LAUNCHER_ALIAS)

            // Always keep MainActivity enabled so LSPosed Manager, Dialer code, and QS tile can launch HollowX.
            setComponentStateIfNeeded(
                pm,
                mainComp,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            )
            LEGACY_THEME_ALIASES.forEach { cls ->
                setComponentStateIfNeeded(
                    pm,
                    ComponentName(context, cls),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                )
            }

            when (visibilityMode) {
                LauncherVisibilityMode.VISIBLE -> {
                    DISGUISE_ALIASES.values.forEach { cls ->
                        setComponentStateIfNeeded(
                            pm,
                            ComponentName(context, cls),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        )
                    }
                    setComponentStateIfNeeded(
                        pm,
                        launcherAlias,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    )
                }

                LauncherVisibilityMode.DISGUISED -> {
                    val useCustomHookIcon = iconPreset == DisguiseIconPreset.CUSTOM_IMAGE ||
                        iconPreset == DisguiseIconPreset.CLONED_APP ||
                        iconPreset == DisguiseIconPreset.DEFAULT
                    if (useCustomHookIcon) {
                        setComponentStateIfNeeded(
                            pm,
                            launcherAlias,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        )
                        DISGUISE_ALIASES.values.forEach { cls ->
                            setComponentStateIfNeeded(
                                pm,
                                ComponentName(context, cls),
                                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                            )
                        }
                    } else {
                        setComponentStateIfNeeded(
                            pm,
                            launcherAlias,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        )
                        val activeCls = DISGUISE_ALIASES[iconPreset]
                            ?: DISGUISE_ALIASES[DisguiseIconPreset.CALCULATOR]!!
                        DISGUISE_ALIASES.values.forEach { cls ->
                            setComponentStateIfNeeded(
                                pm,
                                ComponentName(context, cls),
                                if (cls == activeCls) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                            )
                        }
                    }
                }

                LauncherVisibilityMode.HIDDEN -> {
                    ALL_LAUNCHER_ALIASES.forEach { cls ->
                        setComponentStateIfNeeded(
                            pm,
                            ComponentName(context, cls),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                        )
                    }
                }
            }
        } catch (_: Throwable) {}
    }

    /**
     * Checks that `.MainActivity` is enabled and, whenever visibility is not HIDDEN,
     * guarantees at least the expected launcher alias is active.
     */
    fun ensureVisibleAliasIfNeeded(context: Context) {
        try {
            val pm = context.packageManager
            setComponentStateIfNeeded(
                pm,
                ComponentName(context, MAIN_ACTIVITY),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            )

            val (mode, preset) = readConfiguredVisibility(context)
            if (mode == LauncherVisibilityMode.HIDDEN) return

            val anyAliasActive = ALL_LAUNCHER_ALIASES.any { cls ->
                val state = try {
                    pm.getComponentEnabledSetting(ComponentName(context, cls))
                } catch (_: Throwable) {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                }
                state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && cls == LAUNCHER_ALIAS)
            }
            if (!anyAliasActive) {
                applyVisibilityAliases(context, mode, preset)
            }
        } catch (_: Throwable) {}
    }

    private fun readConfiguredVisibility(context: Context): Pair<LauncherVisibilityMode, DisguiseIconPreset> {
        val um = context.getSystemService(UserManager::class.java)
        val unlocked = um?.isUserUnlocked != false
        if (unlocked) {
            try {
                val settings = SettingsStore.load(context)
                syncDirectBootMirror(context, settings.hollowVisibilityMode, settings.hollowIconPreset)
                return settings.hollowVisibilityMode to settings.hollowIconPreset
            } catch (_: Throwable) {}
        }
        return try {
            val deCtx = context.createDeviceProtectedStorageContext() ?: context
            val prefs = deCtx.getSharedPreferences(DIRECT_BOOT_PREFS, Context.MODE_PRIVATE)
            val mode = prefs.getString(KEY_VISIBILITY_MODE, null)?.let {
                runCatching { LauncherVisibilityMode.valueOf(it) }.getOrNull()
            } ?: LauncherVisibilityMode.VISIBLE
            val preset = prefs.getString(KEY_DISGUISE_PRESET, null)?.let {
                runCatching { DisguiseIconPreset.valueOf(it) }.getOrNull()
            } ?: DisguiseIconPreset.CALCULATOR
            mode to preset
        } catch (_: Throwable) {
            LauncherVisibilityMode.VISIBLE to DisguiseIconPreset.CALCULATOR
        }
    }

    private fun setComponentStateIfNeeded(
        pm: PackageManager,
        comp: ComponentName,
        desiredState: Int
    ) {
        try {
            if (pm.getComponentEnabledSetting(comp) != desiredState) {
                pm.setComponentEnabledSetting(comp, desiredState, PackageManager.DONT_KILL_APP)
            }
        } catch (_: Throwable) {}
    }
}
