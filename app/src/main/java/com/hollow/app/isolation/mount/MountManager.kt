package com.hollow.app.isolation.mount

import android.content.Context
import com.hollow.app.isolation.util.ShellUtils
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

data class SecondaryProfileDiscovery(
    val workUids: Set<Int> = emptySet(),
    val clonedUids: Set<Int> = emptySet(),
    val privateUids: Set<Int> = emptySet(),
    val workPackages: Map<String, Int> = emptyMap(),
    val clonedPackages: Map<String, Int> = emptyMap(),
    val privatePackages: Map<String, Int> = emptyMap()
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

    /** "Enforcing", "Permissive" or "Unknown" (queries getenforce via root if direct read is blocked). */
    fun getSelinuxStatus(): String {
        try {
            val file = File("/sys/fs/selinux/enforce")
            if (file.canRead()) {
                when (file.readText().trim()) {
                    "1" -> return "Enforcing"
                    "0" -> return "Permissive"
                }
            }
        } catch (_: Exception) {
        }
        if (cachedRootAvailable == true) {
            val res = runAsRoot("getenforce 2>/dev/null || cat /sys/fs/selinux/enforce 2>/dev/null", timeoutSeconds = 2)
            if (res.exitCode == 0) {
                val out = res.output.lines().firstOrNull()?.trim().orEmpty()
                when {
                    out.equals("Enforcing", ignoreCase = true) || out == "1" -> return "Enforcing"
                    out.equals("Permissive", ignoreCase = true) || out == "0" -> return "Permissive"
                    out.equals("Disabled", ignoreCase = true) -> return "Disabled"
                }
            }
        }
        return "Unknown"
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
                "com.oplus.launcher",
                "com.android.launcher",
                "net.oneplus.launcher",
                "com.nothing.launcher",
                "app.lawnchair"
            )
        )

        val safeLaunchers = launchers.filter { ShellUtils.isValidPackageName(it) }
        val modPkg = ShellUtils.validatePackageName(context.packageName)

        val sb = StringBuilder()
        val dataPath = context.dataDir?.absolutePath ?: "/data/data/$modPkg"
        val prefsDir = "$dataPath/shared_prefs"
        val prefsXml = "$prefsDir/isovault_rules.xml"
        val qDataPath = ShellUtils.quoteSingle(dataPath)
        val qPrefsDir = ShellUtils.quoteSingle(prefsDir)
        val qPrefsXml = ShellUtils.quoteSingle(prefsXml)

        sb.appendLine("chmod 755 $qDataPath $qPrefsDir 2>/dev/null || true")
        sb.appendLine("chmod 644 $qPrefsXml 2>/dev/null || true")
        sb.appendLine("SRC_XML=''")
        sb.appendLine("for candidate in /data/misc/*/prefs/$modPkg/isovault_rules.xml $qPrefsXml; do")
        sb.appendLine("  if [ -f \"\$candidate\" ]; then SRC_XML=\"\$candidate\"; break; fi")
        sb.appendLine("done")
        sb.appendLine("if [ -n \"\$SRC_XML\" ]; then")
        sb.appendLine("  cp -f \"\$SRC_XML\" /data/system/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("  chown 1000:1000 /data/system/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("  chmod 644 /data/system/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("fi")
        sb.appendLine("rm -f /data/local/tmp/isovault_rules.xml 2>/dev/null || true")
        sb.appendLine("chmod -R 755 /data/misc/*/prefs/$modPkg 2>/dev/null || true")
        sb.appendLine("chmod -R 644 /data/misc/*/prefs/$modPkg/*.xml 2>/dev/null || true")

        for (lPkg in safeLaunchers) {
            val qLPkg = ShellUtils.quoteSingle(lPkg)
            val qDataPkg = ShellUtils.quoteSingle("/data/data/$lPkg")
            sb.appendLine("if [ -d $qDataPkg ]; then")
            sb.appendLine("  rm -rf /data/data/$lPkg/databases/*icon*.db* /data/user_de/0/$lPkg/databases/*icon*.db* /data/data/$lPkg/files/*icon*.db* /data/user_de/0/$lPkg/files/*icon*.db* /data/data/$lPkg/cache/*icon* /data/user_de/0/$lPkg/cache/*icon* 2>/dev/null || true")
            sb.appendLine("  am force-stop $qLPkg 2>/dev/null || true")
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

    fun syncRulesToSystemMirrorsAsync(context: Context) {
        Thread {
            try {
                if (!isRootAvailable()) return@Thread
                val modPkg = ShellUtils.validatePackageName(context.packageName)
                val dataPath = context.dataDir?.absolutePath ?: "/data/data/$modPkg"
                val prefsDir = "$dataPath/shared_prefs"
                val prefsXml = "$prefsDir/isovault_rules.xml"
                val qDataPath = ShellUtils.quoteSingle(dataPath)
                val qPrefsDir = ShellUtils.quoteSingle(prefsDir)
                val qPrefsXml = ShellUtils.quoteSingle(prefsXml)
                val script = """
                    chmod 755 $qDataPath $qPrefsDir 2>/dev/null || true
                    chmod 644 $qPrefsXml 2>/dev/null || true
                    SRC_XML=''
                    for candidate in /data/misc/*/prefs/$modPkg/isovault_rules.xml $qPrefsXml; do
                      if [ -f "${'$'}candidate" ]; then SRC_XML="${'$'}candidate"; break; fi
                    done
                    if [ -n "${'$'}SRC_XML" ]; then
                      cp -f "${'$'}SRC_XML" /data/system/isovault_rules.xml 2>/dev/null || true
                      chown 1000:1000 /data/system/isovault_rules.xml 2>/dev/null || true
                      chmod 644 /data/system/isovault_rules.xml 2>/dev/null || true
                    fi
                    rm -f /data/local/tmp/isovault_rules.xml 2>/dev/null || true
                    chmod -R 755 /data/misc/*/prefs/$modPkg 2>/dev/null || true
                    chmod -R 644 /data/misc/*/prefs/$modPkg/*.xml 2>/dev/null || true
                """.trimIndent()
                runAsRoot(script, timeoutSeconds = 4L)
            } catch (_: Throwable) {}
        }.apply { isDaemon = true }.start()
    }

    /**
     * Discovers all secondary profiles (work vs. clone) and their third-party packages
     * in a single consolidated root shell invocation.
     */
    fun discoverSecondaryProfilesAndPackages(): SecondaryProfileDiscovery {
        if (!isRootAvailable()) return SecondaryProfileDiscovery()
        val script = """
            dumpsys_out=$(dumpsys user 2>/dev/null)
            pm list users 2>/dev/null | grep -oE 'UserInfo\{[0-9]+:[^:}]+:[0-9a-fA-F]+' | while IFS=: read -r uhead uname uflags; do
              uid=${'$'}{uhead#UserInfo\{}
              if [ "${'$'}uid" != "0" ]; then
                uname_low=$(echo "${'$'}uname" | tr '[:upper:]' '[:lower:]')
                flag_val=$((16#${'$'}uflags))
                user_block=$(echo "${'$'}dumpsys_out" | grep -A 6 "UserInfo{${'$'}uid:" 2>/dev/null | tr '[:upper:]' '[:lower:]')
                kind="clone"
                if echo "${'$'}user_block" | grep -q "usertype.profile.private"; then
                  kind="private"
                elif echo "${'$'}user_block" | grep -q "usertype.profile.clone"; then
                  kind="clone"
                elif echo "${'$'}user_block" | grep -q "usertype.profile.managed"; then
                  kind="work"
                elif echo "${'$'}uname_low" | grep -qE 'private space|private_space'; then
                  kind="private"
                elif echo "${'$'}uname_low" | grep -qE 'work|island|shelter|insular|badge'; then
                  kind="work"
                elif echo "${'$'}uname_low" | grep -qE 'clone|parallel|dual|multi|twin|xspace|app cloner'; then
                  kind="clone"
                elif [ $((flag_val & 32)) -ne 0 ]; then
                  kind="work"
                fi
                echo "USER|${'$'}uid|${'$'}kind"
                for line in $(pm list packages -3 --user "${'$'}uid" 2>/dev/null); do
                  pkg=${'$'}{line#package:}
                  echo "PKG|${'$'}uid|${'$'}kind|${'$'}pkg"
                done
              fi
            done
        """.trimIndent()

        val res = runAsRoot(script, timeoutSeconds = 8L)
        if (res.exitCode != 0 || res.output.isBlank()) return SecondaryProfileDiscovery()

        val workUids = LinkedHashSet<Int>()
        val clonedUids = LinkedHashSet<Int>()
        val privateUids = LinkedHashSet<Int>()
        val workPackages = LinkedHashMap<String, Int>()
        val clonedPackages = LinkedHashMap<String, Int>()
        val privatePackages = LinkedHashMap<String, Int>()

        for (line in res.output.lineSequence()) {
            val parts = line.trim().split("|")
            when (parts.firstOrNull()) {
                "USER" -> if (parts.size >= 3) {
                    val uid = parts[1].toIntOrNull() ?: continue
                    if (uid > 0) {
                        when (parts[2].trim()) {
                            "private" -> privateUids.add(uid)
                            "clone" -> clonedUids.add(uid)
                            else -> workUids.add(uid)
                        }
                    }
                }
                "PKG" -> if (parts.size >= 4) {
                    val uid = parts[1].toIntOrNull() ?: continue
                    val kind = parts[2].trim()
                    val pkg = parts[3].trim()
                    if (uid > 0 && pkg.isNotBlank()) {
                        when (kind) {
                            "private" -> {
                                privateUids.add(uid)
                                privatePackages[pkg] = uid
                            }
                            "clone" -> {
                                clonedUids.add(uid)
                                clonedPackages[pkg] = uid
                            }
                            else -> {
                                workUids.add(uid)
                                workPackages[pkg] = uid
                            }
                        }
                    }
                }
            }
        }

        return SecondaryProfileDiscovery(
            workUids = workUids,
            clonedUids = clonedUids,
            privateUids = privateUids,
            workPackages = workPackages,
            clonedPackages = clonedPackages,
            privatePackages = privatePackages
        )
    }

    fun detectSecondaryUserTypes(): Map<Int, Boolean> {
        val discovery = discoverSecondaryProfilesAndPackages()
        val out = LinkedHashMap<Int, Boolean>()
        discovery.workUids.forEach { out[it] = false }
        discovery.clonedUids.forEach { out[it] = true }
        return out
    }

    fun listWorkProfilePackages(): Map<String, Int> =
        discoverSecondaryProfilesAndPackages().workPackages

    fun listClonedProfilePackages(): Map<String, Int> =
        discoverSecondaryProfilesAndPackages().clonedPackages

    fun launchAppAsRoot(packageName: String, userId: Int): Boolean {
        if (!ShellUtils.isValidPackageName(packageName) || !isRootAvailable()) return false
        val safePkg = ShellUtils.validatePackageName(packageName)
        val qPkg = ShellUtils.quoteSingle(safePkg)
        val script = """
            if [ $userId -gt 0 ]; then
              am start-user $userId >/dev/null 2>&1 || true
            fi
            comp=$(cmd package resolve-activity --brief --user $userId $qPkg 2>/dev/null | tail -n 1 | tr -d '\r')
            if [ -n "${'$'}comp" ] && echo "${'$'}comp" | grep -q '/'; then
              am start --user $userId -n "${'$'}comp" >/dev/null 2>&1 && exit 0
            fi
            monkey --pct-syskeys 0 -p $qPkg -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 6L)
        return res.exitCode == 0
    }

    data class Android14OverlayStatus(
        val apiSupported: Boolean = android.os.Build.VERSION.SDK_INT >= 34,
        val sdkInt: Int = android.os.Build.VERSION.SDK_INT,
        val sepolicyMarkerActive: Boolean = false,
        val installedMarkerFound: Boolean = false,
        val selinuxMode: String = "Unknown",
        val activeOverlayCount: Int = 0,
        val activeOverlayNames: List<String> = emptyList()
    )

    fun getAndroid14OverlayStatus(): Android14OverlayStatus {
        val sdkInt = android.os.Build.VERSION.SDK_INT
        val apiSupported = sdkInt >= 34
        val selinux = getSelinuxStatus()
        if (!isRootAvailable()) {
            return Android14OverlayStatus(
                apiSupported = apiSupported,
                sdkInt = sdkInt,
                sepolicyMarkerActive = false,
                installedMarkerFound = false,
                selinuxMode = selinux,
                activeOverlayCount = 0,
                activeOverlayNames = emptyList()
            )
        }
        val script = """
            ready=$(cat /data/system/hollow_overlays/sepolicy_ready 2>/dev/null | tr -d '\r\n')
            installed=$([ -f /data/system/hollow_overlays/sepolicy_installed ] && echo 1 || echo 0)
            boot_id=$(cat /proc/sys/kernel/random/boot_id 2>/dev/null | tr -d '\r\n')
            echo "READY|${'$'}ready|${'$'}boot_id|${'$'}installed"
            cmd overlay list 2>/dev/null | grep -oE 'hollow_[a-zA-Z0-9_]+' | sort -u
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 5L)
        var readyActive = false
        var installedFound = false
        val names = LinkedHashSet<String>()
        if (res.exitCode == 0) {
            for (raw in res.output.lineSequence()) {
                val line = raw.trim()
                if (line.startsWith("READY|")) {
                    val parts = line.split('|')
                    val readyText = parts.getOrNull(1).orEmpty()
                    val bootId = parts.getOrNull(2).orEmpty()
                    installedFound = parts.getOrNull(3) == "1"
                    val markerBoot = readyText.substringAfter(':', "").trim()
                    readyActive = markerBoot.isNotEmpty() && bootId.isNotEmpty() && markerBoot == bootId
                } else if (line.startsWith("hollow_")) {
                    names.add(line)
                }
            }
        }
        return Android14OverlayStatus(
            apiSupported = apiSupported,
            sdkInt = sdkInt,
            sepolicyMarkerActive = readyActive,
            installedMarkerFound = installedFound,
            selinuxMode = selinux,
            activeOverlayCount = names.size,
            activeOverlayNames = names.toList()
        )
    }

    fun clearAllSystemIconOverlays(): Pair<Boolean, Int> {
        if (!isRootAvailable()) return Pair(false, 0)
        val script = """
            count=0
            for ov in $(cmd overlay list 2>/dev/null | grep -oE '(android:)?hollow_[a-zA-Z0-9_]+' | sort -u); do
              cmd overlay disable --user all "${'$'}ov" 2>/dev/null || true
              cmd overlay remove --user all "${'$'}ov" 2>/dev/null || cmd overlay remove "${'$'}ov" 2>/dev/null || true
              count=$((count + 1))
            done
            rm -rf /data/system/hollow_icons/* 2>/dev/null || true
            echo "CLEARED:${'$'}count"
        """.trimIndent()
        val res = runAsRoot(script, timeoutSeconds = 8L)
        val cleared = res.output.lineSequence()
            .firstOrNull { it.startsWith("CLEARED:") }
            ?.substringAfter("CLEARED:")
            ?.trim()
            ?.toIntOrNull() ?: 0
        return Pair(res.exitCode == 0, cleared)
    }
}
