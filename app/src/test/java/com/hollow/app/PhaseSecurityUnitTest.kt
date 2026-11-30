package com.hollow.app

import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.util.GithubReleaseUpdater
import com.hollow.app.isolation.util.PinSecurityHelper
import com.hollow.app.isolation.util.ShellUtils
import com.hollow.app.isolation.v2ray.ProtocolRanker
import com.hollow.app.isolation.v2ray.XrayBinaryDownloader
import com.hollow.app.isolation.v2ray.XrayConfigGenerator
import com.hollow.app.isolation.v2ray.XrayIptablesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class PhaseSecurityUnitTest {

    @Test
    fun pinSecurityHelperHashesWithSaltedPbkdf2AndVerifies() {
        val hash1 = PinSecurityHelper.hashPin("4829")
        val hash2 = PinSecurityHelper.hashPin("4829")

        assertTrue(PinSecurityHelper.isHashedPin(hash1))
        assertTrue(hash1.startsWith("pbkdf2_sha256$100000$"))
        assertNotEquals(hash1, hash2) // Unique per-hash random salts

        assertTrue(PinSecurityHelper.verifyPin("4829", hash1))
        assertTrue(PinSecurityHelper.verifyPin(" 4829 ", hash1))
        assertFalse(PinSecurityHelper.verifyPin("0000", hash1))
        assertFalse(PinSecurityHelper.verifyPin("", hash1))

        // Legacy plaintext fallback still supported for pre-migration upgrades
        assertTrue(PinSecurityHelper.verifyPin("1234", "1234"))
        assertFalse(PinSecurityHelper.verifyPin("9999", "1234"))
    }

    @Test
    fun shellUtilsValidatesPackagesAndQuotesSingleSafely() {
        assertTrue(ShellUtils.isValidPackageName("com.whatsapp"))
        assertTrue(ShellUtils.isValidPackageName("com.example.app_2"))
        assertFalse(ShellUtils.isValidPackageName(""))
        assertFalse(ShellUtils.isValidPackageName("com.whatsapp; rm -rf /"))
        assertFalse(ShellUtils.isValidPackageName("com.whatsapp && id"))
        assertFalse(ShellUtils.isValidPackageName("../etc/passwd"))

        assertEquals("com.whatsapp", ShellUtils.validatePackageName(" com.whatsapp "))

        val quoted = ShellUtils.quoteSingle("/data/adb/hollow/it's test; $(id)")
        assertEquals("'/data/adb/hollow/it'\"'\"'s test; $(id)'", quoted)

        val cmd = ShellUtils.buildRootXrayLaunchCommand(
            xrayBinPath = "/data/adb/hollow/bin/xray",
            configPath = "/data/adb/hollow/bin/config.json",
            assetDir = "/data/adb/hollow/bin",
            prepCommand = "true",
            pidFile = "/data/adb/hollow/bin/hollow_xray.pid"
        )
        assertTrue(cmd.contains("nohup '/data/adb/hollow/bin/xray' run -c '/data/adb/hollow/bin/config.json'"))
        assertTrue(cmd.contains("echo \$! > '/data/adb/hollow/bin/hollow_xray.pid'"))
    }

    @Test
    fun xrayBinaryDownloaderParsesDgstAndComputesSha256() {
        val dgst = """
            MD5 (Xray-android-arm64-v8a.zip) = d41d8cd98f00b204e9800998ecf8427e
            SHA2-256 (Xray-android-arm64-v8a.zip) = E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855
        """.trimIndent()
        val parsed = XrayBinaryDownloader.parseExpectedSha256FromDgst(dgst)
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", parsed)

        val tmp = File.createTempFile("sha_test", ".bin")
        try {
            tmp.writeText("hollowx-verify")
            val expected = MessageDigest.getInstance("SHA-256")
                .digest("hollowx-verify".toByteArray())
                .joinToString("") { "%02x".format(it) }
            assertEquals(expected, XrayBinaryDownloader.computeSha256Hex(tmp))
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun githubReleaseUpdaterSanitizesApkNameAndParsesSidecarSha256() {
        assertEquals(
            "HollowX-v2.2.apk",
            GithubReleaseUpdater.sanitizeApkFileName("../../evil/HollowX-v2.2.apk", "v2.2")
        )
        assertEquals(
            "HollowX-v2.2.0.apk",
            GithubReleaseUpdater.sanitizeApkFileName("not_an_apk.txt", "v2.2.0")
        )

        val checksums = """
            aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa  other.apk
            bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb  HollowX-v2.2.apk
        """.trimIndent()
        assertEquals(
            "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            GithubReleaseUpdater.parseSha256Text(checksums, "HollowX-v2.2.apk")
        )
    }

    @Test
    fun socksAndHttpCredentialsResolveCleanlyFromUriAndFields() {
        val socksServer = VpnProxyPresets.parseUri("socks5://alice:s3cr3t@1.2.3.4:1080#MySocks")
        assertNotNull(socksServer)
        val parsedCreds = XrayConfigGenerator.resolveSocksHttpCredentials(socksServer!!)
        assertEquals("alice" to "s3cr3t", parsedCreds)

        val explicitHttp = VpnProxyServer(
            id = "http1",
            name = "HTTP Auth",
            protocol = VpnProtocol.HTTP,
            host = "10.0.0.2",
            port = 8080,
            exitIp = "10.0.0.2",
            countryCode = "US",
            city = "New York",
            timezoneId = "America/New_York",
            localeTag = "en-US",
            latitude = 40.7128,
            longitude = -74.0060,
            usernameOrUuid = "bob",
            passwordOrSecurity = "pw123"
        )
        assertEquals("bob" to "pw123", XrayConfigGenerator.resolveSocksHttpCredentials(explicitHttp))

        val noAuthSocks = VpnProxyServer(
            id = "socks_noauth",
            name = "Open Socks",
            protocol = VpnProtocol.SOCKS5,
            host = "10.0.0.3",
            port = 1080,
            exitIp = "10.0.0.3",
            countryCode = "US",
            city = "New York",
            timezoneId = "America/New_York",
            localeTag = "en-US",
            latitude = 40.7128,
            longitude = -74.0060,
            usernameOrUuid = "",
            passwordOrSecurity = "none"
        )
        assertNull(XrayConfigGenerator.resolveSocksHttpCredentials(noAuthSocks))
    }

    @Test
    fun protocolRankerDedupKeyDeduplicatesEquivalentNodes() {
        val a = VpnProxyServer(
            id = "1",
            name = "Node A",
            protocol = VpnProtocol.VLESS,
            host = "EXAMPLE.com",
            port = 443,
            exitIp = "1.1.1.1",
            countryCode = "US",
            city = "New York",
            timezoneId = "America/New_York",
            localeTag = "en-US",
            latitude = 40.7128,
            longitude = -74.0060,
            usernameOrUuid = "uuid-1"
        )
        val b = a.copy(id = "2", name = "Node B", host = "example.com")
        assertEquals(ProtocolRanker.dedupKey(a), ProtocolRanker.dedupKey(b))
    }

    @Test
    fun isolationRuleManagerSanitizeFieldPreventsDelimiterInjection() {
        val dirty = "My|App\nEvil|Line\r\nEXTRA"
        val clean = IsolationRuleManager.sanitizeField(dirty)
        assertFalse(clean.contains("|"))
        assertFalse(clean.contains("\n"))
        assertFalse(clean.contains("\r"))

        // Parse resilience even with crafted values when serialized with sanitizeField
        val safeName = IsolationRuleManager.sanitizeField("Calc|Pro\nFake")
        val row = "com.example|${LauncherVisibilityMode.DISGUISED.name}|${DisguiseIconPreset.CALCULATOR.name}|1|$safeName|0|1|||0"
        val parsed = IsolationRuleManager.parseStealthTable(row)
        assertEquals(1, parsed.size)
        assertEquals("Calc Pro Fake", parsed["com.example"]?.customLabel)
    }

    @Test
    fun xrayIptablesScriptsHaveValidPosixShellSyntax() {
        val scripts = listOf(
            XrayIptablesManager.buildRoutingScript(
                myUid = 10200,
                serverIps = listOf("54.169.200.246"),
                targetUids = listOf(10250, 10251),
                effectiveWholeDevice = false,
                useTproxy = false,
                disableIpv6 = false,
                proxyTethering = true
            ),
            XrayIptablesManager.buildRoutingScript(
                myUid = 10200,
                serverIps = listOf("54.169.200.246"),
                targetUids = listOf(10250),
                effectiveWholeDevice = true,
                useTproxy = true,
                disableIpv6 = true,
                proxyTethering = true
            ),
            XrayIptablesManager.buildFlushScript()
        )
        val shBin = File("/bin/sh")
        scripts.forEach { script ->
            assertFalse("Stray Kotlin dollar-escape found in shell script", script.contains("\${'\$'}"))
            assertTrue(script.contains("PREV_V6") || script.contains("disable_ipv6"))
            if (shBin.canExecute()) {
                val proc = ProcessBuilder("/bin/sh", "-n")
                    .redirectErrorStream(true)
                    .start()
                proc.outputStream.use { it.write(script.toByteArray()) }
                val out = proc.inputStream.bufferedReader().readText()
                val exit = proc.waitFor()
                assertEquals("POSIX sh -n failed: $out", 0, exit)
            }
        }
    }
}
