package com.hollow.app.isolation.feature.gps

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.components.HollowScreenHeader
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusErrorContainer
import com.hollow.app.ui.theme.StatusErrorRed
import com.hollow.app.ui.theme.groupedRowShape

private fun countryCodeToFlagEmoji(countryCode: String): String {
    if (countryCode.length != 2) return "📍"
    val firstChar = Character.codePointAt(countryCode.uppercase(), 0) - 0x41 + 0x1F1E6
    val secondChar = Character.codePointAt(countryCode.uppercase(), 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(firstChar)) + String(Character.toChars(secondChar))
}

@Composable
fun GpsSpooferScreen(
    viewModel: GpsSpooferViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val allApps by viewModel.allInstalledApps.collectAsState()
    val spoofedCount by viewModel.locationSpoofedCount.collectAsState()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showAllAppsMode by rememberSaveable { mutableStateOf(false) }
    var editingAppKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showQuickTeleportDialog by rememberSaveable { mutableStateOf(false) }

    val editingApp = remember(allApps, editingAppKey) {
        editingAppKey?.let { key -> allApps.firstOrNull { it.instanceKey == key } }
    }

    BackHandler {
        when {
            editingAppKey != null -> editingAppKey = null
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

        HollowScreenHeader(
            title = if (showAllAppsMode) "Select Apps" else "Virtual GPS",
            subtitle = if (showAllAppsMode) {
                "Tap any app to set custom GPS coordinates & timezone"
            } else {
                "$spoofedCount app${if (spoofedCount == 1) "" else "s"} teleported"
            },
            onBack = {
                if (showAllAppsMode) {
                    showAllAppsMode = false
                    searchQuery = ""
                } else {
                    onBack()
                }
            },
            backTestTag = "gps_spoofer_back_button",
            actions = {
                if (!showAllAppsMode) {
                    FilledTonalButton(
                        onClick = { showQuickTeleportDialog = true },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_teleport_all")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = "Global Teleport",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Global",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Button(
                        onClick = { showAllAppsMode = true },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_add_gps_app")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Apps",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = {
                            showAllAppsMode = false
                            searchQuery = ""
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_done_gps_select")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = scheme.surface),
            shape = RoundedCornerShape(50),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.onSurface),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("gps_search_input"),
                    decorationBox = { innerTextField ->
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = if (showAllAppsMode) "Search all apps..." else "Search teleported apps...",
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        innerTextField()
                    }
                )
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { searchQuery = "" },
                        modifier = Modifier.minimumInteractiveComponentSize()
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

        Spacer(modifier = Modifier.height(8.dp))

        if (displayedApps.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(scheme.primaryContainer)
                        ) {
                            Icon(
                                imageVector = Icons.Default.GpsFixed,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Text(
                            text = if (showAllAppsMode) "No apps match your search" else "No Teleported Apps",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (showAllAppsMode) {
                                "Try searching by app name or package"
                            } else {
                                "Tap 'Add' to choose apps and spoof their physical location & timezone"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        if (!showAllAppsMode) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = { showAllAppsMode = true },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.primary,
                                    contentColor = scheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add App to GPS Spoofer", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                itemsIndexed(displayedApps, key = { _, app -> app.instanceKey }) { index, appInfo ->
                    GpsAppItemRow(
                        appInfo = appInfo,
                        shape = groupedRowShape(
                            isTop = index == 0,
                            isBottom = index == displayedApps.lastIndex
                        ),
                        onToggle = { enabled -> viewModel.toggleAppGps(appInfo, enabled) },
                        onConfigure = { editingAppKey = appInfo.instanceKey }
                    )
                }
            }
        }
    }

    editingApp?.let { target ->
        EditAppGpsBottomSheet(
            appInfo = target,
            onDismiss = { editingAppKey = null },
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
                editingAppKey = null
            }
        )
    }

    if (showQuickTeleportDialog) {
        QuickTeleportGlobalBottomSheet(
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
    shape: Shape,
    onToggle: (Boolean) -> Unit,
    onConfigure: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (appInfo.spoofLocationEnabled) scheme.surfaceContainerHigh else scheme.surface
        ),
        shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable { onConfigure() }
            .testTag("gps_app_item_${appInfo.instanceKey}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 84, appInfo.userId)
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
                        .background(scheme.surfaceContainerHigh)
                ) {
                    Icon(
                        imageVector = Icons.Default.GpsFixed,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = appInfo.appName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (appInfo.isWorkProfileApp || appInfo.isClonedApp) {
                        val badgeLabel = if (appInfo.isClonedApp) "CLONED" else "WORK"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(scheme.surfaceContainerHigh)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onSurface
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(1.dp))
                if (appInfo.spoofLocationEnabled) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = StatusActiveGreen,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${appInfo.spoofLatitude}, ${appInfo.spoofLongitude}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = StatusActiveGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (appInfo.spoofTimezoneId.isNotBlank()) {
                        Text(
                            text = "TZ: ${appInfo.spoofTimezoneId} • ${appInfo.spoofLocaleTag}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = "Real GPS Location • Tap to teleport",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(
                onClick = onConfigure,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Configure GPS",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Switch(
                checked = appInfo.spoofLocationEnabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = scheme.onPrimary,
                    checkedTrackColor = scheme.primary,
                    uncheckedThumbColor = scheme.onSurfaceVariant,
                    uncheckedTrackColor = scheme.surfaceContainerHigh,
                    uncheckedBorderColor = Color.Transparent
                ),
                modifier = Modifier.testTag("switch_gps_${appInfo.instanceKey}")
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditAppGpsBottomSheet(
    appInfo: InstalledAppInfo,
    onDismiss: () -> Unit,
    onSave: (lat: Double, lng: Double, hideMock: Boolean, autoTz: Boolean, tz: String, locale: String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var latitudeText by rememberSaveable(appInfo.instanceKey) { mutableStateOf(appInfo.spoofLatitude.toString()) }
    var longitudeText by rememberSaveable(appInfo.instanceKey) { mutableStateOf(appInfo.spoofLongitude.toString()) }
    var hideMockLocation by rememberSaveable(appInfo.instanceKey) { mutableStateOf(appInfo.hideMockLocation) }
    var autoSyncTimezone by rememberSaveable(appInfo.instanceKey) { mutableStateOf(appInfo.autoSyncTimezone) }
    var timezoneId by rememberSaveable(appInfo.instanceKey) { mutableStateOf(appInfo.spoofTimezoneId.ifBlank { "America/New_York" }) }
    var localeTag by rememberSaveable(appInfo.instanceKey) { mutableStateOf(appInfo.spoofLocaleTag.ifBlank { "en-US" }) }
    var coordError by rememberSaveable(appInfo.instanceKey) { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(scheme.outlineVariant)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 84, appInfo.userId)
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
                            .background(scheme.surfaceContainerHigh)
                    ) {
                        Icon(
                            imageVector = Icons.Default.GpsFixed,
                            contentDescription = null,
                            tint = scheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Teleport Location",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = appInfo.appName,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Close",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Section 1: Quick City Presets
            Text(
                text = "QUICK CITY TELEPORT",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CITY_PRESETS.forEach { city ->
                    val isSelected = latitudeText == city.lat.toString() && longitudeText == city.lng.toString()
                    val flag = countryCodeToFlagEmoji(city.code)
                    Surface(
                        color = if (isSelected) scheme.primary else scheme.surface,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable {
                                latitudeText = city.lat.toString()
                                longitudeText = city.lng.toString()
                                timezoneId = city.tz
                                localeTag = city.locale
                                coordError = null
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(text = flag, style = MaterialTheme.typography.bodyMedium)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = city.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (isSelected) scheme.onPrimary else scheme.onSurface
                            )
                        }
                    }
                }
            }

            // Section 2: Custom Coordinates & Timezone Card
            Text(
                text = "COORDINATES & TIMEZONE",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SolidGpsInput(
                            label = "Latitude",
                            value = latitudeText,
                            onValueChange = {
                                latitudeText = it
                                coordError = null
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SolidGpsInput(
                            label = "Longitude",
                            value = longitudeText,
                            onValueChange = {
                                longitudeText = it
                                coordError = null
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    coordError?.let { err ->
                        Text(
                            text = err,
                            color = scheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("gps_coord_error")
                        )
                    }

                    SolidGpsInput(
                        label = "IANA Timezone",
                        value = timezoneId,
                        onValueChange = { timezoneId = it },
                        modifier = Modifier.fillMaxWidth()
                    )

                    SolidGpsInput(
                        label = "Locale Tag",
                        value = localeTag,
                        onValueChange = { localeTag = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Section 3: Stealth & Protection Toggles
            Text(
                text = "SYSTEM STEALTH & PROTECTION",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SolidGpsToggleCard(
                    icon = Icons.Default.Shield,
                    title = "Hide Mock Location Flag",
                    subtitle = "Location.isFromMockProvider() returns false system-wide.",
                    checked = hideMockLocation,
                    onCheckedChange = { hideMockLocation = it },
                    shape = groupedRowShape(isTop = true, isBottom = false)
                )

                SolidGpsToggleCard(
                    icon = Icons.Default.Schedule,
                    title = "Auto-Sync Timezone & Locale",
                    subtitle = "Overrides TimeZone.getDefault() to match spoofed coordinates.",
                    checked = autoSyncTimezone,
                    onCheckedChange = { autoSyncTimezone = it },
                    shape = groupedRowShape(isTop = false, isBottom = true)
                )
            }

            // Action Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "Cancel",
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = {
                        val lat = latitudeText.trim().toDoubleOrNull()
                        val lng = longitudeText.trim().toDoubleOrNull()
                        when {
                            lat == null || !lat.isFinite() || lat !in -90.0..90.0 -> {
                                coordError = "Latitude must be between -90 and 90"
                            }
                            lng == null || !lng.isFinite() || lng !in -180.0..180.0 -> {
                                coordError = "Longitude must be between -180 and 180"
                            }
                            else -> {
                                coordError = null
                                onSave(
                                    lat,
                                    lng,
                                    hideMockLocation,
                                    autoSyncTimezone,
                                    timezoneId.trim(),
                                    localeTag.trim()
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("btn_save_gps_dialog")
                ) {
                    Text(
                        text = "Apply Coordinates",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun SolidGpsInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = scheme.onSurface,
                fontFamily = FontFamily.Monospace
            ),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = scheme.primary,
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = scheme.surfaceContainerHigh,
                unfocusedContainerColor = scheme.surfaceContainerHigh,
                focusedTextColor = scheme.onSurface,
                unfocusedTextColor = scheme.onSurface
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SolidGpsToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    shape: Shape = RoundedCornerShape(16.dp)
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.surfaceContainerHigh)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = scheme.onPrimary,
                    checkedTrackColor = scheme.primary,
                    uncheckedThumbColor = scheme.onSurfaceVariant,
                    uncheckedTrackColor = scheme.surfaceContainerHigh,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuickTeleportGlobalBottomSheet(
    onDismiss: () -> Unit,
    onApply: (CityLocationPreset) -> Unit,
    onDisableAll: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCity by remember { mutableStateOf(CITY_PRESETS.first()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(scheme.outlineVariant)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceContainerHigh)
                ) {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Global GPS Teleport",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = "Apply location to all installed apps at once",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Close",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Text(
                text = "SELECT GLOBAL LOCATION PRESET",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                CITY_PRESETS.forEachIndexed { idx, city ->
                    val isSelected = selectedCity.label == city.label
                    val flag = countryCodeToFlagEmoji(city.code)
                    val rowShape = groupedRowShape(
                        isTop = idx == 0,
                        isBottom = idx == CITY_PRESETS.lastIndex
                    )
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) scheme.surfaceContainerHigh else scheme.surface
                        ),
                        shape = rowShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .clickable { selectedCity = city }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) scheme.primary else scheme.surfaceContainerHigh)
                            ) {
                                Text(text = flag, style = MaterialTheme.typography.titleMedium)
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = city.label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = "${city.lat}, ${city.lng} • ${city.tz}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = scheme.onSurfaceVariant
                                )
                            }

                            if (isSelected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(scheme.primary)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = scheme.onPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onDisableAll,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = StatusErrorContainer,
                        contentColor = StatusErrorRed
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = StatusErrorRed
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Reset Real GPS",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = { onApply(selectedCity) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "Teleport All Apps",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
