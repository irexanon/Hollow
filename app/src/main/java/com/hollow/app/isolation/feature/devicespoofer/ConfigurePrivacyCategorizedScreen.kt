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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.model.DeviceProfilePreset
import com.hollow.app.isolation.model.IsolationRuleManager
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.components.GroupedList
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import java.util.UUID

/**
 * M3E Privacy configuration screen.
 * Displays privacy features grouped into compact M3E stacks with pure M3 typography.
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

    // Independent Toggles: Phone Model, Device IDs & Network Spoof
    var spoofModelEnabled by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.isIdentitySpoofed && appInfo.spoofModel.isNotBlank())
    }
    var spoofIdsEnabled by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.isIdentitySpoofed && (appInfo.spoofAndroidId.isNotBlank() || appInfo.spoofImei.isNotBlank()))
    }
    var spoofNetworkEnabled by remember(appInfo.instanceKey) {
        mutableStateOf(
            appInfo.isIdentitySpoofed && (
                appInfo.spoofNetworkType != "REAL" ||
                appInfo.spoofWifiSsid.isNotBlank() ||
                appInfo.spoofWifiBssidValue.isNotBlank() ||
                appInfo.blockCellTowerTracking ||
                appInfo.spoofCarrierName.isNotBlank()
            )
        )
    }

    // Hardware Model Preset & Properties
    var selectedPreset by remember(appInfo.instanceKey) {
        mutableStateOf(
            if (appInfo.deviceProfilePreset == DeviceProfilePreset.REAL_HARDWARE)
                DeviceProfilePreset.PIXEL_9_PRO
            else appInfo.deviceProfilePreset
        )
    }
    var brand by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofBrand.ifBlank { selectedPreset.brand })
    }
    var manufacturer by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofManufacturer.ifBlank { selectedPreset.manufacturer })
    }
    var model by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofModel.ifBlank { selectedPreset.model })
    }
    var device by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofDevice.ifBlank { selectedPreset.device })
    }

    // Device Identifiers
    var androidId by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofAndroidId.ifBlank { IsolationRuleManager.generateAndroidId() })
    }
    var imei by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofImei.ifBlank { IsolationRuleManager.generateLuhnImei() })
    }
    var macAddress by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofMacAddress.ifBlank { IsolationRuleManager.generateMacAddress() })
    }
    var serial by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofSerial.ifBlank { IsolationRuleManager.generateSerial() })
    }
    var advertisingId by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofAdvertisingId.ifBlank { UUID.randomUUID().toString() })
    }

    // Display & Browser Fingerprint
    var spoofGpuFingerprint by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofGpuFingerprint)
    }
    var gpuVendor by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofGpuVendor.ifBlank { selectedPreset.glVendor })
    }
    var gpuRenderer by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofGpuRenderer.ifBlank { selectedPreset.glRenderer })
    }
    var spoofCanvasNoise by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofCanvasNoise)
    }
    var spoofWebRtc by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofWebRtc)
    }

    // App Shields
    var hideRootAndXposed by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.hideRootAndXposed)
    }
    var hideAdbAndDevOptions by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.hideAdbAndDevOptions)
    }
    var blockClipboardRead by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.blockClipboardRead)
    }
    var preventScreenshots by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.preventScreenshots)
    }
    var fakeBatteryEnabled by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.fakeBatteryEnabled)
    }
    var fakeBatteryLevel by remember(appInfo.instanceKey) {
        mutableFloatStateOf(appInfo.fakeBatteryLevel.coerceIn(10, 100).toFloat())
    }
    var anonymizeSensors by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.anonymizeSensors)
    }

    // Network & Wi-Fi Spoofing Suite
    var spoofNetworkType by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofNetworkType.ifBlank { "REAL" })
    }
    var spoofWifiSsid by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofWifiSsid)
    }
    var spoofWifiBssidValue by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofWifiBssidValue)
    }
    var spoofWifiRssi by remember(appInfo.instanceKey) {
        mutableFloatStateOf(appInfo.spoofWifiRssi.toFloat().coerceIn(-90f, -35f))
    }
    var spoofWifiLinkSpeed by remember(appInfo.instanceKey) {
        mutableStateOf(if (appInfo.spoofWifiLinkSpeed > 0) appInfo.spoofWifiLinkSpeed else 866)
    }
    var carrierName by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofCarrierName.ifBlank { realHw.carrierName.ifBlank { "T-Mobile" } })
    }
    var simOperator by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofSimOperator.ifBlank { realHw.simOperator.ifBlank { "310260" } })
    }
    var countryIso by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.spoofNetworkCountryIso.ifBlank { "us" })
    }
    var blockCellTowerTracking by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.blockCellTowerTracking)
    }
    var hideVpnAndProxy by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.hideVpnAndProxy)
    }

    // Emergency Lock
    var deadmanSwitchEnabled by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.deadmanSwitchEnabled)
    }
    var hideCloneEnvironment by remember(appInfo.instanceKey) {
        mutableStateOf(appInfo.hideCloneEnvironment)
    }

    val saveConfiguration = {
        val effectiveEnabled = spoofModelEnabled || spoofIdsEnabled ||
                spoofNetworkEnabled || spoofGpuFingerprint ||
                spoofWebRtc || spoofCanvasNoise || blockClipboardRead ||
                preventScreenshots || fakeBatteryEnabled || anonymizeSensors ||
                hideCloneEnvironment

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
            carrierName = if (spoofNetworkEnabled) carrierName.trim() else "",
            simOperator = if (spoofNetworkEnabled) simOperator.trim() else "",
            serial = if (spoofIdsEnabled) serial else realHw.serial,
            hideRootAndXposed = hideRootAndXposed,
            hideAdbAndDevOptions = hideAdbAndDevOptions,
            hideVpnAndProxy = hideVpnAndProxy,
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
            blockCellTowerTracking = if (spoofNetworkEnabled) blockCellTowerTracking else false,
            autoSyncTimezone = appInfo.autoSyncTimezone,
            spoofManufacturer = if (spoofModelEnabled) manufacturer else realHw.manufacturer,
            spoofProduct = if (spoofModelEnabled) selectedPreset.product else realHw.product,
            spoofBoard = if (spoofModelEnabled) selectedPreset.board else realHw.board,
            spoofHardware = if (spoofModelEnabled) selectedPreset.board else realHw.hardware,
            spoofBootloader = appInfo.spoofBootloader,
            spoofFingerprint = if (spoofModelEnabled) selectedPreset.fingerprint else realHw.fingerprint,
            spoofGpuVendor = gpuVendor,
            spoofGpuRenderer = gpuRenderer,
            spoofCpuCores = appInfo.spoofCpuCores,
            spoofRamGb = appInfo.spoofRamGb,
            spoofScreenResolution = appInfo.spoofScreenResolution,
            spoofScreenDpi = appInfo.spoofScreenDpi,
            spoofTimezoneId = appInfo.spoofTimezoneId,
            spoofLocaleTag = appInfo.spoofLocaleTag,
            customUserAgent = appInfo.customUserAgent,
            spoofWebRtc = spoofWebRtc,
            spoofCanvasNoise = spoofCanvasNoise,
            spoofAudioContext = spoofCanvasNoise,
            spoofClientHints = appInfo.spoofClientHints,
            spoofFontEnumeration = appInfo.spoofFontEnumeration,
            privacyProfileId = appInfo.privacyProfileId,
            deadmanSwitchEnabled = deadmanSwitchEnabled,
            spoofDrmWidevine = appInfo.spoofDrmWidevine,
            sensorBiasNeutralizer = anonymizeSensors,
            spoofWifiBssid = spoofNetworkEnabled,
            spoofNetworkType = if (spoofNetworkEnabled) spoofNetworkType else "REAL",
            spoofWifiSsid = if (spoofNetworkEnabled) spoofWifiSsid.trim() else "",
            spoofWifiBssidValue = if (spoofNetworkEnabled) spoofWifiBssidValue.trim() else "",
            spoofWifiRssi = spoofWifiRssi.toInt(),
            spoofWifiLinkSpeed = spoofWifiLinkSpeed,
            spoofNetworkCountryIso = if (spoofNetworkEnabled) countryIso.trim() else "us",
            spoofNetworkOperatorNumeric = if (spoofNetworkEnabled) simOperator.trim() else "",
            hideCloneEnvironment = hideCloneEnvironment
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

        // Compact Top App Header (unified 48dp touch target + Play Store proportions)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onBack() }
                        .testTag("privacy_back_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(scheme.surface)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 84, appInfo.userId)
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = appInfo.appName,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appInfo.appName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val profileSuffix = when {
                        appInfo.isClonedApp -> " • Cloned (User ${appInfo.userId})"
                        appInfo.isWorkProfileApp -> " • Work (User ${appInfo.userId})"
                        else -> ""
                    }
                    Text(
                        text = "${appInfo.packageName}$profileSuffix",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        viewModel.removeAppIdentitySpoof(appInfo)
                        onBack()
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("btn_reset_real_hardware")
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = "Reset to Original",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(2.dp))
                Button(
                    onClick = saveConfiguration,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("save_privacy_config_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Save",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            // SECTION 1: IDENTITY & HARDWARE
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NativeSectionHeader(title = "IDENTITY & HARDWARE")
                    GroupedList {
                        add {
                            NativeSwitchRow(
                                title = "Change Phone Model",
                                subtitle = if (spoofModelEnabled) "Active • Reporting as $brand $model" else "Disabled • Using real ${realHw.model}",
                                checked = spoofModelEnabled,
                                onCheckedChange = { spoofModelEnabled = it },
                                testTag = "switch_spoof_model",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        if (spoofModelEnabled) {
                            add {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Preset models",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = scheme.onSurfaceVariant,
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
                                                label = {
                                                    Text(
                                                        text = preset.label,
                                                        style = MaterialTheme.typography.labelMedium
                                                    )
                                                },
                                                shape = RoundedCornerShape(50),
                                                border = null,
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = scheme.primary,
                                                    selectedLabelColor = scheme.onPrimary,
                                                    containerColor = scheme.surfaceContainerHigh,
                                                    labelColor = scheme.onSurfaceVariant
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            add {
                                NativeInputField(label = "Brand", value = brand, onValueChange = { brand = it })
                            }
                            add {
                                NativeInputField(label = "Model", value = model, onValueChange = { model = it })
                            }
                            add {
                                NativeInputField(label = "Manufacturer", value = manufacturer, onValueChange = { manufacturer = it })
                            }
                            add {
                                NativeInputField(label = "Device Codename", value = device, onValueChange = { device = it })
                            }
                        }
                    }
                }
            }

            // SECTION 2: DEVICE IDENTIFIERS
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NativeSectionHeader(title = "DEVICE IDENTIFIERS")
                        if (spoofIdsEnabled) {
                            FilledTonalButton(
                                onClick = {
                                    androidId = IsolationRuleManager.generateAndroidId()
                                    imei = IsolationRuleManager.generateLuhnImei()
                                    macAddress = IsolationRuleManager.generateMacAddress()
                                    serial = IsolationRuleManager.generateSerial()
                                    advertisingId = UUID.randomUUID().toString()
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = scheme.surfaceContainerHigh,
                                    contentColor = scheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Casino,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Randomize All", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    GroupedList {
                        add {
                            NativeSwitchRow(
                                title = "Change Device IDs",
                                subtitle = if (spoofIdsEnabled) "Active • Custom hardware serials & IDs" else "Disabled • Using real device IDs",
                                checked = spoofIdsEnabled,
                                onCheckedChange = { spoofIdsEnabled = it },
                                testTag = "switch_spoof_ids",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        if (spoofIdsEnabled) {
                            add {
                                NativeIdentifierRow(
                                    label = "Android ID",
                                    value = androidId,
                                    onRandomize = { androidId = IsolationRuleManager.generateAndroidId() },
                                    onValueChange = { androidId = it }
                                )
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "IMEI",
                                    value = imei,
                                    onRandomize = { imei = IsolationRuleManager.generateLuhnImei() },
                                    onValueChange = { imei = it }
                                )
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "MAC Address",
                                    value = macAddress,
                                    onRandomize = { macAddress = IsolationRuleManager.generateMacAddress() },
                                    onValueChange = { macAddress = it }
                                )
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "Serial Number",
                                    value = serial,
                                    onRandomize = { serial = IsolationRuleManager.generateSerial() },
                                    onValueChange = { serial = it }
                                )
                            }
                        }
                    }
                }
            }

            // SECTION 3: NETWORK & WI-FI
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        NativeSectionHeader(title = "NETWORK & WI-FI")
                        if (spoofNetworkEnabled) {
                            FilledTonalButton(
                                onClick = {
                                    val names = listOf("Office_5G", "Home_Fiber_WiFi6", "Starbucks_Guest", "Galaxy_Ultra_AP", "Spectrum_5G")
                                    spoofWifiSsid = names.random()
                                    spoofWifiBssidValue = IsolationRuleManager.generateMacAddress()
                                    val (rndCarrier, rndOp) = IsolationRuleManager.generateRandomCarrier()
                                    carrierName = rndCarrier
                                    simOperator = rndOp
                                    val countries = listOf("us", "gb", "de", "ca", "fr", "au", "pk")
                                    countryIso = countries.random()
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = scheme.surfaceContainerHigh,
                                    contentColor = scheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Casino,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Randomize All", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    GroupedList {
                        add {
                            NativeSwitchRow(
                                title = "Spoof Network & Wi-Fi",
                                subtitle = if (spoofNetworkEnabled) "Active • Custom network type, Wi-Fi SSID/BSSID & Carrier" else "Disabled • Using real network & carrier info",
                                checked = spoofNetworkEnabled,
                                onCheckedChange = { enabled ->
                                    spoofNetworkEnabled = enabled
                                    if (enabled && spoofWifiSsid.isBlank()) {
                                        spoofWifiSsid = "Home_Fiber_WiFi6"
                                        spoofWifiBssidValue = IsolationRuleManager.generateMacAddress()
                                        if (spoofNetworkType == "REAL") spoofNetworkType = "5G_MOBILE"
                                    }
                                },
                                testTag = "switch_spoof_network",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        if (spoofNetworkEnabled) {
                            add {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Forced network connection",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = scheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val networkTypes = listOf(
                                            "REAL" to "Auto / Real",
                                            "5G_MOBILE" to "5G NR Mobile",
                                            "4G_LTE" to "4G LTE",
                                            "WIFI" to "Wi-Fi 6",
                                            "ETHERNET" to "Ethernet"
                                        )
                                        networkTypes.forEach { (typeKey, label) ->
                                            val isSelected = spoofNetworkType == typeKey
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { spoofNetworkType = typeKey },
                                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                                shape = RoundedCornerShape(50),
                                                border = null,
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = scheme.primary,
                                                    selectedLabelColor = scheme.onPrimary,
                                                    containerColor = scheme.surfaceContainerHigh,
                                                    labelColor = scheme.onSurfaceVariant
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "Wi-Fi SSID (Network Name)",
                                    value = spoofWifiSsid,
                                    onRandomize = {
                                        val names = listOf("Office_5G", "Home_Fiber_WiFi6", "Starbucks_Guest", "Galaxy_Ultra_AP", "Spectrum_5G")
                                        spoofWifiSsid = names.random()
                                    },
                                    onValueChange = { spoofWifiSsid = it }
                                )
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "Router BSSID (MAC)",
                                    value = spoofWifiBssidValue,
                                    onRandomize = { spoofWifiBssidValue = IsolationRuleManager.generateMacAddress() },
                                    onValueChange = { spoofWifiBssidValue = it }
                                )
                            }
                            add {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Wi-Fi Signal Strength (RSSI)",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = scheme.onSurfaceVariant
                                        )
                                        val signalQuality = if (spoofWifiRssi > -55f) "Excellent" else if (spoofWifiRssi > -70f) "Good" else "Weak"
                                        Text(
                                            text = "${spoofWifiRssi.toInt()} dBm • $signalQuality",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = scheme.primary
                                        )
                                    }
                                    Slider(
                                        value = spoofWifiRssi,
                                        onValueChange = { spoofWifiRssi = it },
                                        valueRange = -90f..-35f,
                                        steps = 54,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            add {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Wi-Fi link speed",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = scheme.onSurfaceVariant,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val linkSpeeds = listOf(
                                            433 to "433 Mbps",
                                            866 to "866 Mbps (AC)",
                                            1200 to "1.2 Gbps (AX)",
                                            2400 to "2.4 Gbps (Wi-Fi 7)"
                                        )
                                        linkSpeeds.forEach { (speedValue, label) ->
                                            val isSelected = spoofWifiLinkSpeed == speedValue
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { spoofWifiLinkSpeed = speedValue },
                                                label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                                                shape = RoundedCornerShape(50),
                                                border = null,
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = scheme.primary,
                                                    selectedLabelColor = scheme.onPrimary,
                                                    containerColor = scheme.surfaceContainerHigh,
                                                    labelColor = scheme.onSurfaceVariant
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "Carrier Name",
                                    value = carrierName,
                                    onRandomize = {
                                        val carriers = listOf("T-Mobile", "Verizon", "AT&T", "Vodafone", "EE UK", "Jio 5G", "Orange")
                                        carrierName = carriers.random()
                                    },
                                    onValueChange = { carrierName = it }
                                )
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "Operator Numeric (MCC+MNC)",
                                    value = simOperator,
                                    onRandomize = {
                                        val operators = listOf("310260", "310410", "311480", "23415", "20801", "40445")
                                        simOperator = operators.random()
                                    },
                                    onValueChange = { simOperator = it }
                                )
                            }
                            add {
                                NativeIdentifierRow(
                                    label = "Network Country ISO",
                                    value = countryIso,
                                    onRandomize = {
                                        val countries = listOf("us", "gb", "de", "ca", "fr", "au", "pk")
                                        countryIso = countries.random()
                                    },
                                    onValueChange = { countryIso = it }
                                )
                            }
                            add {
                                NativeSwitchRow(
                                    title = "Block Cell Tower Geolocation",
                                    subtitle = "Return blank cell info & location to prevent triangulation",
                                    checked = blockCellTowerTracking,
                                    onCheckedChange = { blockCellTowerTracking = it },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                            add {
                                NativeSwitchRow(
                                    title = "Anti-VPN Cloak (Mask VPN)",
                                    subtitle = "Hide VPN transport & report connection as direct Wi-Fi/Cellular",
                                    checked = hideVpnAndProxy,
                                    onCheckedChange = { hideVpnAndProxy = it },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // SECTION 4: SCREEN & BROWSER
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NativeSectionHeader(title = "SCREEN & BROWSER")
                    GroupedList {
                        add {
                            NativeSwitchRow(
                                title = "Fake Graphics Card (GPU)",
                                subtitle = "Report virtual GPU ($gpuRenderer)",
                                checked = spoofGpuFingerprint,
                                onCheckedChange = { spoofGpuFingerprint = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        add {
                            NativeSwitchRow(
                                title = "Block WebRTC IP Leaks",
                                subtitle = "Stop web views from revealing real local IP",
                                checked = spoofWebRtc,
                                onCheckedChange = { spoofWebRtc = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        add {
                            NativeSwitchRow(
                                title = "Canvas & Audio Noise",
                                subtitle = "Slightly alter fingerprint canvas renders",
                                checked = spoofCanvasNoise,
                                onCheckedChange = { spoofCanvasNoise = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            // SECTION 5: APP SHIELDS
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NativeSectionHeader(title = "APP SHIELDS")
                    GroupedList {
                        add {
                            NativeSwitchRow(
                                title = "Hide Root & LSPosed",
                                subtitle = "Cloak su binary, Magisk & module hooks",
                                checked = hideRootAndXposed,
                                onCheckedChange = { hideRootAndXposed = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        add(visible = appInfo.userId > 0) {
                            NativeSwitchRow(
                                title = "Hide Work / Clone Environment",
                                subtitle = "Spoof UserHandle.myUserId() as User 0 & mask Managed/Clone profile APIs",
                                checked = hideCloneEnvironment,
                                onCheckedChange = { hideCloneEnvironment = it },
                                testTag = "switch_hide_clone_env",
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        add {
                            NativeSwitchRow(
                                title = "Hide Developer Options & ADB",
                                subtitle = "App detects developer mode as disabled",
                                checked = hideAdbAndDevOptions,
                                onCheckedChange = { hideAdbAndDevOptions = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        add {
                            NativeSwitchRow(
                                title = "Block Clipboard Reading",
                                subtitle = "Block app from reading clipboard content",
                                checked = blockClipboardRead,
                                onCheckedChange = { blockClipboardRead = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        add {
                            NativeSwitchRow(
                                title = "Prevent Screenshots",
                                subtitle = "Block screenshot captures inside this app",
                                checked = preventScreenshots,
                                onCheckedChange = { preventScreenshots = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                        add {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                NativeSwitchRow(
                                    title = "Fake Battery Status",
                                    subtitle = "Report ${fakeBatteryLevel.toInt()}% battery level",
                                    checked = fakeBatteryEnabled,
                                    onCheckedChange = { fakeBatteryEnabled = it },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                                if (fakeBatteryEnabled) {
                                    Slider(
                                        value = fakeBatteryLevel,
                                        onValueChange = { fakeBatteryLevel = it },
                                        valueRange = 10f..100f,
                                        steps = 18,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // SECTION 6: EMERGENCY PROTECTION
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NativeSectionHeader(title = "EMERGENCY PROTECTION")
                    GroupedList {
                        add {
                            NativeSwitchRow(
                                title = "Emergency Memory Wipe",
                                subtitle = "Auto-clear virtual data if unauthorized probe detected",
                                checked = deadmanSwitchEnabled,
                                onCheckedChange = { deadmanSwitchEnabled = it },
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NativeSectionHeader(title: String) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = scheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
internal fun NativeSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String = "",
    modifier: Modifier = Modifier.padding(vertical = 10.dp)
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .then(modifier)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = scheme.onSurface
            )
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                uncheckedThumbColor = scheme.onSurfaceVariant,
                uncheckedTrackColor = scheme.surfaceContainerHigh,
                uncheckedBorderColor = Color.Transparent
            ),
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
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = scheme.onSurfaceVariant,
            modifier = Modifier.width(116.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = scheme.onSurface,
                fontWeight = FontWeight.SemiBold
            ),
            cursorBrush = SolidColor(scheme.onSurface),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun NativeIdentifierRow(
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
            .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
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
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Randomize $label",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
