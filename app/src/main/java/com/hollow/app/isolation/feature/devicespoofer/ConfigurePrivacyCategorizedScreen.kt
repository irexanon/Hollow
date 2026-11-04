package com.hollow.app.isolation.feature.devicespoofer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.model.DeviceProfilePreset
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.JakartaFontFamily
import java.util.UUID

/**
 * Native Android style Privacy configuration screen.
 * Displays all privacy features directly in a clean list without nested cards.
 */
@Composable
fun ConfigurePrivacyCategorizedScreen(
    appInfo: InstalledAppInfo,
    viewModel: DeviceSpooferViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val realHw = viewModel.realHardware

    BackHandler { onBack() }

    // Master Identity Spoofing State
    var isSpoofEnabled by remember(appInfo.packageName) {
        mutableStateOf(appInfo.isIdentitySpoofed)
    }

    // Independent Toggles: Phone Model vs Device IDs
    var spoofModelEnabled by remember(appInfo.packageName) {
        mutableStateOf(appInfo.isIdentitySpoofed && appInfo.spoofModel.isNotBlank())
    }
    var spoofIdsEnabled by remember(appInfo.packageName) {
        mutableStateOf(appInfo.isIdentitySpoofed && (appInfo.spoofAndroidId.isNotBlank() || appInfo.spoofImei.isNotBlank()))
    }

    // Hardware Model Preset & Properties
    var selectedPreset by remember(appInfo.packageName) {
        mutableStateOf(
            if (appInfo.deviceProfilePreset == DeviceProfilePreset.REAL_HARDWARE)
                DeviceProfilePreset.PIXEL_9_PRO
            else appInfo.deviceProfilePreset
        )
    }
    var brand by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofBrand.ifBlank { selectedPreset.brand })
    }
    var manufacturer by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofManufacturer.ifBlank { selectedPreset.manufacturer })
    }
    var model by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofModel.ifBlank { selectedPreset.model })
    }
    var device by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofDevice.ifBlank { selectedPreset.device })
    }

    // Device Identifiers
    var androidId by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofAndroidId.ifBlank { IsolationRuleManager.generateAndroidId() })
    }
    var imei by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofImei.ifBlank { IsolationRuleManager.generateLuhnImei() })
    }
    var macAddress by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofMacAddress.ifBlank { IsolationRuleManager.generateMacAddress() })
    }
    var serial by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofSerial.ifBlank { IsolationRuleManager.generateSerial() })
    }
    var advertisingId by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofAdvertisingId.ifBlank { UUID.randomUUID().toString() })
    }

    // Display & Browser Fingerprint
    var spoofGpuFingerprint by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofGpuFingerprint)
    }
    var gpuVendor by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofGpuVendor.ifBlank { selectedPreset.glVendor })
    }
    var gpuRenderer by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofGpuRenderer.ifBlank { selectedPreset.glRenderer })
    }
    var spoofCanvasNoise by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofCanvasNoise)
    }
    var spoofWebRtc by remember(appInfo.packageName) {
        mutableStateOf(appInfo.spoofWebRtc)
    }

    // App Shields
    var hideRootAndXposed by remember(appInfo.packageName) {
        mutableStateOf(appInfo.hideRootAndXposed)
    }
    var hideAdbAndDevOptions by remember(appInfo.packageName) {
        mutableStateOf(appInfo.hideAdbAndDevOptions)
    }
    var blockClipboardRead by remember(appInfo.packageName) {
        mutableStateOf(appInfo.blockClipboardRead)
    }
    var preventScreenshots by remember(appInfo.packageName) {
        mutableStateOf(appInfo.preventScreenshots)
    }
    var fakeBatteryEnabled by remember(appInfo.packageName) {
        mutableStateOf(appInfo.fakeBatteryEnabled)
    }
    var fakeBatteryLevel by remember(appInfo.packageName) {
        mutableFloatStateOf(appInfo.fakeBatteryLevel.coerceIn(10, 100).toFloat())
    }
    var anonymizeSensors by remember(appInfo.packageName) {
        mutableStateOf(appInfo.anonymizeSensors)
    }

    // Emergency Lock
    var deadmanSwitchEnabled by remember(appInfo.packageName) {
        mutableStateOf(appInfo.deadmanSwitchEnabled)
    }

    val saveConfiguration = {
        val effectiveEnabled = isSpoofEnabled || spoofModelEnabled || spoofIdsEnabled ||
                hideRootAndXposed || spoofGpuFingerprint || deadmanSwitchEnabled

        viewModel.saveAppIdentitySpoofConfig(
            appInfo = appInfo,
            enabled = effectiveEnabled,
            preset = if (spoofModelEnabled) selectedPreset else DeviceProfilePreset.REAL_HARDWARE,
            brand = if (spoofModelEnabled) brand else realHw.brand,
            model = if (spoofModelEnabled) model else realHw.model,
            device = if (spoofModelEnabled) device else realHw.device,
            androidId = if (spoofIdsEnabled) androidId else realHw.androidId,
            imei = if (spoofIdsEnabled) imei else "",
            advertisingId = if (spoofIdsEnabled) advertisingId else "",
            macAddress = if (spoofIdsEnabled) macAddress else "",
            carrierName = realHw.carrierName,
            simOperator = realHw.simOperator,
            serial = if (spoofIdsEnabled) serial else realHw.serial,
            hideRootAndXposed = hideRootAndXposed,
            hideAdbAndDevOptions = hideAdbAndDevOptions,
            hideVpnAndProxy = appInfo.hideVpnAndProxy,
            blockClipboardRead = blockClipboardRead,
            spoofLocationEnabled = appInfo.spoofLocationEnabled,
            spoofLatitude = appInfo.spoofLatitude,
            spoofLongitude = appInfo.spoofLongitude,
            hideMockLocation = appInfo.hideMockLocation,
            preventScreenshots = preventScreenshots,
            hideOtherApps = appInfo.hideOtherApps,
            disableLogcatLogging = appInfo.disableLogcatLogging,
            fakeBatteryEnabled = fakeBatteryEnabled,
            fakeBatteryLevel = fakeBatteryLevel.toInt(),
            knoxWarrantyBitSpoof = appInfo.knoxWarrantyBitSpoof,
            disableAllNetworking = appInfo.disableAllNetworking,
            spoofGpuFingerprint = spoofGpuFingerprint,
            spoofBrowserUserAgent = appInfo.spoofBrowserUserAgent,
            anonymizeSensors = anonymizeSensors,
            blockCellTowerTracking = appInfo.blockCellTowerTracking,
            autoSyncTimezone = appInfo.autoSyncTimezone,
            spoofManufacturer = if (spoofModelEnabled) manufacturer else realHw.manufacturer,
            spoofProduct = if (spoofModelEnabled) selectedPreset.product else realHw.product,
            spoofBoard = if (spoofModelEnabled) selectedPreset.board else realHw.board,
            spoofHardware = if (spoofModelEnabled) selectedPreset.board else realHw.hardware,
            spoofBootloader = realHw.bootloader,
            spoofFingerprint = if (spoofModelEnabled) selectedPreset.fingerprint else realHw.fingerprint,
            spoofGpuVendor = gpuVendor,
            spoofGpuRenderer = gpuRenderer,
            spoofCpuCores = realHw.cpuCores,
            spoofRamGb = realHw.ramGb,
            spoofScreenResolution = realHw.screenResolution,
            spoofScreenDpi = realHw.screenDpi,
            spoofTimezoneId = realHw.timezoneId,
            spoofLocaleTag = realHw.localeTag,
            customUserAgent = realHw.userAgent,
            spoofWebRtc = spoofWebRtc,
            spoofCanvasNoise = spoofCanvasNoise,
            spoofAudioContext = spoofCanvasNoise,
            spoofClientHints = false,
            spoofFontEnumeration = false,
            privacyProfileId = "",
            deadmanSwitchEnabled = deadmanSwitchEnabled,
            spoofDrmWidevine = false,
            sensorBiasNeutralizer = anonymizeSensors,
            spoofWifiBssid = false
        )
        onBack()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 16.dp)
            .testTag("configure_privacy_categorized_screen")
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // Top App Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(36.dp).testTag("privacy_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = scheme.onBackground,
                        modifier = Modifier.size(20.dp)
                    )
                }
                val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 84)
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = appInfo.appName,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appInfo.appName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = appInfo.packageName,
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        viewModel.removeAppIdentitySpoof(appInfo)
                        onBack()
                    },
                    modifier = Modifier.size(34.dp).testTag("btn_reset_real_hardware")
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = "Reset to Original",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = saveConfiguration,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    modifier = Modifier.height(36.dp).testTag("save_privacy_config_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Save",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Direct Native List of Features (No Cards)
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // SECTION 1: PHONE MODEL
            item {
                NativeSectionHeader(title = "PHONE MODEL")
            }
            item {
                NativeSwitchRow(
                    title = "Change Phone Model",
                    subtitle = if (spoofModelEnabled) "Active • Reporting as $brand $model" else "Disabled • Using real ${realHw.model}",
                    checked = spoofModelEnabled,
                    onCheckedChange = { spoofModelEnabled = it },
                    testTag = "switch_spoof_model"
                )
            }
            if (spoofModelEnabled) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            text = "PRESET MODELS",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DeviceProfilePreset.entries.filter { it != DeviceProfilePreset.REAL_HARDWARE }.forEach { preset ->
                                FilterChip(
                                    selected = selectedPreset == preset,
                                    onClick = {
                                        selectedPreset = preset
                                        brand = preset.brand
                                        manufacturer = preset.manufacturer
                                        model = preset.model
                                        device = preset.device
                                        gpuVendor = preset.glVendor
                                        gpuRenderer = preset.glRenderer
                                    },
                                    label = { Text(preset.label, fontSize = 11.sp, fontFamily = JakartaFontFamily) },
                                    shape = RoundedCornerShape(50),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = scheme.surfaceContainerHigh,
                                        selectedLabelColor = scheme.onSurface
                                    ),
                                    modifier = Modifier.height(30.dp)
                                )
                            }
                        }
                    }
                }
                item {
                    NativeInputField(label = "Brand", value = brand, onValueChange = { brand = it })
                }
                item {
                    NativeInputField(label = "Model", value = model, onValueChange = { model = it })
                }
                item {
                    NativeInputField(label = "Manufacturer", value = manufacturer, onValueChange = { manufacturer = it })
                }
                item {
                    NativeInputField(label = "Device Codename", value = device, onValueChange = { device = it })
                }
            }

            item {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(14.dp))
            }

            // SECTION 2: DEVICE IDENTIFIERS
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                ) {
                    NativeSectionHeader(title = "DEVICE IDENTIFIERS")
                    if (spoofIdsEnabled) {
                        OutlinedButton(
                            onClick = {
                                androidId = IsolationRuleManager.generateAndroidId()
                                imei = IsolationRuleManager.generateLuhnImei()
                                macAddress = IsolationRuleManager.generateMacAddress()
                                serial = IsolationRuleManager.generateSerial()
                                advertisingId = UUID.randomUUID().toString()
                            },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Casino,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Randomize All", fontSize = 11.sp, fontFamily = JakartaFontFamily)
                        }
                    }
                }
            }
            item {
                NativeSwitchRow(
                    title = "Change Device IDs",
                    subtitle = if (spoofIdsEnabled) "Active • Custom hardware serials & IDs" else "Disabled • Using real device IDs",
                    checked = spoofIdsEnabled,
                    onCheckedChange = { spoofIdsEnabled = it },
                    testTag = "switch_spoof_ids"
                )
            }
            if (spoofIdsEnabled) {
                item {
                    NativeIdentifierRow(
                        label = "Android ID",
                        value = androidId,
                        onRandomize = { androidId = IsolationRuleManager.generateAndroidId() },
                        onValueChange = { androidId = it }
                    )
                }
                item {
                    NativeIdentifierRow(
                        label = "IMEI",
                        value = imei,
                        onRandomize = { imei = IsolationRuleManager.generateLuhnImei() },
                        onValueChange = { imei = it }
                    )
                }
                item {
                    NativeIdentifierRow(
                        label = "MAC Address",
                        value = macAddress,
                        onRandomize = { macAddress = IsolationRuleManager.generateMacAddress() },
                        onValueChange = { macAddress = it }
                    )
                }
                item {
                    NativeIdentifierRow(
                        label = "Serial Number",
                        value = serial,
                        onRandomize = { serial = IsolationRuleManager.generateSerial() },
                        onValueChange = { serial = it }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(14.dp))
            }

            // SECTION 3: DISPLAY & BROWSER
            item {
                NativeSectionHeader(title = "SCREEN & BROWSER")
            }
            item {
                NativeSwitchRow(
                    title = "Fake Graphics Card (GPU)",
                    subtitle = "Report virtual GPU ($gpuRenderer)",
                    checked = spoofGpuFingerprint,
                    onCheckedChange = { spoofGpuFingerprint = it }
                )
            }
            item {
                NativeSwitchRow(
                    title = "Block WebRTC IP Leaks",
                    subtitle = "Stop web views from revealing real local IP",
                    checked = spoofWebRtc,
                    onCheckedChange = { spoofWebRtc = it }
                )
            }
            item {
                NativeSwitchRow(
                    title = "Canvas & Audio Noise",
                    subtitle = "Slightly alter fingerprint canvas renders",
                    checked = spoofCanvasNoise,
                    onCheckedChange = { spoofCanvasNoise = it }
                )
            }

            item {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(14.dp))
            }

            // SECTION 4: APP SHIELDS
            item {
                NativeSectionHeader(title = "APP SHIELDS")
            }
            item {
                NativeSwitchRow(
                    title = "Hide Root & LSPosed",
                    subtitle = "Cloak su binary, Magisk & module hooks",
                    checked = hideRootAndXposed,
                    onCheckedChange = { hideRootAndXposed = it }
                )
            }
            item {
                NativeSwitchRow(
                    title = "Hide Developer Options & ADB",
                    subtitle = "App detects developer mode as disabled",
                    checked = hideAdbAndDevOptions,
                    onCheckedChange = { hideAdbAndDevOptions = it }
                )
            }
            item {
                NativeSwitchRow(
                    title = "Block Clipboard Reading",
                    subtitle = "Block app from reading clipboard content",
                    checked = blockClipboardRead,
                    onCheckedChange = { blockClipboardRead = it }
                )
            }
            item {
                NativeSwitchRow(
                    title = "Prevent Screenshots",
                    subtitle = "Block screenshot captures inside this app",
                    checked = preventScreenshots,
                    onCheckedChange = { preventScreenshots = it }
                )
            }
            item {
                NativeSwitchRow(
                    title = "Fake Battery Status",
                    subtitle = "Report ${fakeBatteryLevel.toInt()}% battery level",
                    checked = fakeBatteryEnabled,
                    onCheckedChange = { fakeBatteryEnabled = it }
                )
            }
            if (fakeBatteryEnabled) {
                item {
                    Slider(
                        value = fakeBatteryLevel,
                        onValueChange = { fakeBatteryLevel = it },
                        valueRange = 10f..100f,
                        steps = 18,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(14.dp))
            }

            // SECTION 5: EMERGENCY LOCK
            item {
                NativeSectionHeader(title = "EMERGENCY PROTECTION")
            }
            item {
                NativeSwitchRow(
                    title = "Emergency Memory Wipe",
                    subtitle = "Auto-clear virtual data if unauthorized probe detected",
                    checked = deadmanSwitchEnabled,
                    onCheckedChange = { deadmanSwitchEnabled = it }
                )
            }
        }
    }
}

@Composable
private fun NativeSectionHeader(title: String) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = title,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = scheme.onSurfaceVariant,
        fontFamily = JakartaFontFamily
    )
}

@Composable
private fun NativeSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String = ""
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = JakartaFontFamily,
                color = scheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = scheme.onSurfaceVariant,
                fontFamily = JakartaFontFamily
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
private fun NativeInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurfaceVariant,
            fontFamily = JakartaFontFamily,
            modifier = Modifier.width(120.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 13.5.sp,
                color = scheme.onSurface,
                fontFamily = JakartaFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            cursorBrush = SolidColor(scheme.onSurface),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun NativeIdentifierRow(
    label: String,
    value: String,
    onRandomize: () -> Unit,
    onValueChange: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurfaceVariant,
                fontFamily = JakartaFontFamily
            )
            Spacer(modifier = Modifier.height(2.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onSurface
                ),
                cursorBrush = SolidColor(scheme.onSurface),
                modifier = Modifier.fillMaxWidth()
            )
        }
        IconButton(
            onClick = onRandomize,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Randomize $label",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
