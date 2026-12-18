package com.hollow.app.isolation.hook

import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.os.Binder
import android.os.Bundle
import android.os.Parcel
import android.os.Process
import android.os.UserHandle
import com.hollow.app.isolation.model.HideScope
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Modular system_server hooks covering HFW's additional system surfaces:
 *  - HideScope.SEARCH: IPackageManagerBase / IPackageManagerImpl / PMS app-list filtering for search callers
 *  - HideScope.SUGGESTIONS: LauncherAppsImpl.shouldHideFromSuggestions
 *  - HideScope.SHORTCUTS: LauncherAppsImpl.getShortcuts / getShortcutIntent / startShortcut & ShortcutService.getShortcuts
 *  - HideScope.SHORTCUT_CONFIGS: LauncherAppsImpl.getShortcutConfigActivities / getShortcutConfigActivityIntent
 *  - HideScope.SHARE_TARGETS: ShortcutService.getShareTargets
 *  - HideScope.WIDGETS: AppWidgetServiceImpl.getInstalledProvidersForProfile
 *  - LauncherAppsImpl.isPackageEnabled / isActivityEnabled / getActivityLaunchIntent
 *  - PackageInfoUtils / ComputerEngine.generatePackageInfo / PackageParser Parcel-safe copy & lastUpdateTime cache-busting
 */
internal object SystemSurfacesHook {

    private val INT = Int::class.javaPrimitiveType!!
    private val LONG = Long::class.javaPrimitiveType!!
    private val listFilterGate = HookFailureGate(maxFailures = 5)

    private val isRewritingPackageInfo = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    fun install(
        classLoader: ClassLoader,
        rulesProvider: () -> Map<String, IsolationRuleManager.StealthRule>,
        ruleLookup: (Map<String, IsolationRuleManager.StealthRule>, String?, Int) -> IsolationRuleManager.StealthRule?,
        isProtectedPkg: (String?) -> Boolean,
        isSelfUid: (Int) -> Boolean,
        isLauncherUid: (Int) -> Boolean,
        contextProvider: (Any?) -> Context?,
        userIdOf: (Any?) -> Int
    ) {
        installSearchAppListHooks(classLoader, rulesProvider, ruleLookup, isProtectedPkg, isSelfUid, contextProvider)
        installLauncherAppsSurfaces(classLoader, rulesProvider, ruleLookup, isProtectedPkg, isSelfUid, userIdOf)
        installShortcutServiceHooks(classLoader, rulesProvider, ruleLookup, isProtectedPkg, isSelfUid, userIdOf)
        installAppWidgetHooks(classLoader, rulesProvider, ruleLookup, isProtectedPkg, isSelfUid, userIdOf)
        installPackageInfoCacheBustAndNameHooks(classLoader, rulesProvider, ruleLookup, isProtectedPkg, isSelfUid, isLauncherUid)
    }

