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
 * Hollow Xposed framework entry point for LSPosed / Vector. Loaded via assets/xposed_init.
 *
 * Attaches:
 *  - Self-status heartbeat hooks for the Hollow manager app;
 *  - System-wide App Hider, Custom Name/Icon Disguise & Direct SystemUI Trigger hooks;
 *  - Per-App Device Identity, Privacy Shield & V2Ray/Proxy routing hooks.
 */
class StorageIsolationHook : IXposedHookLoadPackage, IXposedHookZygoteInit {

    companion object {
        const val TAG = "IsoVaultHook"
        const val MODULE_PKG = "com.hollow.app"
    }

    @Volatile
    private var xSharedPrefs: XSharedPreferences? = null

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam?) {
        Log.i(TAG, "[Hollow] Zygote initialized on Vector / LSPosed.")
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

        // Self-hook for Manager App to confirm module status (exempted from hiding/spoofing)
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
            try {
                val bridgeCls = "com.hollow.app.isolation.hook.IsoVaultHookBridge"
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
                XposedHelpers.findAndHookMethod(
                    bridgeCls,
                    lpparam.classLoader,
                    "getHookVersion",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            param.result = 3
                        }
                    }
                )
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

        // Attach System-Wide App Hider, Custom Name/Icon Disguise & Direct SystemUI Injection
        try {
            SystemStealthHook.attachForPackage(lpparam, pkg, xSharedPrefs)
        } catch (_: Throwable) {}

        // Strictly block app-level identity hooks from attaching inside system_server,
        // SystemUI, shared UID 1000 sub-packages, or core system packages.
        if (isCoreSystemProcessOrPackage(lpparam, pkg)) {
            return
        }

        val proc = lpparam.processName ?: pkg
        if (!lpparam.isFirstApplication && proc != pkg) {
            return
        }

        // Attach Per-App Device Identity & Privacy Spoofing hooks
        try {
            DeviceIdentitySpoofHook.attachForPackage(lpparam, pkg, xSharedPrefs)
        } catch (_: Throwable) {}
    }
}
