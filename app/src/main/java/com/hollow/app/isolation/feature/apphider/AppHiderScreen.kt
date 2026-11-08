package com.hollow.app.isolation.feature.apphider

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.JakartaFontFamily

private enum class AppHiderProfileTab {
    MAIN, WORK, CLONED
}

@Composable
fun AppHiderScreen(
    viewModel: AppHiderViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val allApps by viewModel.allInstalledApps.collectAsState()
    val settings by viewModel.settings.collectAsState()

    var showAllAppsMode by remember { mutableStateOf(false) }
    var selectedProfileTab by remember { mutableStateOf(AppHiderProfileTab.MAIN) }
    var searchQuery by remember { mutableStateOf("") }
    var includeSystemApps by remember { mutableStateOf(false) }
    var selectedAppForStealth by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val workProfileAppsCount = remember(allApps) {
        allApps.count { it.isWorkProfileApp }
    }

    val clonedAppsCount = remember(allApps) {
        allApps.count { it.isClonedApp }
    }

    val mainStealthCount = remember(allApps) {
        allApps.count { app ->
            !app.isWorkProfileApp && !app.isClonedApp && (
                (app.isHiddenOrDisguised && app.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
                    app.hideFromPlayStore
                )
        }
    }

    val workStealthCount = remember(allApps) {
        allApps.count { app ->
            app.isWorkProfileApp && (
                (app.isHiddenOrDisguised && app.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
                    app.hideFromPlayStore
                )
        }
    }

    val clonedStealthCount = remember(allApps) {
        allApps.count { app ->
            app.isClonedApp && (
                (app.isHiddenOrDisguised && app.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
                    app.hideFromPlayStore
                )
        }
    }

    val effectiveProfileTab = when {
        selectedProfileTab == AppHiderProfileTab.WORK && workProfileAppsCount == 0 -> AppHiderProfileTab.MAIN
        selectedProfileTab == AppHiderProfileTab.CLONED && clonedAppsCount == 0 -> AppHiderProfileTab.MAIN
        else -> selectedProfileTab
    }
    val isWorkTabSelected = effectiveProfileTab == AppHiderProfileTab.WORK
    val isClonedTabSelected = effectiveProfileTab == AppHiderProfileTab.CLONED

    val activeStealthApps = remember(allApps, effectiveProfileTab) {
        allApps.filter { app ->
            val profileMatch = when (effectiveProfileTab) {
                AppHiderProfileTab.MAIN -> !app.isWorkProfileApp && !app.isClonedApp
                AppHiderProfileTab.WORK -> app.isWorkProfileApp
                AppHiderProfileTab.CLONED -> app.isClonedApp
            }
            profileMatch && (
                (app.isHiddenOrDisguised && app.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
                    app.hideFromPlayStore
                )
        }
    }

    val displayedApps = remember(
        allApps,
        activeStealthApps,
        showAllAppsMode,
        effectiveProfileTab,
        searchQuery,
        includeSystemApps
    ) {
        val base = if (showAllAppsMode) {
            allApps.filter { app ->
                val profileMatch = when (effectiveProfileTab) {
                    AppHiderProfileTab.MAIN -> !app.isWorkProfileApp && !app.isClonedApp
                    AppHiderProfileTab.WORK -> app.isWorkProfileApp
                    AppHiderProfileTab.CLONED -> app.isClonedApp
                }
                val sysMatch = includeSystemApps || !app.isSystemApp
                profileMatch && sysMatch
            }
        } else {
            activeStealthApps
        }
        if (searchQuery.isBlank()) {
            base
        } else {
            base.filter {
                it.appName.contains(searchQuery, ignoreCase = true) ||
                        it.packageName.contains(searchQuery, ignoreCase = true) ||
                        it.customLauncherLabel.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("app_hider_screen")
    ) {
        Spacer(modifier = Modifier.height(2.dp))

        // Compact Top Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = scheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (showAllAppsMode) "Select Apps" else "Hide App",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = if (showAllAppsMode) {
                            "Tap any app to hide, spoof icon/name, or hide from Play Store"
                        } else {
                            "${activeStealthApps.size} app${if (activeStealthApps.size == 1) "" else "s"} hidden or disguised"
                        },
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            IconButton(
                onClick = { viewModel.refreshLauncherNow() },
                modifier = Modifier
                    .size(36.dp)
                    .testTag("btn_refresh_launcher")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Home Screen & Icon Cache",
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            if (!showAllAppsMode) {
                Button(
                    onClick = { showAllAppsMode = true },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("btn_add_stealth_apps")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Add Apps",
                        fontSize = 13.sp,
                        fontFamily = JakartaFontFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                OutlinedButton(
                    onClick = {
                        showAllAppsMode = false
                        searchQuery = ""
                    },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Done",
                        fontSize = 13.sp,
                        fontFamily = JakartaFontFamily,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Only show Profile Pills row when Work Profile or Cloned apps are active on the device
        if (workProfileAppsCount > 0 || clonedAppsCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_hider_profile_pills")
            ) {
                FilterChip(
                    selected = effectiveProfileTab == AppHiderProfileTab.MAIN,
                    onClick = { selectedProfileTab = AppHiderProfileTab.MAIN },
                    label = {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (mainStealthCount > 0) "Main ($mainStealthCount)" else "Main",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = scheme.primaryContainer,
                        selectedLabelColor = scheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pill_tab_main")
                )
                if (workProfileAppsCount > 0) {
                    FilterChip(
                        selected = effectiveProfileTab == AppHiderProfileTab.WORK,
                        onClick = { selectedProfileTab = AppHiderProfileTab.WORK },
                        label = {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (workStealthCount > 0) "Work ($workStealthCount)" else "Work",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = scheme.primaryContainer,
                            selectedLabelColor = scheme.onPrimaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pill_tab_work")
                    )
                }
                if (clonedAppsCount > 0) {
                    FilterChip(
                        selected = effectiveProfileTab == AppHiderProfileTab.CLONED,
                        onClick = { selectedProfileTab = AppHiderProfileTab.CLONED },
                        label = {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (clonedStealthCount > 0) "Cloned ($clonedStealthCount)" else "Cloned",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = scheme.primaryContainer,
                            selectedLabelColor = scheme.onPrimaryContainer
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pill_tab_cloned")
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (showAllAppsMode || activeStealthApps.isNotEmpty() || searchQuery.isNotBlank()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = when (effectiveProfileTab) {
                            AppHiderProfileTab.WORK -> "Search work apps..."
                            AppHiderProfileTab.CLONED -> "Search cloned apps..."
                            AppHiderProfileTab.MAIN -> "Search apps..."
                        },
                        color = scheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear",
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = scheme.primary,
                    unfocusedBorderColor = scheme.outlineVariant,
                    focusedContainerColor = scheme.surface,
                    unfocusedContainerColor = scheme.surface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("stealth_search_input")
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        if (showAllAppsMode) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    FilterChip(
                        selected = !includeSystemApps,
                        onClick = { includeSystemApps = false },
                        label = {
                            Text(
                                text = "Downloaded",
                                fontSize = 12.sp,
                                maxLines = 1,
                                fontFamily = JakartaFontFamily
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = scheme.primaryContainer,
                            selectedLabelColor = scheme.onPrimaryContainer
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = includeSystemApps,
                        onClick = { includeSystemApps = true },
                        label = {
                            Text(
                                text = "Include System",
                                fontSize = 12.sp,
                                maxLines = 1,
                                fontFamily = JakartaFontFamily
                            )
                        },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = scheme.primaryContainer,
                            selectedLabelColor = scheme.onPrimaryContainer
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isWorkTabSelected) {
                item(key = "oxygenos_work_profile_stealth_card") {
                    OxygenOsWorkStealthCard(
                        hideWorkTab = settings.hideWorkProfileInLauncher,
                        removeWorkBadge = settings.removeWorkProfileBadge,
                        onToggleHideWorkTab = { viewModel.setHideWorkProfileInLauncher(it) },
                        onToggleRemoveWorkBadge = { viewModel.setRemoveWorkProfileBadge(it) }
                    )
                }
            }

            if (isClonedTabSelected) {
                item(key = "cloned_profile_stealth_card") {
                    ClonedAppsStealthCard(
                        removeClonedBadge = settings.removeClonedProfileBadge,
                        onToggleRemoveClonedBadge = { viewModel.setRemoveClonedProfileBadge(it) }
                    )
                }
            }

            if (displayedApps.isEmpty()) {
                item(key = "empty_stealth_state") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surface),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, scheme.outlineVariant),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (isWorkTabSelected || isClonedTabSelected) 4.dp else 12.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(scheme.primaryContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = when {
                                    searchQuery.isNotBlank() -> "No matching apps found"
                                    isWorkTabSelected && showAllAppsMode -> "No Work Profile (Island) apps detected"
                                    isWorkTabSelected -> "No hidden or disguised Work apps yet"
                                    isClonedTabSelected && showAllAppsMode -> "No Cloned apps detected"
                                    isClonedTabSelected -> "No hidden or disguised Cloned apps yet"
                                    else -> "No hidden or disguised apps yet"
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when {
                                    isWorkTabSelected -> "Hide or disguise Island / Work Profile apps above, or strip their Work badge and launcher tab."
                                    isClonedTabSelected -> "Hide or disguise phone Cloned / Parallel / Dual apps above, or strip their clone badge."
                                    else -> "Hide apps from launchers & Play Store, or spoof their name & custom icon in Launcher and Settings."
                                },
                                fontSize = 12.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily
                            )
                            if (!showAllAppsMode) {
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = { showAllAppsMode = true },
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            isWorkTabSelected -> "Select Work Apps to Hide / Disguise"
                                            isClonedTabSelected -> "Select Cloned Apps to Hide / Disguise"
                                            else -> "Select Apps to Hide / Disguise"
                                        },
                                        fontFamily = JakartaFontFamily
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                items(displayedApps, key = { "${it.packageName}_${it.userId}_${it.isClonedApp}_${it.isWorkProfileApp}" }) { appInfo ->
                    StealthAppCard(
                        appInfo = appInfo,
                        onConfigure = { selectedAppForStealth = appInfo },
                        onLaunch = { viewModel.launchAppFromHollow(appInfo) }
                    )
                }
            }
        }
    }

    selectedAppForStealth?.let { targetApp ->
        AppStealthConfigDialog(
            appInfo = targetApp,
            allInstalledApps = allApps,
            onDecodeImageUri = { uri, cb -> viewModel.decodeImageUriToBase64(uri, cb) },
            onDismiss = { selectedAppForStealth = null },
            onSave = { mode, customName, iconPreset, hideRecents, hidePlayStore, spoofSettings, customIconB64, donorPkg ->
                viewModel.saveAppStealthConfig(
                    appInfo = targetApp,
                    visibilityMode = mode,
                    customLabel = customName,
                    iconPreset = iconPreset,
                    hideInRecents = hideRecents,
                    hideFromPlayStore = hidePlayStore,
                    spoofInSettings = spoofSettings,
                    customIconBase64 = customIconB64,
                    customIconDonorPkg = donorPkg
                )
                selectedAppForStealth = null
            }
        )
    }
}

@Composable
private fun StealthAppCard(
    appInfo: InstalledAppInfo,
    onConfigure: () -> Unit,
    onLaunch: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isActive = (appInfo.isHiddenOrDisguised && appInfo.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
            appInfo.hideFromPlayStore

    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) scheme.primary.copy(alpha = 0.45f) else scheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onConfigure() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            val customPreviewBitmap: ImageBitmap? = remember(appInfo.customIconBase64) {
                decodeBase64ToImageBitmap(appInfo.customIconBase64)
            }
            val iconBitmap = remember(appInfo.packageName, appInfo.icon) {
                try {
                    appInfo.icon?.toBitmap(width = 96, height = 96)?.asImageBitmap()
                } catch (_: Exception) {
                    null
                }
            }

            val displayBitmap = if (appInfo.launcherVisibilityMode == LauncherVisibilityMode.DISGUISED && customPreviewBitmap != null) {
                customPreviewBitmap
            } else {
                iconBitmap
            }

            if (displayBitmap != null) {
                Image(
                    bitmap = displayBitmap,
                    contentDescription = appInfo.appName,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.primaryContainer)
                ) {
                    Icon(
                        imageVector = Icons.Default.VisibilityOff,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = appInfo.appName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (appInfo.isWorkProfileApp || appInfo.isClonedApp) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(scheme.tertiaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (appInfo.isClonedApp) "CLONED" else "WORK",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onTertiaryContainer,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
                val statusSummary = buildString {
                    if (appInfo.isWorkProfileApp) {
                        append("Island/Work (User ${appInfo.userId}) • ")
                    } else if (appInfo.isClonedApp) {
                        append("Cloned App (User ${appInfo.userId}) • ")
                    }
                    when (appInfo.launcherVisibilityMode) {
                        LauncherVisibilityMode.HIDDEN -> append("Hidden from launchers")
                        LauncherVisibilityMode.DISGUISED -> {
                            val shownName = appInfo.customLauncherLabel.ifBlank {
                                appInfo.disguiseIconPreset.suggestedName.ifBlank { "Calculator" }
                            }
                            append("As \"$shownName\"")
                            if (appInfo.spoofInSettings) append(" • Settings")
                        }
                        LauncherVisibilityMode.VISIBLE -> {
                            if (appInfo.hideFromPlayStore) {
                                append("Visible in launcher")
                            } else {
                                append("Visible • Tap to hide or disguise")
                            }
                        }
                    }
                    if (appInfo.hideFromPlayStore) {
                        append(" • Hidden in Play Store")
                    }
                }
                Text(
                    text = statusSummary,
                    fontSize = 11.sp,
                    color = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
            }

            if (isActive) {
                IconButton(
                    onClick = onLaunch,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("btn_launch_${appInfo.packageName}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Launch ${appInfo.appName}",
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FilledTonalButton(
                onClick = onConfigure,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isActive) {
                        if (appInfo.launcherVisibilityMode == LauncherVisibilityMode.VISIBLE && appInfo.hideFromPlayStore) {
                            "Play Store"
                        } else {
                            appInfo.launcherVisibilityMode.badge
                        }
                    } else "Set",
                    fontSize = 11.sp,
                    fontFamily = JakartaFontFamily,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppStealthConfigDialog(
    appInfo: InstalledAppInfo,
    allInstalledApps: List<InstalledAppInfo>,
    onDecodeImageUri: (android.net.Uri, (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        LauncherVisibilityMode,
        String,
        DisguiseIconPreset,
        Boolean,
        Boolean,
        Boolean,
        String,
        String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember {
        mutableStateOf(
            if (appInfo.launcherVisibilityMode == LauncherVisibilityMode.VISIBLE && !appInfo.hideFromPlayStore) {
                LauncherVisibilityMode.DISGUISED
            } else {
                appInfo.launcherVisibilityMode
            }
        )
    }
    var customName by remember {
        mutableStateOf(
            appInfo.customLauncherLabel.ifBlank { "Calculator" }
        )
    }
    var iconPreset by remember { mutableStateOf(appInfo.disguiseIconPreset) }
    var hideInRecents by remember { mutableStateOf(appInfo.hideInSystemUiRecents) }
    var hideFromPlayStore by remember { mutableStateOf(appInfo.hideFromPlayStore) }
    var spoofInSettings by remember { mutableStateOf(appInfo.spoofInSettings) }
    var customIconBase64 by remember { mutableStateOf(appInfo.customIconBase64) }
    var customIconDonorPkg by remember { mutableStateOf(appInfo.customIconDonorPkg) }
    var showDonorAppPicker by remember { mutableStateOf(false) }
    var donorSearch by remember { mutableStateOf("") }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            onDecodeImageUri(uri) { b64 ->
                if (!b64.isNullOrBlank()) {
                    customIconBase64 = b64
                    iconPreset = DisguiseIconPreset.CUSTOM_IMAGE
                }
            }
        }
    }

    val quickSuggestions = listOf("Calculator", "Notes", "Calendar", "Clock", "Weather", "System Service")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF090909),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2B2B2B))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: App icon, Title "Hide & Disguise", Subtitle appName, and Close button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val iconBitmap = remember(appInfo.packageName, appInfo.icon) {
                    try {
                        appInfo.icon?.toBitmap(width = 96, height = 96)?.asImageBitmap()
                    } catch (_: Exception) {
                        null
                    }
                }
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = appInfo.appName,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF212121))
                    ) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hide & Disguise",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontFamily = JakartaFontFamily
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val profileTag = when {
                        appInfo.isWorkProfileApp -> " • Work Profile"
                        appInfo.isClonedApp -> " • Cloned App"
                        else -> ""
                    }
                    Text(
                        text = "${appInfo.appName}$profileTag",
                        fontSize = 12.sp,
                        color = Color(0xFF8A8A8A),
                        fontFamily = JakartaFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E1E1E))
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Close",
                        tint = Color(0xFF8A8A8A),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Section 1: Visibility Modes (Solid Bento Cards)
            Text(
                text = "VISIBILITY MODE",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = Color(0xFF8A8A8A),
                fontFamily = JakartaFontFamily
            )

            LauncherVisibilityMode.entries.forEach { option ->
                val isSelected = mode == option
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131313)),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) Color.White else Color(0xFF212121)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { mode = option }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) Color.White else Color(0xFF212121))
                        ) {
                            Icon(
                                imageVector = when (option) {
                                    LauncherVisibilityMode.VISIBLE -> Icons.Default.Visibility
                                    LauncherVisibilityMode.DISGUISED -> Icons.Default.Calculate
                                    LauncherVisibilityMode.HIDDEN -> Icons.Default.VisibilityOff
                                },
                                contentDescription = null,
                                tint = if (isSelected) Color(0xFF090909) else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = Color.White,
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = option.description,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = Color(0xFF8A8A8A),
                                fontFamily = JakartaFontFamily
                            )
                        }

                        if (isSelected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF090909),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Section 2: Disguise Options (Name & Icon)
            if (mode == LauncherVisibilityMode.DISGUISED) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131313)),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFF212121)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "CUSTOM APP NAME",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )

                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            placeholder = { Text("e.g. Calculator, Notes", color = Color(0xFF555555), fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color(0xFF2B2B2B),
                                focusedContainerColor = Color(0xFF1A1A1A),
                                unfocusedContainerColor = Color(0xFF1A1A1A),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_custom_launcher_name")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            quickSuggestions.forEach { presetName ->
                                val isChosen = customName.equals(presetName, ignoreCase = true)
                                Surface(
                                    color = if (isChosen) Color.White else Color(0xFF212121),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { customName = presetName }
                                ) {
                                    Text(
                                        text = presetName,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isChosen) Color(0xFF090909) else Color(0xFFCCCCCC),
                                        fontFamily = JakartaFontFamily,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = Color(0xFF212121))

                        Text(
                            text = "ICON DISGUISE",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { imagePickerLauncher.launch("image/*") },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) Color.White else Color(0xFF212121),
                                    contentColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) Color(0xFF090909) else Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_pick_custom_icon_image")
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Custom Image", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                            }

                            Button(
                                onClick = { showDonorAppPicker = !showDonorAppPicker },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (iconPreset == DisguiseIconPreset.CLONED_APP) Color.White else Color(0xFF212121),
                                    contentColor = if (iconPreset == DisguiseIconPreset.CLONED_APP) Color(0xFF090909) else Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_clone_app_icon")
                            ) {
                                Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Clone App Icon", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                            }
                        }

                        val customPreview = remember(customIconBase64) {
                            decodeBase64ToImageBitmap(customIconBase64)
                        }
                        if ((iconPreset == DisguiseIconPreset.CUSTOM_IMAGE || iconPreset == DisguiseIconPreset.CLONED_APP) &&
                            (customPreview != null || customIconDonorPkg.isNotBlank())
                        ) {
                            Surface(
                                color = Color(0xFF1A1A1A),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFF333333)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    if (customPreview != null) {
                                        Image(
                                            bitmap = customPreview,
                                            contentDescription = null,
                                            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) "Custom Image Active"
                                            else "Cloned: ${customIconDonorPkg.substringAfterLast('.')}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            fontFamily = JakartaFontFamily
                                        )
                                        Text(
                                            text = "Applied to Launcher, Settings & Recents",
                                            fontSize = 11.sp,
                                            color = Color(0xFF8A8A8A),
                                            fontFamily = JakartaFontFamily
                                        )
                                    }
                                }
                            }
                        }

                        if (showDonorAppPicker) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1A1A)),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color(0xFF2B2B2B)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    OutlinedTextField(
                                        value = donorSearch,
                                        onValueChange = { donorSearch = it },
                                        placeholder = { Text("Search installed app to copy icon...", fontSize = 12.sp, color = Color(0xFF666666)) },
                                        singleLine = true,
                                        shape = RoundedCornerShape(50),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = Color.White,
                                            unfocusedBorderColor = Color(0xFF333333),
                                            focusedContainerColor = Color(0xFF111111),
                                            unfocusedContainerColor = Color(0xFF111111),
                                            focusedTextColor = Color.White,
                                            unfocusedTextColor = Color.White
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    val donorCandidates = remember(allInstalledApps, donorSearch) {
                                        allInstalledApps.filter {
                                            it.packageName != appInfo.packageName &&
                                                    (donorSearch.isBlank() ||
                                                            it.appName.contains(donorSearch, ignoreCase = true) ||
                                                            it.packageName.contains(donorSearch, ignoreCase = true))
                                        }.take(25)
                                    }
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 160.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        items(donorCandidates, key = { it.packageName }) { candidate ->
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable {
                                                        customIconDonorPkg = candidate.packageName
                                                        iconPreset = DisguiseIconPreset.CLONED_APP
                                                        customName = candidate.appName
                                                        customIconBase64 = com.hollow.app.isolation.model.IsolationRuleManager
                                                            .drawableToBase64Png(candidate.icon, 144)
                                                        showDonorAppPicker = false
                                                    }
                                                    .padding(6.dp)
                                            ) {
                                                val bmp = remember(candidate.packageName, candidate.icon) {
                                                    try {
                                                        candidate.icon?.toBitmap(64, 64)?.asImageBitmap()
                                                    } catch (_: Exception) {
                                                        null
                                                    }
                                                }
                                                if (bmp != null) {
                                                    Image(
                                                        bitmap = bmp,
                                                        contentDescription = candidate.appName,
                                                        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                }
                                                Text(
                                                    text = candidate.appName,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = Color.White,
                                                    fontFamily = JakartaFontFamily,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Text(
                            text = "BUILT-IN PRESETS",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        ) {
                            DisguiseIconPreset.entries
                                .filter { it != DisguiseIconPreset.CUSTOM_IMAGE && it != DisguiseIconPreset.CLONED_APP }
                                .forEach { preset ->
                                    val isPresetSelected = iconPreset == preset
                                    Surface(
                                        color = if (isPresetSelected) Color.White else Color(0xFF212121),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                iconPreset = preset
                                                if (preset.suggestedName.isNotBlank()) {
                                                    customName = preset.suggestedName
                                                }
                                            }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = presetIconVector(preset),
                                                contentDescription = null,
                                                tint = if (isPresetSelected) Color(0xFF090909) else Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = preset.label,
                                                fontSize = 12.sp,
                                                fontWeight = if (isPresetSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isPresetSelected) Color(0xFF090909) else Color.White,
                                                fontFamily = JakartaFontFamily
                                            )
                                        }
                                    }
                                }
                        }
                    }
                }
            }

            // Section 3: System Stealth & Protection (Solid Cards with Icon & Switch)
            Text(
                text = "SYSTEM STEALTH & PROTECTION",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = Color(0xFF8A8A8A),
                fontFamily = JakartaFontFamily
            )

            // 1. Hide from Google Play Store
            SolidStealthToggleCard(
                icon = Icons.Default.Shield,
                title = "Hide from Google Play Store",
                subtitle = "Hides app from Play Store's installed apps list, updates & Play Protect.",
                checked = hideFromPlayStore,
                onCheckedChange = { hideFromPlayStore = it }
            )

            if (mode == LauncherVisibilityMode.DISGUISED) {
                // 2. Spoof in System Settings (App List)
                SolidStealthToggleCard(
                    icon = Icons.Default.Settings,
                    title = "Spoof in System Settings (App List)",
                    subtitle = "Replaces name and icon inside Android Settings → Apps / App Management.",
                    checked = spoofInSettings,
                    onCheckedChange = { spoofInSettings = it }
                )

                // 3. Disguise in SystemUI Recents
                SolidStealthToggleCard(
                    icon = Icons.Filled.PhoneAndroid,
                    title = "Disguise in SystemUI Recents",
                    subtitle = "Shows the spoofed name and icon in the multitasking Recents switcher.",
                    checked = hideInRecents,
                    onCheckedChange = { hideInRecents = it }
                )
            }

            // Action Buttons (Full width, solid styling)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color(0xFF2B2B2B)),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Text("Cancel", color = Color.White, fontFamily = JakartaFontFamily, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = {
                        onSave(
                            mode,
                            customName,
                            iconPreset,
                            hideInRecents,
                            hideFromPlayStore,
                            spoofInSettings,
                            customIconBase64,
                            customIconDonorPkg
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF090909)
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Apply Stealth", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun SolidStealthToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131313)),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Color(0xFF212121)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF212121))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    color = Color(0xFF8A8A8A),
                    fontFamily = JakartaFontFamily
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF090909),
                    checkedTrackColor = Color.White,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = Color(0xFF212121),
                    uncheckedBorderColor = Color(0xFF333333)
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HollowSelfStealthDialog(
    currentMode: LauncherVisibilityMode,
    currentCustomName: String,
    currentIconPreset: DisguiseIconPreset,
    currentSystemUiTrigger: Boolean,
    currentCustomIconBase64: String = "",
    currentCustomIconDonorPkg: String = "",
    currentSpoofInSettings: Boolean = true,
    onDecodeImageUri: ((android.net.Uri, (String?) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (LauncherVisibilityMode, String, DisguiseIconPreset, Boolean, String, String, Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember { mutableStateOf(currentMode) }
    var customName by remember { mutableStateOf(currentCustomName) }
    var iconPreset by remember { mutableStateOf(currentIconPreset) }
    var sysUiTrigger by remember { mutableStateOf(currentSystemUiTrigger) }
    var customIconB64 by remember { mutableStateOf(currentCustomIconBase64) }
    var donorPkg by remember { mutableStateOf(currentCustomIconDonorPkg) }
    var spoofSettings by remember { mutableStateOf(currentSpoofInSettings) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null && onDecodeImageUri != null) {
            onDecodeImageUri(uri) { b64 ->
                if (!b64.isNullOrBlank()) {
                    customIconB64 = b64
                    iconPreset = DisguiseIconPreset.CUSTOM_IMAGE
                }
            }
        }
    }

    val quickSuggestions = listOf("Calculator", "Notes", "Calendar", "Clock", "Weather", "System Service")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF090909),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2B2B2B))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: Icon, Title "Hollow Stealth", and Close Button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF212121))
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hollow Stealth",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontFamily = JakartaFontFamily
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Hide or disguise Hollow and unlock via SystemUI",
                        fontSize = 12.sp,
                        color = Color(0xFF8A8A8A),
                        fontFamily = JakartaFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1E1E1E))
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Close",
                        tint = Color(0xFF8A8A8A),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // SystemUI Emergency Trigger Card
            SolidStealthToggleCard(
                icon = Icons.Default.Tune,
                title = "Direct SystemUI Trigger",
                subtitle = "Long-press the Date in SystemUI Quick Settings, tap 'Quick Calc' tile, or dial *#*#465569#*#* to open Hollow when hidden.",
                checked = sysUiTrigger,
                onCheckedChange = { sysUiTrigger = it }
            )

            // Section 1: Visibility Modes (Solid Bento Cards)
            Text(
                text = "VISIBILITY MODE",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                color = Color(0xFF8A8A8A),
                fontFamily = JakartaFontFamily
            )

            LauncherVisibilityMode.entries.forEach { option ->
                val isSelected = mode == option
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131313)),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) Color.White else Color(0xFF212121)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { mode = option }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) Color.White else Color(0xFF212121))
                        ) {
                            Icon(
                                imageVector = when (option) {
                                    LauncherVisibilityMode.VISIBLE -> Icons.Default.Visibility
                                    LauncherVisibilityMode.DISGUISED -> Icons.Default.Calculate
                                    LauncherVisibilityMode.HIDDEN -> Icons.Default.VisibilityOff
                                },
                                contentDescription = null,
                                tint = if (isSelected) Color(0xFF090909) else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = Color.White,
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = option.description,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = Color(0xFF8A8A8A),
                                fontFamily = JakartaFontFamily
                            )
                        }

                        if (isSelected) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Color(0xFF090909),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Section 2: Disguise Options (when DISGUISED)
            if (mode == LauncherVisibilityMode.DISGUISED) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131313)),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, Color(0xFF212121)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "CUSTOM APP NAME",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )

                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            placeholder = { Text("e.g. Calculator, Notes", color = Color(0xFF555555), fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.White,
                                unfocusedBorderColor = Color(0xFF2B2B2B),
                                focusedContainerColor = Color(0xFF1A1A1A),
                                unfocusedContainerColor = Color(0xFF1A1A1A),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            quickSuggestions.forEach { presetName ->
                                val isChosen = customName.equals(presetName, ignoreCase = true)
                                Surface(
                                    color = if (isChosen) Color.White else Color(0xFF212121),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { customName = presetName }
                                ) {
                                    Text(
                                        text = presetName,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isChosen) Color(0xFF090909) else Color(0xFFCCCCCC),
                                        fontFamily = JakartaFontFamily,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        if (onDecodeImageUri != null) {
                            HorizontalDivider(color = Color(0xFF212121))

                            Text(
                                text = "CUSTOM ICON",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                color = Color(0xFF8A8A8A),
                                fontFamily = JakartaFontFamily
                            )

                            Button(
                                onClick = { imagePickerLauncher.launch("image/*") },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) Color.White else Color(0xFF212121),
                                    contentColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) Color(0xFF090909) else Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pick Custom Icon from Gallery", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                            }
                        }

                        Text(
                            text = "BUILT-IN PRESETS",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        ) {
                            DisguiseIconPreset.entries
                                .filter { it != DisguiseIconPreset.DEFAULT && it != DisguiseIconPreset.CUSTOM_IMAGE && it != DisguiseIconPreset.CLONED_APP }
                                .forEach { preset ->
                                    val isPresetSelected = iconPreset == preset
                                    Surface(
                                        color = if (isPresetSelected) Color.White else Color(0xFF212121),
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                iconPreset = preset
                                                if (preset.suggestedName.isNotBlank()) {
                                                    customName = preset.suggestedName
                                                }
                                            }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = presetIconVector(preset),
                                                contentDescription = null,
                                                tint = if (isPresetSelected) Color(0xFF090909) else Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = preset.label,
                                                fontSize = 12.sp,
                                                fontWeight = if (isPresetSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isPresetSelected) Color(0xFF090909) else Color.White,
                                                fontFamily = JakartaFontFamily
                                            )
                                        }
                                    }
                                }
                        }
                    }
                }

                SolidStealthToggleCard(
                    icon = Icons.Default.Settings,
                    title = "Spoof in System Settings",
                    subtitle = "Also disguises Hollow inside Settings → Apps.",
                    checked = spoofSettings,
                    onCheckedChange = { spoofSettings = it }
                )
            }

            // Action Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color(0xFF2B2B2B)),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Text("Cancel", color = Color.White, fontFamily = JakartaFontFamily, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = { onSave(mode, customName, iconPreset, sysUiTrigger, customIconB64, donorPkg, spoofSettings) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF090909)
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Stealth", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
        }
    }
}

