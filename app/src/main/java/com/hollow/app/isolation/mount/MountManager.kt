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

    enum class SecondaryUserType {
        WORK,
        OEM_CLONE,
        HOLLOW_SANDBOX
    }

    data class SecondaryUserInfo(
        val userId: Int,
        val name: String,
        val type: SecondaryUserType
    )

    /**
     * Inspects `pm list users` and `dumpsys user` via Root to classify secondary users cleanly into
     * Managed Work Profile (Island/Shelter), OEM App Cloner (user 999/Parallel Apps), or Hollow Sandbox.
     */
    fun detectDetailedSecondaryUsers(knownSandboxIds: Set<Int> = emptySet()): List<SecondaryUserInfo> {
        if (!isRootAvailable()) return emptyList()
        val script = """
            dumpsys_out=$(dumpsys user 2>/dev/null)
            pm list users 2>/dev/null | grep -oE 'UserInfo\{[0-9]+:[^:}]+:[0-9a-fA-F]+' | while IFS=: read -r uhead uname uflags; do
              uid=${'$'}{uhead#UserInfo\{}
              if [ "${'$'}uid" != "0" ]; then
                uname_low=$(echo "${'$'}uname" | tr '[:upper:]' '[:lower:]')
                flag_val=$((16#${'$'}uflags))
                user_block=$(echo "${'$'}dumpsys_out" | grep -A 6 "UserInfo{${'$'}uid:" 2>/dev/null | tr '[:upper:]' '[:lower:]')
                if echo "${'$'}uname_low" | grep -qE '^hollowsandbox'; then
                  echo "${'$'}uid|${'$'}uname|sandbox"
                elif echo "${'$'}user_block" | grep -q "usertype.profile.clone"; then
                  echo "${'$'}uid|${'$'}uname|clone"
                elif echo "${'$'}user_block" | grep -q "usertype.profile.managed"; then
                  echo "${'$'}uid|${'$'}uname|work"
                elif echo "${'$'}uname_low" | grep -qE 'work|island|shelter|insular|badge'; then
                  echo "${'$'}uid|${'$'}uname|work"
                elif echo "${'$'}uname_low" | grep -qE 'clone|parallel|dual|multi|twin|xspace|app cloner'; then
                  echo "${'$'}uid|${'$'}uname|clone"
                elif [ $((flag_val & 32)) -ne 0 ]; then
                  echo "${'$'}uid|${'$'}uname|work"
                else
                  echo "${'$'}uid|${'$'}uname|clone"
                fi
              fi
            done
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 5L)
        if (res.exitCode != 0 || res.output.isBlank()) return emptyList()
        val out = mutableListOf<SecondaryUserInfo>()
        for (line in res.output.lineSequence()) {
            val parts = line.trim().split("|")
            if (parts.size == 3) {
                val uid = parts[0].toIntOrNull() ?: continue
                if (uid <= 0) continue
                val uname = parts[1].trim()
                val rawType = parts[2].trim()
                val type = when {
                    uid in knownSandboxIds || rawType == "sandbox" -> SecondaryUserType.HOLLOW_SANDBOX
                    rawType == "work" -> SecondaryUserType.WORK
                    else -> SecondaryUserType.OEM_CLONE
                }
                out.add(SecondaryUserInfo(userId = uid, name = uname, type = type))
            }
        }
        return out
    }

    /**
     * Returns a map of userId -> isCloneProfile (`true` = Phone App Cloner / Parallel Apps, `false` = Managed Work Profile)
     * excluding any dedicated Hollow Sandbox users so Island & OEM Cloner stay isolated.
     */
    fun detectSecondaryUserTypes(knownSandboxIds: Set<Int> = emptySet()): Map<Int, Boolean> {
        val detailed = detectDetailedSecondaryUsers(knownSandboxIds)
        val out = LinkedHashMap<Int, Boolean>()
        for (u in detailed) {
            when (u.type) {
                SecondaryUserType.WORK -> out[u.userId] = false
                SecondaryUserType.OEM_CLONE -> out[u.userId] = true
                SecondaryUserType.HOLLOW_SANDBOX -> Unit
            }
        }
        return out
    }

    /**
     * Discovers third-party packages installed in Managed Work Profiles (Island / Shelter).
     */
    fun listWorkProfilePackages(knownSandboxIds: Set<Int> = emptySet()): Map<String, Int> {
        if (!isRootAvailable()) return emptyMap()
        val types = detectSecondaryUserTypes(knownSandboxIds)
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
    fun listClonedProfilePackages(knownSandboxIds: Set<Int> = emptySet()): Map<String, Int> {
        if (!isRootAvailable()) return emptyMap()
        val types = detectSecondaryUserTypes(knownSandboxIds)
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
     * Discovers all Hollow Sandbox users and the third-party packages cloned into each one.
     * Ensures even empty sandbox slots are included as keys in the returned map.
     */
    fun listHollowSandboxPackages(knownSandboxIds: Set<Int> = emptySet()): Map<Int, Set<String>> {
        if (!isRootAvailable()) return emptyMap()
        val sandboxUsers = detectDetailedSecondaryUsers(knownSandboxIds)
            .filter { it.type == SecondaryUserType.HOLLOW_SANDBOX }
        if (sandboxUsers.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Int, LinkedHashSet<String>>()
        for (u in sandboxUsers) {
            result[u.userId] = LinkedHashSet()
        }
        val uidList = sandboxUsers.joinToString(" ") { it.userId.toString() }
        val script = """
            for uid in $uidList; do
              for line in $(pm list packages -3 --user "${'$'}uid" 2>/dev/null); do
                pkg=${'$'}{line#package:}
                echo "${'$'}pkg|${'$'}uid"
              done
            done
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 6L)
        if (res.exitCode == 0 && res.output.isNotBlank()) {
            for (line in res.output.lineSequence()) {
                val parts = line.trim().split("|")
                if (parts.size == 2) {
                    val pkg = parts[0].trim()
                    val uid = parts[1].toIntOrNull() ?: continue
                    if (pkg.isNotBlank() && uid > 0) {
                        result.getOrPut(uid) { LinkedHashSet() }.add(pkg)
                    }
                }
            }
        }
        return result
    }

    /**
     * Creates an isolated secondary Android user named `HollowSandbox_<N>` completely separate from
     * Island Work Profile and OEM Phone App Cloner, lifting `fw.max_users` up to 32 first.
     */
    fun createHollowSandboxUser(
        preferredName: String = "",
        knownSandboxIds: Set<Int> = emptySet()
    ): Result<SecondaryUserInfo> {
        if (!isRootAvailable()) {
            return Result.failure(IllegalStateException("Root access is required to create a Hollow Sandbox user"))
        }
        val existing = detectDetailedSecondaryUsers(knownSandboxIds)
            .filter { it.type == SecondaryUserType.HOLLOW_SANDBOX }
        val safeName = if (preferredName.isNotBlank()) {
            val cleaned = preferredName.replace(Regex("[^A-Za-z0-9_-]"), "").take(24)
            if (cleaned.startsWith("HollowSandbox", ignoreCase = true)) cleaned else "HollowSandbox_$cleaned"
        } else {
            val nextIdx = existing.size + 1
            "HollowSandbox_$nextIdx"
        }
        val script = """
            setprop fw.max_users 32 2>/dev/null || true
            settings put global user_switcher_enabled 0 2>/dev/null || true
            out=$(pm create-user "$safeName" 2>&1)
            rc=$?
            echo "${'$'}out"
            if [ ${'$'}rc -ne 0 ]; then
              exit ${'$'}rc
            fi
            uid=$(echo "${'$'}out" | grep -oE '[0-9]+' | tail -n 1)
            if [ -n "${'$'}uid" ]; then
              am start-user "${'$'}uid" >/dev/null 2>&1 || true
              settings put --user "${'$'}uid" secure user_setup_complete 1 >/dev/null 2>&1 || true
              settings put --user "${'$'}uid" global device_provisioned 1 >/dev/null 2>&1 || true
              settings put --user "${'$'}uid" secure install_non_market_apps 1 >/dev/null 2>&1 || true
            fi
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 12L)
        if (res.exitCode != 0) {
            return Result.failure(IllegalStateException(res.output.ifBlank { "pm create-user failed (exit ${res.exitCode})" }))
        }
        val match = Regex("id\\s+(\\d+)", RegexOption.IGNORE_CASE).find(res.output)
            ?: Regex("(\\d+)").findAll(res.output).lastOrNull()
        val newUid = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return Result.failure(IllegalStateException("Created user but could not parse user ID: ${res.output}"))
        return Result.success(SecondaryUserInfo(newUid, safeName, SecondaryUserType.HOLLOW_SANDBOX))
    }

    /**
     * Safely removes ONLY verified Hollow Sandbox users (`HOLLOW_SANDBOX`); never touches Main, Island, or OEM Cloner.
     */
    fun removeHollowSandboxUser(userId: Int, knownSandboxIds: Set<Int> = emptySet()): Boolean {
        if (userId <= 0 || !isRootAvailable()) return false
        val target = detectDetailedSecondaryUsers(knownSandboxIds).firstOrNull { it.userId == userId }
        if (target == null || target.type != SecondaryUserType.HOLLOW_SANDBOX) {
            return false
        }
        val res = runAsRoot(
            "am stop-user -f $userId >/dev/null 2>&1 || true; pm remove-user $userId",
            timeoutSeconds = 10L
        )
        return res.exitCode == 0
    }

    /**
     * Clones an already-installed Main app into the target Hollow Sandbox user via `pm install-existing --user`,
     * falling back to split/base APK session install if `install-existing` is restricted on the ROM.
     */
    fun clonePackageToUser(packageName: String, userId: Int): Result<Unit> {
        val pkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        if (!pkgRegex.matches(packageName) || userId <= 0 || !isRootAvailable()) {
            return Result.failure(IllegalArgumentException("Invalid package/user or root unavailable"))
        }
        val script = """
            am start-user $userId >/dev/null 2>&1 || true
            out=$(pm install-existing --user $userId '$packageName' 2>&1)
            rc=$?
            if [ ${'$'}rc -eq 0 ] && echo "${'$'}out" | grep -qiE 'installed|success'; then
              echo "${'$'}out"
              exit 0
            fi
            paths=$(pm path '$packageName' 2>/dev/null | sed 's/^package://g')
            if [ -z "${'$'}paths" ]; then
              echo "${'$'}out"
              exit 1
            fi
            count=$(echo "${'$'}paths" | wc -l)
            if [ "${'$'}count" -le 1 ]; then
              apk=$(echo "${'$'}paths" | head -n 1)
              pm install -r -d --user $userId "${'$'}apk"
              exit $?
            else
              sid=$(pm install-create -r -d --user $userId 2>/dev/null | grep -oE '[0-9]+' | head -n 1)
              if [ -z "${'$'}sid" ]; then
                echo "${'$'}out"
                exit 1
              fi
              idx=0
              for apk in ${'$'}paths; do
                sz=$(stat -c%s "${'$'}apk" 2>/dev/null || wc -c < "${'$'}apk")
                pm install-write -S "${'$'}sz" "${'$'}sid" "split_${'$'}idx.apk" "${'$'}apk" >/dev/null 2>&1 || { pm install-abandon "${'$'}sid" >/dev/null 2>&1; exit 1; }
                idx=$((idx + 1))
              done
              pm install-commit "${'$'}sid"
              exit $?
            fi
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 20L)
        return if (res.exitCode == 0) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(res.output.ifBlank { "Clone failed (exit ${res.exitCode})" }))
        }
    }

    fun unclonePackageFromUser(packageName: String, userId: Int): Boolean {
        val pkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        if (!pkgRegex.matches(packageName) || userId <= 0 || !isRootAvailable()) return false
        val res = runAsRoot(
            "am force-stop --user $userId '$packageName' >/dev/null 2>&1 || true; pm uninstall --user $userId '$packageName'",
            timeoutSeconds = 10L
        )
        return res.exitCode == 0
    }

    fun wipePackageDataInUser(packageName: String, userId: Int): Boolean {
        val pkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        if (!pkgRegex.matches(packageName) || userId <= 0 || !isRootAvailable()) return false
        val res = runAsRoot(
            "am force-stop --user $userId '$packageName' >/dev/null 2>&1 || true; pm clear --user $userId '$packageName'",
            timeoutSeconds = 8L
        )
        return res.exitCode == 0
    }

    /**
     * Launches an app in a specific Android user profile (e.g. Island Work Profile user 10 or Hollow Sandbox user 20+) via Root.
     */
    fun launchAppAsRoot(packageName: String, userId: Int): Boolean {
        val pkgRegex = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
        if (!pkgRegex.matches(packageName) || !isRootAvailable()) return false
        val script = """
            if [ $userId -gt 0 ]; then
              am start-user $userId >/dev/null 2>&1 || true
            fi
            comp=$(cmd package resolve-activity --brief --user $userId '$packageName' 2>/dev/null | tail -n 1 | tr -d '\r')
            if [ -n "${'$'}comp" ] && echo "${'$'}comp" | grep -q '/'; then
              am start --user $userId -n "${'$'}comp" >/dev/null 2>&1 && exit 0
            fi
            monkey --pct-syskeys 0 -p '$packageName' -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 6L)
        return res.exitCode == 0
    }
}
