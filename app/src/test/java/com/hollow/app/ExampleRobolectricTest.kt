package com.hollow.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("HollowX", appName)
    }

    @Test
    fun `stealth table serializes and parses independent hide and disguise rules`() {
        val configs = listOf(
            AppIsolationConfig(
                instanceKey = "com.whatsapp",
                packageName = "com.whatsapp",
                appName = "WhatsApp",
                isHiddenOrDisguised = true,
                launcherVisibilityMode = LauncherVisibilityMode.DISGUISED,
                customLauncherLabel = "Daily Notes",
                disguiseIconPreset = DisguiseIconPreset.NOTES,
                hideInSystemUiRecents = true
            ),
            AppIsolationConfig(
                instanceKey = "com.snapchat.android",
                packageName = "com.snapchat.android",
                appName = "Snapchat",
                isHiddenOrDisguised = true,
                launcherVisibilityMode = LauncherVisibilityMode.HIDDEN
            )
        )
        val settings = AppSettings(
            hollowVisibilityMode = LauncherVisibilityMode.DISGUISED,
            hollowCustomName = "Calc Pro",
            hollowIconPreset = DisguiseIconPreset.CALCULATOR,
            systemUiTriggerEnabled = true
        )

        IsolationRuleManager.publishStealthTable(configs, settings)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val raw = IsolationRuleManager.getReadableSharedPrefs(context)
            .getString(IsolationRuleManager.KEY_STEALTH_TABLE, "")
        val parsed = IsolationRuleManager.parseStealthTable(raw)

        val whatsappRule = parsed["com.whatsapp"]!!
        assertEquals(LauncherVisibilityMode.DISGUISED, whatsappRule.visibilityMode)
        assertEquals("Daily Notes", whatsappRule.customLabel)
        assertEquals(DisguiseIconPreset.NOTES, whatsappRule.iconPreset)
        assertTrue(whatsappRule.hideInRecents)

        val snapchatRule = parsed["com.snapchat.android"]!!
        assertEquals(LauncherVisibilityMode.HIDDEN, snapchatRule.visibilityMode)

        val hollowRule = parsed[IsolationRuleManager.MODULE_PKG]!!
        assertEquals(LauncherVisibilityMode.DISGUISED, hollowRule.visibilityMode)
        assertEquals("Calc Pro", hollowRule.customLabel)
    }

    @Test
    fun `bundled libxray binary validates generated VLESS REALITY Vision config`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val uri = "vless://49c0aac1-5e05-4f04-b624-248fc59e03c4@54.169.200.246:41688?security=reality&encryption=none&pbk=srwIElIGTPs0kshpN1vvPsn4wixV_pLd56y_v9m0sTk&headerType=none&fp=chrome&type=tcp&flow=xtls-rprx-vision&sni=www.intel.com&sid=7f342137c20387#%F0%9F%87%B8%F0%9F%87%AC%20vless-SG%20%F0%9F%94%92"
        val parsed = com.hollow.app.isolation.model.VpnProxyPresets.parseUri(uri)!!
        assertEquals("54.169.200.246", parsed.host)
        assertEquals(41688, parsed.port)
        assertEquals("reality", parsed.security)
        assertEquals("xtls-rprx-vision", parsed.flow)
        assertEquals("www.intel.com", parsed.sni)

        val configFile = com.hollow.app.isolation.v2ray.XrayConfigGenerator.saveConfigFile(
            context = context,
            server = parsed,
            useTproxy = true
        )
        assertTrue(configFile.exists())

        val xrayBin = listOf(
            java.io.File("src/main/jniLibs/x86_64/libxray.so"),
            java.io.File("app/src/main/jniLibs/x86_64/libxray.so")
        ).firstOrNull { it.exists() }

        if (xrayBin != null) {
            val proc = ProcessBuilder(
                xrayBin.absolutePath,
                "run",
                "-test",
                "-c",
                configFile.absolutePath
            ).redirectErrorStream(true).start()
            val output = proc.inputStream.bufferedReader().readText()
            val exitCode = proc.waitFor()
            assertEquals("Xray test output: $output", 0, exitCode)
            assertTrue(output.contains("Configuration OK."))
        }
    }

    @Test
    fun `onboarding completion persists synchronously and heals missing shared prefs after reboot`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Fresh state: onboarding is initially false
        assertFalse(com.hollow.app.isolation.model.SettingsStore.load(context).hasCompletedOnboarding)

        // Complete onboarding once
        com.hollow.app.isolation.model.SettingsStore.markOnboardingCompleted(context)
        assertTrue(com.hollow.app.isolation.model.SettingsStore.load(context).hasCompletedOnboarding)

        // Simulate unclean reboot where SharedPreferences XML wasn't flushed yet, only sentinel survived
        context.getSharedPreferences("isovault_settings", Context.MODE_PRIVATE).edit().clear().commit()
        assertTrue(com.hollow.app.isolation.model.SettingsStore.load(context).hasCompletedOnboarding)
        // Verify SharedPreferences was also healed back to true
        assertTrue(
            context.getSharedPreferences("isovault_settings", Context.MODE_PRIVATE)
                .getBoolean("onboarding_completed_v3", false)
        )
    }
}
