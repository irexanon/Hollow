package com.hollow.app.isolation.mount

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.FileReader
import java.util.concurrent.TimeUnit

data class MountEntry(
    val device: String,
    val mountPoint: String,
    val fsType: String,
    val options: String
)

/**
 * Root execution, system namespace inspection, and stealth launcher cache utilities.
 */
object MountManager {

    private const val SU_TIMEOUT_SECONDS = 20L

    /** Reads the kernel mount table visible to this app. Returns an empty list if unreadable. */
    fun readSystemMounts(): List<MountEntry> {
        val mounts = mutableListOf<MountEntry>()
        for (path in listOf("/proc/self/mounts", "/proc/mounts")) {
            val file = File(path)
            if (!file.canRead()) continue
            try {
                BufferedReader(FileReader(file)).use { reader ->
                    reader.lineSequence().forEach { line ->
                        val parts = line.split(" ")
                        if (parts.size >= 4) {
                            mounts.add(MountEntry(parts[0], parts[1], parts[2], parts[3]))
                        }
                    }
                }
                if (mounts.isNotEmpty()) return mounts
            } catch (_: Exception) {
            }
        }
        return mounts
    }

    /** "Enforcing", "Permissive" or "Unknown" (apps are normally not allowed to read the flag). */
    fun getSelinuxStatus(): String {
        return try {
            val file = File("/sys/fs/selinux/enforce")
            if (!file.canRead()) return "Unknown"
            when (file.readText().trim()) {
                "1" -> "Enforcing"
                "0" -> "Permissive"
                else -> "Unknown"
            }
        } catch (_: Exception) {
            "Unknown"
        }
    }

    // ---- Root execution --------------------------------------------------------------------

    @Volatile
    private var cachedRootAvailable: Boolean? = null

    internal data class ShellResult(val exitCode: Int, val output: String, val timedOut: Boolean)

