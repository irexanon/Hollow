package com.hollow.app.isolation.feature.dashboard

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.ui.components.AuditActionBadge
import com.hollow.app.isolation.ui.components.LsposedStatusBanner
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.util.friendlyPathSummary
import com.hollow.app.ui.theme.JakartaFontFamily

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onNavigateToAppHider: () -> Unit = {},
    onNavigateToDeviceSpoofer: () -> Unit = {},
    onNavigateToGpsSpoofer: () -> Unit = {},
    onNavigateToAppCloner: () -> Unit = {},
    onNavigateToTerminal: () -> Unit,
    onNavigateToAudit: () -> Unit,
    onNavigateToVpnProxy: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()
    val isRootActive by viewModel.isRootActive.collectAsState()
    val isCheckingDiagnostics by viewModel.isCheckingDiagnostics.collectAsState()
    val hiddenOrDisguisedCount by viewModel.hiddenOrDisguisedCount.collectAsState()
    val identitySpoofedCount by viewModel.identitySpoofedCount.collectAsState()
    val locationSpoofedCount by viewModel.locationSpoofedCount.collectAsState()
    val sandboxAppsCount by viewModel.sandboxAppsCount.collectAsState()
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

    // Live Detection 2: Periodic background heartbeat every 6 seconds while Dashboard is visible
    LaunchedEffect(Unit) {
        while (true) {
            delay(6000L)
            viewModel.refreshDiagnostics()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("dashboard_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "lsposed_banner") {
            Spacer(modifier = Modifier.height(2.dp))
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
            Text(
                text = "MODULES",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.88.sp,
                color = Color(0xFF888888),
                fontFamily = JakartaFontFamily,
                modifier = Modifier.padding(top = 8.dp, start = 2.dp, bottom = 2.dp)
            )
        }

        // Bento Row 1: Hide App & Identity (2 cards side-by-side)
        item(key = "bento_row_1") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    modifier = Modifier.weight(1f)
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
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Bento Row 2: Virtual GPS & VPN/Proxy Core (2 cards side-by-side)
        item(key = "bento_row_2") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                    modifier = Modifier.weight(1f)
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
                    icon = Icons.Default.Public,
                    onClick = onNavigateToVpnProxy,
                    testTag = "dashboard_vpn_card",
                    modifier = Modifier.weight(1f)
                )
            }
        }


        // Bento Row 3: Dedicated Hollow Sandbox App Cloner
        item(key = "bento_row_3") {
            BentoModuleTile(
                title = "App Cloner",
                subtitle = if (sandboxAppsCount == 0) {
                    "Hollow Sandbox • Separate from Island & Phone Cloner"
                } else {
                    "$sandboxAppsCount app${if (sandboxAppsCount == 1) "" else "s"} cloned in Hollow Sandbox"
                },
                badgeText = "$sandboxAppsCount",
                icon = Icons.Default.ContentCopy,
                onClick = onNavigateToAppCloner,
                testTag = "card_app_cloner",
                modifier = Modifier.fillMaxWidth()
            )
        }


        // Section Label: Logs
        item(key = "section_audit_logs") {
            Text(
                text = "LOGS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.88.sp,
                color = Color(0xFF888888),
                fontFamily = JakartaFontFamily,
                modifier = Modifier.padding(top = 8.dp, start = 2.dp, bottom = 2.dp)
            )
        }

        // Horizontal Logs Action Card (bg-cardBg #131313, rounded-[1.75rem] 28.dp)
        item(key = "card_activity_log") {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF131313)),
                shape = RoundedCornerShape(28.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .clickable { onNavigateToAudit() }
                    .testTag("dashboard_activity_log_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF212121))
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Logs",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Logs",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF212121))
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${recentLogs.size} events",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF8A8A8A),
                                    fontFamily = JakartaFontFamily
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (recentLogs.isEmpty()) "Live security audit trail is clear" else "Tap to inspect intercepted events & timestamps",
                            fontSize = 12.sp,
                            color = Color(0xFF8A8A8A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = JakartaFontFamily
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open Logs",
                        tint = Color(0xFF8A8A8A),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(28.dp))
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
    val isFullyActive = isLsposedActive && isRootActive
    val isPartialActive = isLsposedActive || isRootActive

    val headerIcon = when {
        isFullyActive -> Icons.Default.CheckCircle
        isPartialActive -> Icons.Default.Warning
        else -> Icons.Default.ErrorOutline
    }
    val headerIconTint = when {
        isFullyActive -> Color(0xFF26AF6D)
        isPartialActive -> Color(0xFFFBBF24)
        else -> Color(0xFFF87171)
    }
    val headerIconBg = when {
        isFullyActive -> Color(0xFF0E1E16)
        isPartialActive -> Color(0xFF281F11)
        else -> Color(0xFF2A1414)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF131313),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(headerIconBg)
                ) {
                    Icon(
                        imageVector = headerIcon,
                        contentDescription = null,
                        tint = headerIconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isFullyActive -> "Root & LSPosed Active"
                            isRootActive && !isLsposedActive -> "LSPosed Module Inactive"
                            !isRootActive && isLsposedActive -> "Root Access Missing"
                            else -> "Root & LSPosed Inactive"
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily,
                        color = Color.White
                    )
                    Text(
                        text = when {
                            isFullyActive -> "All hooks & root privileges verified"
                            isRootActive && !isLsposedActive -> "Enable Hollow in LSPosed Manager & reboot"
                            !isRootActive && isLsposedActive -> "Grant Superuser access in Magisk / KernelSU"
                            else -> "Activate Root & enable Hollow in LSPosed"
                        },
                        fontSize = 12.sp,
                        color = headerIconTint,
                        fontFamily = JakartaFontFamily
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Diagnostics",
                        tint = Color(0xFF8A8A8A)
                    )
                }
            }

            // Diagnostic Card 1: Root & SU
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B1B)),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    1.dp,
                    if (isRootActive) Color(0xFF26AF6D).copy(alpha = 0.35f)
                    else Color(0xFFEF4444).copy(alpha = 0.40f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isRootActive) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = if (isRootActive) Color(0xFF26AF6D) else Color(0xFFF87171),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isRootActive) "ROOT ACTIVE" else "ROOT NOT ACTIVE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isRootActive) Color(0xFF26AF6D) else Color(0xFFF87171),
                                fontFamily = JakartaFontFamily
                            )
                        }
                        Button(
                            onClick = onTestRoot,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("Request Root", fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = rootStatus,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        fontFamily = JakartaFontFamily
                    )
                    if (!isRootActive) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Tap 'Request Root' or enable Superuser for Hollow in Magisk / KernelSU / APatch.",
                            fontSize = 11.5.sp,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            }

            // Diagnostic Card 2: LSPosed Module Status
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B1B)),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(
                    1.dp,
                    if (isLsposedActive) Color(0xFF26AF6D).copy(alpha = 0.35f)
                    else Color(0xFFEF4444).copy(alpha = 0.40f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isLsposedActive) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = if (isLsposedActive) Color(0xFF26AF6D) else Color(0xFFF87171),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isLsposedActive) "LSPOSED MODULE ACTIVE" else "LSPOSED MODULE NOT ACTIVE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isLsposedActive) Color(0xFF26AF6D) else Color(0xFFF87171),
                            fontFamily = JakartaFontFamily
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = hookStatusSummary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        fontFamily = JakartaFontFamily
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = if (isLsposedActive) {
                            "Module Spec v$hookVersion • IPC & SharedPreferences Bridge Active"
                        } else {
                            "How to activate: Open LSPosed Manager → Modules → Enable 'Hollow' → Select System Framework & target apps → Reboot."
                        },
                        fontSize = 11.5.sp,
                        color = Color(0xFF8A8A8A),
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            // Diagnostic Card 3: SELinux & Mounts
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1B1B1B)),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Text(
                                text = "SYSTEM NAMESPACES",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF8A8A8A),
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "SELinux: $selinuxStatus • $mountCount Mounts",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                fontFamily = JakartaFontFamily
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenMounts()
                            },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("Inspect", fontSize = 11.sp, fontFamily = JakartaFontFamily)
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
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131313)),
        shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .height(140.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF212121))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF212121))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = badgeText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = Color(0xFF8A8A8A),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Column {
                Text(
                    text = title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = Color(0xFF8A8A8A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
            }
        }
    }
}

