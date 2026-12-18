package com.hollow.app.isolation.hook

import android.content.Context
import android.os.Binder
import android.os.UserHandle
import android.os.UserManager
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * Grants HollowX's own verified UID cross-profile visibility into secondary users, Work Profiles,
 * Cloned Profiles, and Android 15+ Private Space (`usertype.profile.private`) without exposing
 * Private Space to unrelated apps.
 */
internal object PrivateSpaceAccessHook {

    private val INT = Int::class.javaPrimitiveType!!
    private val BOOL = Boolean::class.javaPrimitiveType!!

    fun install(
        classLoader: ClassLoader,
        isSelfUid: (Int) -> Boolean,
        contextProvider: (Any?) -> Context?
    ) {
        val launcherImplCls = XposedHelpers.findClassIfExists(
            "com.android.server.pm.LauncherAppsService\$LauncherAppsImpl",
            classLoader
        )
        if (launcherImplCls != null) {
            // Android 15+: LauncherAppsImpl.getUserProfiles() filters out Private Space unless allowed
            try {
                XposedBridge.hookAllMethods(
                    launcherImplCls,
                    "getUserProfiles",
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                val callingUid = Binder.getCallingUid()
                                if (!isSelfUid(callingUid)) return
                                val ctx = contextProvider(param.thisObject) ?: return
                                val um = ctx.getSystemService(Context.USER_SERVICE) as? UserManager ?: return
                                val allHandles = extractAllUserHandles(um)
                                if (allHandles.isEmpty()) return
                                val existing = (param.result as? List<*>)?.filterIsInstance<UserHandle>().orEmpty()
                                val merged = LinkedHashSet<UserHandle>(existing)
                                merged.addAll(allHandles)
                                param.result = ArrayList(merged)
                            } catch (_: Throwable) {}
                        }
                    }
                )
            } catch (_: Throwable) {}

            // Allow HollowX self UID through all LauncherApps profile access checks (Private Space / hidden profiles)
            fun hookAllowSelf(methodName: String, uidArgIdx: Int?, vararg paramTypes: Class<*>) {
                try {
                    XposedHelpers.findAndHookMethod(
                        launcherImplCls,
                        methodName,
                        *paramTypes,
                        object : XC_MethodHook() {
                            override fun beforeHookedMethod(param: MethodHookParam) {
                                val binderUid = Binder.getCallingUid()
                                val targetUid = if (uidArgIdx == null) binderUid else (param.args.getOrNull(uidArgIdx) as? Int ?: binderUid)
                                if (targetUid == binderUid && isSelfUid(binderUid)) {
                                    param.result = true
                                }
                            }
                        }
                    )
                } catch (_: Throwable) {}
            }

            hookAllowSelf("canAccessProfile", null, INT, String::class.java)
            hookAllowSelf("canAccessProfile", 0, INT, INT, INT, INT, String::class.java)
            hookAllowSelf("canAccessHiddenProfile", 0, INT, INT)
            hookAllowSelf("injectHasInteractAcrossUsersFullPermission", 1, INT, INT)

            try {
                XposedHelpers.findAndHookMethod(
                    launcherImplCls,
                    "ensureInUserProfiles",
                    INT,
                    String::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (isSelfUid(Binder.getCallingUid())) {
                                param.result = null
                            }
                        }
                    }
                )
            } catch (_: Throwable) {}
        }

        // UserManagerService.getProfileIds(int, boolean) -> expose all user IDs when queried by HollowX itself
        val umsCls = XposedHelpers.findClassIfExists("com.android.server.pm.UserManagerService", classLoader)
        if (umsCls != null) {
            try {
                XposedHelpers.findAndHookMethod(
                    umsCls,
                    "getProfileIds",
                    INT,
                    BOOL,
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                if (!isSelfUid(Binder.getCallingUid())) return
                                val base = param.result as? IntArray ?: IntArray(0)
                                val all = XposedHelpers.callMethod(param.thisObject, "getUserIds") as? IntArray ?: return
                                val merged = LinkedHashSet<Int>(base.size + all.size)
                                for (id in base) merged.add(id)
                                for (id in all) merged.add(id)
                                param.result = merged.toIntArray()
                            } catch (_: Throwable) {}
                        }
                    }
                )
            } catch (_: Throwable) {}
        }
    }

    private fun extractAllUserHandles(um: UserManager): List<UserHandle> {
        val result = ArrayList<UserHandle>()
        val token = Binder.clearCallingIdentity()
        try {
            @Suppress("UNCHECKED_CAST")
            val userInfos = runCatching { XposedHelpers.callMethod(um, "getUsers", false) as? List<*> }
                .getOrNull()
                ?: runCatching { XposedHelpers.callMethod(um, "getUsers") as? List<*> }.getOrNull()
                ?: return emptyList()
            for (ui in userInfos) {
                if (ui == null) continue
                val handle = runCatching { XposedHelpers.callMethod(ui, "getUserHandle") as? UserHandle }.getOrNull()
                if (handle != null) {
                    result.add(handle)
                    continue
                }
                val id = runCatching { XposedHelpers.getIntField(ui, "id") }.getOrNull() ?: continue
                val uh = runCatching { XposedHelpers.callStaticMethod(UserHandle::class.java, "of", id) as? UserHandle }.getOrNull()
                if (uh != null) result.add(uh)
            }
        } catch (_: Throwable) {
        } finally {
            Binder.restoreCallingIdentity(token)
        }
        return result
    }
}
