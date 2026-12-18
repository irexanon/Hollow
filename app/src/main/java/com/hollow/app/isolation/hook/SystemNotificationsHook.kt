package com.hollow.app.isolation.hook

import android.app.Notification
import android.service.notification.StatusBarNotification
import com.hollow.app.isolation.model.HideScope
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Notification suppression that avoids ForegroundServiceDidNotStartInTimeException on Android 12+:
 *  - Regular notifications are dropped in `enqueueNotificationInternal` when `HideScope.NOTIFICATIONS` applies.
 *  - Foreground-service notifications (`FLAG_FOREGROUND_SERVICE`) are NOT dropped in `enqueueNotificationInternal`;
 *    instead they are hidden at NotificationListeners dispatch (`isVisibleToListener` / `notifyPostedLocked`)
 *    with a self-healing removal-dispatch guard (`notifyRemovedLocked` / `prepareNotifyRemovedLocked`).
 */
internal object SystemNotificationsHook {

    private val removeDispatchState = ThreadLocal.withInitial { LongArray(2) }

    private fun isInRemoveDispatch(): Boolean {
        val st = removeDispatchState.get() ?: return false
        if (st[0] <= 0L) return false
        if (System.nanoTime() - st[1] > 2_000_000_000L) {
            st[0] = 0L
            return false
        }
        return true
    }

    fun install(
        classLoader: ClassLoader,
        rulesProvider: () -> Map<String, IsolationRuleManager.StealthRule>,
        ruleLookup: (Map<String, IsolationRuleManager.StealthRule>, String?, Int) -> IsolationRuleManager.StealthRule?,
        userIdOf: (Any?) -> Int
    ) {
        val nmsCls = XposedHelpers.findClassIfExists(
            "com.android.server.notification.NotificationManagerService",
            classLoader
        ) ?: return

        // 1. enqueueNotificationInternal: drop non-FGS notifications; substName for disguised apps
        try {
            XposedBridge.hookAllMethods(
                nmsCls,
                "enqueueNotificationInternal",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rules = rulesProvider()
                        if (rules.isEmpty()) return
                        val args = param.args
                        val pkg = args.firstOrNull { it is String } as? String ?: return
                        if (pkg == "android" || pkg == IsolationRuleManager.MODULE_PKG) return
                        val notif = args.firstOrNull { it is Notification } as? Notification ?: return
                        val notifIdx = args.indexOfFirst { it === notif }
                        val rawUserId = (args.getOrNull(notifIdx + 1) as? Int) ?: -1
                        val legacyUserId = (args.getOrNull(7) as? Int)?.takeIf { it >= 0 } ?: -1
                        val callingUid = (args.getOrNull(2) as? Int) ?: -1
                        val userId = when {
                            rawUserId >= 0 -> rawUserId
                            legacyUserId >= 0 -> legacyUserId
                            callingUid >= 0 -> callingUid / 100_000
                            else -> 0
                        }
                        val rule = ruleLookup(rules, pkg, userId) ?: return

                        if (rule.shouldHideInScope(HideScope.NOTIFICATIONS)) {
                            // Never drop FGS notifications here (prevents ForegroundServiceDidNotStartInTimeException)
                            if ((notif.flags and Notification.FLAG_FOREGROUND_SERVICE) == 0) {
                                param.result = null
                            }
                            return
                        }

                        if (rule.visibilityMode == LauncherVisibilityMode.DISGUISED && rule.customLabel.isNotBlank()) {
                            try {
                                notif.extras?.putString("android.substName", rule.customLabel)
                            } catch (_: Throwable) {}
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        fun shouldHideSbn(sbn: StatusBarNotification?): Boolean {
            if (sbn == null) return false
            val pkg = sbn.packageName ?: return false
            if (pkg == "android" || pkg == IsolationRuleManager.MODULE_PKG) return false
            val rules = rulesProvider()
            if (rules.isEmpty()) return false
            val userId = userIdOf(sbn.user)
            val rule = ruleLookup(rules, pkg, userId) ?: return false
            return rule.shouldHideInScope(HideScope.NOTIFICATIONS)
        }

        // 2. Listener-layer suppression (hides FGS notifications cleanly from SystemUI & listeners)
        val visCb = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    if (isInRemoveDispatch()) return
                    val sbn = param.args.firstOrNull { it is StatusBarNotification } as? StatusBarNotification ?: return
                    if (shouldHideSbn(sbn)) {
                        param.result = false
                    }
                } catch (_: Throwable) {}
            }
        }
        try {
            XposedBridge.hookAllMethods(nmsCls, "isVisibleToListener", visCb)
        } catch (_: Throwable) {}

        val nlCls = XposedHelpers.findClassIfExists(
            "com.android.server.notification.NotificationManagerService\$NotificationListeners",
            classLoader
        )
        if (nlCls != null) {
            try {
                XposedBridge.hookAllMethods(nlCls, "isVisibleToListener", visCb)
            } catch (_: Throwable) {}

            val removeCb = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val st = removeDispatchState.get() ?: return
                    st[0] = st[0] + 1L
                    st[1] = System.nanoTime()
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    val st = removeDispatchState.get() ?: return
                    if (st[0] > 1L) st[0] = st[0] - 1L else st[0] = 0L
                }
            }
            for (mName in listOf("notifyRemovedLocked", "prepareNotifyRemovedLocked")) {
                try {
                    XposedBridge.hookAllMethods(nlCls, mName, removeCb)
                } catch (_: Throwable) {}
            }

            try {
                XposedBridge.hookAllMethods(
                    nlCls,
                    "notifyPostedLocked",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            try {
                                val rec = param.args.firstOrNull() ?: return
                                val sbn = XposedHelpers.callMethod(rec, "getSbn") as? StatusBarNotification ?: return
                                if (shouldHideSbn(sbn)) {
                                    param.result = null
                                }
                            } catch (_: Throwable) {}
                        }
                    }
                )
            } catch (_: Throwable) {}
        }
    }
}
