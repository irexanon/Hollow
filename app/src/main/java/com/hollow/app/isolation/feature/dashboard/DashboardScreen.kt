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
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VisibilityOff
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
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()
    val isRootActive by viewModel.isRootActive.collectAsState()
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

    var showDiagnosticsSheet by remember { mutableStateOf(false) }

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
                onToggle = { showDiagnosticsSheet = true }
            )
        }

        // Section Label: Core Protection Modules
        item(key = "section_core_modules") {
            Text(
                text = "CORE MODULES",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.88.sp,
                color = Color(0xFF888888),
                fontFamily = JakartaFontFamily,
                modifier = Modifier.padding(top = 12.dp, start = 2.dp, bottom = 2.dp)
            )
        }

        // Bento Row 1: Hide App & Privacy/Identity (2 cards side-by-side)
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
                    title = "Privacy & Identity",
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

        // Bento Row 2: Virtual GPS & V2Ray/Proxy Core (2 cards side-by-side)
        item(key = "bento_row_2") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                BentoModuleTile(
                    title = "Virtual GPS",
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
                    title = "V2Ray & Proxy",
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

        // Section Label: Audit & Activity
        item(key = "section_audit_logs") {
            Text(
                text = "AUDIT & SECURITY LOGS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.88.sp,
                color = Color(0xFF888888),
                fontFamily = JakartaFontFamily,
                modifier = Modifier.padding(top = 12.dp, start = 2.dp, bottom = 2.dp)
            )
        }

        // Horizontal Activity Log Action Card (bg-cardBg #131313, rounded-[1.75rem] 28.dp)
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
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF212121))
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = "Activity Log",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Activity Log",
                                fontSize = 17.sp,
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
                            fontSize = 13.sp,
                            color = Color(0xFF8A8A8A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = JakartaFontFamily
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "Open Activity Log",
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surface,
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
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isLsposedActive) scheme.primary.copy(alpha = 0.14f) else scheme.surfaceContainerHigh)
                ) {
                    Icon(
                        imageVector = if (isLsposedActive) Icons.Default.CheckCircle else Icons.Default.Shield,
                        contentDescription = null,
                        tint = if (isLsposedActive) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Framework & Root Security",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily,
                        color = scheme.onSurface
                    )
                    Text(
                        text = if (isLsposedActive) "Root & hooks active • Full protection" else "Standard mode • Ready to isolate apps",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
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
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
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
                        Text(
                            text = "ROOT PRIVILEGES",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Button(
                            onClick = onTestRoot,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("Test Root", fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = rootStatus,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            // Diagnostic Card 2: LSPosed Module Status
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "LSPOSED / VECTOR HOOKS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = hookStatusSummary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Module Spec v$hookVersion • IPC & SharedPreferences Bridge",
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            // Diagnostic Card 3: SELinux & Mounts
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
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
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "SELinux: $selinuxStatus • $mountCount Mounts",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSurface,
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
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF8A8A8A),
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.width(4.dp))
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
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = Color(0xFF8A8A8A),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
            }
        }
    }
}

