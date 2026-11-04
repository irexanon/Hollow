package com.hollow.app.isolation.feature.vpn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.R
import com.hollow.app.isolation.feature.settings.SettingsViewModel
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.JakartaFontFamily
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnProxyScreen(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val settings by viewModel.settings.collectAsState()
    val allApps by viewModel.allInstalledApps.collectAsState()

    val activeServer = settings.activeServer
    val isConnected = settings.vpnTunnelEnabled && activeServer != null
    val allServers = settings.allProxyServers
    val routedAppsCount = remember(allApps) { allApps.count { it.vpnProxyEnabled } }
    val liveLatency by viewModel.liveLatencyMs.collectAsState()
    val xrayVersion by viewModel.xrayVersion.collectAsState()
    val isNetProxyDetected by viewModel.isNetProxyModuleDetectedFlow.collectAsState()
    val isTproxySupported by viewModel.isTproxySupportedFlow.collectAsState()

    var showServerSheet by remember { mutableStateOf(false) }
    var showSplitTunnelSheet by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showIptablesSheet by remember { mutableStateOf(false) }
    var iptablesRulesText by remember { mutableStateOf("") }
    var showOemFixDialog by remember { mutableStateOf(false) }
    var oemFixResultText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    // Navigation back handler
    BackHandler {
        when {
            showOemFixDialog -> showOemFixDialog = false
            showIptablesSheet -> showIptablesSheet = false
            showSplitTunnelSheet -> showSplitTunnelSheet = false
            showServerSheet -> showServerSheet = false
            else -> onBack()
        }
    }

    // Modern glowing halo animation around connect button
    val buttonGlowColor by animateColorAsState(
        targetValue = if (isConnected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.35f),
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "buttonGlowColor"
    )
    val buttonRingSize by animateDpAsState(
        targetValue = if (isConnected) 148.dp else 138.dp,
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "buttonRingSize"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 16.dp)
            .testTag("vpn_proxy_screen")
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // Top Minimalist Header Bar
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
                    onClick = onBack,
                    modifier = Modifier.size(38.dp).testTag("vpn_proxy_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = scheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Image(
                    painter = painterResource(id = R.drawable.ic_hollow_brand_logo),
                    contentDescription = "Hollow Logo",
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Hollow VPN & Proxy",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = if (isConnected) "Encrypted tunnel active" else "Disconnected",
                        fontSize = 11.sp,
                        color = if (isConnected) scheme.primary else scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            // Quick Add Node action button
            IconButton(
                onClick = { showImportDialog = true },
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHigh)
                    .testTag("btn_import_node")
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Server Node",
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            // HERO CARD: Status & Big Power Button
            item(key = "hero_card") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isConnected) scheme.primary.copy(alpha = 0.5f) else scheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        if (isConnected) scheme.primary.copy(alpha = 0.12f) else Color.Transparent,
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(vertical = 24.dp, horizontal = 20.dp)
                    ) {
                        // Status Badge
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (isConnected) scheme.primaryContainer
                                    else scheme.surfaceContainerHigh
                                )
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isConnected) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = null,
                                    tint = if (isConnected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isConnected) "Connected" else "Disconnected",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp,
                                    color = if (isConnected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Large Modern Circular Power Button with Ambient Ring & Pulsing Ripple Animations
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(buttonRingSize)
                        ) {
                            if (isConnected) {
                                val infiniteTransition = rememberInfiniteTransition(label = "vpnPulse")
                                val pulseScale1 by infiniteTransition.animateFloat(
                                    initialValue = 1f,
                                    targetValue = 1.42f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(1800, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "pulseScale1"
                                )
                                val pulseAlpha1 by infiniteTransition.animateFloat(
                                    initialValue = 0.55f,
                                    targetValue = 0f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(1800, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "pulseAlpha1"
                                )
                                val pulseScale2 by infiniteTransition.animateFloat(
                                    initialValue = 1f,
                                    targetValue = 1.42f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(1800, delayMillis = 900, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "pulseScale2"
                                )
                                val pulseAlpha2 by infiniteTransition.animateFloat(
                                    initialValue = 0.55f,
                                    targetValue = 0f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(1800, delayMillis = 900, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "pulseAlpha2"
                                )
                                // Radiating pulse ripple 1
                                Box(
                                    modifier = Modifier
                                        .size(118.dp)
                                        .graphicsLayer {
                                            scaleX = pulseScale1
                                            scaleY = pulseScale1
                                            alpha = pulseAlpha1
                                        }
                                        .clip(CircleShape)
                                        .border(2.dp, scheme.primary, CircleShape)
                                        .background(scheme.primary.copy(alpha = 0.16f))
                                )
                                // Radiating pulse ripple 2
                                Box(
                                    modifier = Modifier
                                        .size(118.dp)
                                        .graphicsLayer {
                                            scaleX = pulseScale2
                                            scaleY = pulseScale2
                                            alpha = pulseAlpha2
                                        }
                                        .clip(CircleShape)
                                        .border(1.5.dp, scheme.primary, CircleShape)
                                        .background(scheme.primary.copy(alpha = 0.12f))
                                )
                            }

                            // Outer ambient halo
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .border(
                                        width = if (isConnected) 3.dp else 1.5.dp,
                                        color = buttonGlowColor,
                                        shape = CircleShape
                                    )
                                    .background(
                                        if (isConnected) scheme.primary.copy(alpha = 0.08f) else Color.Transparent
                                    )
                            )

                            // Inner Power Button
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(118.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isConnected) scheme.primary else scheme.surfaceContainerHigh
                                    )
                                    .clickable {
                                        if (activeServer == null) {
                                            showImportDialog = true
                                        } else {
                                            viewModel.setVpnTunnelEnabled(!isConnected)
                                        }
                                    }
                                    .testTag("vpn_power_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PowerSettingsNew,
                                    contentDescription = if (isConnected) "Disconnect" else "Connect",
                                    tint = if (isConnected) scheme.onPrimary else scheme.primary,
                                    modifier = Modifier.size(46.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // IP & Location details
                        Text(
                            text = if (isConnected && activeServer != null) "${activeServer.host}:${activeServer.port}"
                            else if (activeServer != null) "${activeServer.host}:${activeServer.port}"
                            else "No proxy node configured",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = if (activeServer != null) FontFamily.Monospace else JakartaFontFamily
                        )
                        Text(
                            text = if (isConnected && activeServer != null) {
                                "${activeServer.name} • ${activeServer.protocol.badge}"
                            } else if (activeServer != null) {
                                "${activeServer.name} • Tap power button to connect"
                            } else {
                                "Tap + above or card below to import node"
                            },
                            fontSize = 12.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )

                        if (isConnected) {
                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(12.dp))

                            // Telemetry metrics row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "LATENCY",
                                        fontSize = 10.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val effLatency = if (liveLatency > 0) liveLatency else (activeServer?.latencyMs ?: 0)
                                        Text(
                                            text = if (effLatency > 0) "$effLatency " else "-- ",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = scheme.primary,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Text(
                                            text = "ms",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF007AFF),
                                            fontFamily = JakartaFontFamily
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "PROTOCOL",
                                        fontSize = 10.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = activeServer?.protocol?.badge ?: "VLESS",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "ROUTING",
                                        fontSize = 10.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = if (settings.connectWholeDevice || routedAppsCount == 0) "Whole Device" else "$routedAppsCount Apps",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // SERVER LOCATION SELECTOR CARD
            item(key = "server_selector") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            if (allServers.isEmpty()) {
                                showImportDialog = true
                            } else {
                                showServerSheet = true
                            }
                        }
                        .testTag("card_change_server")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(scheme.primaryContainer)
                        ) {
                            if (activeServer != null) {
                                Text(
                                    text = activeServer.countryCode,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = scheme.onPrimaryContainer,
                                    fontFamily = FontFamily.Monospace
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = scheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeServer?.name ?: "Import Proxy Node",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = if (activeServer != null) {
                                    "${activeServer.protocol.badge} • ${activeServer.host}:${activeServer.port}"
                                } else {
                                    "Tap to paste vless://, vmess://, or ss:// link"
                                },
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = if (activeServer != null) FontFamily.Monospace else JakartaFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (activeServer != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color(0xFF007AFF).copy(alpha = 0.12f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val badgeLatency = if (liveLatency > 0) liveLatency else activeServer.latencyMs
                                    Text(
                                        text = if (badgeLatency > 0) "$badgeLatency " else "-- ",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "ms",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF007AFF),
                                        fontFamily = JakartaFontFamily
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Change Server",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            // CONNECT WHOLE DEVICE (TOP PRIORITY ROUTING SWITCH)
            item(key = "whole_device") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(
                        1.dp,
                        if (settings.connectWholeDevice) scheme.primary.copy(alpha = 0.6f) else scheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("card_connect_whole_device")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (settings.connectWholeDevice) scheme.primaryContainer else scheme.surfaceContainerHigh)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = if (settings.connectWholeDevice) scheme.onPrimaryContainer else scheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Connect Whole Device",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = "Tunnel all system apps & whole phone traffic without touching per-app settings",
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily,
                                lineHeight = 14.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = settings.connectWholeDevice,
                            onCheckedChange = { viewModel.toggleConnectWholeDevice(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = scheme.onPrimary,
                                checkedTrackColor = scheme.primary
                            ),
                            modifier = Modifier.testTag("switch_connect_whole_device")
                        )
                    }
                }
            }

            // PER-APP SPLIT TUNNELING CARD
            item(key = "split_tunneling") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { showSplitTunnelSheet = true }
                        .testTag("card_split_tunneling")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(scheme.secondaryContainer)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = scheme.onSecondaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Split Tunneling",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = if (settings.connectWholeDevice) {
                                    "Whole Device mode active (tunnels all phone traffic)"
                                } else if (routedAppsCount > 0) {
                                    "$routedAppsCount app${if (routedAppsCount == 1) "" else "s"} isolated into VPN tunnel"
                                } else {
                                    "Tap to select which apps route through VPN"
                                },
                                fontSize = 11.sp,
                                color = if (settings.connectWholeDevice || routedAppsCount > 0) scheme.primary else scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { showSplitTunnelSheet = true },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (settings.connectWholeDevice) "Whole Device" else if (routedAppsCount > 0) "$routedAppsCount Apps" else "Select",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
            }

            // ROOT ADVANCED TUNNELING SUITE (NetProxy-Magisk Architecture)
            item(key = "root_tunneling_suite") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("card_root_tunneling_suite")
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "ROOT TUNNELING SUITE",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.8.sp,
                                    color = scheme.primary,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                            // NetProxy & libxray.so indicator badge
                            Surface(
                                color = Color(0xFF1B5E20).copy(alpha = 0.2f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    1.dp,
                                    Color(0xFF4CAF50).copy(alpha = 0.6f)
                                )
                            ) {
                                Text(
                                    text = if (isNetProxyDetected) "NetProxy Magisk Active" else "libxray.so Bundled",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF4CAF50),
                                    fontFamily = JakartaFontFamily,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Kernel & Engine telemetry strip
                        Surface(
                            color = scheme.surfaceContainerHighest.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isTproxySupported) "Kernel TPROXY: Supported (TCP+UDP)" else "Kernel TPROXY: Fallback to REDIRECT",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isTproxySupported) scheme.primary else scheme.onSurfaceVariant,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "Table 2025",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurfaceVariant,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Text(
                                    text = "Engine: $xrayVersion",
                                    fontSize = 10.sp,
                                    color = scheme.primary,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // 1. PROXY MODE SELECTOR (AUTO / TPROXY / REDIRECT)
                        Text(
                            text = "TRANSPARENT PROXY MODE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val modes = listOf("AUTO" to "Auto Probe", "TPROXY" to "TPROXY", "REDIRECT" to "REDIRECT")
                            modes.forEach { (modeKey, label) ->
                                val isSelected = settings.proxyMode == modeKey
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.setProxyMode(modeKey) },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            fontFamily = JakartaFontFamily
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = scheme.primaryContainer,
                                        selectedLabelColor = scheme.onPrimaryContainer
                                    ),
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }
                        Text(
                            text = when (settings.proxyMode) {
                                "TPROXY" -> "TPROXY: Intercepts TCP & UDP on port 10810 via fwmark 20 / table 2025 policy routing."
                                "REDIRECT" -> "REDIRECT: Intercepts TCP via NAT PREROUTING/OUTPUT to port 10810."
                                else -> "AUTO: Probes kernel socket support for TPROXY; falls back to REDIRECT if unavailable."
                            },
                            fontSize = 10.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily,
                            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(10.dp))

                        // 2. APP FILTER MODE (BLACKLIST vs WHITELIST)
                        Text(
                            text = "APP ROUTING FILTER",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val filterModes = listOf(
                                "BLACKLIST" to "Blacklist (Bypass Selected)",
                                "WHITELIST" to "Whitelist (Route Selected)"
                            )
                            filterModes.forEach { (fKey, label) ->
                                val isSelected = settings.appFilterMode == fKey
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.setAppFilterMode(fKey) },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            fontFamily = JakartaFontFamily
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = scheme.primaryContainer,
                                        selectedLabelColor = scheme.onPrimaryContainer
                                    ),
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }
                        Text(
                            text = if (settings.appFilterMode == "WHITELIST") {
                                "Whitelist: Only apps marked in Split Tunneling route through proxy; rest direct."
                            } else {
                                "Blacklist: Whole phone routes through proxy except apps marked in Split Tunneling."
                            },
                            fontSize = 10.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily,
                            modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        // 3. NETPROXY ADVANCED TOGGLES
                        VpnOptionRow(
                            title = "Block QUIC (UDP 443)",
                            description = "Forces Chrome, YouTube & apps to fallback to TCP TLS, ensuring 100% proxy interception",
                            checked = settings.blockQuic,
                            onCheckedChange = { viewModel.toggleBlockQuic(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Tethering / Hotspot Proxy",
                            description = "Route connected Wi-Fi hotspot and USB tethering clients through the proxy via IP forwarding",
                            checked = settings.proxyTethering,
                            onCheckedChange = { viewModel.toggleProxyTethering(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "IPv6 Leak Shield",
                            description = "Set sysctl net.ipv6.conf.all.disable_ipv6=1 to prevent ISP leaks; restored on disconnect",
                            checked = settings.disableIpv6OnVpn,
                            onCheckedChange = { viewModel.toggleDisableIpv6(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "OnePlus & REDMAGIC GMS Fix",
                            description = "Auto-clear OEM firewall chains (ColorOS 15/16 fw_INPUT/OUTPUT, ZTE zte_fw_gms) blocking Play Store",
                            checked = settings.onePlusA16FixEnabled,
                            onCheckedChange = { viewModel.toggleOnePlusA16Fix(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "DNS Leak Protection",
                            description = "Redirect UDP port 53 through transparent proxy resolver via iptables to eliminate ISP tracking",
                            checked = settings.rootDnsLeakProtection,
                            onCheckedChange = { viewModel.toggleRootDnsLeak(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Bypass Local Subnets (LAN)",
                            description = "Exclude RFC 1918 & carrier-grade NAT subnets so local printers & NAS remain reachable",
                            checked = settings.rootBypassLan,
                            onCheckedChange = { viewModel.toggleRootBypassLan(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "TCP BBR Congestion Control",
                            description = "Enforce kernel BBR rate pacing (sysctl) for high throughput and reduced packet loss",
                            checked = settings.rootTcpBbr,
                            onCheckedChange = { viewModel.toggleRootTcpBbr(it) }
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // ACTION BUTTONS ROW
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val output = viewModel.runOemFirewallFix()
                                        oemFixResultText = output
                                        showOemFixDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = "Flush OEM Fix",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = JakartaFontFamily
                                )
                            }

                            Button(
                                onClick = {
                                    scope.launch {
                                        iptablesRulesText = viewModel.inspectIptablesRules()
                                        showIptablesSheet = true
                                    }
                                },
                                modifier = Modifier.weight(1.3f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Inspect Routing",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                        }
                    }
                }
            }

            // ADVANCED SECURITY TOGGLES
            item(key = "security_leak_protection") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "SECURITY & LEAK PROTECTION",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        VpnOptionRow(
                            title = "Kill Switch",
                            description = "Block all internet traffic if the VPN drops unexpectedly",
                            checked = settings.vpnKillSwitchEnabled,
                            onCheckedChange = { viewModel.toggleVpnGlobalKillSwitch(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Hide VPN & Proxy from Apps",
                            description = "Mask TUN interfaces and proxy sockets from banking & detector apps",
                            checked = settings.hideVpnConnection,
                            onCheckedChange = {
                                viewModel.updateProxyingSuiteOptions(hideVpnConn = it)
                            }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Match Timezone to Exit IP",
                            description = "Automatically spoof system timezone to match VPN server location",
                            checked = settings.matchTimezoneWithIpGlobal,
                            onCheckedChange = {
                                viewModel.updateProxyingSuiteOptions(matchTzWithIp = it)
                            }
                        )
                    }
                }
            }
        }
    }

    // LIVE IPTABLES RULES BOTTOM SHEET
    if (showIptablesSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showIptablesSheet = false },
            sheetState = sheetState,
            containerColor = scheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Kernel iptables Rules",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    IconButton(onClick = { showIptablesSheet = false }) {
                        Icon(Icons.Default.Clear, contentDescription = "Close")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = scheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = iptablesRulesText,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.onSurface,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // OEM FIREWALL FIX RESULT DIALOG
    if (showOemFixDialog) {
        AlertDialog(
            onDismissRequest = { showOemFixDialog = false },
            title = {
                Text(
                    text = "OEM Firewall Cleanup",
                    fontWeight = FontWeight.Bold,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Surface(
                    color = scheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = oemFixResultText.ifBlank { "No blocked OEM rules detected." },
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showOemFixDialog = false }) {
                    Text("Done")
                }
            }
        )
    }

    // SERVER SELECTION BOTTOM SHEET
    if (showServerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showServerSheet = false },
            sheetState = sheetState,
            containerColor = scheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            var selectedProtoFilter by remember { mutableStateOf<VpnProtocol?>(null) }
            val filteredNodes = remember(allServers, selectedProtoFilter) {
                if (selectedProtoFilter == null) allServers
                else allServers.filter { it.protocol == selectedProtoFilter }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Select Server Node",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    TextButton(onClick = {
                        showServerSheet = false
                        showImportDialog = true
                    }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Node", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Protocol Filter Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedProtoFilter == null,
                        onClick = { selectedProtoFilter = null },
                        label = { Text("All Protocols", fontSize = 11.sp, fontFamily = JakartaFontFamily) },
                        shape = RoundedCornerShape(50)
                    )
                    listOf(VpnProtocol.VLESS, VpnProtocol.SOCKS5, VpnProtocol.HTTP, VpnProtocol.SHADOWSOCKS).forEach { proto ->
                        FilterChip(
                            selected = selectedProtoFilter == proto,
                            onClick = { selectedProtoFilter = proto },
                            label = { Text(proto.badge, fontSize = 11.sp, fontFamily = JakartaFontFamily) },
                            shape = RoundedCornerShape(50)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filteredNodes.isEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Public,
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "No Proxy Nodes Available",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = "Paste a vless://, vmess://, or ss:// configuration",
                                        fontSize = 11.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Button(
                                        onClick = {
                                            showServerSheet = false
                                            showImportDialog = true
                                        },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Import Node Link", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                                    }
                                }
                            }
                        }
                    }

                    items(filteredNodes, key = { it.id }) { server ->
                        val isCurrent = activeServer != null && server.id == activeServer.id
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) scheme.primaryContainer.copy(alpha = 0.5f)
                                else scheme.surfaceContainerLow
                            ),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = if (isCurrent) scheme.primary else scheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    viewModel.selectActiveProxyServer(server.id)
                                    showServerSheet = false
                                }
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
                                        .background(scheme.primaryContainer)
                                ) {
                                    Text(
                                        text = server.countryCode,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = scheme.onPrimaryContainer,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = server.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = "${server.protocol.badge} • ${server.host}:${server.port}",
                                        fontSize = 10.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (server.latencyMs > 0) "${server.latencyMs} " else "-- ",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "ms",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF007AFF),
                                        fontFamily = JakartaFontFamily
                                    )
                                }
                                val isCustomServer = settings.customProxyServers.any { it.id == server.id }
                                if (isCustomServer) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    IconButton(
                                        onClick = { viewModel.deleteCustomProxyServer(server.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Delete Node",
                                            tint = scheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // PER-APP SPLIT TUNNELING MODAL SHEET
    if (showSplitTunnelSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSplitTunnelSheet = false },
            sheetState = sheetState,
            containerColor = scheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            var searchAppQuery by remember { mutableStateOf("") }
            val filteredApps = remember(allApps, searchAppQuery) {
                if (searchAppQuery.isBlank()) allApps
                else allApps.filter {
                    it.appName.contains(searchAppQuery, ignoreCase = true) ||
                            it.packageName.contains(searchAppQuery, ignoreCase = true)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "Split Tunneling",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        Text(
                            text = "$routedAppsCount apps routed through VPN",
                            fontSize = 11.sp,
                            color = scheme.primary,
                            fontFamily = JakartaFontFamily
                        )
                    }
                    Row {
                        TextButton(onClick = { viewModel.setAllAppsVpnProxy(true, userAppsOnly = true) }) {
                            Text("Route All", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                        }
                        TextButton(onClick = { viewModel.setAllAppsVpnProxy(false) }) {
                            Text("Clear", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = searchAppQuery,
                    onValueChange = { searchAppQuery = it },
                    placeholder = { Text("Search installed apps...", fontSize = 12.sp, fontFamily = JakartaFontFamily) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchAppQuery.isNotEmpty()) {
                            IconButton(onClick = { searchAppQuery = "" }) {
                                Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredApps, key = { it.packageName }) { appInfo ->
                        val isAppRouted = appInfo.vpnProxyEnabled
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isAppRouted) scheme.primaryContainer.copy(alpha = 0.35f)
                                    else scheme.surfaceContainerLow
                                )
                                .clickable {
                                    viewModel.toggleAppVpnProxy(appInfo, !isAppRouted)
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 72)
                            if (iconBitmap != null) {
                                Image(
                                    bitmap = iconBitmap,
                                    contentDescription = null,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = appInfo.appName,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontFamily = JakartaFontFamily
                                )
                                Text(
                                    text = appInfo.packageName,
                                    fontSize = 10.sp,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = isAppRouted,
                                onCheckedChange = { viewModel.toggleAppVpnProxy(appInfo, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = scheme.onPrimary,
                                    checkedTrackColor = scheme.primary
                                ),
                                modifier = Modifier.scale(0.8f)
                            )
                        }
                    }
                }
            }
        }
    }

    // IMPORT NODE URI / SOCKS5 DIALOG
    if (showImportDialog) {
        var rawUri by remember { mutableStateOf("") }
        var isError by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "Import VPN / Proxy Node",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Paste a vless://, vmess://, ss://, or socks5://host:port URI to import:",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                    OutlinedTextField(
                        value = rawUri,
                        onValueChange = {
                            rawUri = it
                            isError = false
                        },
                        placeholder = { Text("vless://... or host:port", fontSize = 12.sp) },
                        isError = isError,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isError) {
                        Text(
                            text = "Invalid URI format. Please check and try again.",
                            color = scheme.error,
                            fontSize = 11.sp,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val success = viewModel.importProxyServerFromUri(rawUri)
                        if (success) {
                            showImportDialog = false
                        } else {
                            isError = true
                        }
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Import", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel", fontFamily = JakartaFontFamily)
                }
            }
        )
    }
}

@Composable
private fun VpnOptionRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                fontFamily = JakartaFontFamily
            )
            Text(
                text = description,
                fontSize = 11.sp,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontFamily = JakartaFontFamily
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary
            ),
            modifier = Modifier.scale(0.82f)
        )
    }
}
