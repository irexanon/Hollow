package com.hollow.app.isolation.hook

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.AndroidAppHelper
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.content.pm.PackageItemInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Process
import android.os.UserManager
import android.util.Base64
import android.view.View
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lock-free, non-blocking System-wide App Hider, Custom Name/Icon Disguise, Play Store Hider,
 * System Settings App Management Spoofer, and SystemUI Stealth Trigger.
 */
object SystemStealthHook {

    private const val MODULE_PKG = IsolationRuleManager.MODULE_PKG
    private const val PLAY_STORE_PKG = "com.android.vending"
    private const val SETTINGS_PKG = "com.android.settings"
    private const val PROVIDER_URI = "content://$MODULE_PKG.provider"
    const val CATEGORY_LAUNCH_HOLLOW = "$MODULE_PKG.LAUNCH_HOLLOW"

    @Volatile
    private var cachedStealthMap: Map<String, IsolationRuleManager.StealthRule> = emptyMap()

    @Volatile
    private var cachedSystemUiTrigger: Boolean = true

    @Volatile
    private var cachedHideWorkProfileTab: Boolean = false

    @Volatile
    private var cachedRemoveWorkBadge: Boolean = true

    @Volatile
    private var cachedRemoveClonedBadge: Boolean = true

    @Volatile
    private var cachedWorkUserIds: Set<Int> = emptySet()

    @Volatile
    private var cachedClonedUserIds: Set<Int> = emptySet()

    private fun lookupRule(
        rules: Map<String, IsolationRuleManager.StealthRule>,
        pkg: String?,
        userId: Int
    ): IsolationRuleManager.StealthRule? {
        if (pkg.isNullOrBlank()) return null
        return rules[IsolationRuleManager.instanceKey(pkg, userId)]
    }

    private fun extractUserId(user: Any?): Int {
        if (user == null) return 0
        if (user is android.os.UserHandle) {
            return try {
                (XposedHelpers.callMethod(user, "getIdentifier") as? Number)?.toInt() ?: user.hashCode()
            } catch (_: Throwable) {
                user.hashCode()
            }
        }
        if (user is Number) return user.toInt()
        return 0
    }

    private fun isWorkProfileUser(userId: Int, context: Context? = null): Boolean {
        if (userId <= 0) return false
        if (cachedWorkUserIds.contains(userId)) return true
        if (cachedClonedUserIds.contains(userId)) return false
        if (context != null) {
            try {
                val um = context.getSystemService(Context.USER_SERVICE) as? UserManager
                if (um != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    val isManaged = XposedHelpers.callMethod(um, "isManagedProfile", userId) as? Boolean
                    if (isManaged == true) return true
                }
            } catch (_: Throwable) {}
        }
        return userId in 10..899
    }

    private fun isClonedProfileUser(userId: Int, context: Context? = null): Boolean {
        if (userId <= 0) return false
        if (cachedClonedUserIds.contains(userId)) return true
        if (cachedWorkUserIds.contains(userId)) return false
        if (context != null) {
            try {
                val um = context.getSystemService(Context.USER_SERVICE) as? UserManager
                if (um != null) {
                    if (android.os.Build.VERSION.SDK_INT >= 34) {
                        val isClone = try { XposedHelpers.callMethod(um, "isCloneProfile", userId) as? Boolean } catch (_: Throwable) { null }
                        if (isClone == true) return true
                    }
                    val isManaged = try { XposedHelpers.callMethod(um, "isManagedProfile", userId) as? Boolean } catch (_: Throwable) { null }
                    if (isManaged == false) return true
                }
            } catch (_: Throwable) {}
        }
        return userId >= 900
    }

    @Volatile
    private var lastStealthFetchMs: Long = 0L

    @Volatile
    private var fallbackXSharedPrefs: XSharedPreferences? = null

    @Volatile
    private var sysMirrorXPrefs: XSharedPreferences? = null

    @Volatile
    private var tmpMirrorXPrefs: XSharedPreferences? = null

    @Volatile
    private var cachedHollowAppId: Int = -1

    @Volatile
    private var cachedPlayStoreAppId: Int = -1

    @Volatile
    private var cachedSystemUiAppId: Int = -1

    @Volatile
    private var hostPackageName: String = ""

    private val attachedInProcess = AtomicBoolean(false)
    private val isRefreshing = AtomicBoolean(false)
    private val hasLoadedInitialRules = AtomicBoolean(false)

    private val isInPmQueryHook = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    private val isInPmInfoHook = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    private val isInResDrawableHook = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    private val activeIconLoadUserIdStack = object : ThreadLocal<ArrayDeque<Int>>() {
        override fun initialValue(): ArrayDeque<Int> = ArrayDeque()
    }

    private fun pushIconLoadUserId(userId: Int) {
        activeIconLoadUserIdStack.get()?.addLast(userId)
    }

    private fun popIconLoadUserId() {
        val q = activeIconLoadUserIdStack.get()
        if (q != null && q.isNotEmpty()) {
            q.removeLast()
        }
    }

    private fun currentIconLoadUserId(): Int? {
        val q = activeIconLoadUserIdStack.get()
        return if (q != null && q.isNotEmpty()) q.last() else null
    }

    // ---- Launcher-boundary user context --------------------------------------------------------
    // The launcher's own icon cache / icon factory is the one place that is told EXPLICITLY which user an
    // icon is for (a UserHandle or a LauncherActivityInfo/ItemInfo argument). Everything the launcher loads
    // underneath that call (PackageItemInfo.loadIcon, PackageManager icon APIs, shared Resources.getDrawable)
    // only sees hints that can name the wrong user for a clone: ApplicationInfo.uid copied from user 0, the
    // PackageManager's own context user (always 0 in the launcher), or a Resources object shared by main + clone.
    // So the user captured here wins over every guess made further down the stack.
    private val launcherBoundaryUserStack = object : ThreadLocal<ArrayDeque<Int>>() {
        override fun initialValue(): ArrayDeque<Int> = ArrayDeque()
    }

    private fun boundaryUserId(): Int? = launcherBoundaryUserStack.get()?.lastOrNull()

    private val noUserFieldClasses: MutableSet<Class<*>> =
        Collections.newSetFromMap(ConcurrentHashMap<Class<*>, Boolean>())

    private fun userFromLauncherArgs(args: Array<Any?>?): Int? {
        if (args == null) return null
        for (a in args) {
            if (a is android.os.UserHandle) return extractUserId(a)
            if (a is LauncherActivityInfo) return extractUserId(try { a.user } catch (_: Throwable) { null })
        }
        // Launcher3 ItemInfo-like objects (AppInfo, WorkspaceItemInfo, ...) expose a public `user` field.
        for (a in args) {
            if (a == null) continue
            val cls = a.javaClass
            val n = cls.name
            if (n.startsWith("java.") || n.startsWith("android.") || n.startsWith("kotlin.")) continue
            if (cls in noUserFieldClasses) continue
            if (!n.contains("Info") && !n.contains("Item")) continue
            val u = try {
                XposedHelpers.getObjectField(a, "user") as? android.os.UserHandle
            } catch (_: Throwable) {
                noUserFieldClasses.add(cls)
                null
            }
            if (u != null) return extractUserId(u)
        }
        return null
    }

