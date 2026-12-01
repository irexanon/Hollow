package com.hollow.app.isolation.hook

import android.util.Log
import com.hollow.app.isolation.model.IsolationRuleManager
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Hollow Core Xposed & LSPosed framework entry point.
 * Loaded via assets/xposed_init.
 *
 * Architecture:
 *  1. Self-status heartbeat hooks for the Hollow manager app.
 *  2. System-wide App Hider, Work Badge Suppressor, Custom Disguise & SystemUI Trigger hooks (system_server & UI).
 *  3. Per-App Device Identity & Privacy Shield with AIRTIGHT ZERO-HOOK EARLY EXIT:
 *     If an app is NOT configured or has no active features enabled in Hollow,
 *     it is 100% untouched—ZERO hooks attached!
 */
class HollowLsposedEntry : IXposedHookLoadPackage, IXposedHookZygoteInit {

    companion object {
        const val TAG = "HollowHook"
        const val MODULE_PKG = "com.hollow.app"
    }

    @Volatile
    private var xSharedPrefs: XSharedPreferences? = null

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam?) {
        // Do NOT construct XSharedPreferences in initZygote: during early boot / FBE before
        // storage unlocks, a pre-created instance can bind to an unreadable path and block
        // lazy recovery in hooked processes. Each process opens XSharedPreferences lazily.
        Log.i(TAG, "[Hollow] Zygote initialized on LSPosed / Vector.")
    }

    private fun isCoreSystemProcessOrPackage(
        lpparam: XC_LoadPackage.LoadPackageParam,
        pkg: String
    ): Boolean {
        val proc = lpparam.processName ?: pkg
        val uid = android.os.Process.myUid()
        val appId = uid % 100_000

        if (appId < android.os.Process.FIRST_APPLICATION_UID || appId == android.os.Process.SYSTEM_UID) {
            return true
        }
        if (pkg == "android" || pkg == "system" || proc == "android" || proc == "system" || proc == "system_server") {
            return true
        }
        if (pkg.startsWith("com.android.systemui") || proc.startsWith("com.android.systemui")) {
            return true
        }
        if (pkg.startsWith("com.android.providers.") ||
            pkg.startsWith("com.android.server.") ||
            pkg.startsWith("com.android.internal.") ||
            pkg.startsWith("com.android.location.") ||
            pkg == "com.android.settings" ||
            pkg == "com.android.vending" ||
            pkg.contains("permissioncontroller") ||
            pkg == "com.android.phone" ||
            pkg == "com.android.nfc" ||
            pkg == "com.android.bluetooth" ||
            pkg == "com.android.shell" ||
            pkg == "com.android.inputdevices" ||
            pkg == "com.android.keychain" ||
            pkg.contains("documentsui") ||
            pkg == "com.android.externalstorage" ||
            pkg == "com.google.android.providers.media.module"
        ) {
            return true
        }
        return false
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName ?: return

        // 1. Self-hook for Manager App to confirm module status (exempted from hiding/spoofing)
        if (pkg == MODULE_PKG || pkg == IsolationRuleManager.MODULE_PKG) {
            for (cls in listOf("com.hollow.app.MainActivity\$Companion", "com.hollow.app.MainActivity")) {
                try {
                    XposedHelpers.findAndHookMethod(
                        cls,
                        lpparam.classLoader,
                        "isLsposedModuleActiveReal",
                        object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                param.result = true
                            }
                        }
                    )
                } catch (_: Throwable) {}
            }
            val bridgeCls = "com.hollow.app.isolation.hook.IsoVaultHookBridge"
            try {
                XposedHelpers.findAndHookMethod(
                    bridgeCls,
                    lpparam.classLoader,
                    "isHookActive",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = true
                        }
                    }
                )
            } catch (_: Throwable) {}
            try {
                XposedHelpers.findAndHookMethod(
                    bridgeCls,
                    lpparam.classLoader,
                    "getHookVersion",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = IsoVaultHookBridge.HOOK_SPEC_VERSION
                        }
                    }
                )
            } catch (_: Throwable) {}
            try {
                XposedHelpers.findAndHookMethod(
                    bridgeCls,
                    lpparam.classLoader,
                    "getHeartbeatTimestamp",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = System.currentTimeMillis()
                        }
                    }
                )
            } catch (_: Throwable) {}
            return
        }

        // 2. Attach System-Wide App Hider, Work Profile Badge Suppressor & Custom Disguise
        try {
            SystemStealthHook.attachForPackage(lpparam, pkg, xSharedPrefs)
        } catch (_: Throwable) {}

        // Strictly block app-level identity hooks from attaching inside system_server,
        // SystemUI, Home Launchers, shared UID 1000 sub-packages, or core system packages.
        if (isCoreSystemProcessOrPackage(lpparam, pkg) || SystemStealthHook.isLauncherPackage(pkg)) {
            return
        }

        val proc = lpparam.processName ?: pkg
        if (!lpparam.isFirstApplication && proc != pkg) {
            return
        }

        // 3. ZERO-HOOK EARLY EXIT GUARD FOR THIRD-PARTY APPS:
        // Before attaching ANY hooks inside apps (NagramX, AyuGram, Snap, Chrome, etc.),
        // check if this app has ANY active features enabled in Hollow.
        // If NOT enabled, DO NOT TOUCH IT! Return immediately.
        val rule = DeviceIdentitySpoofHook.getRuleForPackage(pkg, xSharedPrefs)
        if (rule == null || !rule.hasAnyActiveFeature()) {
            return
        }

        // 4. Attach Per-App Device Identity & Privacy Spoofing hooks ONLY for active apps
        try {
            DeviceIdentitySpoofHook.attachForPackage(lpparam, pkg, xSharedPrefs)
        } catch (_: Throwable) {}
    }
}
