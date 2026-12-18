package com.hollow.app.isolation.feature.apphider

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.model.DisguiseIconPreset
import com.hollow.app.isolation.model.HideScope
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.components.HollowScreenHeader
import com.hollow.app.isolation.ui.components.m3eSpringPress
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.components.rememberConnectedPillShape
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.groupedRowShape

private enum class AppHiderProfileTab {
    MAIN, WORK, CLONED, PRIVATE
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

    val privateSpaceAppsCount = remember(allApps) {
        allApps.count { it.isPrivateSpaceApp }
    }

    val mainStealthCount = remember(allApps) {
        allApps.count { app ->
            !app.isWorkProfileApp && !app.isClonedApp && !app.isPrivateSpaceApp && (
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

    val privateStealthCount = remember(allApps) {
        allApps.count { app ->
            app.isPrivateSpaceApp && (
                (app.isHiddenOrDisguised && app.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
                    app.hideFromPlayStore
                )
        }
    }

    val effectiveProfileTab = when {
        selectedProfileTab == AppHiderProfileTab.WORK && workProfileAppsCount == 0 -> AppHiderProfileTab.MAIN
        selectedProfileTab == AppHiderProfileTab.CLONED && clonedAppsCount == 0 -> AppHiderProfileTab.MAIN
        selectedProfileTab == AppHiderProfileTab.PRIVATE && privateSpaceAppsCount == 0 -> AppHiderProfileTab.MAIN
        else -> selectedProfileTab
    }
    val isWorkTabSelected = effectiveProfileTab == AppHiderProfileTab.WORK
    val isClonedTabSelected = effectiveProfileTab == AppHiderProfileTab.CLONED
    val isPrivateTabSelected = effectiveProfileTab == AppHiderProfileTab.PRIVATE

    val activeStealthApps = remember(allApps, effectiveProfileTab) {
        allApps.filter { app ->
            val profileMatch = when (effectiveProfileTab) {
                AppHiderProfileTab.MAIN -> !app.isWorkProfileApp && !app.isClonedApp && !app.isPrivateSpaceApp
                AppHiderProfileTab.WORK -> app.isWorkProfileApp
                AppHiderProfileTab.CLONED -> app.isClonedApp
                AppHiderProfileTab.PRIVATE -> app.isPrivateSpaceApp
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
                    AppHiderProfileTab.MAIN -> !app.isWorkProfileApp && !app.isClonedApp && !app.isPrivateSpaceApp
                    AppHiderProfileTab.WORK -> app.isWorkProfileApp
                    AppHiderProfileTab.CLONED -> app.isClonedApp
                    AppHiderProfileTab.PRIVATE -> app.isPrivateSpaceApp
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
        Spacer(modifier = Modifier.height(4.dp))

        HollowScreenHeader(
            title = if (showAllAppsMode) "Select Apps" else "Hide App",
            subtitle = if (showAllAppsMode) {
                "Tap any app to hide, spoof icon/name, or hide from Play Store"
            } else {
                "${activeStealthApps.size} app${if (activeStealthApps.size == 1) "" else "s"} hidden or disguised"
            },
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = { viewModel.refreshLauncherNow() },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("btn_refresh_launcher")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Home Screen & Icon Cache",
                        tint = scheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }

                if (!showAllAppsMode) {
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
                            .testTag("btn_add_stealth_apps")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Add Apps",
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
                        modifier = Modifier.minimumInteractiveComponentSize()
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

        // M3E Connected Profile Pills row when Work Profile, Cloned, or Private Space apps are active
        if (workProfileAppsCount > 0 || clonedAppsCount > 0 || privateSpaceAppsCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))

            val tabs = buildList {
                add(Triple(AppHiderProfileTab.MAIN, if (mainStealthCount > 0) "Main ($mainStealthCount)" else "Main", "pill_tab_main"))
                if (workProfileAppsCount > 0) {
                    add(Triple(AppHiderProfileTab.WORK, if (workStealthCount > 0) "Work ($workStealthCount)" else "Work", "pill_tab_work"))
                }
                if (clonedAppsCount > 0) {
                    add(Triple(AppHiderProfileTab.CLONED, if (clonedStealthCount > 0) "Cloned ($clonedStealthCount)" else "Cloned", "pill_tab_cloned"))
                }
                if (privateSpaceAppsCount > 0) {
                    add(Triple(AppHiderProfileTab.PRIVATE, if (privateStealthCount > 0) "Private ($privateStealthCount)" else "Private", "pill_tab_private"))
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("app_hider_profile_pills")
            ) {
                tabs.forEachIndexed { idx, (tab, label, tag) ->
                    val selected = effectiveProfileTab == tab
                    val shape by rememberConnectedPillShape(
                        index = idx,
                        lastIndex = tabs.lastIndex,
                        selected = selected
                    )
                    Surface(
                        color = if (selected) scheme.primary else scheme.surface,
                        shape = shape,
                        modifier = Modifier
                            .weight(1f)
                            .m3eSpringPress(pressedScale = 0.96f)
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 38.dp)
                            .clip(shape)
                            .clickable { selectedProfileTab = tab }
                            .testTag(tag)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (showAllAppsMode || activeStealthApps.isNotEmpty() || searchQuery.isNotBlank()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                textStyle = MaterialTheme.typography.bodyMedium,
                placeholder = {
                    Text(
                        text = when (effectiveProfileTab) {
                            AppHiderProfileTab.WORK -> "Search work apps..."
                            AppHiderProfileTab.CLONED -> "Search cloned apps..."
                            AppHiderProfileTab.PRIVATE -> "Search Private Space apps..."
                            AppHiderProfileTab.MAIN -> "Search apps..."
                        },
                        color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                    unfocusedBorderColor = Color.Transparent,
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
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        },
                        shape = RoundedCornerShape(50),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = scheme.surface,
                            labelColor = scheme.onSurfaceVariant,
                            selectedContainerColor = scheme.primary,
                            selectedLabelColor = scheme.onPrimary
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
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        },
                        shape = RoundedCornerShape(50),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = scheme.surface,
                            labelColor = scheme.onSurfaceVariant,
                            selectedContainerColor = scheme.primary,
                            selectedLabelColor = scheme.onPrimary
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (isWorkTabSelected) {
                item(key = "oxygenos_work_profile_stealth_card") {
                    Column(modifier = Modifier.padding(bottom = 6.dp)) {
                        OxygenOsWorkStealthCard(
                            hideWorkTab = settings.hideWorkProfileInLauncher,
                            removeWorkBadge = settings.removeWorkProfileBadge,
                            onToggleHideWorkTab = { viewModel.setHideWorkProfileInLauncher(it) },
                            onToggleRemoveWorkBadge = { viewModel.setRemoveWorkProfileBadge(it) }
                        )
                    }
                }
            }

            if (isClonedTabSelected) {
                item(key = "cloned_profile_stealth_card") {
                    Column(modifier = Modifier.padding(bottom = 6.dp)) {
                        ClonedAppsStealthCard(
                            removeClonedBadge = settings.removeClonedProfileBadge,
                            onToggleRemoveClonedBadge = { viewModel.setRemoveClonedProfileBadge(it) }
                        )
                    }
                }
            }

            if (displayedApps.isEmpty()) {
                item(key = "empty_stealth_state") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surface),
                        shape = RoundedCornerShape(20.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = if (isWorkTabSelected || isClonedTabSelected) 2.dp else 8.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 24.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(scheme.primaryContainer)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VisibilityOff,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp)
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
                                    isPrivateTabSelected && showAllAppsMode -> "No Private Space apps detected"
                                    isPrivateTabSelected -> "No hidden or disguised Private Space apps yet"
                                    else -> "No hidden or disguised apps yet"
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when {
                                    isWorkTabSelected -> "Hide or disguise Island / Work Profile apps above, or strip their Work badge and launcher tab."
                                    isClonedTabSelected -> "Hide or disguise phone Cloned / Parallel / Dual apps above, or strip their clone badge."
                                    isPrivateTabSelected -> "Hide or disguise Android 15+ Private Space apps across launcher, search, shortcuts, and notifications."
                                    else -> "Hide apps from launchers & Play Store, or spoof their name & custom icon in Launcher and Settings."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (!showAllAppsMode) {
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = { showAllAppsMode = true },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            isWorkTabSelected -> "Select Work Apps to Hide"
                                            isClonedTabSelected -> "Select Cloned Apps to Hide"
                                            isPrivateTabSelected -> "Select Private Apps to Hide"
                                            else -> "Select Apps to Hide / Disguise"
                                        },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(displayedApps, key = { _, app -> app.instanceKey }) { index, appInfo ->
                    StealthAppCard(
                        appInfo = appInfo,
                        shape = groupedRowShape(
                            isTop = index == 0,
                            isBottom = index == displayedApps.lastIndex
                        ),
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
            onSave = { mode, customName, iconPreset, hideRecents, hidePlayStore, spoofSettings, customIconB64, donorPkg, scopesMask, scopeCustomized ->
                viewModel.saveAppStealthConfig(
                    appInfo = targetApp,
                    visibilityMode = mode,
                    customLabel = customName,
                    iconPreset = iconPreset,
                    hideInRecents = hideRecents,
                    hideFromPlayStore = hidePlayStore,
                    spoofInSettings = spoofSettings,
                    customIconBase64 = customIconB64,
                    customIconDonorPkg = donorPkg,
                    hideScopesMask = scopesMask,
                    hideScopeCustomized = scopeCustomized
                )
                selectedAppForStealth = null
            }
        )
    }
}

@Composable
private fun StealthAppCard(
    appInfo: InstalledAppInfo,
    shape: Shape,
    onConfigure: () -> Unit,
    onLaunch: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isActive = (appInfo.isHiddenOrDisguised && appInfo.launcherVisibilityMode != LauncherVisibilityMode.VISIBLE) ||
            appInfo.hideFromPlayStore

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) scheme.surfaceContainerHigh else scheme.surface
        ),
        shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable { onConfigure() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            val customPreviewBitmap: ImageBitmap? = remember(appInfo.instanceKey, appInfo.customIconBase64) {
                decodeBase64ToImageBitmap(appInfo.customIconBase64)
            }
            val iconBitmap = rememberAppIconBitmap(
                packageName = appInfo.packageName,
                drawable = appInfo.icon,
                sizePx = 96,
                userId = appInfo.userId
            )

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
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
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
                    if (appInfo.isWorkProfileApp || appInfo.isClonedApp || appInfo.isPrivateSpaceApp) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(scheme.tertiaryContainer)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = when {
                                    appInfo.isPrivateSpaceApp -> "PRIVATE"
                                    appInfo.isClonedApp -> "CLONED"
                                    else -> "WORK"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = scheme.onTertiaryContainer
                            )
                        }
                    }
                }
                val statusSummary = buildString {
                    if (appInfo.isPrivateSpaceApp) {
                        append("Private Space (User ${appInfo.userId}) • ")
                    } else if (appInfo.isWorkProfileApp) {
                        append("Island/Work (User ${appInfo.userId}) • ")
                    } else if (appInfo.isClonedApp) {
                        append("Cloned App (User ${appInfo.userId}) • ")
                    }
                    when (appInfo.launcherVisibilityMode) {
                        LauncherVisibilityMode.HIDDEN -> {
                            val scopeCount = HideScope.countEnabled(appInfo.hideScopesMask)
                            append("Hidden ($scopeCount/9 surfaces)")
                        }
                        LauncherVisibilityMode.DISGUISED -> {
                            val shownName = appInfo.customLauncherLabel.ifBlank { appInfo.appName }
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
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isActive) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isActive) {
                FilledTonalButton(
                    onClick = onLaunch,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.surface,
                        contentColor = scheme.primary
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .padding(end = 4.dp)
                        .testTag("btn_launch_${appInfo.instanceKey}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Launch ${appInfo.appName}",
                        tint = scheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.primary
                    )
                }
            }

            FilledTonalButton(
                onClick = onConfigure,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.minimumInteractiveComponentSize()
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
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
        String,
        Int,
        Boolean
    ) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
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
        mutableStateOf(appInfo.customLauncherLabel)
    }
    var iconPreset by remember {
        mutableStateOf(
            if (appInfo.customIconBase64.isNotBlank()) appInfo.disguiseIconPreset
            else DisguiseIconPreset.DEFAULT
        )
    }
    var hideInRecents by remember { mutableStateOf(appInfo.hideInSystemUiRecents) }
    var hideFromPlayStore by remember { mutableStateOf(appInfo.hideFromPlayStore) }
    var spoofInSettings by remember { mutableStateOf(appInfo.spoofInSettings) }
    var customIconBase64 by remember { mutableStateOf(appInfo.customIconBase64) }
    var customIconDonorPkg by remember { mutableStateOf(appInfo.customIconDonorPkg) }
    var hideScopesMask by remember { mutableStateOf(appInfo.hideScopesMask) }
    var hideScopeCustomized by remember { mutableStateOf(appInfo.hideScopeCustomized) }
    var expandHideScopes by remember { mutableStateOf(false) }
    var showDonorAppPicker by remember { mutableStateOf(false) }
    var donorSearch by remember { mutableStateOf("") }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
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
                    .background(scheme.surfaceContainerHighest)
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
                val iconBitmap = rememberAppIconBitmap(
                    packageName = appInfo.packageName,
                    drawable = appInfo.icon,
                    sizePx = 96,
                    userId = appInfo.userId
                )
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
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = null,
                            tint = scheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Hide & Disguise",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    val profileTag = when {
                        appInfo.isPrivateSpaceApp -> " • Private Space"
                        appInfo.isWorkProfileApp -> " • Work Profile"
                        appInfo.isClonedApp -> " • Cloned App"
                        else -> ""
                    }
                    Text(
                        text = "${appInfo.appName}$profileTag",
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
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Close",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Section 1: Visibility Modes (M3E Grouped Stack)
            Text(
                text = "VISIBILITY MODE",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LauncherVisibilityMode.entries.forEachIndexed { idx, option ->
                    val isSelected = mode == option
                    val rowShape = groupedRowShape(
                        isTop = idx == 0,
                        isBottom = idx == LauncherVisibilityMode.entries.lastIndex
                    )
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) scheme.surfaceContainerHigh else scheme.surface
                        ),
                        shape = rowShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .clickable { mode = option }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) scheme.primary else scheme.surfaceContainerHigh)
                            ) {
                                Icon(
                                    imageVector = when (option) {
                                        LauncherVisibilityMode.VISIBLE -> Icons.Default.Visibility
                                        LauncherVisibilityMode.DISGUISED -> Icons.Default.Calculate
                                        LauncherVisibilityMode.HIDDEN -> Icons.Default.VisibilityOff
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) scheme.onPrimary else scheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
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

            // Section 1b: Granular 9-Surface Hide Scopes (when HIDDEN)
            if (mode == LauncherVisibilityMode.HIDDEN) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { expandHideScopes = !expandHideScopes }
                                .padding(vertical = 2.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(scheme.surfaceContainerHigh)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Hide Surfaces (${HideScope.countEnabled(hideScopesMask)}/9)",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = "Choose where to strip: Search, Shortcuts, Notifications, Widgets, Chooser",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { expandHideScopes = !expandHideScopes },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("btn_toggle_hide_scopes")
                            ) {
                                Icon(
                                    imageVector = if (expandHideScopes) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = if (expandHideScopes) "Collapse" else "Expand",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        if (expandHideScopes) {
                            HorizontalDivider(color = scheme.surfaceContainerHigh)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "SYSTEM ENTRY POINTS",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurfaceVariant
                                )
                                if (hideScopesMask != HideScope.DEFAULT_HIDDEN_MASK) {
                                    TextButton(
                                        onClick = {
                                            hideScopesMask = HideScope.DEFAULT_HIDDEN_MASK
                                            hideScopeCustomized = false
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text(
                                            text = "Reset Default",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = scheme.primary
                                        )
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                HideScope.allDescriptors.forEach { desc ->
                                    val selected = HideScope.hasScope(hideScopesMask, desc.bit)
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            hideScopesMask = HideScope.withScope(hideScopesMask, desc.bit, !selected)
                                            hideScopeCustomized = true
                                        },
                                        label = {
                                            Text(
                                                text = desc.title,
                                                style = MaterialTheme.typography.labelMedium,
                                                maxLines = 1
                                            )
                                        },
                                        leadingIcon = if (selected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        } else null,
                                        shape = RoundedCornerShape(50),
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = scheme.surfaceVariant,
                                            labelColor = scheme.onSurfaceVariant,
                                            selectedContainerColor = scheme.primaryContainer,
                                            selectedLabelColor = scheme.onPrimaryContainer,
                                            selectedLeadingIconColor = scheme.onPrimaryContainer
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("chip_hide_scope_${desc.bit}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 2: Disguise Options (Name & Icon)
            if (mode == LauncherVisibilityMode.DISGUISED) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "CUSTOM APP NAME",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            textStyle = MaterialTheme.typography.bodyMedium,
                            placeholder = {
                                Text(
                                    text = "Enter custom name (or leave blank to keep ${appInfo.appName})",
                                    color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = scheme.primary,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = scheme.surfaceVariant,
                                unfocusedContainerColor = scheme.surfaceVariant,
                                focusedTextColor = scheme.onSurface,
                                unfocusedTextColor = scheme.onSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("input_custom_launcher_name")
                        )

                        HorizontalDivider(color = scheme.surfaceContainerHigh)

                        Text(
                            text = "ICON DISGUISE",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    imagePickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) scheme.primary else scheme.surfaceContainerHigh,
                                    contentColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) scheme.onPrimary else scheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("btn_pick_custom_icon_image")
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Custom Image", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                            }

                            Button(
                                onClick = { showDonorAppPicker = !showDonorAppPicker },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (iconPreset == DisguiseIconPreset.CLONED_APP) scheme.primary else scheme.surfaceContainerHigh,
                                    contentColor = if (iconPreset == DisguiseIconPreset.CLONED_APP) scheme.onPrimary else scheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("btn_clone_app_icon")
                            ) {
                                Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Clone App Icon", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                            }
                        }

                        val customPreview = remember(customIconBase64) {
                            decodeBase64ToImageBitmap(customIconBase64)
                        }
                        if ((iconPreset == DisguiseIconPreset.CUSTOM_IMAGE || iconPreset == DisguiseIconPreset.CLONED_APP) &&
                            (customPreview != null || customIconDonorPkg.isNotBlank())
                        ) {
                            Surface(
                                color = scheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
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
                                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) "Custom Image Active"
                                            else "Cloned: ${customIconDonorPkg.substringAfterLast('.')}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = scheme.onSurface
                                        )
                                        Text(
                                            text = "Applied to Launcher, Settings & Recents",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        if (showDonorAppPicker) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = scheme.surfaceVariant),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    OutlinedTextField(
                                        value = donorSearch,
                                        onValueChange = { donorSearch = it },
                                        textStyle = MaterialTheme.typography.bodyMedium,
                                        placeholder = {
                                            Text(
                                                "Search installed app to copy icon...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = scheme.onSurfaceVariant.copy(alpha = 0.7f)
                                            )
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(50),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = scheme.primary,
                                            unfocusedBorderColor = Color.Transparent,
                                            focusedContainerColor = scheme.surfaceContainerLow,
                                            unfocusedContainerColor = scheme.surfaceContainerLow,
                                            focusedTextColor = scheme.onSurface,
                                            unfocusedTextColor = scheme.onSurface
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    val donorCandidates = remember(allInstalledApps, donorSearch) {
                                        allInstalledApps
                                            .filter {
                                                it.packageName != appInfo.packageName &&
                                                    (donorSearch.isBlank() ||
                                                        it.appName.contains(donorSearch, ignoreCase = true) ||
                                                        it.packageName.contains(donorSearch, ignoreCase = true))
                                            }
                                            .distinctBy { it.packageName }
                                            .take(25)
                                    }
                                    LazyColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 160.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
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
                                                val bmp = rememberAppIconBitmap(
                                                    packageName = candidate.packageName,
                                                    drawable = candidate.icon,
                                                    sizePx = 64,
                                                    userId = candidate.userId
                                                )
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
                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = scheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (customIconBase64.isNotBlank() || customIconDonorPkg.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    customIconBase64 = ""
                                    customIconDonorPkg = ""
                                    iconPreset = DisguiseIconPreset.DEFAULT
                                }
                            ) {
                                Text(
                                    text = "Reset to Original App Icon",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Section 3: System Stealth & Protection
            Text(
                text = "SYSTEM STEALTH & PROTECTION",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val isDisguised = mode == LauncherVisibilityMode.DISGUISED
                SolidStealthToggleCard(
                    icon = Icons.Default.Shield,
                    title = "Hide from Google Play Store",
                    subtitle = "Hides app from Play Store's installed apps list, updates & Play Protect.",
                    checked = hideFromPlayStore,
                    onCheckedChange = { hideFromPlayStore = it },
                    shape = groupedRowShape(isTop = true, isBottom = !isDisguised)
                )

                if (isDisguised) {
                    SolidStealthToggleCard(
                        icon = Icons.Default.Settings,
                        title = "Spoof in System Settings (App List)",
                        subtitle = "Replaces name and icon inside Android Settings → Apps / App Management.",
                        checked = spoofInSettings,
                        onCheckedChange = { spoofInSettings = it },
                        shape = groupedRowShape(isTop = false, isBottom = false)
                    )

                    SolidStealthToggleCard(
                        icon = Icons.Filled.PhoneAndroid,
                        title = "Disguise in SystemUI Recents",
                        subtitle = "Shows the spoofed name and icon in the multitasking Recents switcher.",
                        checked = hideInRecents,
                        onCheckedChange = { hideInRecents = it },
                        shape = groupedRowShape(isTop = false, isBottom = true)
                    )
                }
            }

            // Action Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 24.dp),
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
                    Text("Cancel", color = scheme.onSurface, style = MaterialTheme.typography.labelLarge)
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
                            customIconDonorPkg,
                            hideScopesMask,
                            hideScopeCustomized
                        )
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
                ) {
                    Text("Apply Stealth", style = MaterialTheme.typography.labelLarge)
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
internal fun HollowSelfStealthDialog(
    currentMode: LauncherVisibilityMode,
    currentCustomName: String,
    currentIconPreset: DisguiseIconPreset,
    currentSystemUiTrigger: Boolean,
    currentCustomIconBase64: String = "",
    currentCustomIconDonorPkg: String = "",
    currentSpoofInSettings: Boolean = true,
    currentCustomDialerCode: String = "",
    onDecodeImageUri: ((android.net.Uri, (String?) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (LauncherVisibilityMode, String, DisguiseIconPreset, Boolean, String, String, Boolean, String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var mode by remember { mutableStateOf(currentMode) }
    var customName by remember { mutableStateOf(currentCustomName) }
    var iconPreset by remember { mutableStateOf(currentIconPreset) }
    var sysUiTrigger by remember { mutableStateOf(currentSystemUiTrigger) }
    var customIconB64 by remember { mutableStateOf(currentCustomIconBase64) }
    var donorPkg by remember { mutableStateOf(currentCustomIconDonorPkg) }
    var spoofSettings by remember { mutableStateOf(currentSpoofInSettings) }
    var dialerCodeInput by remember { mutableStateOf(currentCustomDialerCode) }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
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
                    .background(scheme.surfaceContainerHighest)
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
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "HollowX Stealth",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = "Hide or disguise HollowX and unlock via SystemUI",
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
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceVariant)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Close",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // SystemUI Emergency Trigger Card
            SolidStealthToggleCard(
                icon = Icons.Default.Tune,
                title = "Direct SystemUI Trigger",
                subtitle = "Long-press the Date in SystemUI Quick Settings or tap the Quick Settings tile to open Hollow when hidden.",
                checked = sysUiTrigger,
                onCheckedChange = { sysUiTrigger = it }
            )

            // Custom Secret Dialer Code Card
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "CUSTOM DIALER CODE",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = if (dialerCodeInput.isNotBlank()) {
                            "Dial *#*#${dialerCodeInput}#*#* in Phone app to open Hollow when hidden."
                        } else {
                            "Set your own numeric code to open Hollow from the Phone dialer (leave blank to disable)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = dialerCodeInput,
                        onValueChange = { raw ->
                            dialerCodeInput = raw.filter { it.isDigit() }.take(12)
                        },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        placeholder = {
                            Text(
                                text = "Enter digits (e.g. 8899)",
                                color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        prefix = {
                            Text(
                                text = "*#*#",
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        },
                        suffix = {
                            Text(
                                text = "#*#*",
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = scheme.primary,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = scheme.surfaceVariant,
                            unfocusedContainerColor = scheme.surfaceVariant,
                            focusedTextColor = scheme.onSurface,
                            unfocusedTextColor = scheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Section 1: Visibility Modes (M3E Grouped Stack)
            Text(
                text = "VISIBILITY MODE",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                LauncherVisibilityMode.entries.forEachIndexed { idx, option ->
                    val isSelected = mode == option
                    val rowShape = groupedRowShape(
                        isTop = idx == 0,
                        isBottom = idx == LauncherVisibilityMode.entries.lastIndex
                    )
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) scheme.surfaceContainerHigh else scheme.surface
                        ),
                        shape = rowShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .clickable { mode = option }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isSelected) scheme.primary else scheme.surfaceContainerHigh)
                            ) {
                                Icon(
                                    imageVector = when (option) {
                                        LauncherVisibilityMode.VISIBLE -> Icons.Default.Visibility
                                        LauncherVisibilityMode.DISGUISED -> Icons.Default.Calculate
                                        LauncherVisibilityMode.HIDDEN -> Icons.Default.VisibilityOff
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) scheme.onPrimary else scheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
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

            // Section 2: Disguise Options (when DISGUISED)
            if (mode == LauncherVisibilityMode.DISGUISED) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "CUSTOM APP NAME",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it },
                            textStyle = MaterialTheme.typography.bodyMedium,
                            placeholder = {
                                Text(
                                    "Enter custom app name...",
                                    color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = scheme.primary,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = scheme.surfaceVariant,
                                unfocusedContainerColor = scheme.surfaceVariant,
                                focusedTextColor = scheme.onSurface,
                                unfocusedTextColor = scheme.onSurface
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (onDecodeImageUri != null) {
                            HorizontalDivider(color = scheme.surfaceContainerHigh)

                            Text(
                                text = "CUSTOM ICON",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurfaceVariant
                            )

                            Button(
                                onClick = {
                                    imagePickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) scheme.primary else scheme.surfaceContainerHigh,
                                    contentColor = if (iconPreset == DisguiseIconPreset.CUSTOM_IMAGE) scheme.onPrimary else scheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Pick Custom Icon from Gallery", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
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
                    .padding(top = 4.dp, bottom = 24.dp),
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
                    Text("Cancel", color = scheme.onSurface, style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = {
                        onSave(
                            mode,
                            customName,
                            iconPreset,
                            sysUiTrigger,
                            customIconB64,
                            donorPkg,
                            spoofSettings,
                            dialerCodeInput.filter { it.isDigit() }
                        )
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
                ) {
                    Text("Save Stealth", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

private object DisguiseIconBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(64) {}

    fun getOrDecode(b64: String): ImageBitmap? {
        if (b64.isBlank()) return null
        val key = "${b64.length}:${b64.hashCode()}"
        synchronized(cache) {
            cache.get(key)?.let { return it }
        }
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            if (bmp != null) {
                synchronized(cache) {
                    cache.put(key, bmp)
                }
            }
            bmp
        } catch (_: Throwable) {
            null
        }
    }
}

private fun decodeBase64ToImageBitmap(b64: String): ImageBitmap? = DisguiseIconBitmapCache.getOrDecode(b64)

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
        shape = RoundedCornerShape(16.dp),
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
                    .padding(vertical = 2.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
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
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { isExpanded = !isExpanded },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Remove Work Icon Badge",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = removeWorkBadge,
                        onCheckedChange = onToggleRemoveWorkBadge,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = scheme.onPrimary,
                            checkedTrackColor = scheme.primary,
                            uncheckedThumbColor = scheme.onSurfaceVariant,
                            uncheckedTrackColor = scheme.surfaceContainerHigh,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.testTag("switch_remove_work_badge")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Hide Work Tab & Work Folders",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = hideWorkTab,
                        onCheckedChange = onToggleHideWorkTab,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = scheme.onPrimary,
                            checkedTrackColor = scheme.primary,
                            uncheckedThumbColor = scheme.onSurfaceVariant,
                            uncheckedTrackColor = scheme.surfaceContainerHigh,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.testTag("switch_hide_work_tab")
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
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
        shape = RoundedCornerShape(16.dp),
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
                    .padding(vertical = 2.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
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
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { isExpanded = !isExpanded },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Remove Cloned Icon Badge",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = removeClonedBadge,
                        onCheckedChange = onToggleRemoveClonedBadge,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = scheme.onPrimary,
                            checkedTrackColor = scheme.primary,
                            uncheckedThumbColor = scheme.onSurfaceVariant,
                            uncheckedTrackColor = scheme.surfaceContainerHigh,
                            uncheckedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier.testTag("switch_remove_cloned_badge")
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        }
    }
}
