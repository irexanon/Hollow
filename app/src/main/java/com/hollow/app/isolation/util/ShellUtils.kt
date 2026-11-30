package com.hollow.app.isolation.util

/**
 * Shell argument validation and escaping helpers for root (`su`) commands.
 */
object ShellUtils {

    private val PACKAGE_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

    fun isValidPackageName(packageName: String): Boolean {
        val clean = packageName.trim()
        return clean.isNotEmpty() && clean.length <= 255 && PACKAGE_REGEX.matches(clean)
    }

    fun validatePackageName(packageName: String): String {
        val clean = packageName.trim()
        require(isValidPackageName(clean)) { "Invalid Android package name: '$packageName'" }
        return clean
    }

    /**
     * Quotes a string safely for POSIX `/system/bin/sh` single-quoted interpolation.
     */
    fun quoteSingle(value: String): String {
        return "'" + value.replace("'", "'\"'\"'") + "'"
    }

    /**
     * Builds a detached root command to launch Xray-core and record its exact background PID
     * so teardown can stop only Hollow's own daemon instance without killing unrelated processes.
     */
    fun buildRootXrayLaunchCommand(
        xrayBinPath: String,
        configPath: String,
        assetDir: String,
        prepCommand: String,
        pidFile: String
    ): String {
        val qBin = quoteSingle(xrayBinPath)
        val qCfg = quoteSingle(configPath)
        val qAsset = quoteSingle(assetDir)
        val qPid = quoteSingle(pidFile)
        val qLog = quoteSingle("$assetDir/xray.log")
        val prepPart = if (prepCommand.isNotBlank()) "$prepCommand\n" else ""
        return """
            ${prepPart}mkdir -p $(dirname $qPid)
            if [ -f $qPid ]; then
              OLD_PID=$(cat $qPid 2>/dev/null)
              if [ -n "${'$'}OLD_PID" ] && kill -0 "${'$'}OLD_PID" 2>/dev/null; then
                kill -9 "${'$'}OLD_PID" 2>/dev/null || true
              fi
              rm -f $qPid
            fi
            export XRAY_LOCATION_ASSET=$qAsset
            nohup $qBin run -c $qCfg >$qLog 2>&1 </dev/null &
            echo ${'$'}! > $qPid
        """.trimIndent()
    }
}
