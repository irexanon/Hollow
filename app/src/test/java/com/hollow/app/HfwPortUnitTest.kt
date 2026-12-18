package com.hollow.app

import com.hollow.app.isolation.data.entity.AppIsolationConfig
import com.hollow.app.isolation.hook.HookFailureGate
import com.hollow.app.isolation.hook.SearchCallersMatcher
import com.hollow.app.isolation.model.AppSettings
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HideScope
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.util.StealthBackupManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HfwPortUnitTest {

    // Minimal valid 1x1 RGBA PNG
    private val samplePngBytes: ByteArray = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
        0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
        0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(),
        0x89.toByte(), 0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41,
        0x54, 0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00,
        0x05, 0x00, 0x01, 0x0D, 0x0A, 0x2D, 0xB4.toByte(), 0x00,
        0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(),
        0x42, 0x60, 0x82.toByte()
    )

    @Test
    fun hideScopeBitmaskCoversAllNineSurfaces() {
        assertEquals(9, HideScope.allDescriptors.size)
        assertEquals(9, HideScope.countEnabled(HideScope.ALL))
        assertEquals(7, HideScope.countEnabled(HideScope.DEFAULT_HIDDEN_MASK))

        assertTrue(HideScope.hasScope(HideScope.DEFAULT_HIDDEN_MASK, HideScope.LAUNCHER))
        assertTrue(HideScope.hasScope(HideScope.DEFAULT_HIDDEN_MASK, HideScope.SEARCH))
        assertTrue(HideScope.hasScope(HideScope.DEFAULT_HIDDEN_MASK, HideScope.NOTIFICATIONS))
        assertFalse(HideScope.hasScope(HideScope.DEFAULT_HIDDEN_MASK, HideScope.INTENT_CHOOSER))
        assertFalse(HideScope.hasScope(HideScope.DEFAULT_HIDDEN_MASK, HideScope.SHARE_TARGETS))

        val toggled = HideScope.withScope(HideScope.DEFAULT_HIDDEN_MASK, HideScope.SHARE_TARGETS, true)
        assertTrue(HideScope.hasScope(toggled, HideScope.SHARE_TARGETS))
        assertEquals(8, HideScope.countEnabled(toggled))

        val cleared = HideScope.withScope(toggled, HideScope.NOTIFICATIONS, false)
        assertFalse(HideScope.hasScope(cleared, HideScope.NOTIFICATIONS))
        assertEquals(7, HideScope.countEnabled(cleared))
    }

    @Test
    fun hookFailureGateTripsAtFiveConsecutiveFailuresAndResetsOnSuccess() {
        val gate = HookFailureGate(maxFailures = 5)
        repeat(4) {
            assertFalse(gate.failed())
            assertFalse(gate.tripped)
        }
        // A single success resets the consecutive counter before the 5th failure
        gate.succeeded()
        assertEquals(0, gate.failures)
        assertFalse(gate.tripped)

        repeat(4) {
            assertFalse(gate.failed())
        }
        // 5th consecutive failure trips open
        assertTrue(gate.failed())
        assertTrue(gate.tripped)
        // Subsequent failures return false (only trips once)
        assertFalse(gate.failed())
    }

    @Test
    fun searchCallersMatcherParseLinesStripsCommentsAndWhitespace() {
        val lines = listOf(
            "# User custom search package list",
            "  com.custom.finder  # OEM finder",
            "",
            "   # full line comment",
            "com.example.launcher.search",
            "com.custom.finder"
        )
        val parsed = SearchCallersMatcher.parseLines(lines)
        assertEquals(setOf("com.custom.finder", "com.example.launcher.search"), parsed)
    }

    @Test
    fun isolationRuleManagerParsesLegacy10FieldAndModern12FieldRows() {
        val customMask = HideScope.LAUNCHER or HideScope.SEARCH or HideScope.SHARE_TARGETS
        val row10 = "com.legacy.app|${LauncherVisibilityMode.HIDDEN.name}|${DisguiseIconPreset.CALCULATOR.name}|1||1|0|||0"
        val row12 = "com.modern.app@11|${LauncherVisibilityMode.HIDDEN.name}|${DisguiseIconPreset.NOTES.name}|1||0|1|donor.pkg|/app.apk|42|$customMask|1760000123456"
        val disguisedRow = "com.decoy.app|${LauncherVisibilityMode.DISGUISED.name}|${DisguiseIconPreset.CLOCK.name}|0|World Clock|0|1|||0|${HideScope.ALL}|999"

        val parsed = IsolationRuleManager.parseStealthTable(
            listOf(row10, row12, disguisedRow).joinToString("\n")
        )
        assertEquals(3, parsed.size)

        val legacyRule = parsed["com.legacy.app"]
        assertNotNull(legacyRule)
        assertEquals(HideScope.DEFAULT_HIDDEN_MASK, legacyRule!!.hideScopesMask)
        assertEquals(0L, legacyRule.changedAt)
        assertTrue(legacyRule.shouldHideInScope(HideScope.LAUNCHER))
        assertFalse(legacyRule.shouldHideInScope(HideScope.SHARE_TARGETS))

        val modernRule = parsed["com.modern.app@11"]
        assertNotNull(modernRule)
        assertEquals(11, modernRule!!.userId)
        assertEquals(customMask, modernRule.hideScopesMask)
        assertEquals(1760000123456L, modernRule.changedAt)
        assertTrue(modernRule.shouldHideInScope(HideScope.SEARCH))
        assertTrue(modernRule.shouldHideInScope(HideScope.SHARE_TARGETS))
        assertFalse(modernRule.shouldHideInScope(HideScope.NOTIFICATIONS))

        val decoyRule = parsed["com.decoy.app"]
        assertNotNull(decoyRule)
        // DISGUISED apps are never stripped via shouldHideInScope
        assertFalse(decoyRule!!.shouldHideInScope(HideScope.LAUNCHER))
    }

    @Test
    fun stealthBackupManagerRoundTripsRulesIconsAndExcludesPinCredentials() {
        val sampleB64 = Base64.getEncoder().encodeToString(samplePngBytes)
        val hiddenCfg = AppIsolationConfig(
            instanceKey = "com.example.secret@15",
            packageName = "com.example.secret",
            userId = 15,
            appName = "Secret App",
            isHiddenOrDisguised = true,
            launcherVisibilityMode = LauncherVisibilityMode.HIDDEN,
            hideInSystemUiRecents = true,
            hideFromPlayStore = true,
            spoofInSettings = false,
            hideScopesMask = HideScope.LAUNCHER or HideScope.NOTIFICATIONS,
            hideScopeCustomized = true
        )
        val disguisedCfg = AppIsolationConfig(
            instanceKey = "com.example.decoy",
            packageName = "com.example.decoy",
            userId = 0,
            appName = "Chat App",
            isHiddenOrDisguised = true,
            launcherVisibilityMode = LauncherVisibilityMode.DISGUISED,
            customLauncherLabel = "Calculator",
            disguiseIconPreset = DisguiseIconPreset.CUSTOM_IMAGE,
            customIconBase64 = sampleB64,
            spoofInSettings = true
        )
        val settings = AppSettings(
            hollowVisibilityMode = LauncherVisibilityMode.DISGUISED,
            hollowCustomName = "Notes",
            hollowIconPreset = DisguiseIconPreset.NOTES,
            customDialerCode = "4455",
            pinLockEnabled = true,
            appPinCode = "pbkdf2_sha256\$100000\$SALT\$HASH",
            android14IconOverlaysEnabled = true,
            defaultHideScopesMask = HideScope.LAUNCHER or HideScope.SEARCH
        )

        val out = ByteArrayOutputStream()
        val summary = StealthBackupManager.exportToZip(out, listOf(hiddenCfg, disguisedCfg), settings, nowMs = 12345L)
        assertEquals(2, summary.exportedRuleCount)
        assertEquals(1, summary.exportedIconCount)

        val zipBytes = out.toByteArray()
        // Verify zip does not leak PIN hash anywhere inside JSON entries
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.name.endsWith(".png")) {
                    val text = zis.readBytes().toString(Charsets.UTF_8)
                    assertFalse(text.contains("pbkdf2_sha256"))
                    assertFalse(text.contains("appPinCode"))
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val payload = StealthBackupManager.importFromZip(
            inputStream = ByteArrayInputStream(zipBytes),
            pngValidator = { StealthBackupManager.isValidPngBytes(it, validateBitmapOnAndroid = false) }
        )
        assertEquals(StealthBackupManager.FORMAT_VERSION, payload.formatVersion)
        assertEquals(12345L, payload.exportedAt)
        assertEquals(2, payload.appConfigs.size)
        assertEquals(LauncherVisibilityMode.DISGUISED, payload.selfStealth.hollowVisibilityMode)
        assertEquals("Notes", payload.selfStealth.hollowCustomName)
        assertEquals("4455", payload.selfStealth.customDialerCode)
        assertEquals(HideScope.LAUNCHER or HideScope.SEARCH, payload.selfStealth.defaultHideScopesMask)

        val restoredHidden = payload.appConfigs.first { it.packageName == "com.example.secret" }
        assertEquals(15, restoredHidden.userId)
        assertEquals(HideScope.LAUNCHER or HideScope.NOTIFICATIONS, restoredHidden.hideScopesMask)
        assertTrue(restoredHidden.hideScopeCustomized)
        assertTrue(restoredHidden.hideFromPlayStore)

        val restoredDecoy = payload.appConfigs.first { it.packageName == "com.example.decoy" }
        assertEquals("Calculator", restoredDecoy.customLauncherLabel)
        assertEquals(sampleB64, restoredDecoy.customIconBase64)
    }

    @Test(expected = SecurityException::class)
    fun stealthBackupManagerRejectsZipSlipTraversalPaths() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.txt"))
            zos.write("pwned".toByteArray())
            zos.closeEntry()
        }
        StealthBackupManager.importFromZip(ByteArrayInputStream(baos.toByteArray()))
    }

    @Test
    fun stealthBackupManagerSkipsNonPngFakeIconEntries() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("rules.json"))
            zos.write(
                """
                {
                  "formatVersion": 1,
                  "selfStealth": {"hollowVisibilityMode": "VISIBLE"},
                  "apps": [{
                    "instanceKey": "com.test.app",
                    "packageName": "com.test.app",
                    "userId": 0,
                    "appName": "Test",
                    "launcherVisibilityMode": "DISGUISED",
                    "iconFile": "icons/0_com.test.app.png"
                  }]
                }
                """.trimIndent().toByteArray()
            )
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("icons/0_com.test.app.png"))
            zos.write("NOT_A_REAL_PNG_FILE_CONTENT".toByteArray())
            zos.closeEntry()
        }

        val payload = StealthBackupManager.importFromZip(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            pngValidator = { StealthBackupManager.isValidPngBytes(it, validateBitmapOnAndroid = false) }
        )
        assertEquals(1, payload.appConfigs.size)
        assertEquals("", payload.appConfigs.first().customIconBase64)
    }
}
