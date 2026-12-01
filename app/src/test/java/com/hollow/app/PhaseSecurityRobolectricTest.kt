package com.hollow.app

import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.provider.IsoVaultConfigProvider
import com.hollow.app.isolation.util.GithubReleaseUpdater
import com.hollow.app.isolation.v2ray.PublicV2RayFetcher
import com.hollow.app.isolation.v2ray.VpnShareUriBuilder
import com.hollow.app.isolation.v2ray.XrayConfigGenerator
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhaseSecurityRobolectricTest {

    @Test
    fun `isolation rule manager strips delimiters and newlines from serialized fields`() {
        val configs = listOf(
            AppIsolationConfig(
                instanceKey = "com.example.target",
                packageName = "com.example.target",
                appName = "Target",
                isHiddenOrDisguised = true,
                launcherVisibilityMode = LauncherVisibilityMode.DISGUISED,
                customLauncherLabel = "Evil|Label\nInjected",
                isIdentitySpoofed = true,
                spoofBrand = "Brand|Fake\r\nLine",
                spoofModel = "Model|1\ncom.injected|1",
                customUserAgent = "Mozilla/5.0|Evil\nFakeRow|1",
                spoofWifiSsid = "Home|WiFi\nBad"
            )
        )
        IsolationRuleManager.publishStealthTable(configs, AppSettings())

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = IsolationRuleManager.getReadableSharedPrefs(ctx)
        val stealthRaw = prefs.getString(IsolationRuleManager.KEY_STEALTH_TABLE, "").orEmpty()
        val identityRaw = prefs.getString(IsolationRuleManager.KEY_IDENTITY_TABLE, "").orEmpty()

        assertEquals(1, stealthRaw.lines().count { it.isNotBlank() })
        assertEquals(1, identityRaw.lines().count { it.isNotBlank() })
        assertFalse(identityRaw.contains("com.injected|1"))

        val parsedStealth = IsolationRuleManager.parseStealthTable(stealthRaw)
        assertEquals("Evil Label Injected", parsedStealth["com.example.target"]?.customLabel)

        val parsedIdentity = IsolationRuleManager.parseIdentityTable(identityRaw)
        val rule = parsedIdentity["com.example.target"]!!
        assertEquals("Brand Fake Line", rule.brand)
        assertEquals("Model 1 com.injected 1", rule.model)
        assertEquals("Mozilla/5.0 Evil FakeRow 1", rule.customUserAgent)
        assertEquals("Home WiFi Bad", rule.spoofWifiSsid)
    }

    @Test
    fun `provider isolates identity rules per caller and denies stealth table to untrusted apps`() {
        val configs = listOf(
            AppIsolationConfig(
                instanceKey = "com.victim.app",
                packageName = "com.victim.app",
                appName = "Victim",
                isIdentitySpoofed = true,
                spoofModel = "Pixel 9 Pro"
            ),
            AppIsolationConfig(
                instanceKey = "com.other.app",
                packageName = "com.other.app",
                appName = "Other",
                isIdentitySpoofed = true,
                spoofModel = "Galaxy S24"
            )
        )
        IsolationRuleManager.publishStealthTable(configs, AppSettings())

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val provider = Robolectric.buildContentProvider(IsoVaultConfigProvider::class.java)
            .create()
            .get()

        try {
            val victimUid = 10542
            ShadowBinder.setCallingUid(victimUid)
            shadowOf(ctx.packageManager).setPackagesForUid(victimUid, "com.victim.app")

            val ownRes = provider.call(IsoVaultConfigProvider.METHOD_GET_IDENTITY_RULE, "com.victim.app", null)
            val ownTable = ownRes.getString("identityRule").orEmpty()
            assertTrue(ownTable.contains("com.victim.app|"))
            assertFalse(ownTable.contains("com.other.app|"))

            val crossRes = provider.call(IsoVaultConfigProvider.METHOD_GET_IDENTITY_RULE, "com.other.app", null)
            assertEquals("denied", crossRes.getString("error"))

            val stealthRes = provider.call(IsoVaultConfigProvider.METHOD_GET_STEALTH_TABLE, null, null)
            assertEquals("denied", stealthRes.getString("error"))
            assertFalse(stealthRes.containsKey("stealthTable"))

            // Stock OEM system launcher (e.g. OnePlus/OxygenOS com.android.launcher) must succeed on fast path
            val launcherUid = 10112
            val launcherAppInfo = android.content.pm.ApplicationInfo().apply {
                packageName = "com.android.launcher"
                flags = android.content.pm.ApplicationInfo.FLAG_SYSTEM
            }
            val launcherPkgInfo = android.content.pm.PackageInfo().apply {
                packageName = "com.android.launcher"
                applicationInfo = launcherAppInfo
            }
            shadowOf(ctx.packageManager).installPackage(launcherPkgInfo)
            shadowOf(ctx.packageManager).setPackagesForUid(launcherUid, "com.android.launcher")
            ShadowBinder.setCallingUid(launcherUid)

            val launcherRes = provider.call(IsoVaultConfigProvider.METHOD_GET_STEALTH_TABLE, null, null)
            assertFalse(launcherRes.containsKey("error"))
            assertTrue(launcherRes.containsKey("stealthTable"))
        } finally {
            ShadowBinder.setCallingUid(Process.myUid())
        }
    }

    @Test
    fun `xray config generator emits socks5 and http credentials and ipv4 query strategy`() {
        val socksServer = VpnProxyServer(
            id = "s1",
            name = "SOCKS Node",
            protocol = VpnProtocol.SOCKS5,
            host = "198.51.100.10",
            port = 1080,
            exitIp = "198.51.100.10",
            countryCode = "US",
            city = "New York",
            timezoneId = "America/New_York",
            localeTag = "en-US",
            latitude = 40.7,
            longitude = -74.0,
            usernameOrUuid = "alice",
            passwordOrSecurity = "s3cr3t"
        )
        val socksConfig = JSONObject(XrayConfigGenerator.generateConfigJson(socksServer, disableIpv6 = true))
        assertEquals("UseIPv4", socksConfig.getJSONObject("dns").getString("queryStrategy"))
        val socksOutbound = socksConfig.getJSONArray("outbounds").getJSONObject(0)
        val socksUser = socksOutbound.getJSONObject("settings")
            .getJSONArray("servers").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertEquals("alice", socksUser.getString("user"))
        assertEquals("s3cr3t", socksUser.getString("pass"))

        val shareUri = VpnShareUriBuilder.buildSharePayload(socksServer)
        assertTrue(shareUri.startsWith("socks://alice:s3cr3t@198.51.100.10:1080"))

        val httpServer = socksServer.copy(
            id = "h1",
            protocol = VpnProtocol.HTTP,
            port = 8080,
            usernameOrUuid = "bob:p@ss",
            passwordOrSecurity = ""
        )
        val httpConfig = JSONObject(XrayConfigGenerator.generateConfigJson(httpServer, disableIpv6 = false))
        assertEquals("UseIP", httpConfig.getJSONObject("dns").getString("queryStrategy"))
        val httpUser = httpConfig.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("servers").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertEquals("bob", httpUser.getString("user"))
        assertEquals("p@ss", httpUser.getString("pass"))
    }

    @Test
    fun `public v2ray fetcher parses json once without scanning embedded uris and deduplicates lines`() {
        val jsonPayload = """
            {
              "remarks": "NodeA",
              "outbounds": [
                {
                  "protocol": "vless",
                  "settings": {
                    "vnext": [
                      {
                        "address": "203.0.113.5",
                        "port": 443,
                        "users": [{"id": "11111111-1111-1111-1111-111111111111"}]
                      }
                    ]
                  },
                  "streamSettings": {"network": "tcp", "security": "tls", "tlsSettings": {"serverName": "example.com"}},
                  "ps": "vless://22222222-2222-2222-2222-222222222222@203.0.113.9:443#Bogus"
                }
              ]
            }
        """.trimIndent()
        val parsedJson = PublicV2RayFetcher.parseAnyFormat(jsonPayload)
        assertEquals(1, parsedJson.size)
        assertEquals("203.0.113.5", parsedJson.first().host)

        val duplicateUris = """
            vless://11111111-1111-1111-1111-111111111111@203.0.113.5:443?security=tls&sni=example.com#A
            vless://11111111-1111-1111-1111-111111111111@203.0.113.5:443?security=tls&sni=example.com#B
        """.trimIndent()
        val deduped = PublicV2RayFetcher.parseAnyFormat(duplicateUris)
        assertEquals(1, deduped.size)
    }

    @Test
    fun `github release updater parses release json and matches sha256 asset`() {
        val json = """
            {
              "tag_name": "v2.2.0",
              "name": "HollowX v2.2.0",
              "body": "## Highlights\n- Faster engine",
              "published_at": "2026-11-29T10:00:00Z",
              "html_url": "https://github.com/iArshman/HollowX/releases/tag/v2.2.0",
              "assets": [
                {
                  "name": "HollowX-v2.2.0.apk",
                  "browser_download_url": "https://example.com/HollowX-v2.2.0.apk",
                  "size": 12345678
                },
                {
                  "name": "HollowX-v2.2.0.apk.sha256",
                  "browser_download_url": "https://example.com/HollowX-v2.2.0.apk.sha256"
                }
              ]
            }
        """.trimIndent()
        val info = GithubReleaseUpdater.parseReleaseJson(json, localVersion = "2.1.0")
        assertTrue(info.isUpdateAvailable)
        assertEquals("2.2.0", info.cleanVersion)
        assertEquals("https://example.com/HollowX-v2.2.0.apk.sha256", info.apkSha256Url)
    }
}