    private fun installSearchAppListHooks(
        classLoader: ClassLoader,
        rulesProvider: () -> Map<String, IsolationRuleManager.StealthRule>,
        ruleLookup: (Map<String, IsolationRuleManager.StealthRule>, String?, Int) -> IsolationRuleManager.StealthRule?,
        isProtectedPkg: (String?) -> Boolean,
        isSelfUid: (Int) -> Boolean,
        contextProvider: (Any?) -> Context?
    ) {
        val targetClasses = listOf(
            "com.android.server.pm.IPackageManagerBase",
            "com.android.server.pm.PackageManagerService\$IPackageManagerImpl",
            "com.android.server.pm.PackageManagerService"
        ).mapNotNull { XposedHelpers.findClassIfExists(it, classLoader) }

        fun isBinderListMethod(m: Method, name: String): Boolean {
            if (m.name != name || m.isSynthetic || m.isBridge) return false
            if (Modifier.isAbstract(m.modifiers) || Modifier.isStatic(m.modifiers)) return false
            val t = m.parameterTypes
            if (t.size != 2 || (t[0] != INT && t[0] != LONG) || t[1] != INT) return false
            return m.returnType.name == "android.content.pm.ParceledListSlice" ||
                List::class.java.isAssignableFrom(m.returnType)
        }

        val callback = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (listFilterGate.tripped) return
                try {
                    val result = param.result ?: return
                    val callingUid = Binder.getCallingUid()
                    if (callingUid % 100_000 < Process.FIRST_APPLICATION_UID) return
                    if (isSelfUid(callingUid)) return
                    val ctx = contextProvider(param.thisObject)
                    if (!SearchCallersMatcher.isSearchCaller(callingUid, ctx)) return

                    val rules = rulesProvider()
                    if (rules.isEmpty()) return

                    val raw = SlicesHelper.list(result) ?: return
                    if (raw.isEmpty()) return
                    val queryUserId = (param.args.getOrNull(1) as? Int)?.takeIf { it >= 0 } ?: (callingUid / 100_000)

                    var kept: ArrayList<Any>? = null
                    for (i in raw.indices) {
                        val item = raw[i] ?: continue
                        val pkg = when (item) {
                            is ApplicationInfo -> item.packageName
                            is PackageInfo -> item.packageName
                            else -> null
                        }
                        val itemUserId = when (item) {
                            is ApplicationInfo -> if (item.uid > 0) item.uid / 100_000 else queryUserId
                            is PackageInfo -> item.applicationInfo?.uid?.let { if (it > 0) it / 100_000 else queryUserId } ?: queryUserId
                            else -> queryUserId
                        }
                        val hidden = pkg != null &&
                            !isProtectedPkg(pkg) &&
                            ruleLookup(rules, pkg, itemUserId)?.shouldHideInScope(HideScope.SEARCH) == true
                        if (hidden) {
                            if (kept == null) {
                                kept = ArrayList<Any>(raw.size).apply {
                                    for (j in 0 until i) raw[j]?.let(::add)
                                }
                            }
                        } else {
                            kept?.add(item)
                        }
                    }
                    if (kept != null) {
                        param.result = SlicesHelper.rebuild(result, kept)
                    }
                    listFilterGate.succeeded()
                } catch (_: Throwable) {
                    listFilterGate.failed()
                }
            }
        }

        for (methodName in listOf("getInstalledApplications", "getInstalledPackages")) {
            for (cls in targetClasses) {
                val m = cls.declaredMethods.firstOrNull { isBinderListMethod(it, methodName) } ?: continue
                try {
                    XposedBridge.hookMethod(m, callback)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun installLauncherAppsSurfaces(
        classLoader: ClassLoader,
        rulesProvider: () -> Map<String, IsolationRuleManager.StealthRule>,
        ruleLookup: (Map<String, IsolationRuleManager.StealthRule>, String?, Int) -> IsolationRuleManager.StealthRule?,
        isProtectedPkg: (String?) -> Boolean,
        isSelfUid: (Int) -> Boolean,
        userIdOf: (Any?) -> Int
    ) {
        val implCls = XposedHelpers.findClassIfExists(
            "com.android.server.pm.LauncherAppsService\$LauncherAppsImpl",
            classLoader
        ) ?: return

        fun filterSlice(param: XC_MethodHook.MethodHookParam, userId: Int, fallbackPkg: String? = null, scope: Int) {
            val rules = rulesProvider()
            if (rules.isEmpty()) return
            if (isSelfUid(Binder.getCallingUid())) return
            val slice = param.result ?: return
            val raw = SlicesHelper.list(slice) ?: return
            if (raw.isEmpty()) return

            var kept: ArrayList<Any>? = null
            for (i in raw.indices) {
                val item = raw[i] ?: continue
                val ai = SlicesHelper.activityInfo(item)
                val pkg = ai?.packageName
                    ?: (item as? ShortcutInfo)?.`package`
                    ?: fallbackPkg
                    ?: runCatching { (XposedHelpers.callMethod(item, "getTargetComponent") as? ComponentName)?.packageName }.getOrNull()
                val itemUid = ai?.applicationInfo?.uid ?: -1
                val shortcutUser = (item as? ShortcutInfo)?.userHandle
                val resolvedUser = if (shortcutUser != null) userIdOf(shortcutUser)
                else if (itemUid > 0) itemUid / 100_000
                else userId
                val hidden = !pkg.isNullOrEmpty() &&
                    !isProtectedPkg(pkg) &&
                    ruleLookup(rules, pkg, resolvedUser)?.shouldHideInScope(scope) == true
                if (hidden) {
                    if (kept == null) {
                        kept = ArrayList<Any>(raw.size).apply {
                            for (j in 0 until i) raw[j]?.let(::add)
                        }
                    }
                } else {
                    kept?.add(item)
                }
            }
            if (kept != null) {
                param.result = SlicesHelper.rebuild(slice, kept)
            }
        }

        // shouldHideFromSuggestions(String packageName, UserHandle user)
        try {
            XposedHelpers.findAndHookMethod(
                implCls,
                "shouldHideFromSuggestions",
                String::class.java,
                UserHandle::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            if (param.result == true) return
                            if (isSelfUid(Binder.getCallingUid())) return
                            val pkg = param.args.getOrNull(0) as? String ?: return
                            if (isProtectedPkg(pkg) || pkg == IsolationRuleManager.MODULE_PKG) return
                            val userId = userIdOf(param.args.getOrNull(1))
                            val rule = ruleLookup(rulesProvider(), pkg, userId) ?: return
                            if (rule.shouldHideInScope(HideScope.SUGGESTIONS)) {
                                param.result = true
                            }
                        } catch (_: Throwable) {}
                    }
                }
            )
        } catch (_: Throwable) {}

        // getShortcuts (wrapper & legacy)
        val shortcutsCb = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val user = param.args.lastOrNull { it is UserHandle }
                    filterSlice(param, userIdOf(user), scope = HideScope.SHORTCUTS)
                } catch (_: Throwable) {}
            }
        }
        val wrapperCls = XposedHelpers.findClassIfExists("android.content.pm.ShortcutQueryWrapper", classLoader)
        if (wrapperCls != null) {
            try {
                XposedHelpers.findAndHookMethod(
                    implCls,
                    "getShortcuts",
                    String::class.java,
                    wrapperCls,
                    UserHandle::class.java,
                    shortcutsCb
                )
            } catch (_: Throwable) {}
        }
        try {
            XposedHelpers.findAndHookMethod(
                implCls,
                "getShortcuts",
                String::class.java,
                LONG,
                String::class.java,
                java.util.List::class.java,
                ComponentName::class.java,
                INT,
                UserHandle::class.java,
                shortcutsCb
            )
        } catch (_: Throwable) {}

        // getShortcutConfigActivities
        try {
            XposedHelpers.findAndHookMethod(
                implCls,
                "getShortcutConfigActivities",
                String::class.java,
                String::class.java,
                UserHandle::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val userId = userIdOf(param.args.getOrNull(2))
                            val pkgArg = param.args.getOrNull(1) as? String
                            filterSlice(param, userId, fallbackPkg = pkgArg, scope = HideScope.SHORTCUT_CONFIGS)
                        } catch (_: Throwable) {}
                    }
                }
            )
        } catch (_: Throwable) {}

        fun hookGuard(
            methodName: String,
            vararg types: Class<*>,
            pkgExtractor: (XC_MethodHook.MethodHookParam) -> String?,
            userIdExtractor: (XC_MethodHook.MethodHookParam) -> Int,
            scope: Int,
            runBefore: Boolean = false,
            replacementValue: Any?
        ) {
            try {
                XposedHelpers.findAndHookMethod(
                    implCls,
                    methodName,
                    *types,
                    object : XC_MethodHook() {
                        private fun check(param: MethodHookParam) {
                            if (isSelfUid(Binder.getCallingUid())) return
                            val pkg = pkgExtractor(param) ?: return
                            if (isProtectedPkg(pkg) || pkg == IsolationRuleManager.MODULE_PKG) return
                            val userId = userIdExtractor(param)
                            val rule = ruleLookup(rulesProvider(), pkg, userId) ?: return
                            if (rule.shouldHideInScope(scope)) {
                                param.result = replacementValue
                            }
                        }

                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (runBefore) check(param)
                        }

                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (!runBefore) check(param)
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        hookGuard(
            "isPackageEnabled",
            String::class.java, String::class.java, UserHandle::class.java,
            pkgExtractor = { it.args.getOrNull(1) as? String },
            userIdExtractor = { userIdOf(it.args.getOrNull(2)) },
            scope = HideScope.LAUNCHER,
            replacementValue = false
        )
        hookGuard(
            "isActivityEnabled",
            String::class.java, ComponentName::class.java, UserHandle::class.java,
            pkgExtractor = { (it.args.getOrNull(1) as? ComponentName)?.packageName },
            userIdExtractor = { userIdOf(it.args.getOrNull(2)) },
            scope = HideScope.LAUNCHER,
            replacementValue = false
        )
        hookGuard(
            "getActivityLaunchIntent",
            String::class.java, ComponentName::class.java, UserHandle::class.java,
            pkgExtractor = { (it.args.getOrNull(1) as? ComponentName)?.packageName },
            userIdExtractor = { userIdOf(it.args.getOrNull(2)) },
            scope = HideScope.LAUNCHER,
            replacementValue = null
        )
        hookGuard(
            "getShortcutConfigActivityIntent",
            String::class.java, ComponentName::class.java, UserHandle::class.java,
            pkgExtractor = { (it.args.getOrNull(1) as? ComponentName)?.packageName },
            userIdExtractor = { userIdOf(it.args.getOrNull(2)) },
            scope = HideScope.SHORTCUT_CONFIGS,
            replacementValue = null
        )
        hookGuard(
            "getShortcutIntent",
            String::class.java, String::class.java, String::class.java, Bundle::class.java, UserHandle::class.java,
            pkgExtractor = { it.args.getOrNull(1) as? String },
            userIdExtractor = { userIdOf(it.args.getOrNull(4)) },
            scope = HideScope.SHORTCUTS,
            replacementValue = null
        )
        hookGuard(
            "startShortcut",
            String::class.java, String::class.java, String::class.java, String::class.java, Rect::class.java, Bundle::class.java, INT,
            pkgExtractor = { it.args.getOrNull(1) as? String },
            userIdExtractor = { (it.args.getOrNull(6) as? Int) ?: 0 },
            scope = HideScope.SHORTCUTS,
            runBefore = true,
            replacementValue = false
        )
    }

    private fun installShortcutServiceHooks(
        classLoader: ClassLoader,
        rulesProvider: () -> Map<String, IsolationRuleManager.StealthRule>,
        ruleLookup: (Map<String, IsolationRuleManager.StealthRule>, String?, Int) -> IsolationRuleManager.StealthRule?,
        isProtectedPkg: (String?) -> Boolean,
        isSelfUid: (Int) -> Boolean,
        userIdOf: (Any?) -> Int
    ) {
        val ssCls = XposedHelpers.findClassIfExists("com.android.server.pm.ShortcutService", classLoader) ?: return

        fun shortcutCb(scope: Int) = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    if (isSelfUid(Binder.getCallingUid())) return
                    val rules = rulesProvider()
                    if (rules.isEmpty()) return
                    val slice = param.result ?: return
                    val raw = SlicesHelper.list(slice) ?: return
                    if (raw.isEmpty()) return
                    val userId = (param.args.lastOrNull() as? Int) ?: return

                    var kept: ArrayList<Any>? = null
                    for (i in raw.indices) {
                        val item = raw[i] ?: continue
                        val ai = SlicesHelper.activityInfo(item)
                        val pkg = ai?.packageName
                            ?: (item as? ShortcutInfo)?.`package`
                            ?: runCatching { (XposedHelpers.callMethod(item, "getTargetComponent") as? ComponentName)?.packageName }.getOrNull()
                        val shortcutUser = (item as? ShortcutInfo)?.userHandle
                        val resolvedUser = if (shortcutUser != null) userIdOf(shortcutUser) else userId
                        val hidden = !pkg.isNullOrEmpty() &&
                            !isProtectedPkg(pkg) &&
                            ruleLookup(rules, pkg, resolvedUser)?.shouldHideInScope(scope) == true
                        if (hidden) {
                            if (kept == null) {
                                kept = ArrayList<Any>(raw.size).apply {
                                    for (j in 0 until i) raw[j]?.let(::add)
                                }
                            }
                        } else {
                            kept?.add(item)
                        }
                    }
                    if (kept != null) {
                        param.result = SlicesHelper.rebuild(slice, kept)
                    }
                } catch (_: Throwable) {}
            }
        }

        try {
            XposedHelpers.findAndHookMethod(
                ssCls,
                "getShortcuts",
                String::class.java,
                INT,
                INT,
                shortcutCb(HideScope.SHORTCUTS)
            )
        } catch (_: Throwable) {}
        try {
            XposedHelpers.findAndHookMethod(
                ssCls,
                "getShareTargets",
                String::class.java,
                IntentFilter::class.java,
                INT,
                shortcutCb(HideScope.SHARE_TARGETS)
            )
        } catch (_: Throwable) {}
    }

    private fun installAppWidgetHooks(
        classLoader: ClassLoader,
        rulesProvider: () -> Map<String, IsolationRuleManager.StealthRule>,
        ruleLookup: (Map<String, IsolationRuleManager.StealthRule>, String?, Int) -> IsolationRuleManager.StealthRule?,
        isProtectedPkg: (String?) -> Boolean,
        isSelfUid: (Int) -> Boolean,
        userIdOf: (Any?) -> Int
    ) {
        val awsCls = XposedHelpers.findClassIfExists(
            "com.android.server.appwidget.AppWidgetServiceImpl",
            classLoader
        ) ?: return

        try {
            XposedHelpers.findAndHookMethod(
                awsCls,
                "getInstalledProvidersForProfile",
                INT,
                INT,
                String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            if (isSelfUid(Binder.getCallingUid())) return
                            val rules = rulesProvider()
                            if (rules.isEmpty()) return
                            val slice = param.result ?: return
                            val raw = SlicesHelper.list(slice) ?: return
                            if (raw.isEmpty()) return
                            val profileId = (param.args.getOrNull(1) as? Int) ?: 0

                            var kept: ArrayList<Any>? = null
                            for (i in raw.indices) {
                                val item = raw[i] ?: continue
                                val info = item as? AppWidgetProviderInfo
                                val pkg = info?.provider?.packageName
                                val itemUserId = info?.profile?.let(userIdOf) ?: profileId
                                val hidden = pkg != null &&
                                    !isProtectedPkg(pkg) &&
                                    ruleLookup(rules, pkg, itemUserId)?.shouldHideInScope(HideScope.WIDGETS) == true
                                if (hidden) {
                                    if (kept == null) {
                                        kept = ArrayList<Any>(raw.size).apply {
                                            for (j in 0 until i) raw[j]?.let(::add)
                                        }
                                    }
                                } else {
                                    kept?.add(item)
                                }
                            }
                            if (kept != null) {
                                param.result = SlicesHelper.rebuild(slice, kept)
                            }
                        } catch (_: Throwable) {}
                    }
                }
            )
        } catch (_: Throwable) {}
    }

    /**
     * Raises `PackageInfo.lastUpdateTime` for launcher callers when icons/names change so launcher caches
     * invalidate cleanly, and returns copied `PackageInfo` / `ApplicationInfo` / `ActivityInfo` for disguised labels.
     */
    private fun installPackageInfoCacheBustAndNameHooks(
        classLoader: ClassLoader,
        rulesProvider: () -> Map<String, IsolationRuleManager.StealthRule>,
        ruleLookup: (Map<String, IsolationRuleManager.StealthRule>, String?, Int) -> IsolationRuleManager.StealthRule?,
        isProtectedPkg: (String?) -> Boolean,
        isSelfUid: (Int) -> Boolean,
        isLauncherUid: (Int) -> Boolean
    ) {
        fun rewriteLabelForCaller(pkg: String?, userId: Int): String? {
            if (pkg.isNullOrBlank() || isProtectedPkg(pkg)) return null
            val callingUid = Binder.getCallingUid()
            if (isSelfUid(callingUid)) return null
            val rule = ruleLookup(rulesProvider(), pkg, userId) ?: return null
            if (rule.visibilityMode != LauncherVisibilityMode.DISGUISED || rule.customLabel.isBlank()) return null
            return rule.customLabel
        }

        fun rewriteApp(ai: ApplicationInfo): ApplicationInfo {
            val label = rewriteLabelForCaller(ai.packageName, if (ai.uid > 0) ai.uid / 100_000 else 0) ?: return ai
            return ApplicationInfo(ai).apply {
                nonLocalizedLabel = label
            }
        }

        fun rewriteActivity(ai: ActivityInfo): ActivityInfo {
            val userId = ai.applicationInfo?.uid?.let { if (it > 0) it / 100_000 else 0 } ?: 0
            val label = rewriteLabelForCaller(ai.packageName, userId) ?: return ai
            val labelApplies = ai.labelRes == 0 || ai.labelRes == ai.applicationInfo?.labelRes
            if (!labelApplies) return ai
            return ActivityInfo(ai).apply {
                nonLocalizedLabel = label
            }
        }

        fun rewritePackage(pi: PackageInfo): PackageInfo {
            val pkg = pi.packageName ?: return pi
            if (isProtectedPkg(pkg)) return pi
            val callingUid = Binder.getCallingUid()
            if (isSelfUid(callingUid)) return pi
            val userId = pi.applicationInfo?.uid?.let { if (it > 0) it / 100_000 else 0 } ?: 0
            val rule = ruleLookup(rulesProvider(), pkg, userId) ?: return pi
            val changedAt = rule.changedAt
            val needsTime = changedAt > pi.lastUpdateTime && isLauncherUid(callingUid)
            val rewrittenAi = pi.applicationInfo?.let(::rewriteApp)
            if (!needsTime && (rewrittenAi == null || rewrittenAi === pi.applicationInfo)) return pi

            val parcel = Parcel.obtain()
            return try {
                pi.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                PackageInfo.CREATOR.createFromParcel(parcel).also { copy ->
                    if (needsTime) copy.lastUpdateTime = changedAt
                    if (rewrittenAi != null) copy.applicationInfo = rewrittenAi
                }
            } catch (_: Throwable) {
                pi
            } finally {
                parcel.recycle()
            }
        }

        val appCb = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (isRewritingPackageInfo.get() == true) return
                isRewritingPackageInfo.set(true)
                try {
                    val res = param.result as? ApplicationInfo ?: return
                    val copy = rewriteApp(res)
                    if (copy !== res) param.result = copy
                } catch (_: Throwable) {
                } finally {
                    isRewritingPackageInfo.set(false)
                }
            }
        }
        val actCb = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (isRewritingPackageInfo.get() == true) return
                isRewritingPackageInfo.set(true)
                try {
                    val res = param.result as? ActivityInfo ?: return
                    val copy = rewriteActivity(res)
                    if (copy !== res) param.result = copy
                } catch (_: Throwable) {
                } finally {
                    isRewritingPackageInfo.set(false)
                }
            }
        }
        val pkgCb = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (isRewritingPackageInfo.get() == true) return
                isRewritingPackageInfo.set(true)
                try {
                    val res = param.result as? PackageInfo ?: return
                    val copy = rewritePackage(res)
                    if (copy !== res) param.result = copy
                } catch (_: Throwable) {
                } finally {
                    isRewritingPackageInfo.set(false)
                }
            }
        }

        for (clsName in listOf("com.android.server.pm.parsing.PackageInfoUtils", "android.content.pm.PackageParser")) {
            val cls = XposedHelpers.findClassIfExists(clsName, classLoader) ?: continue
            var hooked = 0
            var pkgHooked = 0
            for (m in cls.declaredMethods) {
                if (Modifier.isAbstract(m.modifiers) || m.isSynthetic || m.isBridge) continue
                val cb = when (m.returnType) {
                    ApplicationInfo::class.java -> appCb
                    ActivityInfo::class.java -> actCb
                    PackageInfo::class.java -> {
                        pkgHooked++
                        pkgCb
                    }
                    else -> continue
                }
                try {
                    XposedBridge.hookMethod(m, cb)
                    hooked++
                } catch (_: Throwable) {}
            }
            if (pkgHooked == 0 && clsName.endsWith("PackageInfoUtils")) {
                val ce = XposedHelpers.findClassIfExists("com.android.server.pm.ComputerEngine", classLoader)
                if (ce != null) {
                    for (m in ce.declaredMethods) {
                        if (Modifier.isAbstract(m.modifiers) || m.isSynthetic || m.isBridge) continue
                        if (m.name == "generatePackageInfo" && m.returnType == PackageInfo::class.java) {
                            try {
                                XposedBridge.hookMethod(m, pkgCb)
                                hooked++
                            } catch (_: Throwable) {}
                        }
                    }
                }
            }
            if (hooked > 0) break
        }
    }
}
