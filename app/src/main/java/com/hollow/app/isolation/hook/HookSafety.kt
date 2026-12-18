package com.hollow.app.isolation.hook

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.content.pm.ShortcutInfo
import android.os.Binder
import android.os.Process
import android.os.SystemClock
import com.hollow.app.isolation.model.IsolationRuleManager
import de.robv.android.xposed.XposedHelpers
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock

/**
 * Counts consecutive failures in list/Binder hooks; after [maxFailures] consecutive
 * errors it trips open so callers always receive intact original results.
 */
internal class HookFailureGate(private val maxFailures: Int = 5) {
    private val count = AtomicInteger(0)

    @Volatile
    var tripped: Boolean = false
        private set

    val failures: Int
        get() = count.get()

    fun succeeded() {
        if (count.get() != 0) count.set(0)
    }

    /** Increments consecutive failures and returns true on the exact failure that trips the gate. */
    fun failed(): Boolean {
        val n = count.incrementAndGet()
        if (n >= maxFailures && !tripped) {
            tripped = true
            return true
        }
        return false
    }
}

/**
 * Helpers for extracting and rebuilding ParceledListSlice and LauncherActivityInfoInternal
 * objects returned by system_server Binder services.
 */
internal object SlicesHelper {
    private const val KIND_NONE = 0
    private const val KIND_GETTER = 1
    private const val KIND_FIELD_M = 2
    private const val KIND_FIELD_PLAIN = 3

    private val activityInfoAccessCache = ConcurrentHashMap<Class<*>, Int>()

    fun list(result: Any?): List<*>? {
        if (result == null) return null
        if (result is List<*>) return result
        return try {
            XposedHelpers.callMethod(result, "getList") as? List<*>
        } catch (_: Throwable) {
            try {
                XposedHelpers.getObjectField(result, "mList") as? List<*>
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun rebuild(original: Any, items: ArrayList<Any>): Any {
        if (original is List<*>) return items
        return try {
            XposedHelpers.newInstance(original.javaClass, items) ?: original
        } catch (_: Throwable) {
            try {
                XposedHelpers.setObjectField(original, "mList", items)
                original
            } catch (_: Throwable) {
                original
            }
        }
    }

    fun activityInfo(item: Any?): ActivityInfo? {
        if (item == null) return null
        if (item is ActivityInfo) return item
        if (item is ResolveInfo) return item.activityInfo
        if (item is ShortcutInfo) return null
        val cls = item.javaClass
        return when (activityInfoAccessCache[cls]) {
            KIND_NONE -> null
            KIND_GETTER -> runCatching { XposedHelpers.callMethod(item, "getActivityInfo") as? ActivityInfo }.getOrNull()
            KIND_FIELD_M -> runCatching { XposedHelpers.getObjectField(item, "mActivityInfo") as? ActivityInfo }.getOrNull()
            KIND_FIELD_PLAIN -> runCatching { XposedHelpers.getObjectField(item, "activityInfo") as? ActivityInfo }.getOrNull()
            else -> try {
                (XposedHelpers.callMethod(item, "getActivityInfo") as? ActivityInfo).also {
                    activityInfoAccessCache.putIfAbsent(cls, KIND_GETTER)
                }
            } catch (_: Throwable) {
                try {
                    (XposedHelpers.getObjectField(item, "mActivityInfo") as? ActivityInfo).also {
                        activityInfoAccessCache.putIfAbsent(cls, KIND_FIELD_M)
                    }
                } catch (_: Throwable) {
                    try {
                        (XposedHelpers.getObjectField(item, "activityInfo") as? ActivityInfo).also {
                            activityInfoAccessCache.putIfAbsent(cls, KIND_FIELD_PLAIN)
                        }
                    } catch (_: Throwable) {
                        activityInfoAccessCache.putIfAbsent(cls, KIND_NONE)
                        null
                    }
                }
            }
        }
    }
}

/**
 * Recognises Settings Search, OEM Finder, and Launcher Search callers by UID so Search-scoped
 * app hiding removes hidden apps from Settings Search / Global Search without affecting Settings'
 * own Apps & Notifications list (`uid = SYSTEM_UID`).
 */
internal object SearchCallersMatcher {
    private const val PER_USER_RANGE = 100_000
    private const val TTL_MS = 30_000L
    private const val FILE_CHECK_MS = 10_000L
    const val EXTRA_FILE = "/data/system/hollow_search_callers.txt"

    private val BUILTIN_SEARCH_PKGS = setOf(
        "com.android.settings.intelligence",
        "com.google.android.settings.intelligence",
        "com.nothing.universal.search",
        "com.samsung.android.app.galaxyfinder",
        "com.android.quicksearchbox",
        "com.oppo.quicksearchbox",
        "com.google.android.googlequicksearchbox",
        "com.google.android.as"
    )

    private class Verdict(val yes: Boolean, val untilMs: Long)

    private val verdicts = ConcurrentHashMap<Int, Verdict>()
    private val lookupInProgress = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    private val extraLock = ReentrantLock()

    @Volatile
    private var extra: Set<String> = emptySet()

    @Volatile
    private var extraStamp: Long = -1L

    @Volatile
    private var extraCheckedAt: Long = 0L

    fun isSearchCaller(uid: Int, context: Context?): Boolean {
        if (uid % PER_USER_RANGE < Process.FIRST_APPLICATION_UID) return false
        val now = SystemClock.uptimeMillis()
        val cached = verdicts[uid]
        if (cached != null && cached.untilMs > now) return cached.yes

        val ctx = context ?: return false
        if (lookupInProgress.get() == true) return false
        lookupInProgress.set(true)
        val token = Binder.clearCallingIdentity()
        return try {
            val names = ctx.packageManager?.getPackagesForUid(uid) ?: return false
            if (names.any { it == IsolationRuleManager.MODULE_PKG || it == "com.android.settings" }) {
                verdicts[uid] = Verdict(false, now + TTL_MS)
                return false
            }
            val extraWasFresh = now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L
            val wanted = BUILTIN_SEARCH_PKGS + extraPackages(now)
            val extraIsFresh = now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L
            val yes = names.any { it in wanted }
            val ttl = if (extraWasFresh || extraIsFresh) TTL_MS else 1_000L
            if (verdicts.size > 512) verdicts.clear()
            verdicts[uid] = Verdict(yes, now + ttl)
            yes
        } catch (_: Throwable) {
            false
        } finally {
            Binder.restoreCallingIdentity(token)
            lookupInProgress.set(false)
        }
    }

    private fun extraPackages(now: Long): Set<String> {
        if (now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L) return extra
        if (!extraLock.tryLock()) return extra
        try {
            if (now - extraCheckedAt < FILE_CHECK_MS && extraStamp != -1L) return extra
            extraCheckedAt = now
            try {
                val f = File(EXTRA_FILE)
                val stamp = if (f.exists()) f.lastModified() else 0L
                if (stamp != extraStamp) {
                    extra = if (stamp == 0L) emptySet() else parseLines(f.readLines())
                    extraStamp = stamp
                    verdicts.clear()
                }
            } catch (_: Throwable) {
                if (extraStamp == -1L) extraStamp = 0L
            }
            return extra
        } finally {
            extraLock.unlock()
        }
    }

    internal fun parseLines(lines: List<String>): Set<String> =
        lines.asSequence()
            .map { it.substringBefore('#').trim() }
            .filter { it.isNotEmpty() }
            .toSet()
}
