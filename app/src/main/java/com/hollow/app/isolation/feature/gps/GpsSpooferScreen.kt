package com.hollow.app.isolation.feature.gps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.JakartaFontFamily

@Composable
fun GpsSpooferScreen(
    viewModel: GpsSpooferViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val allApps by viewModel.allInstalledApps.collectAsState()
    val spoofedCount by viewModel.locationSpoofedCount.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var showAllAppsMode by remember { mutableStateOf(false) }
    var editingApp by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var showQuickTeleportDialog by remember { mutableStateOf(false) }

    BackHandler {
        when {
            editingApp != null -> editingApp = null
            showAllAppsMode -> {
                showAllAppsMode = false
                searchQuery = ""
            }
            else -> onBack()
        }
    }

    val activeGpsApps = remember(allApps) {
        allApps.filter { it.spoofLocationEnabled }
    }

    val displayedApps = remember(allApps, activeGpsApps, showAllAppsMode, searchQuery) {
        val base = if (showAllAppsMode) allApps else activeGpsApps
        if (searchQuery.isBlank()) {
            base
        } else {
            base.filter {
                it.appName.contains(searchQuery, ignoreCase = true) ||
                        it.packageName.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 16.dp)
            .testTag("gps_spoofer_screen")
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // Top Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = {
                        if (showAllAppsMode) {
                            showAllAppsMode = false
                            searchQuery = ""
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("gps_spoofer_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = scheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (showAllAppsMode) "Select Apps" else "Virtual GPS",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = if (showAllAppsMode) {
                            "Tap any app to set custom GPS coordinates & timezone"
                        } else {
                            "$spoofedCount app${if (spoofedCount == 1) "" else "s"} teleported"
                        },
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (!showAllAppsMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { showQuickTeleportDialog = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp).testTag("btn_teleport_all")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = "Global Teleport",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Global", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Button(
                        onClick = { showAllAppsMode = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp).testTag("btn_add_gps_app")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Apps",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Search bar
        Card(
            colors = CardDefaults.cardColors(containerColor = scheme.surface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = scheme.onSurface,
                        fontSize = 14.sp,
                        fontFamily = JakartaFontFamily
                    ),
                    cursorBrush = SolidColor(scheme.primary),
                    modifier = Modifier.weight(1f).testTag("gps_search_input"),
                    decorationBox = { innerTextField ->
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = if (showAllAppsMode) "Search all apps..." else "Search teleported apps...",
                                color = scheme.onSurfaceVariant.copy(alpha = 0.6f),
                                fontSize = 14.sp,
                                fontFamily = JakartaFontFamily
                            )
                        }
                        innerTextField()
                    }
                )
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (displayedApps.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHighest)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GpsFixed,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = if (showAllAppsMode) "No apps match your search" else "No Teleported Apps",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = if (showAllAppsMode) {
                            "Try a different search term"
                        } else {
                            "Tap 'Add' to choose apps and spoof their physical location & timezone"
                        },
                        fontSize = 13.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                    if (!showAllAppsMode) {
                        Button(
                            onClick = { showAllAppsMode = true },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add App to GPS Spoofer", fontFamily = JakartaFontFamily)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(displayedApps, key = { it.packageName }) { appInfo ->
                    GpsAppItemRow(
                        appInfo = appInfo,
                        onToggle = { enabled -> viewModel.toggleAppGps(appInfo, enabled) },
                        onConfigure = { editingApp = appInfo }
                    )
                }
            }
        }
    }

    // Modal Sheet or Dialog for Editing App GPS
    editingApp?.let { target ->
        EditAppGpsDialog(
            appInfo = target,
            onDismiss = { editingApp = null },
            onSave = { lat, lng, hideMock, autoTz, tz, locale ->
                viewModel.saveAppGpsConfig(
                    appInfo = target,
                    enabled = true,
                    latitude = lat,
                    longitude = lng,
                    hideMockLocation = hideMock,
                    autoSyncTimezone = autoTz,
                    timezoneId = tz,
                    localeTag = locale
                )
                editingApp = null
            }
        )
    }

    if (showQuickTeleportDialog) {
        QuickTeleportGlobalDialog(
            onDismiss = { showQuickTeleportDialog = false },
            onApply = { city ->
                viewModel.setAllAppsGps(true, city)
                showQuickTeleportDialog = false
            },
            onDisableAll = {
                viewModel.setAllAppsGps(false)
                showQuickTeleportDialog = false
            }
        )
    }
}

@Composable
private fun GpsAppItemRow(
    appInfo: InstalledAppInfo,
    onToggle: (Boolean) -> Unit,
    onConfigure: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onConfigure() }
            .testTag("gps_app_item_${appInfo.packageName}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 84)
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = appInfo.appName,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceContainerHighest)
                ) {
                    Icon(
                        imageVector = Icons.Default.GpsFixed,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = appInfo.appName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(2.dp))
                if (appInfo.spoofLocationEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = Color(0xFF06B6D4),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${appInfo.spoofLatitude}, ${appInfo.spoofLongitude}",
                            fontSize = 11.sp,
                            color = Color(0xFF06B6D4),
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    if (appInfo.spoofTimezoneId.isNotBlank()) {
                        Text(
                            text = "TZ: ${appInfo.spoofTimezoneId}",
                            fontSize = 11.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = JakartaFontFamily
                        )
                    }
                } else {
                    Text(
                        text = "Real GPS Location • Tap to teleport",
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onConfigure,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Configure GPS",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            Switch(
                checked = appInfo.spoofLocationEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = Color(0xFF06B6D4)
                ),
                modifier = Modifier.testTag("switch_gps_${appInfo.packageName}")
            )
        }
    }
}