    private fun attachIconCacheUserContextHooks(lpparam: XC_LoadPackage.LoadPackageParam) {
        val boundaryHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val uid = userFromLauncherArgs(param.args) ?: return
                launcherBoundaryUserStack.get()?.addLast(uid)
                param.setObjectExtra("hollow_boundary_pushed", true)
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.getObjectExtra("hollow_boundary_pushed") == true) {
                    val q = launcherBoundaryUserStack.get()
                    if (q != null && q.isNotEmpty()) q.removeLast()
                }
            }
        }
        val classNames = listOf(
            "com.android.launcher3.icons.cache.BaseIconCache",
            "com.android.launcher3.icons.IconCache",
            "com.android.launcher3.IconCache",
            "com.android.launcher.IconCache",
            "com.android.launcher3.icons.BaseIconFactory",
            "com.android.launcher3.icons.LauncherIcons",
            "com.android.launcher3.graphics.LauncherIcons",
            "com.android.launcher3.icons.IconProvider",
            "com.android.launcher3.IconProvider",
            "com.android.launcher3.icons.cache.CachingLogic",
            "com.android.launcher3.icons.cache.LauncherActivityCachingLogic",
            "com.android.launcher3.LauncherActivityCachingLogic",
            "com.android.launcher3.icons.cache.IconCacheUpdateHandler",
            "com.android.launcher3.model.data.AppInfo"
        )
        var hooked = 0
        for (name in classNames) {
            val cls = XposedHelpers.findClassIfExists(name, lpparam.classLoader) ?: continue
            val methods = try { cls.declaredMethods } catch (_: Throwable) { continue }
            for (m in methods) {
                if (java.lang.reflect.Modifier.isAbstract(m.modifiers) || m.isSynthetic || m.isBridge) continue
                val takesUser = m.parameterTypes.any { t ->
                    android.os.UserHandle::class.java.isAssignableFrom(t) ||
                            LauncherActivityInfo::class.java.isAssignableFrom(t) ||
                            t.name.endsWith("ItemInfo") || t.name.endsWith(".AppInfo") ||
                            t.name.endsWith("WorkspaceItemInfo")
                }
                if (!takesUser) continue
                try {
                    XposedBridge.hookMethod(m, boundaryHook)
                    hooked++
                } catch (_: Throwable) {}
            }
        }
        try { XposedBridge.log("[Hollow/icon] launcher-boundary user hooks installed: $hooked") } catch (_: Throwable) {}
    }

    // Rate-limited diagnostics (only for packages that have a stealth rule): shows in the LSPosed module log
    // exactly which hook decided an icon and which user it believed it was loading for.
    private val iconDebugSeen = ConcurrentHashMap<String, Long>()

    private fun iconDebug(where: String, pkg: String?, userId: Int?, via: String, decision: String) {
        if (pkg.isNullOrBlank()) return
        val rules = cachedStealthMap
        if (rules.isEmpty() || rules.keys.none { IsolationRuleManager.splitInstanceKey(it).first == pkg }) return
        val key = "$where|$pkg|$userId|$via|$decision"
        val now = System.currentTimeMillis()
        val last = iconDebugSeen[key]
        if (last != null && now - last < 5_000L) return
        iconDebugSeen[key] = now
        try { XposedBridge.log("[Hollow/icon] $where pkg=$pkg user=$userId via=$via -> $decision") } catch (_: Throwable) {}
    }

    private fun extractContextUserId(ctx: Context?): Int? {
        if (ctx == null) return null
        return try {
            (XposedHelpers.callMethod(ctx, "getUserId") as? Number)?.toInt()
        } catch (_: Throwable) {
            try {
                (XposedHelpers.callMethod(ctx, "getUser") as? android.os.UserHandle)?.let { extractUserId(it) }
            } catch (_: Throwable) {
                null
            }
        }
    }

    private fun extractPmUserId(pmObj: Any?): Int? {
        if (pmObj == null) return null
        val ctx = (pmObj as? Context) ?: try {
            XposedHelpers.getObjectField(pmObj, "mContext") as? Context
        } catch (_: Throwable) {
            null
        }
        return extractContextUserId(ctx)
    }

    private val refreshExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Hollow-StealthPrefs").apply { isDaemon = true }
    }

    private val decoyBitmapCache = ConcurrentHashMap<DisguiseIconPreset, Bitmap>()
    private val customBitmapCache = ConcurrentHashMap<String, Bitmap>()
    private val knownPackageIconRes = ConcurrentHashMap<String, MutableSet<Int>>()
    private val resourcesToPkgMap = ConcurrentHashMap<Int, String>()

    // A Resources object is SHARED by every user that installs the same APK path (main app + its clone), so the
    // single resourcesToPkgMap entry above only remembers whichever user called getResourcesForApplication LAST.
    // That made the launcher apply the main app's icon rule to the clone (or the other way round). So we also
    // track EVERY user seen for a Resources object, plus a one-shot per-thread hint for the load about to happen.
    private val resourcesUsersSeen = ConcurrentHashMap<Int, MutableSet<Int>>()

    private class PendingResUser(val identity: Int, val userId: Int, val atNanos: Long)

    private val pendingResourcesUser = ThreadLocal<PendingResUser?>()

    private fun noteResourcesUser(resObj: Resources, userId: Int) {
        val id = System.identityHashCode(resObj)
        resourcesUsersSeen
            .getOrPut(id) { Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>()) }
            .add(userId)
        pendingResourcesUser.set(PendingResUser(id, userId, System.nanoTime()))
    }
    private val fakeUninstalledPackages: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private fun isLauncherPackage(pkg: String): Boolean {
        if (pkg.isBlank()) return false
        return pkg == "com.android.launcher" ||
                pkg == "net.oneplus.launcher" ||
                pkg == "com.oppo.launcher" ||
                pkg == "com.android.launcher3" ||
                pkg == "com.google.android.apps.nexuslauncher" ||
                pkg == "com.miui.home" ||
                pkg == "com.mi.android.globallauncher" ||
                pkg == "com.sec.android.app.launcher" ||
                pkg == "com.nothing.launcher" ||
                pkg == "com.bbk.launcher2" ||
                pkg == "com.teslacoilsw.launcher" ||
                pkg == "bitpit.launcher" ||
                pkg == "com.microsoft.launcher" ||
                pkg.startsWith("ginlemon.flower") ||
                pkg.startsWith("com.actionlauncher") ||
                pkg.startsWith("app.lawnchair") ||
                pkg.startsWith("ch.deletescape.lawnchair") ||
                pkg == "fr.neamar.kiss" ||
                pkg == "app.olauncher" ||
                pkg.contains("launcher", ignoreCase = true) ||
                pkg.contains("home", ignoreCase = true)
    }

    private fun extractPkgFromArgs(args: Array<Any?>?): String? {
        if (args == null) return null
        for (arg in args) {
            if (arg == null) continue
            when (arg) {
                is String -> {
                    if (arg.contains(".") && !arg.startsWith("/")) return arg
                }
                is ComponentName -> return arg.packageName
                is Intent -> {
                    val p = arg.`package` ?: arg.component?.packageName
                    if (!p.isNullOrBlank()) return p
                }
                else -> {
                    if (arg.javaClass.name == "android.content.pm.VersionedPackage") {
                        try {
                            val p = XposedHelpers.callMethod(arg, "getPackageName") as? String
                            if (!p.isNullOrBlank()) return p
                        } catch (_: Throwable) {}
                    }
                }
            }
        }
        return args.firstOrNull { it is String } as? String
    }

    private fun resolveSpecialAppIdsIfNeeded() {
        if (cachedHollowAppId > 0 && cachedPlayStoreAppId > 0 && cachedSystemUiAppId > 0) return
        val app = try { AndroidAppHelper.currentApplication() } catch (_: Throwable) { null } ?: return
        val pm = try { app.packageManager } catch (_: Throwable) { null } ?: return
        try {
            if (cachedHollowAppId <= 0) {
                val uid = pm.getPackageUid(MODULE_PKG, 0)
                if (uid > 0) cachedHollowAppId = uid % 100_000
            }
        } catch (_: Throwable) {}
        try {
            if (cachedPlayStoreAppId <= 0) {
                val uid = pm.getPackageUid(PLAY_STORE_PKG, 0)
                if (uid > 0) cachedPlayStoreAppId = uid % 100_000
            }
        } catch (_: Throwable) {}
        try {
            if (cachedSystemUiAppId <= 0) {
                val uid = pm.getPackageUid("com.android.systemui", 0)
                if (uid > 0) cachedSystemUiAppId = uid % 100_000
            }
        } catch (_: Throwable) {}
    }

    private fun recordPackageIconRes(pkg: String, vararg resIds: Int) {
        if (pkg.isBlank()) return
        val set = knownPackageIconRes.getOrPut(pkg) {
            Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
        }
        for (id in resIds) {
            if (id != 0) set.add(id)
        }
    }

    private fun recordAppInfoIcons(appInfo: ApplicationInfo?) {
        if (appInfo == null) return
        val pkg = appInfo.packageName ?: return
        val roundRes = try { XposedHelpers.getIntField(appInfo, "roundIconRes") } catch (_: Throwable) { 0 }
        recordPackageIconRes(pkg, appInfo.icon, appInfo.logo, roundRes)
    }

    private fun shouldAttachClientStealthHooks(currentPkg: String): Boolean {
        if (currentPkg.isBlank() || currentPkg == MODULE_PKG) return false
        return isLauncherPackage(currentPkg) ||
                currentPkg == "com.android.systemui" ||
                currentPkg == SETTINGS_PKG ||
                currentPkg == PLAY_STORE_PKG ||
                currentPkg.contains("permissioncontroller", ignoreCase = true)
    }

    fun attachForPackage(
        lpparam: XC_LoadPackage.LoadPackageParam,
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?
    ) {
        // Never hide or spoof apps inside Hollow itself
        if (currentPkg == MODULE_PKG) return

        val proc = lpparam.processName ?: currentPkg
        val isSysServer = currentPkg == "android" && (proc == "android" || proc == "system_server")

        // Ignore secondary sub-packages loaded inside system_server or plugin packages in SystemUI
        if (!isSysServer && (proc == "android" || proc == "system_server")) {
            return
        }
        if (proc.startsWith("com.android.systemui") && currentPkg != "com.android.systemui") {
            return
        }
        if (!isSysServer && !lpparam.isFirstApplication && proc != currentPkg) {
            return
        }

        // CRITICAL: Never attach launcher/package stealth hooks inside normal 3rd-party apps
        // (e.g. NagramX, AyuGram, Snapchat, SnapEnhance). Stealth hooks only belong in
        // system_server, Launchers, SystemUI, Settings/PermissionController, and Play Store.
        if (!isSysServer && !shouldAttachClientStealthHooks(currentPkg)) {
            return
        }

        if (!attachedInProcess.compareAndSet(false, true)) {
            return
        }

        hostPackageName = currentPkg
        if (xSharedPrefs != null && fallbackXSharedPrefs == null) {
            fallbackXSharedPrefs = xSharedPrefs
        }

        // Try immediate fast non-IPC load first, then schedule background refresh
        tryLoadFromLocalFiles(xSharedPrefs)
        triggerAsyncRuleRefresh(xSharedPrefs, isSysServer)

        if (isSysServer) {
            attachSystemServerLauncherAppsHooks(lpparam, xSharedPrefs)
            attachSystemServerUserManagerHooks(lpparam, xSharedPrefs)
            attachSystemServerPackageManagerHooks(lpparam, xSharedPrefs)
            attachSystemServerActivitySupervisorHooks(lpparam, xSharedPrefs)
            attachSystemServerNotificationHooks(lpparam, xSharedPrefs)
            return
        }

        attachGlobalPackageAndLauncherHooks(lpparam, currentPkg, xSharedPrefs)

        if (currentPkg == PLAY_STORE_PKG) {
            attachPlayStoreClientHooks(lpparam, xSharedPrefs)
        }

        if (currentPkg == "com.android.systemui") {
            attachSystemUiDirectHooks(lpparam, xSharedPrefs)
        }
    }

    private fun obtainXSharedPrefs(passed: XSharedPreferences?): XSharedPreferences? {
        if (passed != null) return passed
        val existing = fallbackXSharedPrefs
        if (existing != null) return existing
        return try {
            XSharedPreferences(MODULE_PKG, IsolationRuleManager.PREFS_NAME).also {
                fallbackXSharedPrefs = it
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun tryLoadFromPrefsInstance(prefs: XSharedPreferences?): Boolean {
        if (prefs == null) return false
        return try {
            if (prefs.hasFileChanged()) {
                prefs.reload()
            }
            val raw = prefs.getString(IsolationRuleManager.KEY_STEALTH_TABLE, null)
            cachedSystemUiTrigger = prefs.getBoolean(IsolationRuleManager.KEY_SYSTEMUI_TRIGGER, true)
            cachedHideWorkProfileTab = prefs.getBoolean(IsolationRuleManager.KEY_HIDE_WORK_PROFILE_TAB, false)
            cachedRemoveWorkBadge = prefs.getBoolean(IsolationRuleManager.KEY_REMOVE_WORK_BADGE, true)
            cachedRemoveClonedBadge = prefs.getBoolean(IsolationRuleManager.KEY_REMOVE_CLONED_BADGE, true)
            val workUidsStr = prefs.getString(IsolationRuleManager.KEY_WORK_USER_IDS, "") ?: ""
            cachedWorkUserIds = workUidsStr.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
            val cloneUidsStr = prefs.getString(IsolationRuleManager.KEY_CLONED_USER_IDS, "") ?: ""
            cachedClonedUserIds = cloneUidsStr.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
            if (raw != null) {
                val parsed = IsolationRuleManager.parseStealthTable(raw) { key ->
                    prefs.getString(IsolationRuleManager.customIconKey(key), null)
                }
                updateCachesWithRules(parsed)
                hasLoadedInitialRules.set(true)
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun tryLoadFromLocalFiles(xSharedPrefs: XSharedPreferences?): Boolean {
        // 1. Standard LSPosed / Vector XSharedPreferences
        if (tryLoadFromPrefsInstance(obtainXSharedPrefs(xSharedPrefs))) {
            return true
        }
        // 2. Root-mirrored /data/system/isovault_rules.xml (always readable by system_server UID 1000)
        try {
            val sysFile = File("/data/system/isovault_rules.xml")
            if (sysFile.canRead()) {
                val sp = sysMirrorXPrefs ?: XSharedPreferences(sysFile).also { sysMirrorXPrefs = it }
                if (tryLoadFromPrefsInstance(sp)) return true
            }
        } catch (_: Throwable) {}

        // 3. Root-mirrored /data/local/tmp/isovault_rules.xml (readable by client apps & launchers)
        try {
            val tmpFile = File("/data/local/tmp/isovault_rules.xml")
            if (tmpFile.canRead()) {
                val sp = tmpMirrorXPrefs ?: XSharedPreferences(tmpFile).also { tmpMirrorXPrefs = it }
                if (tryLoadFromPrefsInstance(sp)) return true
            }
        } catch (_: Throwable) {}

        return false
    }

    private fun tryLoadFromProvider(): Boolean {
        val app = try { AndroidAppHelper.currentApplication() } catch (_: Throwable) { null } ?: return false
        return try {
            val bundle = app.contentResolver.call(
                Uri.parse(PROVIDER_URI),
                "get_stealth_table",
                null,
                null
            )
            if (bundle != null) {
                val raw = bundle.getString("stealthTable")
                cachedSystemUiTrigger = bundle.getBoolean("systemUiTriggerEnabled", true)
                cachedHideWorkProfileTab = bundle.getBoolean("hideWorkProfileInLauncher", false)
                cachedRemoveWorkBadge = bundle.getBoolean("removeWorkProfileBadge", true)
                cachedRemoveClonedBadge = bundle.getBoolean("removeClonedProfileBadge", true)
                val workUidsStr = bundle.getString("workUserIds", "") ?: ""
                cachedWorkUserIds = workUidsStr.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
                val cloneUidsStr = bundle.getString("clonedUserIds", "") ?: ""
                cachedClonedUserIds = cloneUidsStr.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
                val iconsBundle = bundle.getBundle("customIcons")
                if (raw != null) {
                    val parsed = IsolationRuleManager.parseStealthTable(raw) { key ->
                        iconsBundle?.getString(key)
                    }
                    updateCachesWithRules(parsed)
                    hasLoadedInitialRules.set(true)
                    return true
                }
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Returns the current stealth rules map.
     * On the very first hook invocation in a client process (e.g. when a Launcher starts up and
     * immediately calls `getActivityList()`), if rules have not loaded yet and `Application` context
     * is ready, loads synchronously once so the launcher never caches the un-disguised original list.
     */
    private fun getStealthRules(
        xSharedPrefs: XSharedPreferences?
    ): Map<String, IsolationRuleManager.StealthRule> {
        val isSys = hostPackageName == "android" || Process.myUid() == Process.SYSTEM_UID
        if (!hasLoadedInitialRules.get()) {
            if (!tryLoadFromLocalFiles(xSharedPrefs) && !isSys) {
                tryLoadFromProvider()
            }
        }
        val now = System.currentTimeMillis()
        if ((now - lastStealthFetchMs) > 1500L) {
            triggerAsyncRuleRefresh(xSharedPrefs, isSys)
        }
        return cachedStealthMap
    }

    private fun triggerAsyncRuleRefresh(xSharedPrefs: XSharedPreferences?, isSysServer: Boolean) {
        if (!isRefreshing.compareAndSet(false, true)) return
        lastStealthFetchMs = System.currentTimeMillis()
        try {
            refreshExecutor.execute {
                try {
                    val loadedLocal = tryLoadFromLocalFiles(xSharedPrefs)
                    if (!loadedLocal) {
                        // In client apps (or in system_server after boot completes), fallback to ContentProvider
                        val canQueryProvider = if (isSysServer) {
                            try {
                                val spCls = XposedHelpers.findClassIfExists("android.os.SystemProperties", null)
                                val boot = spCls?.let {
                                    XposedHelpers.callStaticMethod(it, "get", "sys.boot_completed") as? String
                                }
                                boot == "1"
                            } catch (_: Throwable) { false }
                        } else {
                            true
                        }
                        if (canQueryProvider) {
                            tryLoadFromProvider()
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    if (hasLoadedInitialRules.get()) {
                        lastStealthFetchMs = System.currentTimeMillis()
                    } else {
                        lastStealthFetchMs = 0L
                    }
                    isRefreshing.set(false)
                }
            }
        } catch (_: Throwable) {
            isRefreshing.set(false)
        }
    }

    private fun updateCachesWithRules(parsed: Map<String, IsolationRuleManager.StealthRule>) {
        if (parsed.isEmpty()) {
            customBitmapCache.clear()
            cachedStealthMap = emptyMap()
            return
        }
        customBitmapCache.keys.retainAll(parsed.keys)
        for ((pkg, rule) in parsed) {
            if (rule.customIconBase64.isNotBlank()) {
                try {
                    val bytes = Base64.decode(rule.customIconBase64, Base64.DEFAULT)
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bmp != null) {
                        customBitmapCache[pkg] = bmp
                    }
                } catch (_: Throwable) {}
            } else {
                customBitmapCache.remove(pkg)
            }
        }
        cachedStealthMap = parsed
    }

    private fun shouldSpoofInCurrentClient(
        currentPkg: String,
        rule: IsolationRuleManager.StealthRule,
        userId: Int = 0
    ): Boolean {
        // Strictly match the configured user profile (no cross-profile inheritance)
        if (rule.userId != userId) return false

        // Never spoof an app to itself
        if (currentPkg == rule.packageName || currentPkg == MODULE_PKG) return false
        if (rule.visibilityMode != LauncherVisibilityMode.DISGUISED) return false
        if (currentPkg == "com.android.systemui") return rule.hideInRecents
        if (currentPkg == SETTINGS_PKG || currentPkg.contains("permissioncontroller", ignoreCase = true)) {
            return rule.spoofInSettings
        }
        return isLauncherPackage(currentPkg)
    }

    private fun attachOxygenOsWorkAndPositionHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?
    ) {
        // 1. Suppress Work Profile UserHandles in LauncherApps.getProfiles() when hideWorkProfileInLauncher is enabled
        try {
            XposedBridge.hookAllMethods(
                LauncherApps::class.java,
                "getProfiles",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        getStealthRules(xSharedPrefs)
                        if (!cachedHideWorkProfileTab) return
                        val list = param.result as? List<*> ?: return
                        val myUser = Process.myUserHandle()
                        val filtered = list.filter { u ->
                            u is android.os.UserHandle && (u == myUser || u.hashCode() == 0)
                        }
                        if (filtered.size != list.size) {
                            param.result = ArrayList(filtered)
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // 2. Suppress Work Profile in UserManager.getUserProfiles() & isManagedProfile() inside Launchers
        val userManagerCls = XposedHelpers.findClassIfExists("android.os.UserManager", lpparam.classLoader)
        if (userManagerCls != null) {
            try {
                XposedBridge.hookAllMethods(
                    userManagerCls,
                    "getUserProfiles",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            getStealthRules(xSharedPrefs)
                            if (!cachedHideWorkProfileTab) return
                            val list = param.result as? List<*> ?: return
                            val myUser = Process.myUserHandle()
                            val filtered = list.filter { u ->
                                u is android.os.UserHandle && (u == myUser || u.hashCode() == 0)
                            }
                            if (filtered.size != list.size) {
                                param.result = ArrayList(filtered)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            for (methodName in listOf("isManagedProfile", "isProfile")) {
                try {
                    XposedBridge.hookAllMethods(
                        userManagerCls,
                        methodName,
                        object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                getStealthRules(xSharedPrefs)
                                val requestedUid = param.args.firstOrNull() as? Int
                                if (requestedUid != null) {
                                    if (isWorkProfileUser(requestedUid)) {
                                        if (cachedHideWorkProfileTab || cachedRemoveWorkBadge) {
                                            param.result = false
                                        }
                                    }
                                } else {
                                    if (cachedHideWorkProfileTab || cachedRemoveWorkBadge) {
                                        param.result = false
                                    }
                                }
                            }
                        }
                    )
                } catch (_: Throwable) {}
            }

            for (methodName in listOf("isCloneProfile", "isMultiAppUser", "isParallelUser")) {
                try {
                    XposedBridge.hookAllMethods(
                        userManagerCls,
                        methodName,
                        object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                getStealthRules(xSharedPrefs)
                                val requestedUid = param.args.firstOrNull() as? Int
                                if (requestedUid != null) {
                                    if (isClonedProfileUser(requestedUid) && cachedRemoveClonedBadge) {
                                        param.result = false
                                    }
                                } else {
                                    if (cachedRemoveClonedBadge) {
                                        param.result = false
                                    }
                                }
                            }
                        }
                    )
                } catch (_: Throwable) {}
            }
        }
    }

    private fun attachGlobalPackageAndLauncherHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        currentPkg: String,
        xSharedPrefs: XSharedPreferences?
    ) {
        // A0. OxygenOS 15 / Island Work Profile Tab & Classic Work Folder Suppression + Position Lock in Launchers
        if (isLauncherPackage(currentPkg)) {
            attachOxygenOsWorkAndPositionHooks(lpparam, currentPkg, xSharedPrefs)
            attachIconCacheUserContextHooks(lpparam)
        }

        // A. Hook LauncherApps.getActivityList / resolveActivity / getApplicationInfo -> used by all modern launchers
        try {
            XposedBridge.hookAllMethods(
                LauncherApps::class.java,
                "getActivityList",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        val list = param.result as? List<*> ?: return
                        if (isLauncherPackage(currentPkg) && cachedHideWorkProfileTab) {
                            val requestedUser = param.args.firstOrNull { it is android.os.UserHandle } as? android.os.UserHandle
                            if (requestedUser != null && requestedUser != Process.myUserHandle() && requestedUser.hashCode() != 0) {
                                param.result = emptyList<LauncherActivityInfo>()
                                return
                            }
                        }
                        if (rules.isEmpty()) return

                        val filtered = list.filter { item ->
                            val info = item as? LauncherActivityInfo ?: return@filter true
                            val targetPkg = info.componentName?.packageName ?: return@filter true
                            val userId = extractUserId(info.user)
                            try {
                                val ai = XposedHelpers.callMethod(info, "getActivityInfo") as? ActivityInfo
                                    ?: XposedHelpers.getObjectField(info, "mActivityInfo") as? ActivityInfo
                                if (ai != null) {
                                    recordPackageIconRes(targetPkg, ai.icon, ai.logo)
                                    recordAppInfoIcons(ai.applicationInfo)
                                    val rule = lookupRule(rules, targetPkg, userId)
                                    if (rule != null && shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                                        ai.nonLocalizedLabel = rule.customLabel
                                        ai.labelRes = 0
                                        ai.applicationInfo?.let { appInfo ->
                                            appInfo.nonLocalizedLabel = rule.customLabel
                                            appInfo.labelRes = 0
                                        }
                                    }
                                }
                            } catch (_: Throwable) {}

                            if (targetPkg == currentPkg) return@filter true
                            val rule = lookupRule(rules, targetPkg, userId)
                            if (currentPkg == PLAY_STORE_PKG && isHiddenInPlayStore(targetPkg, rules, userId)) {
                                return@filter false
                            }
                            rule?.visibilityMode != LauncherVisibilityMode.HIDDEN
                        }
                        if (filtered.size != list.size) {
                            param.result = ArrayList(filtered)
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        try {
            XposedBridge.hookAllMethods(
                LauncherApps::class.java,
                "resolveActivity",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return
                        val info = param.result as? LauncherActivityInfo ?: return
                        val targetPkg = info.componentName?.packageName ?: return
                        val userId = extractUserId(info.user)
                        val rule = lookupRule(rules, targetPkg, userId) ?: return
                        try {
                            val ai = XposedHelpers.callMethod(info, "getActivityInfo") as? ActivityInfo
                                ?: XposedHelpers.getObjectField(info, "mActivityInfo") as? ActivityInfo
                            if (ai != null) {
                                recordPackageIconRes(targetPkg, ai.icon, ai.logo)
                                recordAppInfoIcons(ai.applicationInfo)
                                if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                                    ai.nonLocalizedLabel = rule.customLabel
                                    ai.labelRes = 0
                                    ai.applicationInfo?.let { appInfo ->
                                        appInfo.nonLocalizedLabel = rule.customLabel
                                        appInfo.labelRes = 0
                                    }
                                }
                            }
                        } catch (_: Throwable) {}
                    }
                }
            )
        } catch (_: Throwable) {}

        try {
            XposedBridge.hookAllMethods(
                LauncherApps::class.java,
                "getApplicationInfo",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return
                        val appInfo = param.result as? ApplicationInfo ?: return
                        val targetPkg = appInfo.packageName ?: return
                        recordAppInfoIcons(appInfo)
                        val userId = if (appInfo.uid > 0) {
                            appInfo.uid / 100_000
                        } else {
                            extractUserId(param.args.firstOrNull { it is android.os.UserHandle })
                        }
                        val rule = lookupRule(rules, targetPkg, userId) ?: return
                        if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                            appInfo.nonLocalizedLabel = rule.customLabel
                            appInfo.labelRes = 0
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // B. Hook ApplicationPackageManager.queryIntentActivities / queryIntentActivitiesAsUser
        val apmClass = XposedHelpers.findClassIfExists(
            "android.app.ApplicationPackageManager",
            lpparam.classLoader
        )
        if (apmClass != null) {
            try {
                val queryHook = object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return

                        val intent = param.args.firstOrNull { it is Intent } as? Intent ?: return
                        val categories = intent.categories
                        if (categories?.contains("de.robv.android.xposed.category.MODULE_SETTINGS") == true ||
                            categories?.contains(CATEGORY_LAUNCH_HOLLOW) == true
                        ) {
                            return
                        }
                        val isLauncherQuery = categories?.contains(Intent.CATEGORY_LAUNCHER) == true ||
                                categories?.contains(Intent.CATEGORY_INFO) == true ||
                                categories?.contains(Intent.CATEGORY_HOME) == true ||
                                intent.action == Intent.ACTION_MAIN
                        if (!isLauncherQuery) return

                        if (currentPkg == "com.android.systemui" &&
                            (intent.`package` == MODULE_PKG || intent.component?.packageName == MODULE_PKG)
                        ) {
                            return
                        }

                        val list = param.result as? List<*> ?: return
                        val filtered = list.filter { item ->
                            val ri = item as? ResolveInfo ?: return@filter true
                            val targetPkg = ri.activityInfo?.packageName
                                ?: ri.resolvePackageName
                                ?: return@filter true
                            ri.activityInfo?.let { ai ->
                                recordPackageIconRes(targetPkg, ai.icon, ai.logo, ri.icon)
                                recordAppInfoIcons(ai.applicationInfo)
                            }
                            if (targetPkg == currentPkg) return@filter true
                            val riUid = ri.activityInfo?.applicationInfo?.uid ?: -1
                            val userId = if (riUid > 0) riUid / 100_000 else (Process.myUid() / 100_000)
                            val rule = lookupRule(rules, targetPkg, userId)
                            if (currentPkg == PLAY_STORE_PKG && isHiddenInPlayStore(targetPkg, rules, userId)) {
                                return@filter false
                            }
                            if (rule != null &&
                                shouldSpoofInCurrentClient(currentPkg, rule, userId) &&
                                rule.customLabel.isNotBlank()
                            ) {
                                applyDisguiseToResolveInfo(ri, rule, false)
                            }
                            rule?.visibilityMode != LauncherVisibilityMode.HIDDEN
                        }
                        if (filtered.size != list.size) {
                            param.result = ArrayList(filtered)
                        }
                    }
                }
                XposedBridge.hookAllMethods(apmClass, "queryIntentActivities", queryHook)
                XposedBridge.hookAllMethods(apmClass, "queryIntentActivitiesAsUser", queryHook)
            } catch (_: Throwable) {}

            // B2. Client-side getApplicationInfo / getActivityInfo / getPackageInfo label & icon tracking
            val clientInfoHook = object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val rules = getStealthRules(xSharedPrefs)
                    if (rules.isEmpty()) return
                    when (val res = param.result) {
                        is ApplicationInfo -> {
                            val targetPkg = res.packageName ?: return
                            recordAppInfoIcons(res)
                            val userId = if (res.uid > 0) res.uid / 100_000 else 0
                            val rule = lookupRule(rules, targetPkg, userId) ?: return
                            if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                                res.nonLocalizedLabel = rule.customLabel
                                res.labelRes = 0
                            }
                        }
                        is ActivityInfo -> {
                            val targetPkg = res.packageName ?: return
                            recordPackageIconRes(targetPkg, res.icon, res.logo)
                            recordAppInfoIcons(res.applicationInfo)
                            val uid = res.applicationInfo?.uid ?: -1
                            val userId = if (uid > 0) uid / 100_000 else 0
                            val rule = lookupRule(rules, targetPkg, userId) ?: return
                            if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                                res.nonLocalizedLabel = rule.customLabel
                                res.labelRes = 0
                                res.applicationInfo?.let { ai ->
                                    ai.nonLocalizedLabel = rule.customLabel
                                    ai.labelRes = 0
                                }
                            }
                        }
                        is PackageInfo -> {
                            val targetPkg = res.packageName ?: return
                            recordAppInfoIcons(res.applicationInfo)
                            val uid = res.applicationInfo?.uid ?: -1
                            val userId = if (uid > 0) uid / 100_000 else 0
                            val rule = lookupRule(rules, targetPkg, userId) ?: return
                            if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                                res.applicationInfo?.let { ai ->
                                    ai.nonLocalizedLabel = rule.customLabel
                                    ai.labelRes = 0
                                }
                            }
                        }
                    }
                }
            }
            for (m in listOf("getApplicationInfo", "getActivityInfo", "getPackageInfo")) {
                try {
                    XposedBridge.hookAllMethods(apmClass, m, clientInfoHook)
                } catch (_: Throwable) {}
            }

            // B3. Track Resources instances returned by getResourcesForApplication(ApplicationInfo / String)
            try {
                XposedBridge.hookAllMethods(
                    apmClass,
                    "getResourcesForApplication",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val resObj = param.result as? Resources ?: return
                            val firstArg = param.args.firstOrNull() ?: return
                            val instKey = when (firstArg) {
                                is ApplicationInfo -> {
                                    recordAppInfoIcons(firstArg)
                                    val pkg = firstArg.packageName ?: return
                                    val uid = if (firstArg.uid > 0) firstArg.uid / 100_000 else (currentIconLoadUserId() ?: extractPmUserId(param.thisObject) ?: (Process.myUid() / 100_000))
                                    IsolationRuleManager.instanceKey(pkg, uid)
                                }
                                is String -> {
                                    val uid = currentIconLoadUserId() ?: extractPmUserId(param.thisObject) ?: (Process.myUid() / 100_000)
                                    IsolationRuleManager.instanceKey(firstArg, uid)
                                }
                                else -> null
                            } ?: return
                            resourcesToPkgMap[System.identityHashCode(resObj)] = instKey
                            noteResourcesUser(resObj, IsolationRuleManager.splitInstanceKey(instKey).second)
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        try {
            val ctxImplCls = XposedHelpers.findClassIfExists("android.app.ContextImpl", lpparam.classLoader)
            if (ctxImplCls != null) {
                XposedBridge.hookAllMethods(
                    ctxImplCls,
                    "createPackageContextAsUser",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val pkg = param.args.getOrNull(0) as? String ?: return
                            val uh = param.args.firstOrNull { it is android.os.UserHandle } as? android.os.UserHandle ?: return
                            val createdCtx = param.result as? Context ?: return
                            val resObj = try { createdCtx.resources } catch (_: Throwable) { null } ?: return
                            resourcesToPkgMap[System.identityHashCode(resObj)] =
                                IsolationRuleManager.instanceKey(pkg, extractUserId(uh))
                            noteResourcesUser(resObj, extractUserId(uh))
                        }
                    }
                )
            }
        } catch (_: Throwable) {}

        // C. Hook LauncherActivityInfo.getLabel() -> custom user-typed name in any launcher
        try {
            XposedBridge.hookAllMethods(
                LauncherActivityInfo::class.java,
                "getLabel",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return
                        val info = param.thisObject as? LauncherActivityInfo ?: return
                        val targetPkg = info.componentName?.packageName ?: return
                        val userId = extractUserId(info.user)
                        val rule = lookupRule(rules, targetPkg, userId) ?: return
                        if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                            param.result = rule.customLabel
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        // D. Hook PackageItemInfo.loadLabel(PackageManager) & ApplicationPackageManager.getApplicationLabel
        try {
            XposedBridge.hookAllMethods(
                PackageItemInfo::class.java,
                "loadLabel",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return
                        val item = param.thisObject as? PackageItemInfo ?: return
                        val targetPkg = item.packageName ?: return
                        recordPackageIconRes(targetPkg, item.icon, item.logo)
                        val userId = when (item) {
                            is ApplicationInfo -> if (item.uid > 0) item.uid / 100_000 else 0
                            is android.content.pm.ComponentInfo -> item.applicationInfo?.uid?.let { if (it > 0) it / 100_000 else 0 } ?: 0
                            else -> 0
                        }
                        val rule = lookupRule(rules, targetPkg, userId) ?: return
                        if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                            param.result = rule.customLabel
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        if (apmClass != null) {
            try {
                XposedBridge.hookAllMethods(
                    apmClass,
                    "getApplicationLabel",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val rules = getStealthRules(xSharedPrefs)
                            if (rules.isEmpty()) return
                            val appInfo = param.args.firstOrNull() as? ApplicationInfo ?: return
                            val targetPkg = appInfo.packageName ?: return
                            recordAppInfoIcons(appInfo)
                            val userId = if (appInfo.uid > 0) appInfo.uid / 100_000 else 0
                            val rule = lookupRule(rules, targetPkg, userId) ?: return
                            if (shouldSpoofInCurrentClient(currentPkg, rule, userId) && rule.customLabel.isNotBlank()) {
                                param.result = rule.customLabel
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            // E1. Hook ApplicationPackageManager.getApplicationIcon / getActivityIcon / loadItemIcon / loadUnbadgedItemIcon / getDrawable
            val apmIconHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val args = param.args
                    val firstArg = args.firstOrNull() ?: return
                    val secondAppInfo = args.getOrNull(1) as? ApplicationInfo
                    val thirdAppInfo = args.getOrNull(2) as? ApplicationInfo
                    val argUserHandle = args.firstOrNull { it is android.os.UserHandle }
                    val explicitUid = when {
                        firstArg is ApplicationInfo && firstArg.uid > 0 -> firstArg.uid / 100_000
                        firstArg is android.content.pm.ComponentInfo && (firstArg.applicationInfo?.uid ?: 0) > 0 ->
                            firstArg.applicationInfo!!.uid / 100_000
                        secondAppInfo != null && secondAppInfo.uid > 0 -> secondAppInfo.uid / 100_000
                        thirdAppInfo != null && thirdAppInfo.uid > 0 -> thirdAppInfo.uid / 100_000
                        argUserHandle != null -> extractUserId(argUserHandle)
                        else -> null
                    }
                    val userId = boundaryUserId()
                        ?: explicitUid
                        ?: currentIconLoadUserId()
                        ?: extractPmUserId(param.thisObject)
                        ?: (Process.myUid() / 100_000)
                    pushIconLoadUserId(userId)
                    param.setObjectExtra("hollow_pushed_uid", true)

                    val rules = getStealthRules(xSharedPrefs)
                    if (rules.isEmpty()) return
                    val targetPkg = when (firstArg) {
                        is String -> firstArg
                        is ApplicationInfo -> {
                            recordAppInfoIcons(firstArg)
                            firstArg.packageName
                        }
                        is PackageItemInfo -> {
                            recordPackageIconRes(firstArg.packageName ?: "", firstArg.icon, firstArg.logo)
                            firstArg.packageName
                        }
                        is ComponentName -> firstArg.packageName
                        is Intent -> firstArg.`package` ?: firstArg.component?.packageName
                        else -> null
                    } ?: return
                    val rule = lookupRule(rules, targetPkg, userId) ?: return
                    if (!shouldSpoofInCurrentClient(currentPkg, rule, userId)) return
                    if (rule.customIconBase64.isBlank()) return

                    if (param.method.name == "getDrawable" && args.size >= 3) {
                        if (targetPkg == currentPkg) return
                        val resId = args[1] as? Int ?: 0
                        val appInfo = thirdAppInfo
                        recordAppInfoIcons(appInfo)
                        val knownSet = knownPackageIconRes[targetPkg]
                        val isIconRes = (appInfo != null && (resId == appInfo.icon || resId == appInfo.logo)) ||
                                (knownSet != null && knownSet.contains(resId)) ||
                                (rule.donorIconRes != 0 && resId == rule.donorIconRes)
                        if (!isIconRes && appInfo != null && appInfo.icon != 0) {
                            return
                        }
                    }

                    param.result = resolveDisguiseDrawable(rule)
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.getObjectExtra("hollow_pushed_uid") == true) {
                        popIconLoadUserId()
                    }
                }
            }

            for (methodName in listOf(
                "getApplicationIcon",
                "getActivityIcon",
                "loadItemIcon",
                "loadUnbadgedItemIcon",
                "getDrawable"
            )) {
                try {
                    XposedBridge.hookAllMethods(apmClass, methodName, apmIconHook)
                } catch (_: Throwable) {}
            }

            // E1b. Strip Work Profile or Cloned Profile icon badge & "Work " label prefix when respective badge removal is enabled
            val unbadgedIconHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    getStealthRules(xSharedPrefs)
                    val originalDrawable = param.args.firstOrNull() as? Drawable ?: return
                    val targetUser = param.args.firstOrNull { it is android.os.UserHandle } as? android.os.UserHandle
                    val userId = extractUserId(targetUser)
                    if (userId <= 0) return

                    val pmContext = (param.thisObject as? Context) ?: try {
                        XposedHelpers.getObjectField(param.thisObject, "mContext") as? Context
                    } catch (_: Throwable) { null }

                    val isWork = isWorkProfileUser(userId, pmContext)
                    val isClone = isClonedProfileUser(userId, pmContext)

                    val shouldStrip = when {
                        isWork -> cachedRemoveWorkBadge
                        isClone -> cachedRemoveClonedBadge
                        else -> false
                    }
                    if (shouldStrip) {
                        param.result = originalDrawable
                    }
                }
            }
            for (methodName in listOf("getUserBadgedIcon", "getUserBadgedDrawableForDensity")) {
                try {
                    XposedBridge.hookAllMethods(apmClass, methodName, unbadgedIconHook)
                } catch (_: Throwable) {}
            }
            try {
                XposedBridge.hookAllMethods(
                    apmClass,
                    "getUserBadgedLabel",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            getStealthRules(xSharedPrefs)
                            val originalLabel = param.args.firstOrNull() as? CharSequence ?: return
                            val targetUser = param.args.firstOrNull { it is android.os.UserHandle } as? android.os.UserHandle
                            val userId = extractUserId(targetUser)
                            if (userId <= 0) return

                            val pmContext = (param.thisObject as? Context) ?: try {
                                XposedHelpers.getObjectField(param.thisObject, "mContext") as? Context
                            } catch (_: Throwable) { null }

                            val isWork = isWorkProfileUser(userId, pmContext)
                            val isClone = isClonedProfileUser(userId, pmContext)

                            val shouldStrip = when {
                                isWork -> cachedRemoveWorkBadge
                                isClone -> cachedRemoveClonedBadge
                                else -> false
                            }
                            if (shouldStrip) {
                                param.result = originalLabel
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        // E2. Hook LauncherActivityInfo.getIcon / getBadgedIcon, PackageItemInfo.loadIcon / loadUnbadgedIcon, ResolveInfo.loadIcon
        val itemIconHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val obj = param.thisObject
                val boundaryUser = boundaryUserId()
                val userId = boundaryUser ?: when (obj) {
                    is LauncherActivityInfo -> extractUserId(try { obj.user } catch (_: Throwable) { null })
                    is android.content.pm.ComponentInfo -> {
                        val uid = obj.applicationInfo?.uid ?: 0
                        if (uid > 0) uid / 100_000
                        else currentIconLoadUserId() ?: extractPmUserId(param.args.firstOrNull()) ?: 0
                    }
                    is ApplicationInfo -> {
                        if (obj.uid > 0) obj.uid / 100_000
                        else currentIconLoadUserId() ?: extractPmUserId(param.args.firstOrNull()) ?: 0
                    }
                    is ResolveInfo -> {
                        val uid = obj.activityInfo?.applicationInfo?.uid
                            ?: obj.serviceInfo?.applicationInfo?.uid
                            ?: obj.providerInfo?.applicationInfo?.uid
                            ?: 0
                        if (uid > 0) uid / 100_000
                        else currentIconLoadUserId() ?: extractPmUserId(param.args.firstOrNull()) ?: 0
                    }
                    else -> currentIconLoadUserId() ?: extractPmUserId(param.args.firstOrNull()) ?: 0
                }
                pushIconLoadUserId(userId)
                param.setObjectExtra("hollow_pushed_uid", true)

                val rules = getStealthRules(xSharedPrefs)
                val targetPkg = when (obj) {
                    is LauncherActivityInfo -> obj.componentName?.packageName
                    is PackageItemInfo -> obj.packageName
                    is ResolveInfo -> obj.activityInfo?.packageName
                        ?: obj.serviceInfo?.packageName
                        ?: obj.providerInfo?.packageName
                        ?: obj.resolvePackageName
                    else -> null
                } ?: return
                val rule = lookupRule(rules, targetPkg, userId)
                val eligible = rule != null &&
                        shouldSpoofInCurrentClient(currentPkg, rule, userId) &&
                        rule.customIconBase64.isNotBlank()
                iconDebug(
                    "item.${param.method.name}", targetPkg, userId,
                    if (boundaryUser != null) "boundary" else "obj",
                    if (eligible) "SPOOF" else if (rule == null) "no-rule-for-this-user" else "rule-not-eligible"
                )
                if (eligible && rule != null) {
                    param.result = resolveDisguiseDrawable(rule)
                    return
                }
                // If getBadgedIcon is called on a Work Profile or Cloned app and corresponding badge removal is enabled,
                // return getIcon(density) directly so the badge is never drawn!
                if (param.method.name == "getBadgedIcon" && obj is LauncherActivityInfo) {
                    if (userId > 0) {
                        val isWork = isWorkProfileUser(userId)
                        val isClone = isClonedProfileUser(userId)
                        val shouldStrip = when {
                            isWork -> cachedRemoveWorkBadge
                            isClone -> cachedRemoveClonedBadge
                            else -> false
                        }
                        if (shouldStrip) {
                            val density = param.args.firstOrNull() as? Int ?: 0
                            try {
                                param.result = obj.getIcon(density)
                            } catch (_: Throwable) {}
                        }
                    }
                }
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.getObjectExtra("hollow_pushed_uid") == true) {
                    popIconLoadUserId()
                }
            }
        }

        try {
            XposedBridge.hookAllMethods(LauncherActivityInfo::class.java, "getIcon", itemIconHook)
            XposedBridge.hookAllMethods(LauncherActivityInfo::class.java, "getBadgedIcon", itemIconHook)
            XposedBridge.hookAllMethods(PackageItemInfo::class.java, "loadIcon", itemIconHook)
            XposedBridge.hookAllMethods(PackageItemInfo::class.java, "loadUnbadgedIcon", itemIconHook)
            XposedBridge.hookAllMethods(ResolveInfo::class.java, "loadIcon", itemIconHook)
        } catch (_: Throwable) {}

        // E3. Hook Resources.getDrawableForDensity & Resources.getDrawable for launchers that load
        // icons via pm.getResourcesForApplication(appInfo).getDrawableForDensity(iconRes, density)
        val resDrawableHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (isInResDrawableHook.get() == true) return
                val resObj = param.thisObject as? Resources ?: return
                val mappedInstKey = resourcesToPkgMap[System.identityHashCode(resObj)] ?: return
                val (targetPkg, mappedUserId) = IsolationRuleManager.splitInstanceKey(mappedInstKey)
                if (targetPkg == currentPkg) return
                // Which user is loading this drawable? Never trust the shared map entry on its own:
                //  1) authoritative user pushed by the launcher-level call (LauncherActivityInfo.user, uid, ...)
                //  2) the user of the getResourcesForApplication() call that produced THIS Resources on THIS
                //     thread a moment ago (one-shot, so a later load cannot reuse a stale value)
                //  3) the mapped user, but only if no other user ever shared this Resources object
                // If main + clone share it and nothing says which one is loading, do not spoof at all rather
                // than hand one user's icon to the other.
                val identity = System.identityHashCode(resObj)
                val pending = pendingResourcesUser.get()
                    ?.takeIf { it.identity == identity && System.nanoTime() - it.atNanos < 250_000_000L }
                val sharedByManyUsers = (resourcesUsersSeen[identity]?.size ?: 0) > 1
                val userId = boundaryUserId()
                    ?: currentIconLoadUserId()
                    ?: pending?.userId
                    ?: (if (!sharedByManyUsers) mappedUserId else null)
                    ?: run {
                        iconDebug("res.getDrawable", targetPkg, null, "none", "AMBIGUOUS-skip (Resources shared by several users, no user context)")
                        return
                    }
                if (pending != null) pendingResourcesUser.remove()
                val resId = param.args.firstOrNull() as? Int ?: return
                if (resId == 0) return
                val knownSet = knownPackageIconRes[targetPkg]
                if (knownSet != null && !knownSet.contains(resId)) return

                val rules = getStealthRules(xSharedPrefs)
                val rule = lookupRule(rules, targetPkg, userId) ?: return
                if (!shouldSpoofInCurrentClient(currentPkg, rule, userId)) return
                if (rule.customIconBase64.isBlank()) return
                iconDebug("res.getDrawable", targetPkg, userId, "ctx", "SPOOF")

                isInResDrawableHook.set(true)
                try {
                    param.result = resolveDisguiseDrawable(rule)
                } finally {
                    isInResDrawableHook.set(false)
                }
            }
        }
        try {
            XposedBridge.hookAllMethods(Resources::class.java, "getDrawableForDensity", resDrawableHook)
            XposedBridge.hookAllMethods(Resources::class.java, "getDrawable", resDrawableHook)
        } catch (_: Throwable) {}

        // E4. Hook Launcher3 / Pixel / ColorOS / OEM IconProvider.getIcon
        val iconProviderClasses = listOf(
            "com.android.launcher3.icons.IconProvider",
            "com.android.launcher3.IconProvider",
            "com.android.launcher3.icons.QuickstepIconProvider"
        )
        for (clsName in iconProviderClasses) {
            try {
                val iconProviderCls = XposedHelpers.findClassIfExists(clsName, lpparam.classLoader) ?: continue
                XposedBridge.hookAllMethods(
                    iconProviderCls,
                    "getIcon",
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val firstArg = param.args.firstOrNull() ?: return
                            val argUserHandle = param.args.firstOrNull { it is android.os.UserHandle }
                            val reflectedUser = try {
                                XposedHelpers.callMethod(firstArg, "getUser") as? android.os.UserHandle
                            } catch (_: Throwable) {
                                try {
                                    XposedHelpers.getObjectField(firstArg, "mUser") as? android.os.UserHandle
                                } catch (_: Throwable) {
                                    null
                                }
                            }
                            val userId = boundaryUserId() ?: when {
                                firstArg is LauncherActivityInfo -> extractUserId(try { firstArg.user } catch (_: Throwable) { null })
                                firstArg is ActivityInfo && (firstArg.applicationInfo?.uid ?: 0) > 0 ->
                                    firstArg.applicationInfo!!.uid / 100_000
                                argUserHandle != null -> extractUserId(argUserHandle)
                                reflectedUser != null -> extractUserId(reflectedUser)
                                else -> currentIconLoadUserId() ?: 0
                            }
                            pushIconLoadUserId(userId)
                            param.setObjectExtra("hollow_pushed_uid", true)

                            val rules = getStealthRules(xSharedPrefs)
                            if (rules.isEmpty()) return
                            val targetPkg = when (firstArg) {
                                is ActivityInfo -> firstArg.packageName
                                is LauncherActivityInfo -> firstArg.componentName?.packageName
                                is ComponentName -> firstArg.packageName
                                else -> try {
                                    (XposedHelpers.callMethod(firstArg, "getComponent") as? ComponentName)?.packageName
                                } catch (_: Throwable) {
                                    null
                                }
                            } ?: return
                            if (targetPkg == currentPkg) return
                            val rule = lookupRule(rules, targetPkg, userId) ?: return
                            if (!shouldSpoofInCurrentClient(currentPkg, rule, userId)) return
                            if (rule.customIconBase64.isBlank()) return
                            param.result = resolveDisguiseDrawable(rule)
                        }

                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (param.getObjectExtra("hollow_pushed_uid") == true) {
                                popIconLoadUserId()
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        // Note: Activity.setTaskDescription is intentionally NOT hooked inside target apps
        // to preserve target app process integrity and TaskDescription icon/color properties.
    }

    private fun isHiddenInPlayStore(
        pkg: String?,
        rules: Map<String, IsolationRuleManager.StealthRule>,
        userId: Int = Process.myUid() / 100_000
    ): Boolean {
        if (pkg.isNullOrBlank()) return false
        val instKey = IsolationRuleManager.instanceKey(pkg, userId)
        if (fakeUninstalledPackages.contains(instKey)) return true
        return rules[instKey]?.hideFromPlayStore == true
    }

    private fun dispatchFakeUninstallSuccess(
        args: Array<Any?>?,
        pkg: String
    ) {
        val statusReceiver = args?.firstOrNull {
            it != null && it.javaClass.name == "android.content.IntentSender"
        }
        val deleteObserver = args?.firstOrNull {
            it != null && (it.javaClass.name.contains("IPackageDeleteObserver") ||
                    it.javaClass.interfaces.any { iface -> iface.name.contains("IPackageDeleteObserver") })
        }

        refreshExecutor.execute {
            try {
                // Brief realistic delay so Play Store displays "Uninstalling..." spinner before flipping to "Install"
                Thread.sleep(450L)
            } catch (_: Throwable) {}

            if (statusReceiver != null) {
                try {
                    val fillIn = Intent().apply {
                        putExtra("android.content.pm.extra.PACKAGE_NAME", pkg)
                        putExtra("android.content.pm.extra.STATUS", 0) // PackageInstaller.STATUS_SUCCESS
                        putExtra("android.content.pm.extra.STATUS_MESSAGE", "DELETE_SUCCEEDED")
                    }
                    val app = try { AndroidAppHelper.currentApplication() } catch (_: Throwable) { null }
                    if (app != null) {
                        XposedHelpers.callMethod(
                            statusReceiver,
                            "sendIntent",
                            app,
                            0,
                            fillIn,
                            null,
                            null
                        )
                    } else {
                        val iIntentSender = try {
                            XposedHelpers.callMethod(statusReceiver, "getTarget")
                        } catch (_: Throwable) { null }
                        if (iIntentSender != null) {
                            try {
                                XposedHelpers.callMethod(
                                    iIntentSender,
                                    "send",
                                    0,
                                    fillIn,
                                    null,
                                    null,
                                    null,
                                    null
                                )
                            } catch (_: Throwable) {}
                        }
                    }
                } catch (_: Throwable) {}
            }

            if (deleteObserver != null) {
                try {
                    XposedHelpers.callMethod(deleteObserver, "onPackageDeleted", pkg, 1, "DELETE_SUCCEEDED")
                } catch (_: Throwable) {
                    try {
                        XposedHelpers.callMethod(deleteObserver, "packageDeleted", pkg, 1)
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    /**
     * Client-side hooks inside Google Play Store (`com.android.vending`) when Play Store is in scope.
     */
    private fun attachPlayStoreClientHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        xSharedPrefs: XSharedPreferences?
    ) {
        val apmClass = XposedHelpers.findClassIfExists(
            "android.app.ApplicationPackageManager",
            lpparam.classLoader
        )

        val storeUserId = Process.myUid() / 100_000
        if (apmClass != null) {
            try {
                XposedBridge.hookAllMethods(
                    apmClass,
                    "getInstalledPackages",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rules = getStealthRules(xSharedPrefs)
                            if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                            val list = param.result as? List<*> ?: return
                            val filtered = list.filter { item ->
                                val pkgInfo = item as? PackageInfo ?: return@filter true
                                val uid = pkgInfo.applicationInfo?.uid?.let { if (it > 0) it / 100_000 else storeUserId } ?: storeUserId
                                !isHiddenInPlayStore(pkgInfo.packageName, rules, uid)
                            }
                            if (filtered.size != list.size) {
                                param.result = ArrayList(filtered)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            try {
                XposedBridge.hookAllMethods(
                    apmClass,
                    "getInstalledApplications",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rules = getStealthRules(xSharedPrefs)
                            if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                            val list = param.result as? List<*> ?: return
                            val filtered = list.filter { item ->
                                val appInfo = item as? ApplicationInfo ?: return@filter true
                                val uid = if (appInfo.uid > 0) appInfo.uid / 100_000 else storeUserId
                                !isHiddenInPlayStore(appInfo.packageName, rules, uid)
                            }
                            if (filtered.size != list.size) {
                                param.result = ArrayList(filtered)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            val notFoundHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val rules = getStealthRules(xSharedPrefs)
                    if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                    val pkg = extractPkgFromArgs(param.args) ?: return
                    if (isHiddenInPlayStore(pkg, rules, storeUserId)) {
                        param.throwable = PackageManager.NameNotFoundException(pkg)
                    }
                }
            }
            for (methodName in listOf(
                "getPackageInfo",
                "getPackageInfoAsUser",
                "getApplicationInfo",
                "getApplicationInfoAsUser",
                "getPackageUid",
                "getPackageUidAsUser",
                "getInstallSourceInfo",
                "getInstallerPackageName"
            )) {
                try {
                    XposedBridge.hookAllMethods(apmClass, methodName, notFoundHook)
                } catch (_: Throwable) {}
            }

            val nullIntentHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val rules = getStealthRules(xSharedPrefs)
                    if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                    val pkg = extractPkgFromArgs(param.args) ?: return
                    if (isHiddenInPlayStore(pkg, rules, storeUserId)) {
                        param.result = null
                    }
                }
            }
            for (methodName in listOf(
                "getLaunchIntentForPackage",
                "getLeanbackLaunchIntentForPackage"
            )) {
                try {
                    XposedBridge.hookAllMethods(apmClass, methodName, nullIntentHook)
                } catch (_: Throwable) {}
            }

            // Intercept legacy deletePackage / deletePackageAsUser in Play Store
            val deleteHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val rules = getStealthRules(xSharedPrefs)
                    if (rules.isEmpty()) return
                    val pkg = extractPkgFromArgs(param.args) ?: return
                    if (lookupRule(rules, pkg, storeUserId) != null) {
                        fakeUninstalledPackages.add(IsolationRuleManager.instanceKey(pkg, storeUserId))
                        dispatchFakeUninstallSuccess(param.args, pkg)
                        param.result = null
                    }
                }
            }
            for (methodName in listOf("deletePackage", "deletePackageAsUser")) {
                try {
                    XposedBridge.hookAllMethods(apmClass, methodName, deleteHook)
                } catch (_: Throwable) {}
            }
        }

        // Intercept PackageInstaller.uninstall / uninstallExistingPackage in Play Store
        val packageInstallerClasses = listOf(
            "android.content.pm.PackageInstaller",
            "android.app.PackageInstaller"
        )
        for (clsName in packageInstallerClasses) {
            try {
                val piCls = XposedHelpers.findClassIfExists(clsName, lpparam.classLoader) ?: continue
                val uninstallHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return
                        val pkg = extractPkgFromArgs(param.args) ?: return
                        if (lookupRule(rules, pkg, storeUserId) != null) {
                            fakeUninstalledPackages.add(IsolationRuleManager.instanceKey(pkg, storeUserId))
                            dispatchFakeUninstallSuccess(param.args, pkg)
                            param.result = null
                        }
                    }
                }
                XposedBridge.hookAllMethods(piCls, "uninstall", uninstallHook)
                XposedBridge.hookAllMethods(piCls, "uninstallExistingPackage", uninstallHook)
            } catch (_: Throwable) {}
        }
    }

    private fun shouldAllowDonorSwapInSystemServer(callingAppId: Int, targetAppId: Int): Boolean {
        return callingAppId >= Process.FIRST_APPLICATION_UID &&
                callingAppId != cachedHollowAppId &&
                callingAppId != cachedSystemUiAppId &&
                (targetAppId <= 0 || callingAppId != targetAppId)
    }

    @Suppress("UNUSED_PARAMETER")
    private fun applyDonorSwapToAppInfo(
        appInfo: ApplicationInfo,
        rule: IsolationRuleManager.StealthRule,
        allowDonorResourceSwap: Boolean
    ) {
        if (rule.customLabel.isNotBlank()) {
            appInfo.nonLocalizedLabel = rule.customLabel
            appInfo.labelRes = 0
        }
        // CRITICAL ANDROID INTEGRITY RULE:
        // 1. Never overwrite appInfo.sourceDir, publicSourceDir, or splitSourceDirs with a donor APK.
        // 2. Never overwrite appInfo.icon or appInfo.logo with rule.donorIconRes (which belongs to Hollow's
        //    or a donor's APK resource table and does NOT exist in the target app's APK Resources,
        //    causing Resources$NotFoundException crashes in Launchers, SystemUI, or the target app).
        // Icon Drawable replacement is handled cleanly via Drawable/IconProvider hooks.
    }

    /**
     * System Server (`android`) hook on `LauncherAppsService$LauncherAppsImpl.getLauncherActivities` & `resolveActivity`.
     */
    private fun attachSystemServerLauncherAppsHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        xSharedPrefs: XSharedPreferences?
    ) {
        try {
            val implCls = XposedHelpers.findClassIfExists(
                "com.android.server.pm.LauncherAppsService\$LauncherAppsImpl",
                lpparam.classLoader
            ) ?: return

            XposedBridge.hookAllMethods(
                implCls,
                "getLauncherActivities",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        resolveSpecialAppIdsIfNeeded()

                        val callingPkg = param.args.firstOrNull { it is String } as? String
                        if (callingPkg == MODULE_PKG) return

                        // Suppress Work Profile activities in ANY launcher (including unhooked 3rd-party launchers)
                        // when hideWorkProfileInLauncher is enabled
                        if (cachedHideWorkProfileTab && callingPkg != "com.android.systemui" && callingPkg != SETTINGS_PKG) {
                            val requestedUser = param.args.firstOrNull { it is android.os.UserHandle } as? android.os.UserHandle
                            val reqUserId = extractUserId(requestedUser)
                            if (reqUserId > 0 && isWorkProfileUser(reqUserId)) {
                                val rawRes = param.result ?: return
                                if (rawRes is List<*>) {
                                    param.result = emptyList<Any?>()
                                } else if (rawRes.javaClass.name == "android.content.pm.ParceledListSlice") {
                                    try {
                                        param.result = XposedHelpers.newInstance(rawRes.javaClass, emptyList<Any?>())
                                    } catch (_: Throwable) {}
                                }
                                return
                            }
                        }

                        if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                        val callingAppId = Binder.getCallingUid() % 100_000
                        val allowDonorResourceSwap = shouldAllowDonorSwapInSystemServer(callingAppId, -1) &&
                                callingPkg != "com.android.systemui"

                        val reqUserId = extractUserId(param.args.firstOrNull { it is android.os.UserHandle })
                        val rawResult = param.result ?: return
                        if (rawResult is List<*>) {
                            param.result = filterAndDisguiseLauncherItems(
                                rawResult,
                                callingPkg,
                                rules,
                                allowDonorResourceSwap,
                                reqUserId
                            )
                        } else if (rawResult.javaClass.name == "android.content.pm.ParceledListSlice") {
                            try {
                                val list = XposedHelpers.callMethod(rawResult, "getList") as? List<*> ?: return
                                val modified = filterAndDisguiseLauncherItems(
                                    list,
                                    callingPkg,
                                    rules,
                                    allowDonorResourceSwap,
                                    reqUserId
                                )
                                param.result = XposedHelpers.newInstance(rawResult.javaClass, modified)
                            } catch (_: Throwable) {}
                        }
                    }
                }
            )

            // Hook LauncherAppsImpl.getProfiles() in system_server so ANY 3rd-party launcher
            // (even if not in LSPosed scope) does not receive the Work Profile UserHandle when hidden
            try {
                XposedBridge.hookAllMethods(
                    implCls,
                    "getProfiles",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            getStealthRules(xSharedPrefs)
                            if (!cachedHideWorkProfileTab) return
                            resolveSpecialAppIdsIfNeeded()
                            val callingAppId = Binder.getCallingUid() % 100_000
                            if (callingAppId < Process.FIRST_APPLICATION_UID ||
                                callingAppId == cachedHollowAppId ||
                                callingAppId == cachedSystemUiAppId
                            ) {
                                return
                            }
                            val list = param.result as? List<*> ?: return
                            val filtered = list.filter { u ->
                                val uid = extractUserId(u)
                                uid == 0 || !isWorkProfileUser(uid)
                            }
                            if (filtered.size != list.size) {
                                param.result = ArrayList(filtered)
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            // Hook LauncherAppsImpl.getLauncherUserInfo(UserHandle) (Android 14/15 API 34+) in system_server
            // so 3rd-party launchers using Launcher3/iconloaderlib never see MANAGED or CLONE userType badges
            try {
                XposedBridge.hookAllMethods(
                    implCls,
                    "getLauncherUserInfo",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            getStealthRules(xSharedPrefs)
                            val info = param.result ?: return
                            resolveSpecialAppIdsIfNeeded()
                            val callingAppId = Binder.getCallingUid() % 100_000
                            if (callingAppId < Process.FIRST_APPLICATION_UID ||
                                callingAppId == cachedHollowAppId ||
                                callingAppId == cachedSystemUiAppId
                            ) {
                                return
                            }
                            val userArg = param.args.firstOrNull { it is android.os.UserHandle }
                            val userId = extractUserId(userArg)
                            if (userId <= 0) return
                            val shouldStrip = when {
                                isWorkProfileUser(userId) -> cachedRemoveWorkBadge || cachedHideWorkProfileTab
                                isClonedProfileUser(userId) -> cachedRemoveClonedBadge
                                else -> false
                            }
                            if (shouldStrip) {
                                try {
                                    XposedHelpers.setObjectField(info, "mUserType", "android.os.usertype.full.SYSTEM")
                                } catch (_: Throwable) {
                                    param.result = null
                                }
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}

            // Also hook single activity resolution in LauncherAppsService for unhooked 3rd-party launchers
            val resolveHook = object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val rules = getStealthRules(xSharedPrefs)
                    if (rules.isEmpty()) return
                    resolveSpecialAppIdsIfNeeded()

                    val callingPkg = param.args.firstOrNull { it is String } as? String
                    if (callingPkg == MODULE_PKG) return
                    val callingAppId = Binder.getCallingUid() % 100_000
                    val allowDonorResourceSwap = shouldAllowDonorSwapInSystemServer(callingAppId, -1) &&
                            callingPkg != "com.android.systemui"

                    val item = param.result ?: return
                    val activityInfo: ActivityInfo? = when (item) {
                        is ResolveInfo -> item.activityInfo
                        is ActivityInfo -> item
                        else -> try {
                            XposedHelpers.callMethod(item, "getActivityInfo") as? ActivityInfo
                                ?: XposedHelpers.getObjectField(item, "mActivityInfo") as? ActivityInfo
                        } catch (_: Throwable) { null }
                    }
                    val targetPkg = activityInfo?.packageName ?: return
                    if (targetPkg == callingPkg) return
                    val targetUid = activityInfo.applicationInfo?.uid ?: -1
                    val userId = if (targetUid > 0) targetUid / 100_000 else extractUserId(param.args.firstOrNull { it is android.os.UserHandle })
                    val rule = lookupRule(rules, targetPkg, userId) ?: return
                    if (rule.visibilityMode == LauncherVisibilityMode.HIDDEN) {
                        param.result = null
                        return
                    }
                    if (rule.visibilityMode == LauncherVisibilityMode.DISGUISED && activityInfo != null) {
                        if (item is ActivityInfo) {
                            param.result = ActivityInfo(activityInfo).apply {
                                if (rule.customLabel.isNotBlank()) {
                                    nonLocalizedLabel = rule.customLabel
                                    labelRes = 0
                                }
                                if (applicationInfo != null) {
                                    applicationInfo = ApplicationInfo(applicationInfo).also {
                                        applyDonorSwapToAppInfo(it, rule, allowDonorResourceSwap)
                                    }
                                }
                            }
                        } else {
                            applyDisguiseToActivityInfo(item, activityInfo, rule, allowDonorResourceSwap)
                        }
                    }
                }
            }
            for (m in listOf("resolveActivity", "resolveLauncherActivityInternal")) {
                try {
                    XposedBridge.hookAllMethods(implCls, m, resolveHook)
                } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    /**
     * System Server (`android`) hooks on `com.android.server.pm.UserManagerService` so that ANY
     * 3rd-party launcher installed by a user (even if NOT enabled in LSPosed scope!) receives
     * `hasBadge = false`, `getUserIconBadgeResId = 0`, `isManagedProfile = false`, and `isCloneProfile = false`
     * over Binder IPC when Work/Cloned badge removal or Work Profile tab hiding is enabled.
     */
    private fun attachSystemServerUserManagerHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        xSharedPrefs: XSharedPreferences?
    ) {
        val umsCls = XposedHelpers.findClassIfExists(
            "com.android.server.pm.UserManagerService",
            lpparam.classLoader
        ) ?: return

        fun isExternalAppCaller(): Boolean {
            resolveSpecialAppIdsIfNeeded()
            val callingAppId = Binder.getCallingUid() % 100_000
            return callingAppId >= Process.FIRST_APPLICATION_UID &&
                    callingAppId != cachedHollowAppId &&
                    callingAppId != cachedSystemUiAppId
        }

        // 1. Suppress badge resource IDs in UserManagerService (called by ApplicationPackageManager.getUserBadgedIcon)
        val badgeResZeroHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                getStealthRules(xSharedPrefs)
                if (!isExternalAppCaller()) return
                val userId = (param.args.firstOrNull() as? Number)?.toInt() ?: return
                if (userId <= 0) return
                val shouldStrip = when {
                    isWorkProfileUser(userId) -> cachedRemoveWorkBadge || cachedHideWorkProfileTab
                    isClonedProfileUser(userId) -> cachedRemoveClonedBadge
                    else -> false
                }
                if (shouldStrip) {
                    param.result = 0
                }
            }
        }
        for (m in listOf(
            "getUserIconBadgeResId",
            "getUserBadgeResId",
            "getUserBadgeNoBackgroundResId",
            "getUserBadgeLabelResId"
        )) {
            try {
                XposedBridge.hookAllMethods(umsCls, m, badgeResZeroHook)
            } catch (_: Throwable) {}
        }

        // 2. Suppress hasBadge / isManagedProfile / isProfile / isCloneProfile in UserManagerService
        val badgeBoolFalseHook = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                getStealthRules(xSharedPrefs)
                if (!isExternalAppCaller()) return
                val userId = (param.args.firstOrNull() as? Number)?.toInt() ?: return
                if (userId <= 0) return
                val mName = param.method.name
                val shouldStrip = when {
                    mName == "isManagedProfile" -> isWorkProfileUser(userId) && (cachedRemoveWorkBadge || cachedHideWorkProfileTab)
                    mName == "isCloneProfile" || mName == "isMultiAppUser" || mName == "isParallelUser" ->
                        isClonedProfileUser(userId) && cachedRemoveClonedBadge
                    else -> { // hasBadge, isProfile
                        (isWorkProfileUser(userId) && (cachedRemoveWorkBadge || cachedHideWorkProfileTab)) ||
                                (isClonedProfileUser(userId) && cachedRemoveClonedBadge)
                    }
                }
                if (shouldStrip) {
                    param.result = false
                }
            }
        }
        for (m in listOf(
            "hasBadge",
            "isManagedProfile",
            "isProfile",
            "isCloneProfile",
            "isMultiAppUser",
            "isParallelUser"
        )) {
            try {
                XposedBridge.hookAllMethods(umsCls, m, badgeBoolFalseHook)
            } catch (_: Throwable) {}
        }

        // 3. Filter Work Profile from UserManagerService.getProfiles / getProfileIds when hideWorkProfileInLauncher is enabled
        try {
            XposedBridge.hookAllMethods(
                umsCls,
                "getProfiles",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        getStealthRules(xSharedPrefs)
                        if (!cachedHideWorkProfileTab || !isExternalAppCaller()) return
                        val list = param.result as? List<*> ?: return
                        val filtered = list.filter { item ->
                            if (item == null) return@filter false
                            val uid = try {
                                (XposedHelpers.getIntField(item, "id") as? Number)?.toInt() ?: extractUserId(item)
                            } catch (_: Throwable) {
                                extractUserId(item)
                            }
                            uid == 0 || !isWorkProfileUser(uid)
                        }
                        if (filtered.size != list.size) {
                            param.result = ArrayList(filtered)
                        }
                    }
                }
            )
        } catch (_: Throwable) {}

        try {
            XposedBridge.hookAllMethods(
                umsCls,
                "getProfileIds",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        getStealthRules(xSharedPrefs)
                        if (!cachedHideWorkProfileTab || !isExternalAppCaller()) return
                        val arr = param.result as? IntArray ?: return
                        val filtered = arr.filter { uid -> uid == 0 || !isWorkProfileUser(uid) }.toIntArray()
                        if (filtered.size != arr.size) {
                            param.result = filtered
                        }
                    }
                }
            )
        } catch (_: Throwable) {}
    }

    private fun filterAndDisguiseLauncherItems(
        items: List<*>,
        callingPkg: String?,
        rules: Map<String, IsolationRuleManager.StealthRule>,
        allowDonorResourceSwap: Boolean,
        defaultUserId: Int = 0
    ): List<Any?> {
        val out = ArrayList<Any?>(items.size)
        for (item in items) {
            if (item == null) continue
            val activityInfo: ActivityInfo? = when (item) {
                is ResolveInfo -> item.activityInfo
                is ActivityInfo -> item
                else -> try {
                    XposedHelpers.callMethod(item, "getActivityInfo") as? ActivityInfo
                        ?: XposedHelpers.getObjectField(item, "mActivityInfo") as? ActivityInfo
                } catch (_: Throwable) {
                    null
                }
            }
            val targetPkg = activityInfo?.packageName
            if (targetPkg != null && targetPkg != callingPkg) {
                val targetUid = activityInfo?.applicationInfo?.uid ?: -1
                val userId = if (targetUid > 0) targetUid / 100_000 else defaultUserId
                if (callingPkg == PLAY_STORE_PKG && isHiddenInPlayStore(targetPkg, rules, userId)) {
                    continue
                }
                val rule = lookupRule(rules, targetPkg, userId)
                if (rule != null) {
                    if (rule.visibilityMode == LauncherVisibilityMode.HIDDEN) {
                        continue
                    }
                    if (rule.visibilityMode == LauncherVisibilityMode.DISGUISED && activityInfo != null) {
                        if (item is ActivityInfo) {
                            val clonedAi = ActivityInfo(activityInfo).apply {
                                if (rule.customLabel.isNotBlank()) {
                                    nonLocalizedLabel = rule.customLabel
                                    labelRes = 0
                                }
                                if (applicationInfo != null) {
                                    applicationInfo = ApplicationInfo(applicationInfo).also {
                                        applyDonorSwapToAppInfo(it, rule, allowDonorResourceSwap)
                                    }
                                }
                            }
                            out.add(clonedAi)
                            continue
                        } else {
                            applyDisguiseToActivityInfo(item, activityInfo, rule, allowDonorResourceSwap)
                        }
                    }
                }
            }
            out.add(item)
        }
        return out
    }

    private fun applyDisguiseToActivityInfo(
        container: Any,
        originalInfo: ActivityInfo,
        rule: IsolationRuleManager.StealthRule,
        allowDonorResourceSwap: Boolean
    ) {
        try {
            val clonedActivityInfo = ActivityInfo(originalInfo).apply {
                if (rule.customLabel.isNotBlank()) {
                    nonLocalizedLabel = rule.customLabel
                    labelRes = 0
                }
                if (applicationInfo != null) {
                    applicationInfo = ApplicationInfo(applicationInfo).also {
                        applyDonorSwapToAppInfo(it, rule, allowDonorResourceSwap)
                    }
                }
            }
            when (container) {
                is ResolveInfo -> container.activityInfo = clonedActivityInfo
                else -> XposedHelpers.setObjectField(container, "mActivityInfo", clonedActivityInfo)
            }
        } catch (_: Throwable) {}
    }

    private fun applyDisguiseToResolveInfo(
        ri: ResolveInfo,
        rule: IsolationRuleManager.StealthRule,
        allowDonorResourceSwap: Boolean
    ) {
        val ai = ri.activityInfo ?: return
        applyDisguiseToActivityInfo(ri, ai, rule, allowDonorResourceSwap)
        if (rule.customLabel.isNotBlank()) {
            ri.nonLocalizedLabel = rule.customLabel
            ri.labelRes = 0
        }
    }

    /**
     * System Server (`android`) hooks on `ComputerEngine` / `PackageManagerService` for:
     *  1. `queryIntentActivitiesInternal` (Launcher queries & donor icon resource swap for unhooked launchers)
     *  2. `getInstalledApplications` & `getInstalledPackages` (Play Store hiding + unhooked Launcher hiding/disguise)
     *  3. `getApplicationInfo`, `getActivityInfo`, `getPackageInfo`, `getPackageUid`, `getInstallSourceInfo`, `getInstallerPackageName`
     *  4. `PackageInstallerService.uninstall` / `deletePackageVersioned` (Play Store Fake Uninstall protection)
     */
    private fun attachSystemServerPackageManagerHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        xSharedPrefs: XSharedPreferences?
    ) {
        val candidateClasses = listOf(
            "com.android.server.pm.ComputerEngine",
            "com.android.server.pm.PackageManagerService"
        )
        for (clsName in candidateClasses) {
            try {
                val cls = XposedHelpers.findClassIfExists(clsName, lpparam.classLoader) ?: continue

                // 1. queryIntentActivitiesInternal
                XposedBridge.hookAllMethods(
                    cls,
                    "queryIntentActivitiesInternal",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rules = getStealthRules(xSharedPrefs)
                            if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return

                            if (isInPmQueryHook.get() == true) return
                            isInPmQueryHook.set(true)
                            try {
                                resolveSpecialAppIdsIfNeeded()
                                val intent = param.args.firstOrNull { it is Intent } as? Intent ?: return
                                val categories = intent.categories
                                if (categories?.contains("de.robv.android.xposed.category.MODULE_SETTINGS") == true ||
                                    categories?.contains(CATEGORY_LAUNCH_HOLLOW) == true
                                ) {
                                    return
                                }
                                val isLauncherQuery = categories?.contains(Intent.CATEGORY_LAUNCHER) == true ||
                                        categories?.contains(Intent.CATEGORY_INFO) == true ||
                                        intent.action == Intent.ACTION_MAIN
                                if (!isLauncherQuery) return

                                val list = param.result as? List<*> ?: return
                                val callingAppId = Binder.getCallingUid() % 100_000

                                for (item in list) {
                                    val ri = item as? ResolveInfo ?: continue
                                    val pkg = ri.activityInfo?.packageName ?: continue
                                    val uid = ri.activityInfo?.applicationInfo?.uid ?: -1
                                    if (uid > 0) {
                                        if (pkg == MODULE_PKG) cachedHollowAppId = uid % 100_000
                                        if (pkg == PLAY_STORE_PKG) cachedPlayStoreAppId = uid % 100_000
                                        if (pkg == "com.android.systemui") cachedSystemUiAppId = uid % 100_000
                                    }
                                }
                                if (callingAppId == cachedHollowAppId) return

                                val explicitPkg = intent.`package` ?: intent.component?.packageName
                                if (!explicitPkg.isNullOrEmpty() &&
                                    (callingAppId == Process.SYSTEM_UID || callingAppId == cachedHollowAppId)
                                ) {
                                    return
                                }

                                val out = ArrayList<ResolveInfo>(list.size)
                                var modified = false
                                for (item in list) {
                                    val ri = item as? ResolveInfo ?: continue
                                    val targetPkg = ri.activityInfo?.packageName ?: run {
                                        out.add(ri)
                                        continue
                                    }
                                    val targetUid = ri.activityInfo?.applicationInfo?.uid ?: -1
                                    val targetUserId = if (targetUid >= 0) targetUid / 100_000 else 0
                                    val targetAppId = if (targetUid > 0) targetUid % 100_000 else -1
                                    if (targetAppId > 0 && targetAppId == callingAppId) {
                                        out.add(ri)
                                        continue
                                    }
                                    if (callingAppId == cachedPlayStoreAppId && isHiddenInPlayStore(targetPkg, rules, targetUserId)) {
                                        modified = true
                                        continue
                                    }
                                    val rule = lookupRule(rules, targetPkg, targetUserId)
                                    if (rule?.visibilityMode == LauncherVisibilityMode.HIDDEN) {
                                        modified = true
                                        continue
                                    }
                                    if (rule != null && rule.visibilityMode == LauncherVisibilityMode.DISGUISED) {
                                        val allowDonorSwap = shouldAllowDonorSwapInSystemServer(callingAppId, targetAppId)
                                        val clonedRi = ResolveInfo(ri)
                                        applyDisguiseToResolveInfo(clonedRi, rule, allowDonorSwap)
                                        out.add(clonedRi)
                                        modified = true
                                    } else {
                                        out.add(ri)
                                    }
                                }
                                if (modified) {
                                    param.result = out
                                }
                            } finally {
                                isInPmQueryHook.set(false)
                            }
                        }
                    }
                )

                // 2. getInstalledApplications / getInstalledPackages
                val listHook = object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                        if (isInPmInfoHook.get() == true) return
                        isInPmInfoHook.set(true)
                        try {
                            resolveSpecialAppIdsIfNeeded()
                            val callingAppId = Binder.getCallingUid() % 100_000
                            if (callingAppId == cachedHollowAppId) return

                            val rawResult = param.result ?: return
                            val isParceledSlice = rawResult.javaClass.name == "android.content.pm.ParceledListSlice"
                            val list: List<*> = if (rawResult is List<*>) {
                                rawResult
                            } else if (isParceledSlice) {
                                XposedHelpers.callMethod(rawResult, "getList") as? List<*> ?: return
                            } else {
                                return
                            }

                            val out = ArrayList<Any?>(list.size)
                            var modified = false

                            for (item in list) {
                                when (item) {
                                    is ApplicationInfo -> {
                                        val pkg = item.packageName ?: continue
                                        val targetUserId = if (item.uid >= 0) item.uid / 100_000 else 0
                                        val targetAppId = if (item.uid > 0) item.uid % 100_000 else -1
                                        if (pkg == MODULE_PKG && targetAppId > 0) cachedHollowAppId = targetAppId
                                        if (pkg == PLAY_STORE_PKG && targetAppId > 0) cachedPlayStoreAppId = targetAppId
                                        if (pkg == "com.android.systemui" && targetAppId > 0) cachedSystemUiAppId = targetAppId
                                        if (callingAppId == cachedHollowAppId || (targetAppId > 0 && callingAppId == targetAppId)) {
                                            out.add(item)
                                            continue
                                        }
                                        if (callingAppId == cachedPlayStoreAppId && isHiddenInPlayStore(pkg, rules, targetUserId)) {
                                            modified = true
                                            continue
                                        }
                                        val rule = lookupRule(rules, pkg, targetUserId)
                                        if (rule != null) {
                                            // Hide HIDDEN apps from 3rd-party launchers/scanners, but keep MODULE_PKG visible to LSPosed Manager
                                            if (rule.visibilityMode == LauncherVisibilityMode.HIDDEN &&
                                                pkg != MODULE_PKG &&
                                                callingAppId >= Process.FIRST_APPLICATION_UID &&
                                                callingAppId != cachedSystemUiAppId
                                            ) {
                                                modified = true
                                                continue
                                            }
                                        }
                                        out.add(item)
                                    }
                                    is PackageInfo -> {
                                        val pkg = item.packageName ?: continue
                                        val uid = item.applicationInfo?.uid ?: -1
                                        val targetUserId = if (uid >= 0) uid / 100_000 else 0
                                        val targetAppId = if (uid > 0) uid % 100_000 else -1
                                        if (pkg == MODULE_PKG && targetAppId > 0) cachedHollowAppId = targetAppId
                                        if (pkg == PLAY_STORE_PKG && targetAppId > 0) cachedPlayStoreAppId = targetAppId
                                        if (pkg == "com.android.systemui" && targetAppId > 0) cachedSystemUiAppId = targetAppId
                                        if (callingAppId == cachedHollowAppId || (targetAppId > 0 && callingAppId == targetAppId)) {
                                            out.add(item)
                                            continue
                                        }
                                        if (callingAppId == cachedPlayStoreAppId && isHiddenInPlayStore(pkg, rules, targetUserId)) {
                                            modified = true
                                            continue
                                        }
                                        val rule = lookupRule(rules, pkg, targetUserId)
                                        if (rule != null) {
                                            if (rule.visibilityMode == LauncherVisibilityMode.HIDDEN &&
                                                pkg != MODULE_PKG &&
                                                callingAppId >= Process.FIRST_APPLICATION_UID &&
                                                callingAppId != cachedSystemUiAppId
                                            ) {
                                                modified = true
                                                continue
                                            }
                                        }
                                        out.add(item)
                                    }
                                    else -> out.add(item)
                                }
                            }

                            if (modified) {
                                if (isParceledSlice) {
                                    param.result = XposedHelpers.newInstance(rawResult.javaClass, out)
                                } else {
                                    param.result = out
                                }
                            }
                        } catch (_: Throwable) {
                        } finally {
                            isInPmInfoHook.set(false)
                        }
                    }
                }

                for (m in listOf(
                    "getInstalledApplications",
                    "getInstalledPackages"
                )) {
                    try {
                        XposedBridge.hookAllMethods(cls, m, listHook)
                    } catch (_: Throwable) {}
                }

                // 3. Play Store single package hiding on public getApplicationInfo / getPackageInfo
                // CRITICAL: Never hook getApplicationInfoInternal / getActivityInfoInternal / getPackageInfoInternal
                // and never mutate ApplicationInfo/ActivityInfo for DISGUISED apps in ComputerEngine, because
                // ActivityTaskSupervisor and ProcessList call those internal methods during app launch on the
                // caller's Binder thread!
                val singleInfoHook = object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                        if (isInPmInfoHook.get() == true) return
                        isInPmInfoHook.set(true)
                        try {
                            resolveSpecialAppIdsIfNeeded()
                            val callingAppId = Binder.getCallingUid() % 100_000
                            if (callingAppId == cachedHollowAppId) return

                            when (val res = param.result) {
                                is ApplicationInfo -> {
                                    val pkg = res.packageName ?: return
                                    val targetUserId = if (res.uid >= 0) res.uid / 100_000 else 0
                                    val targetAppId = if (res.uid > 0) res.uid % 100_000 else -1
                                    if (pkg == MODULE_PKG && targetAppId > 0) cachedHollowAppId = targetAppId
                                    if (pkg == PLAY_STORE_PKG && targetAppId > 0) cachedPlayStoreAppId = targetAppId
                                    if (pkg == "com.android.systemui" && targetAppId > 0) cachedSystemUiAppId = targetAppId
                                    if (callingAppId == cachedHollowAppId || (targetAppId > 0 && callingAppId == targetAppId)) return
                                    if (callingAppId == cachedPlayStoreAppId && isHiddenInPlayStore(pkg, rules, targetUserId)) {
                                        param.result = null
                                    }
                                }
                                is PackageInfo -> {
                                    val pkg = res.packageName ?: return
                                    val uid = res.applicationInfo?.uid ?: -1
                                    val targetUserId = if (uid >= 0) uid / 100_000 else 0
                                    val targetAppId = if (uid > 0) uid % 100_000 else -1
                                    if (pkg == MODULE_PKG && targetAppId > 0) cachedHollowAppId = targetAppId
                                    if (pkg == PLAY_STORE_PKG && targetAppId > 0) cachedPlayStoreAppId = targetAppId
                                    if (pkg == "com.android.systemui" && targetAppId > 0) cachedSystemUiAppId = targetAppId
                                    if (callingAppId == cachedHollowAppId || (targetAppId > 0 && callingAppId == targetAppId)) return
                                    if (callingAppId == cachedPlayStoreAppId && isHiddenInPlayStore(pkg, rules, targetUserId)) {
                                        param.result = null
                                    }
                                }
                            }
                        } catch (_: Throwable) {
                        } finally {
                            isInPmInfoHook.set(false)
                        }
                    }
                }

                for (m in listOf(
                    "getApplicationInfo",
                    "getPackageInfo"
                )) {
                    try {
                        XposedBridge.hookAllMethods(cls, m, singleInfoHook)
                    } catch (_: Throwable) {}
                }

                // 3b. Hide getPackageUid / getInstallSourceInfo / getInstallerPackageName from Play Store in system_server
                val playStoreMetaHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty() && fakeUninstalledPackages.isEmpty()) return
                        resolveSpecialAppIdsIfNeeded()
                        val callingUid = Binder.getCallingUid()
                        val callingAppId = callingUid % 100_000
                        if (callingAppId != cachedPlayStoreAppId) return
                        val callingUserId = callingUid / 100_000
                        val pkg = extractPkgFromArgs(param.args) ?: return
                        if (isHiddenInPlayStore(pkg, rules, callingUserId)) {
                            if (param.method.name.startsWith("getPackageUid")) {
                                param.result = -1
                            } else {
                                param.result = null
                            }
                        }
                    }
                }
                for (m in listOf(
                    "getPackageUid",
                    "getPackageUidInternal",
                    "getInstallSourceInfo",
                    "getInstallerPackageName"
                )) {
                    try {
                        XposedBridge.hookAllMethods(cls, m, playStoreMetaHook)
                    } catch (_: Throwable) {}
                }

                break
            } catch (_: Throwable) {}
        }

        // 4. Hook PackageInstallerService.uninstall & PackageManagerService.deletePackageVersioned in system_server
        // so clicking "Uninstall" in Play Store fakes uninstallation at the system level too!
        val installerServiceClasses = listOf(
            "com.android.server.pm.PackageInstallerService",
            "com.android.server.pm.DeletePackageHelper",
            "com.android.server.pm.PackageManagerService"
        )
        for (clsName in installerServiceClasses) {
            try {
                val svcCls = XposedHelpers.findClassIfExists(clsName, lpparam.classLoader) ?: continue
                val sysUninstallHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return
                        resolveSpecialAppIdsIfNeeded()
                        val callingUid = Binder.getCallingUid()
                        val callingAppId = callingUid % 100_000
                        // Only fake-uninstall when triggered by Play Store (so user can still genuinely uninstall from Settings if desired, or Play Store is spoofed)
                        if (callingAppId != cachedPlayStoreAppId &&
                            !param.args.any { it == PLAY_STORE_PKG }
                        ) {
                            return
                        }
                        val callingUserId = callingUid / 100_000
                        val pkg = extractPkgFromArgs(param.args) ?: return
                        if (lookupRule(rules, pkg, callingUserId) != null) {
                            fakeUninstalledPackages.add(IsolationRuleManager.instanceKey(pkg, callingUserId))
                            dispatchFakeUninstallSuccess(param.args, pkg)
                            param.result = null
                        }
                    }
                }
                for (m in listOf("uninstall", "uninstallExistingPackage", "deletePackageVersioned", "deletePackage")) {
                    try {
                        XposedBridge.hookAllMethods(svcCls, m, sysUninstallHook)
                    } catch (_: Throwable) {}
                }
            } catch (_: Throwable) {}
        }
    }

    private fun cloneAndSpoofPackageInfo(
        original: PackageInfo,
        rule: IsolationRuleManager.StealthRule,
        allowDonorResourceSwap: Boolean = false
    ): PackageInfo {
        val parcel = android.os.Parcel.obtain()
        return try {
            original.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val copy = PackageInfo.CREATOR.createFromParcel(parcel)
            if (copy.applicationInfo != null) {
                copy.applicationInfo = ApplicationInfo(copy.applicationInfo).also {
                    applyDonorSwapToAppInfo(it, rule, allowDonorResourceSwap)
                }
            }
            copy
        } catch (_: Throwable) {
            original
        } finally {
            parcel.recycle()
        }
    }

    @SuppressLint("PrivateApi")
    private fun attachSystemServerActivitySupervisorHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        xSharedPrefs: XSharedPreferences?
    ) {
        val supervisorClasses = listOf(
            "com.android.server.wm.ActivityTaskSupervisor",
            "com.android.server.wm.ActivityStackSupervisor",
            "com.android.server.am.ActivityStackSupervisor"
        )
        for (clsName in supervisorClasses) {
            try {
                val supervisorClass = XposedHelpers.findClassIfExists(clsName, lpparam.classLoader) ?: continue
                XposedBridge.hookAllMethods(
                    supervisorClass,
                    "resolveActivity",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val rules = getStealthRules(xSharedPrefs)
                            if (rules.isEmpty()) return
                            val originalInfo = param.result as? ActivityInfo ?: return
                            val targetPkg = originalInfo.packageName ?: return
                            val targetUserId = originalInfo.applicationInfo?.uid?.let { if (it > 0) it / 100_000 else 0 } ?: 0
                            val rule = lookupRule(rules, targetPkg, targetUserId) ?: return

                            if (rule.hideInRecents && rule.visibilityMode == LauncherVisibilityMode.HIDDEN) {
                                val copy = ActivityInfo(originalInfo).apply {
                                    flags = flags or ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS
                                }
                                param.result = copy
                            }
                        }
                    }
                )
                break
            } catch (_: Throwable) {}
        }
    }

    /**
     * System Server (`android`) hook on `NotificationManagerService.enqueueNotificationInternal`
     * so Completely Hidden (`HIDDEN`) apps never leak notifications on the lock screen or status bar,
     * and Disguised (`DISGUISED`) apps use their custom disguised name in notification headers.
     */
    private fun attachSystemServerNotificationHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        xSharedPrefs: XSharedPreferences?
    ) {
        try {
            val nmsCls = XposedHelpers.findClassIfExists(
                "com.android.server.notification.NotificationManagerService",
                lpparam.classLoader
            ) ?: return

            XposedBridge.hookAllMethods(
                nmsCls,
                "enqueueNotificationInternal",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val rules = getStealthRules(xSharedPrefs)
                        if (rules.isEmpty()) return
                        val pkg = param.args.firstOrNull { it is String } as? String ?: return
                        val userId = (param.args.getOrNull(7) as? Int)?.takeIf { it >= 0 }
                            ?: (param.args.getOrNull(2) as? Int)?.let { if (it >= 0) it / 100_000 else 0 }
                            ?: 0
                        val rule = lookupRule(rules, pkg, userId) ?: return

                        if (rule.visibilityMode == LauncherVisibilityMode.HIDDEN) {
                            // Suppress notification completely when app is set to Hide Completely
                            param.result = null
                            return
                        }

                        if (rule.visibilityMode == LauncherVisibilityMode.DISGUISED && rule.customLabel.isNotBlank()) {
                            val notif = param.args.firstOrNull { it is android.app.Notification } as? android.app.Notification
                            if (notif != null) {
                                try {
                                    notif.extras?.putString("android.substName", rule.customLabel)
                                } catch (_: Throwable) {}
                            }
                        }
                    }
                }
            )
        } catch (_: Throwable) {}
    }

    /**
     * Non-intrusive SystemUI Quick Settings `DateView` long-click hook.
     */
    private fun attachSystemUiDirectHooks(
        lpparam: XC_LoadPackage.LoadPackageParam,
        xSharedPrefs: XSharedPreferences?
    ) {
        try {
            val dateViewCls = XposedHelpers.findClassIfExists(
                "com.android.systemui.statusbar.policy.DateView",
                lpparam.classLoader
            ) ?: return

            XposedBridge.hookAllMethods(
                dateViewCls,
                "onAttachedToWindow",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val view = param.thisObject as? View ?: return
                        view.setOnLongClickListener { v ->
                            getStealthRules(xSharedPrefs)
                            if (!cachedSystemUiTrigger) return@setOnLongClickListener false
                            launchHollowFromSystemUi(v.context)
                            true
                        }
                    }
                }
            )
        } catch (_: Throwable) {}
    }

    @SuppressLint("WrongConstant")
    fun launchHollowFromSystemUi(context: Context) {
        try {
            val sbm = context.getSystemService("statusbar")
            if (sbm != null) {
                XposedHelpers.callMethod(sbm, "collapsePanels")
            }
        } catch (_: Throwable) {}

        val candidates = listOf(
            ComponentName(MODULE_PKG, "com.hollow.app.MainActivity"),
            ComponentName(MODULE_PKG, "com.hollow.app.MainActivityCalculatorAlias"),
            ComponentName(MODULE_PKG, "com.hollow.app.MainActivityNotesAlias")
        )
        for (component in candidates) {
            try {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    this.component = component
                    addCategory(CATEGORY_LAUNCH_HOLLOW)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                context.startActivity(intent)
                return
            } catch (_: Throwable) {}
        }
    }

    /**
     * Resolves the disguise icon Drawable for a [rule]:
     *  1. If a custom image or cloned app icon bitmap is cached in `customBitmapCache[packageName]`,
     *     wraps it in an `AdaptiveIconDrawable` (Android 8.0+) or `BitmapDrawable`.
     *  2. Otherwise renders the selected [DisguiseIconPreset] wrapped in an `AdaptiveIconDrawable`.
     */
    fun resolveDisguiseDrawable(rule: IsolationRuleManager.StealthRule): Drawable {
        val customBmp = customBitmapCache[rule.instanceKey]
        if (customBmp != null) {
            return wrapBitmapAsAdaptiveIcon(customBmp, Color.TRANSPARENT)
        }
        return buildDecoyDrawable(rule.iconPreset)
    }

    private fun wrapBitmapAsAdaptiveIcon(bitmap: Bitmap, bgColor: Int): Drawable {
        val fgDrawable = BitmapDrawable(Resources.getSystem(), bitmap)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val bgDrawable = if (bgColor == Color.TRANSPARENT) {
                ColorDrawable(Color.parseColor("#1E293B"))
            } else {
                ColorDrawable(bgColor)
            }
            return AdaptiveIconDrawable(bgDrawable, InsetDrawable(fgDrawable, 0.14f))
        }
        return fgDrawable
    }

    fun buildDecoyDrawable(preset: DisguiseIconPreset): Drawable {
        val bgColor = when (preset) {
            DisguiseIconPreset.CALCULATOR -> Color.parseColor("#1E3A5F")
            DisguiseIconPreset.NOTES -> Color.parseColor("#3E2E14")
            DisguiseIconPreset.CALENDAR -> Color.parseColor("#18392B")
            DisguiseIconPreset.CLOCK -> Color.parseColor("#2A244D")
            DisguiseIconPreset.WEATHER -> Color.parseColor("#16384C")
            DisguiseIconPreset.SYSTEM_UTILITY -> Color.parseColor("#262B33")
            else -> Color.parseColor("#1E3A5F")
        }
        val bmp = decoyBitmapCache.getOrPut(preset) {
            val size = 192
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            paint.color = bgColor
            canvas.drawRoundRect(RectF(8f, 8f, 184f, 184f), 44f, 44f, paint)

            paint.color = Color.WHITE
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            val symbol = when (preset) {
                DisguiseIconPreset.CALCULATOR -> "±="
                DisguiseIconPreset.NOTES -> "≡"
                DisguiseIconPreset.CALENDAR -> "31"
                DisguiseIconPreset.CLOCK -> "◷"
                DisguiseIconPreset.WEATHER -> "☀"
                DisguiseIconPreset.SYSTEM_UTILITY -> "⚙"
                else -> "H"
            }
            paint.textSize = 76f
            val yPos = (size / 2f) - ((paint.descent() + paint.ascent()) / 2f)
            canvas.drawText(symbol, size / 2f, yPos, paint)
            bitmap
        }
        return wrapBitmapAsAdaptiveIcon(bmp, bgColor)
    }
}