    internal fun runAsRoot(script: String, timeoutSeconds: Long = SU_TIMEOUT_SECONDS): ShellResult {
        val process = try {
            ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return ShellResult(127, "su is not available: ${e.message}", false)
        }
        try {
            process.outputStream.close()
        } catch (_: Exception) {
        }

        val output = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().forEachLine { output.appendLine(it) }
            } catch (_: Exception) {
            }
        }.apply { isDaemon = true; start() }

        val finished = try {
            process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            false
        }
        val timedOut = !finished
        if (timedOut) {
            process.destroyForcibly()
        }
        try {
            reader.join(300)
        } catch (_: InterruptedException) {
        }
        val exitCode = if (finished) {
            try {
                process.exitValue()
            } catch (_: IllegalThreadStateException) {
                124
            }
        } else {
            124
        }
        return ShellResult(exitCode, output.toString().trim(), timedOut)
    }

    fun isRootAvailable(forceRefresh: Boolean = false): Boolean {
        if (!forceRefresh) {
            cachedRootAvailable?.let { return it }
        }
        val result = runAsRoot("id -u", timeoutSeconds = 3)
        val available = result.exitCode == 0 && result.output.lineSequence().any { it.trim() == "0" }
        cachedRootAvailable = available
        return available
    }

    data class DetailedRootDiagnostics(
        val isRootAvailable: Boolean,
        val selinuxMode: String,
        val suVersion: String,
        val nsenterSupported: Boolean,
        val activeMountsCount: Int,
        val details: String
    )

    fun getDetailedRootDiagnostics(): DetailedRootDiagnostics {
        val rootOk = isRootAvailable(forceRefresh = true)
        val selinux = getSelinuxStatus()
        val suVerResult = runAsRoot("su -v 2>/dev/null || su --version 2>/dev/null || echo 'standard'")
        val suVer = suVerResult.output.lines().firstOrNull()?.trim() ?: "unknown"
        val nsenterResult = runAsRoot("which nsenter 2>/dev/null || [ -x /system/bin/nsenter ] && echo 'ok' || echo 'missing'")
        val nsenterOk = nsenterResult.output.contains("nsenter") || nsenterResult.output.contains("ok")
        val mounts = readSystemMounts()

        val details = buildString {
            append("Root: ${if (rootOk) "UID 0 (Available)" else "Not Available"}\n")
            append("SELinux: $selinux\n")
            append("SU binary: $suVer\n")
            append("Namespace tools (nsenter): ${if (nsenterOk) "Supported" else "Missing / Unavailable"}\n")
            append("Active visible mounts: ${mounts.size}")
        }

        return DetailedRootDiagnostics(
            isRootAvailable = rootOk,
            selinuxMode = selinux,
            suVersion = suVer,
            nsenterSupported = nsenterOk,
            activeMountsCount = mounts.size,
            details = details
        )
    }

    /**
     * Immediately refreshes the active Home Launcher (clearing its SQLite icon cache `app_icons.db`)
     * and optionally restarts Google Play Store / System Settings via Root (`su`) so app hiding and
     * custom icon/name spoofing take effect in < 1 second without rebooting the phone.
     */
    fun refreshLaunchersAndStealthCaches(
        context: Context,
        refreshPlayStore: Boolean = false,
        refreshSettings: Boolean = false
    ): Boolean {
        val launchers = LinkedHashSet<String>()
        try {
            val pm = context.packageManager
            val homeIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
                addCategory(android.content.Intent.CATEGORY_HOME)
            }
            val resolved = pm.resolveActivity(homeIntent, 0)
            val defaultPkg = resolved?.activityInfo?.packageName
            if (!defaultPkg.isNullOrBlank() && defaultPkg != "android" && defaultPkg != context.packageName) {
                launchers.add(defaultPkg)
            }
            val allHomes = pm.queryIntentActivities(homeIntent, 0)
            for (ri in allHomes) {
                val p = ri.activityInfo?.packageName ?: continue
                if (p != "android" && p != context.packageName && !p.contains("settings", ignoreCase = true)) {
                    launchers.add(p)
                }
            }
        } catch (_: Throwable) {}

        launchers.addAll(
            listOf(
                "com.google.android.apps.nexuslauncher",
                "com.android.launcher3",
                "com.miui.home",
                "com.sec.android.app.launcher",
                "com.oppo.launcher",
                "com.android.launcher",
                "net.oneplus.launcher",
                "com.nothing.launcher",
                "app.lawnchair"
            )
        )

        val pkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        val safeLaunchers = launchers.filter { pkgRegex.matches(it) }

        val sb = StringBuilder()
        val dataPath = context.dataDir?.absolutePath ?: "/data/data/${context.packageName}"
        val prefsXml = "$dataPath/shared_prefs/isovault_rules.xml"
        sb.appendLine("chmod 755 '$dataPath' '$dataPath/shared_prefs' 2>/dev/null || true")
        sb.appendLine("chmod 644 '$prefsXml' 2>/dev/null || true")
        sb.appendLine("if [ -f '$prefsXml' ]; then")
        sb.appendLine("  cp -f '$prefsXml' /data/system/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("  chown 1000:1000 /data/system/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("  chmod 644 /data/system/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("  cp -f '$prefsXml' /data/local/tmp/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("  chmod 644 /data/local/tmp/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("fi")
        sb.appendLine("chmod -R 755 /data/misc/*/prefs/${context.packageName} 2>/dev/null || true")
        sb.appendLine("chmod -R 644 /data/misc/*/prefs/${context.packageName}/*.xml 2>/dev/null || true")

        for (lPkg in safeLaunchers) {
            sb.appendLine("if [ -d '/data/data/$lPkg' ]; then")
            sb.appendLine("  rm -f /data/data/$lPkg/databases/*icon*.db* /data/user_de/0/$lPkg/databases/*icon*.db* /data/data/$lPkg/cache/*icon* 2>/dev/null || true")
            sb.appendLine("  am force-stop '$lPkg' 2>/dev/null || true")
            sb.appendLine("fi")
        }

        if (refreshPlayStore) {
            sb.appendLine("am force-stop com.android.vending 2>/dev/null || true")
        }
        if (refreshSettings) {
            sb.appendLine("am force-stop com.android.settings 2>/dev/null || true")
        }

        val res = runAsRoot(sb.toString(), timeoutSeconds = 8L)
        return res.exitCode == 0
    }

    /**
     * Synchronizes `isovault_rules.xml` to `/data/system/isovault_rules.xml` and `/data/local/tmp/isovault_rules.xml`
     * in the background whenever rules are updated or disabled, ensuring `system_server` and hooked apps
     * never read stale rule mirrors after a toggle is turned off.
     */
    fun syncRulesToSystemMirrorsAsync(context: Context) {
        Thread {
            try {
                if (!isRootAvailable()) return@Thread
                val dataPath = context.dataDir?.absolutePath ?: "/data/data/${context.packageName}"
                val prefsXml = "$dataPath/shared_prefs/isovault_rules.xml"
                val script = """
                    chmod 755 '$dataPath' '$dataPath/shared_prefs' 2>/dev/null || true
                    chmod 644 '$prefsXml' 2>/dev/null || true
                    if [ -f '$prefsXml' ]; then
                      cp -f '$prefsXml' /data/system/isovault_rules.xml 2>/dev/null || true
                      chown 1000:1000 /data/system/isovault_rules.xml 2>/dev/null || true
                      chmod 644 /data/system/isovault_rules.xml 2>/dev/null || true
                      cp -f '$prefsXml' /data/local/tmp/isovault_rules.xml 2>/dev/null || true
                      chmod 644 /data/local/tmp/isovault_rules.xml 2>/dev/null || true
                    fi
                    chmod -R 755 /data/misc/*/prefs/${context.packageName} 2>/dev/null || true
                    chmod -R 644 /data/misc/*/prefs/${context.packageName}/*.xml 2>/dev/null || true
                """.trimIndent()
                runAsRoot(script, timeoutSeconds = 4L)
            } catch (_: Throwable) {}
        }.apply { isDaemon = true }.start()
    }

    /**
     * Returns a map of userId -> isCloneProfile (`true` = Phone App Cloner / Parallel Apps, `false` = Managed Work Profile)
     * by inspecting `pm list users` and `dumpsys user` via Root.
     * Note: On OxygenOS/ColorOS/RealmeUI or custom Island setups, user 999 can be either a Managed Work Profile OR Multi-App Clone
     * depending on its UserInfo flags (0x20 = FLAG_MANAGED_PROFILE) and profile type (`android.os.usertype.profile.CLONE` vs `MANAGED`).
     */
    fun detectSecondaryUserTypes(): Map<Int, Boolean> {
        if (!isRootAvailable()) return emptyMap()
        val script = """
            dumpsys_out=$(dumpsys user 2>/dev/null)
            pm list users 2>/dev/null | grep -oE 'UserInfo\{[0-9]+:[^:}]+:[0-9a-fA-F]+' | while IFS=: read -r uhead uname uflags; do
              uid=${'$'}{uhead#UserInfo\{}
              if [ "${'$'}uid" != "0" ]; then
                uname_low=$(echo "${'$'}uname" | tr '[:upper:]' '[:lower:]')
                flag_val=$((16#${'$'}uflags))
                # Check if dumpsys user explicitly marks this user as CLONE or MANAGED
                user_block=$(echo "${'$'}dumpsys_out" | grep -A 6 "UserInfo{${'$'}uid:" 2>/dev/null | tr '[:upper:]' '[:lower:]')
                if echo "${'$'}user_block" | grep -q "usertype.profile.clone"; then
                  echo "${'$'}uid|clone"
                elif echo "${'$'}user_block" | grep -q "usertype.profile.managed"; then
                  echo "${'$'}uid|work"
                elif echo "${'$'}uname_low" | grep -qE 'work|island|shelter|insular|badge'; then
                  echo "${'$'}uid|work"
                elif echo "${'$'}uname_low" | grep -qE 'clone|parallel|dual|multi|twin|xspace|app cloner'; then
                  echo "${'$'}uid|clone"
                elif [ $((flag_val & 32)) -ne 0 ]; then
                  echo "${'$'}uid|work"
                else
                  echo "${'$'}uid|clone"
                fi
              fi
            done
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 5L)
        if (res.exitCode != 0 || res.output.isBlank()) return emptyMap()
        val out = LinkedHashMap<Int, Boolean>()
        for (line in res.output.lineSequence()) {
            val parts = line.trim().split("|")
            if (parts.size == 2) {
                val uid = parts[0].toIntOrNull() ?: continue
                val isClone = parts[1].trim() == "clone"
                if (uid > 0) {
                    out[uid] = isClone
                }
            }
        }
        return out
    }

    /**
     * Discovers third-party packages installed in Managed Work Profiles (Island / Shelter, including user 10 or 999 if Work Profile).
     */
    fun listWorkProfilePackages(): Map<String, Int> {
        if (!isRootAvailable()) return emptyMap()
        val types = detectSecondaryUserTypes()
        val workUserIds = types.filterValues { isClone -> !isClone }.keys
        if (workUserIds.isEmpty()) return emptyMap()
        val uidList = workUserIds.joinToString(" ")
        val script = """
            for uid in $uidList; do
              for line in $(pm list packages -3 --user "${'$'}uid" 2>/dev/null); do
                pkg=${'$'}{line#package:}
                echo "${'$'}pkg|${'$'}uid"
              done
            done
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 6L)
        if (res.exitCode != 0 || res.output.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, Int>()
        for (line in res.output.lineSequence()) {
            val parts = line.trim().split("|")
            if (parts.size == 2) {
                val pkg = parts[0].trim()
                val uid = parts[1].toIntOrNull() ?: continue
                if (pkg.isNotBlank() && uid > 0) {
                    map[pkg] = uid
                }
            }
        }
        return map
    }

    /**
     * Discovers third-party packages installed in phone App Cloner / Parallel Apps / Dual Apps users.
     */
    fun listClonedProfilePackages(): Map<String, Int> {
        if (!isRootAvailable()) return emptyMap()
        val types = detectSecondaryUserTypes()
        val cloneUserIds = types.filterValues { isClone -> isClone }.keys
        if (cloneUserIds.isEmpty()) return emptyMap()
        val uidList = cloneUserIds.joinToString(" ")
        val script = """
            for uid in $uidList; do
              for line in $(pm list packages -3 --user "${'$'}uid" 2>/dev/null); do
                pkg=${'$'}{line#package:}
                echo "${'$'}pkg|${'$'}uid"
              done
            done
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 6L)
        if (res.exitCode != 0 || res.output.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, Int>()
        for (line in res.output.lineSequence()) {
            val parts = line.trim().split("|")
            if (parts.size == 2) {
                val pkg = parts[0].trim()
                val uid = parts[1].toIntOrNull() ?: continue
                if (pkg.isNotBlank() && uid > 0) {
                    map[pkg] = uid
                }
            }
        }
        return map
    }

    /**
     * Launches an app in a specific Android user profile (e.g. Island Work Profile user 10 / 999) via Root.
     */
    fun launchAppAsRoot(packageName: String, userId: Int): Boolean {
        val pkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        if (!pkgRegex.matches(packageName) || !isRootAvailable()) return false
        val script = """
            comp=$(cmd package resolve-activity --brief --user $userId '$packageName' 2>/dev/null | tail -n 1 | tr -d '\r')
            if [ -n "${'$'}comp" ] && echo "${'$'}comp" | grep -q '/'; then
              am start --user $userId -n "${'$'}comp" >/dev/null 2>&1 && exit 0
            fi
            monkey --pct-syskeys 0 -p '$packageName' -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 5L)
        return res.exitCode == 0
    }
}
