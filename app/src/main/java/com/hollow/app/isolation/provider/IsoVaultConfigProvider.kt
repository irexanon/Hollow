package com.hollow.app.isolation.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.util.Log
import com.hollow.app.IsoVaultApp
import com.hollow.app.isolation.data.entity.AccessAuditLog
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.model.IsolationRuleManager
import kotlinx.coroutines.launch

/**
 * IPC channel between hooked target apps, SystemUI, launchers, and the Hollow manager.
 */
class IsoVaultConfigProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.hollow.app.provider"
        val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/rules")
        private const val TAG = "IsoVaultProvider"

        const val METHOD_RECORD_AUDIT = "record_audit"
        const val METHOD_GET_STEALTH_TABLE = "get_stealth_table"
        const val METHOD_GET_IDENTITY_RULE = "get_identity_rule"
        const val METHOD_HEARTBEAT = "heartbeat"

        private const val MAX_FIELD_LENGTH = 512
        private const val MAX_PACKAGE_LENGTH = 255
        private val PACKAGE_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

        fun notifyRuleChanged(context: Context, packageName: String) {
            try {
                val uri = Uri.withAppendedPath(CONTENT_URI, packageName)
                context.contentResolver.notifyChange(uri, null)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to notify provider change: ${e.message}")
            }
        }
    }

    override fun onCreate(): Boolean = true

    private fun callerMayAccess(pkg: String): Boolean {
        if (pkg.isEmpty() || pkg.length > MAX_PACKAGE_LENGTH || !PACKAGE_REGEX.matches(pkg)) return false
        val ctx = context ?: return false
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return true
        val pm = ctx.packageManager
        val owned = pm.getPackagesForUid(uid)
        if (owned != null && pkg in owned) return true
        val appId = uid % 100_000
        if (appId != uid) {
            val baseOwned = pm.getPackagesForUid(appId)
            if (baseOwned != null && pkg in baseOwned) return true
        }
        return false
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        return MatrixCursor(arrayOf("packageName"))
    }

    private val verifiedStealthCallerUids = java.util.concurrent.ConcurrentHashMap<Int, Long>()

    private val knownSystemLauncherPackages = setOf(
        "com.android.launcher",
        "com.android.launcher3",
        "net.oneplus.launcher",
        "com.oppo.launcher",
        "com.oplus.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.sec.android.app.launcher",
        "com.nothing.launcher",
        "com.bbk.launcher2"
    )

    /** True when the Binder caller is self, system/root, SystemUI, Settings, or a privileged/default launcher. */
    private fun callerMayAccessStealthTable(): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid() || uid == Process.SYSTEM_UID || uid == 0) return true
        val now = System.currentTimeMillis()
        val cachedUntil = verifiedStealthCallerUids[uid]
        if (cachedUntil != null && now < cachedUntil) return true

        val ctx = context ?: return false
        val pm = ctx.packageManager
        val ownedPackages = pm.getPackagesForUid(uid) ?: return false

        // Fast path: SystemUI, Settings, or known stock OEM launcher with FLAG_SYSTEM
        // (avoids calling back into PackageManagerService.resolveActivity(CATEGORY_HOME) during boot!)
        for (pkg in ownedPackages) {
            if (pkg.startsWith("com.android.systemui") || pkg == "com.android.settings") {
                verifiedStealthCallerUids[uid] = now + 30_000L
                return true
            }
            if (pkg in knownSystemLauncherPackages) {
                val isSystemApp = try {
                    val ai = pm.getApplicationInfo(pkg, 0)
                    (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                } catch (_: Throwable) {
                    false
                }
                if (isSystemApp) {
                    verifiedStealthCallerUids[uid] = now + 30_000L
                    return true
                }
            }
        }

        val homeQueryFlags = PackageManager.MATCH_DEFAULT_ONLY or
            PackageManager.MATCH_DIRECT_BOOT_AWARE or
            PackageManager.MATCH_DIRECT_BOOT_UNAWARE
        val defaultHomePkg = try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.resolveActivity(homeIntent, homeQueryFlags)?.activityInfo?.packageName
        } catch (_: Throwable) {
            null
        }
        val directBootFlags = PackageManager.MATCH_DIRECT_BOOT_AWARE or
            PackageManager.MATCH_DIRECT_BOOT_UNAWARE
        for (pkg in ownedPackages) {
            if (pkg == defaultHomePkg) {
                verifiedStealthCallerUids[uid] = now + 30_000L
                return true
            }
            val isSystemApp = try {
                val ai = pm.getApplicationInfo(pkg, 0)
                (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
            } catch (_: Throwable) {
                false
            }
            if (isSystemApp) {
                val homeIntent = Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .setPackage(pkg)
                if (pm.queryIntentActivities(homeIntent, directBootFlags).isNotEmpty()) {
                    verifiedStealthCallerUids[uid] = now + 30_000L
                    return true
                }
            }
        }
        return false
    }

    private fun callerMayReadDialerCode(): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid() || uid == Process.SYSTEM_UID || uid == 0) return true
        val ctx = context ?: return false
        val pm = ctx.packageManager
        val ownedPackages = pm.getPackagesForUid(uid) ?: return false
        for (pkg in ownedPackages) {
            if (pkg == "com.android.systemui" ||
                pkg == "com.android.dialer" ||
                pkg == "com.google.android.dialer" ||
                pkg == "com.android.server.telecom" ||
                pkg == "com.android.phone"
            ) {
                return true
            }
        }
        return false
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val result = Bundle()

        if (method == METHOD_HEARTBEAT || method == "ping") {
            result.putBoolean("alive", true)
            result.putInt("version", 3)
            result.putLong("timestamp", System.currentTimeMillis())
            return result
        }

        if (method == METHOD_GET_STEALTH_TABLE) {
            if (!callerMayAccessStealthTable()) {
                result.putString("error", "denied")
                return result
            }
            val uid = Binder.getCallingUid()
            val ctx = context ?: return result
            val prefs = IsolationRuleManager.getReadableSharedPrefs(ctx)
            val rawTable = prefs.getString(IsolationRuleManager.KEY_STEALTH_TABLE, "") ?: ""
            result.putString("stealthTable", rawTable)
            if (uid == Process.myUid() || uid == Process.SYSTEM_UID || uid == 0) {
                val rawIdentityTable = prefs.getString(IsolationRuleManager.KEY_IDENTITY_TABLE, "") ?: ""
                result.putString("identityTable", rawIdentityTable)
            }
            result.putBoolean(
                "systemUiTriggerEnabled",
                prefs.getBoolean(IsolationRuleManager.KEY_SYSTEMUI_TRIGGER, true)
            )
            if (callerMayReadDialerCode()) {
                result.putString(
                    "customDialerCode",
                    prefs.getString(IsolationRuleManager.KEY_CUSTOM_DIALER_CODE, "") ?: ""
                )
            }
            result.putBoolean(
                "hideWorkProfileInLauncher",
                prefs.getBoolean(IsolationRuleManager.KEY_HIDE_WORK_PROFILE_TAB, false)
            )
            result.putBoolean(
                "removeWorkProfileBadge",
                prefs.getBoolean(IsolationRuleManager.KEY_REMOVE_WORK_BADGE, true)
            )
            result.putBoolean(
                "removeClonedProfileBadge",
                prefs.getBoolean(IsolationRuleManager.KEY_REMOVE_CLONED_BADGE, true)
            )
            result.putString(
                "workUserIds",
                prefs.getString(IsolationRuleManager.KEY_WORK_USER_IDS, "") ?: ""
            )
            result.putString(
                "clonedUserIds",
                prefs.getString(IsolationRuleManager.KEY_CLONED_USER_IDS, "") ?: ""
            )
            result.putString(
                "privateUserIds",
                prefs.getString(IsolationRuleManager.KEY_PRIVATE_USER_IDS, "") ?: ""
            )
            result.putBoolean(
                "android14IconOverlaysEnabled",
                prefs.getBoolean(IsolationRuleManager.KEY_A14_OVERLAYS_ENABLED, true)
            )
            val iconsBundle = Bundle()
            for ((k, v) in prefs.all) {
                if (k.startsWith("stealth_icon_b64_") && v is String && v.isNotBlank()) {
                    val pkgKey = k.removePrefix("stealth_icon_b64_")
                    iconsBundle.putString(pkgKey, v)
                }
            }
            result.putBundle("customIcons", iconsBundle)
            return result
        }

        val pkg = arg ?: ""
        if (!callerMayAccess(pkg)) {
            result.putString("error", "denied")
            return result
        }
        val callerUserId = Binder.getCallingUid() / 100_000

        when (method) {
            METHOD_GET_IDENTITY_RULE -> {
                val ctx = context ?: return result
                val prefs = IsolationRuleManager.getReadableSharedPrefs(ctx)
                val rawIdentityTable = prefs.getString(IsolationRuleManager.KEY_IDENTITY_TABLE, "") ?: ""
                val exactInstanceKey = IsolationRuleManager.instanceKey(pkg, callerUserId)
                val matched = rawIdentityTable.lineSequence()
                    .map { it.trim() }
                    .filter { line ->
                        line.startsWith("$exactInstanceKey|") ||
                            (callerUserId > 0 && line.startsWith("$pkg|"))
                    }
                    .joinToString("\n")
                result.putString("identityRule", matched)
            }

            METHOD_RECORD_AUDIT -> {
                if (extras == null) return result
                val app = context?.applicationContext as? IsoVaultApp ?: return result

                val requestedPath = extras.getString("requestedPath").orEmpty().take(MAX_FIELD_LENGTH)
                if (requestedPath.isBlank()) return result
                val resolvedPath = extras.getString("resolvedPath").orEmpty().take(MAX_FIELD_LENGTH)
                val operation = extras.getString("operation").orEmpty().ifBlank { "HOOK" }.take(64)
                val details = extras.getString("details").orEmpty().take(MAX_FIELD_LENGTH)
                val providedAppName = extras.getString("appName").orEmpty().take(128)
                val action = try {
                    AuditAction.valueOf(extras.getString("action").orEmpty())
                } catch (_: Exception) {
                    AuditAction.REDIRECTED
                }

                app.applicationScope.launch {
                    try {
                        val dao = app.database.isolationDao()
                        val instKey = IsolationRuleManager.instanceKey(pkg, callerUserId)
                        val cfg = dao.getConfigForInstance(instKey)
                        val resolvedAppName = cfg?.appName?.takeIf { it.isNotBlank() }
                            ?: providedAppName.takeIf { it.isNotBlank() }
                            ?: resolveLabel(pkg)

                        app.auditRepository.insertAuditLog(
                            AccessAuditLog(
                                packageName = pkg,
                                appName = resolvedAppName,
                                requestedPath = requestedPath,
                                targetResolvedPath = resolvedPath,
                                action = action,
                                operation = operation,
                                details = details
                            )
                        )
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to record audit log: ${e.message}")
                    }
                }
                result.putBoolean("recorded", true)
            }

            else -> result.putString("error", "unknown_method")
        }
        return result
    }

    private fun resolveLabel(pkg: String): String {
        val pm = context?.packageManager ?: return pkg.substringAfterLast('.')
        return try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.$AUTHORITY.rule"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