private fun decodeBase64ToImageBitmap(b64: String): ImageBitmap? {
    if (b64.isBlank()) return null
    return try {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Throwable) {
        null
    }
}

@Composable
internal fun presetIconVector(preset: DisguiseIconPreset): ImageVector {
    return when (preset) {
        DisguiseIconPreset.CUSTOM_IMAGE -> Icons.Default.Image
        DisguiseIconPreset.CLONED_APP -> Icons.Default.Apps
        DisguiseIconPreset.DEFAULT -> Icons.Default.Shield
        DisguiseIconPreset.CALCULATOR -> Icons.Default.Calculate
        DisguiseIconPreset.NOTES -> Icons.Default.Description
        DisguiseIconPreset.CALENDAR -> Icons.Default.CalendarMonth
        DisguiseIconPreset.CLOCK -> Icons.Default.Schedule
        DisguiseIconPreset.WEATHER -> Icons.Default.Cloud
        DisguiseIconPreset.SYSTEM_UTILITY -> Icons.Default.Settings
    }
}

@Composable
private fun OxygenOsWorkStealthCard(
    hideWorkTab: Boolean,
    removeWorkBadge: Boolean,
    onToggleHideWorkTab: (Boolean) -> Unit,
    onToggleRemoveWorkBadge: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var isExpanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("oxygenos_work_stealth_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 4.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.primaryContainer)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Work Profile Stealth",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { isExpanded = !isExpanded },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = scheme.onSurfaceVariant
                    )
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(10.dp))

                // 1. Strip Work Briefcase Icon Badge
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Remove Work Icon Badge",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = removeWorkBadge,
                        onCheckedChange = onToggleRemoveWorkBadge,
                        modifier = Modifier.testTag("switch_remove_work_badge")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 2. Hide Work Profile Tab & Classic Work Folders
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Hide Work Tab & Work Folders",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = hideWorkTab,
                        onCheckedChange = onToggleHideWorkTab,
                        modifier = Modifier.testTag("switch_hide_work_tab")
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun ClonedAppsStealthCard(
    removeClonedBadge: Boolean,
    onToggleRemoveClonedBadge: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var isExpanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloned_apps_stealth_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 4.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.primaryContainer)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Cloned Apps Stealth",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { isExpanded = !isExpanded },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = scheme.onSurfaceVariant
                    )
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(10.dp))

                // Strip Cloned App Icon Badge
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Remove Cloned Icon Badge",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = removeClonedBadge,
                        onCheckedChange = onToggleRemoveClonedBadge,
                        modifier = Modifier.testTag("switch_remove_cloned_badge")
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}