@Composable
private fun EditAppGpsDialog(
    appInfo: InstalledAppInfo,
    onDismiss: () -> Unit,
    onSave: (lat: Double, lng: Double, hideMock: Boolean, autoTz: Boolean, tz: String, locale: String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var latitudeText by remember { mutableStateOf(appInfo.spoofLatitude.toString()) }
    var longitudeText by remember { mutableStateOf(appInfo.spoofLongitude.toString()) }
    var hideMockLocation by remember { mutableStateOf(appInfo.hideMockLocation) }
    var autoSyncTimezone by remember { mutableStateOf(appInfo.autoSyncTimezone) }
    var timezoneId by remember { mutableStateOf(appInfo.spoofTimezoneId.ifBlank { "America/New_York" }) }
    var localeTag by remember { mutableStateOf(appInfo.spoofLocaleTag.ifBlank { "en-US" }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.GpsFixed,
                    contentDescription = null,
                    tint = Color(0xFF06B6D4),
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Teleport ${appInfo.appName}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = JakartaFontFamily
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "QUICK CITY TELEPORT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CITY_PRESETS.forEach { city ->
                        val isSelected = latitudeText == city.lat.toString() && longitudeText == city.lng.toString()
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                latitudeText = city.lat.toString()
                                longitudeText = city.lng.toString()
                                timezoneId = city.tz
                                localeTag = city.locale
                            },
                            label = {
                                Text(
                                    text = "[${city.code}] ${city.label}",
                                    fontSize = 11.sp,
                                    fontFamily = JakartaFontFamily
                                )
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.height(30.dp)
                        )
                    }
                }

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                // Latitude
                GpsInputField(label = "Latitude", value = latitudeText, onValueChange = { latitudeText = it })
                GpsInputField(label = "Longitude", value = longitudeText, onValueChange = { longitudeText = it })
                GpsInputField(label = "IANA Timezone", value = timezoneId, onValueChange = { timezoneId = it })
                GpsInputField(label = "Locale Tag", value = localeTag, onValueChange = { localeTag = it })

                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().clickable { hideMockLocation = !hideMockLocation }
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Hide Mock Location Flag", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = JakartaFontFamily)
                        Text("Location.isFromMockProvider() returns false", fontSize = 11.sp, color = scheme.onSurfaceVariant, fontFamily = JakartaFontFamily)
                    }
                    Switch(checked = hideMockLocation, onCheckedChange = { hideMockLocation = it })
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().clickable { autoSyncTimezone = !autoSyncTimezone }
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Sync Timezone & Locale", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, fontFamily = JakartaFontFamily)
                        Text("Override TimeZone.getDefault() to match coordinates", fontSize = 11.sp, color = scheme.onSurfaceVariant, fontFamily = JakartaFontFamily)
                    }
                    Switch(checked = autoSyncTimezone, onCheckedChange = { autoSyncTimezone = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val lat = latitudeText.toDoubleOrNull() ?: 40.7128
                    val lng = longitudeText.toDoubleOrNull() ?: -74.0060
                    onSave(lat, lng, hideMockLocation, autoSyncTimezone, timezoneId, localeTag)
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("btn_save_gps_dialog")
            ) {
                Text("Apply Coordinates", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", fontFamily = JakartaFontFamily)
            }
        }
    )
}

@Composable
private fun GpsInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = scheme.onSurfaceVariant,
            fontFamily = JakartaFontFamily
        )
        Box(
            modifier = Modifier
                .width(180.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.surfaceContainerHighest)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = scheme.onSurface,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                ),
                cursorBrush = SolidColor(scheme.primary)
            )
        }
    }
}

@Composable
private fun QuickTeleportGlobalDialog(
    onDismiss: () -> Unit,
    onApply: (CityLocationPreset) -> Unit,
    onDisableAll: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var selectedCity by remember { mutableStateOf(CITY_PRESETS.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Global GPS Teleport", fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Apply coordinates and timezone to all installed apps simultaneously:",
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(4.dp))
                CITY_PRESETS.forEach { city ->
                    val isSelected = selectedCity.label == city.label
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) scheme.primaryContainer.copy(alpha = 0.5f) else scheme.surface
                        ),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isSelected) scheme.primary else scheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedCity = city }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "[${city.code}] ${city.label}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                modifier = Modifier.weight(1f),
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = "${city.lat}, ${city.lng}",
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(selectedCity) },
                shape = RoundedCornerShape(50)
            ) {
                Text("Teleport All Apps", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDisableAll) {
                Text("Restore All to Real GPS", fontFamily = JakartaFontFamily, color = scheme.error)
            }
        }
    )
}
