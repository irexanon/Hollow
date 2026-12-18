package com.hollow.app.isolation.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.ui.components.AuditActionBadge
import com.hollow.app.isolation.ui.components.HollowSectionLabel
import com.hollow.app.isolation.ui.components.LsposedStatusBanner
import com.hollow.app.isolation.ui.components.m3eSpringPress
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.util.friendlyPathSummary
import com.hollow.app.ui.theme.StatusActiveContainer
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusErrorContainer
import com.hollow.app.ui.theme.StatusErrorRed
import com.hollow.app.ui.theme.StatusWarningAmber
import com.hollow.app.ui.theme.StatusWarningContainer

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onNavigateToAppHider: () -> Unit = {},
    onNavigateToDeviceSpoofer: () -> Unit = {},
    onNavigateToGpsSpoofer: () -> Unit = {},
    onNavigateToTerminal: () -> Unit,
    onNavigateToAudit: () -> Unit,
    onNavigateToVpnProxy: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()
    val isRootActive by viewModel.isRootActive.collectAsState()
    val isCheckingDiagnostics by viewModel.isCheckingDiagnostics.collectAsState()
    val hiddenOrDisguisedCount by viewModel.hiddenOrDisguisedCount.collectAsState()
    val identitySpoofedCount by viewModel.identitySpoofedCount.collectAsState()
    val locationSpoofedCount by viewModel.locationSpoofedCount.collectAsState()
    val recentLogs by viewModel.recentAuditLogs.collectAsState()
    val rootStatus by viewModel.rootStatus.collectAsState()
    val hookStatus by viewModel.hookStatus.collectAsState()
    val selinuxStatus by viewModel.selinuxStatus.collectAsState()
    val systemMounts by viewModel.systemMounts.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val allApps by viewModel.allInstalledApps.collectAsState()
    val activeServer = settings.activeServer
    val isVpnOn = settings.vpnTunnelEnabled && activeServer != null
    val routedAppsCount = remember(allApps) { allApps.count { it.vpnProxyEnabled } }
    val bentoCardMinHeight = if (LocalDensity.current.fontScale > 1.35f) 132.dp else 108.dp

    var showDiagnosticsSheet by remember { mutableStateOf(false) }

    // Live Detection 1: Immediately re-check Root & LSPosed whenever the user returns to the app (ON_RESUME)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Live Detection 2: Periodic background heartbeat every 20 seconds only while RESUMED
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(20_000L)
                viewModel.refreshDiagnostics()
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("dashboard_screen"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "lsposed_banner") {
            LsposedStatusBanner(
                isLsposedActive = isLsposedActive,
                isRootActive = isRootActive,
                isChecking = isCheckingDiagnostics,
                onToggle = { showDiagnosticsSheet = true },
                onRefresh = { viewModel.refreshDiagnostics() }
            )
        }

        // Section Label: Modules
        item(key = "section_core_modules") {
            HollowSectionLabel(text = "Modules")
        }

        // Bento Row 1: Hide App & Identity
        item(key = "bento_row_1") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                BentoModuleTile(
                    title = "Hide App",
                    subtitle = if (hiddenOrDisguisedCount == 0) {
                        "Launcher & SystemUI stealth"
                    } else {
                        "$hiddenOrDisguisedCount app${if (hiddenOrDisguisedCount == 1) "" else "s"} disguised"
                    },
                    badgeText = "$hiddenOrDisguisedCount",
                    icon = Icons.Default.VisibilityOff,
                    onClick = onNavigateToAppHider,
                    testTag = "card_hide_disguise_apps",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = bentoCardMinHeight)
                )

                BentoModuleTile(
                    title = "Identity",
                    subtitle = if (identitySpoofedCount == 0) {
                        "IMEI, Android ID & Build spoof"
                    } else {
                        "$identitySpoofedCount app${if (identitySpoofedCount == 1) "" else "s"} isolated"
                    },
                    badgeText = "$identitySpoofedCount",
                    icon = Icons.Default.Fingerprint,
                    onClick = onNavigateToDeviceSpoofer,
                    testTag = "card_device_spoofer",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = bentoCardMinHeight)
                )
            }
        }

        // Bento Row 2: Virtual GPS & VPN/Proxy Core
        item(key = "bento_row_2") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                BentoModuleTile(
                    title = "GPS",
                    subtitle = if (locationSpoofedCount == 0) {
                        "Mock coordinates & teleport"
                    } else {
                        "$locationSpoofedCount app${if (locationSpoofedCount == 1) "" else "s"} teleported"
                    },
                    badgeText = "$locationSpoofedCount",
                    icon = Icons.Default.GpsFixed,
                    onClick = onNavigateToGpsSpoofer,
                    testTag = "card_gps_spoofer",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = bentoCardMinHeight)
                )

                BentoModuleTile(
                    title = "VPN & Proxy",
                    subtitle = when {
                        isVpnOn && activeServer != null && settings.connectWholeDevice ->
                            "[${activeServer.countryCode}] Whole Device"
                        isVpnOn && activeServer != null ->
                            "[${activeServer.countryCode}] $routedAppsCount Routed"
                        activeServer != null ->
                            "${activeServer.protocol.name} • ${activeServer.host}"
                        else ->
                            "Import VLESS / VMess"
                    },
                    badgeText = if (isVpnOn) "ON" else "OFF",
                    badgeAccentColor = if (isVpnOn) StatusActiveGreen else null,
                    badgeContainerColor = if (isVpnOn) {
                        if (isDark) StatusActiveContainer else StatusActiveGreen.copy(alpha = 0.14f)
                    } else null,
                    icon = Icons.Default.Public,
                    onClick = onNavigateToVpnProxy,
                    testTag = "dashboard_vpn_card",
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = bentoCardMinHeight)
                )
            }
        }

        // Section Label: Logs
        item(key = "section_audit_logs") {
            HollowSectionLabel(text = "Activity")
        }

        // Compact Logs Action Card
        item(key = "card_activity_log") {
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .m3eSpringPress(pressedScale = 0.98f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onNavigateToAudit() }
                    .testTag("dashboard_activity_log_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.surfaceContainerHigh)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Logs",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Logs",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurface
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = scheme.surfaceContainerHigh
                            ) {
                                Text(
                                    text = "${recentLogs.size} events",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        val latestLog = recentLogs.firstOrNull()
                        val logPreview = remember(latestLog) {
                            if (latestLog == null) {
                                "Live security audit trail is clear"
                            } else {
                                val detail = latestLog.details.trim().ifBlank {
                                    friendlyPathSummary(latestLog.requestedPath)
                                }
                                "${latestLog.appName.ifBlank { latestLog.packageName }} • $detail"
                            }
                        }
                        Text(
                            text = logPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open Logs",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    if (showDiagnosticsSheet) {
        LsposedDiagnosticsBottomSheet(
            isLsposedActive = isLsposedActive,
            isRootActive = isRootActive,
            rootStatus = rootStatus,
            hookStatusSummary = hookStatus.summary,
            hookVersion = hookStatus.hookVersion,
            selinuxStatus = selinuxStatus,
            mountCount = systemMounts.size,
            onTestRoot = { viewModel.testRootAccess() },
            onRefresh = { viewModel.refreshDiagnostics() },
            onOpenMounts = onNavigateToTerminal,
            onDismiss = { showDiagnosticsSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LsposedDiagnosticsBottomSheet(
    isLsposedActive: Boolean,
    isRootActive: Boolean,
    rootStatus: String,
    hookStatusSummary: String,
    hookVersion: Int,
    selinuxStatus: String,
    mountCount: Int,
    onTestRoot: () -> Unit,
    onRefresh: () -> Unit,
    onOpenMounts: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val isFullyActive = isLsposedActive && isRootActive
    val isPartialActive = isLsposedActive || isRootActive

    val headerIcon = when {
        isFullyActive -> Icons.Default.CheckCircle
        isPartialActive -> Icons.Default.Warning
        else -> Icons.Default.ErrorOutline
    }
    val headerIconTint = when {
        isFullyActive -> StatusActiveGreen
        isPartialActive -> StatusWarningAmber
        else -> StatusErrorRed
    }
    val headerIconBg = when {
        isFullyActive -> if (isDark) StatusActiveContainer else StatusActiveGreen.copy(alpha = 0.14f)
        isPartialActive -> if (isDark) StatusWarningContainer else StatusWarningAmber.copy(alpha = 0.14f)
        else -> if (isDark) StatusErrorContainer else StatusErrorRed.copy(alpha = 0.14f)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(headerIconBg)
                ) {
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = headerIconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isFullyActive -> "Root & LSPosed Active"
                            isRootActive && !isLsposedActive -> "LSPosed Module Inactive"
                            !isRootActive && isLsposedActive -> "Root Access Missing"
                            else -> "Root & LSPosed Inactive"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = when {
                            isFullyActive -> "All hooks & root privileges verified"
                            isRootActive && !isLsposedActive -> "Enable Hollow in LSPosed Manager & reboot"
                            !isRootActive && isLsposedActive -> "Grant Superuser access in Magisk / KernelSU"
                            else -> "Activate Root & enable Hollow in LSPosed"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = headerIconTint
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Diagnostics",
                        tint = scheme.onSurfaceVariant
                    )
                }
            }

            // Diagnostic Card 1: Root & SU
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isRootActive) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (isRootActive) StatusActiveGreen else StatusErrorRed,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isRootActive) "ROOT ACTIVE" else "ROOT NOT ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isRootActive) StatusActiveGreen else StatusErrorRed
                            )
                        }
                        Button(
                            onClick = onTestRoot,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "Request Root",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = rootStatus,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface
                    )
                    if (!isRootActive) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Tap 'Request Root' or enable Superuser for Hollow in Magisk / KernelSU / APatch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Diagnostic Card 2: LSPosed Module Status
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isLsposedActive) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = if (isLsposedActive) StatusActiveGreen else StatusErrorRed,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isLsposedActive) "LSPOSED MODULE ACTIVE" else "LSPOSED MODULE NOT ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isLsposedActive) StatusActiveGreen else StatusErrorRed
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = hookStatusSummary,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isLsposedActive) {
                            "Module Spec v$hookVersion • IPC & SharedPreferences Bridge Active"
                        } else {
                            "How to activate: Open LSPosed Manager → Modules → Enable 'Hollow' → Select System Framework & target apps → Reboot."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            // Diagnostic Card 3: SELinux & Mounts
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SYSTEM NAMESPACES",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "SELinux: $selinuxStatus • $mountCount Mounts",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onOpenMounts()
                            },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = scheme.surfaceContainerHigh,
                                contentColor = scheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 34.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "Inspect",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoModuleTile(
    title: String,
    subtitle: String,
    badgeText: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    badgeAccentColor: Color? = null,
    badgeContainerColor: Color? = null
) {
    val scheme = MaterialTheme.colorScheme
    val animatedBadgeContainer by animateColorAsState(
        targetValue = badgeContainerColor ?: scheme.surfaceContainerHigh,
        animationSpec = tween(240),
        label = "tile_badge_bg_$testTag"
    )
    val animatedBadgeContent by animateColorAsState(
        targetValue = badgeAccentColor ?: scheme.onSurfaceVariant,
        animationSpec = tween(240),
        label = "tile_badge_fg_$testTag"
    )
    val animatedIconTint by animateColorAsState(
        targetValue = badgeAccentColor ?: scheme.onSurface,
        animationSpec = tween(240),
        label = "tile_icon_tint_$testTag"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .m3eSpringPress(pressedScale = 0.97f)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(scheme.surfaceContainerHigh)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = animatedIconTint,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Surface(
                    color = animatedBadgeContainer,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        AnimatedContent(
                            targetState = badgeText,
                            transitionSpec = {
                                (fadeIn() + scaleIn(initialScale = 0.85f)).togetherWith(fadeOut())
                            },
                            label = "tile_badge_$testTag"
                        ) { value ->
                            Text(
                                text = value,
                                style = MaterialTheme.typography.labelSmall,
                                color = animatedBadgeContent,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = animatedBadgeContent,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

