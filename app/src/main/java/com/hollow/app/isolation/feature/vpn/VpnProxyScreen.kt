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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.R
import com.hollow.app.isolation.feature.settings.SettingsViewModel
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.v2ray.BinaryDownloadState
import com.hollow.app.isolation.v2ray.PublicFetchState
import com.hollow.app.isolation.v2ray.PublicV2RayFetcher
import com.hollow.app.isolation.v2ray.XrayBinaryDownloader
import com.hollow.app.ui.theme.JakartaFontFamily
import kotlinx.coroutines.launch
import java.util.Locale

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
    val isV2RayRunning by viewModel.isV2RayRunning.collectAsState()
    val isConnecting by viewModel.isConnectingVpn.collectAsState()
    val isConnected = settings.vpnTunnelEnabled && isV2RayRunning && activeServer != null
    val allServers = settings.allProxyServers
    val routedAppsCount = remember(allApps) { allApps.count { it.vpnProxyEnabled } }
    val liveLatency by viewModel.liveLatencyMs.collectAsState()
    val xrayVersion by viewModel.xrayVersion.collectAsState()
    val isBinaryReady by viewModel.isBinaryReady.collectAsState()
    val binaryDownloadState by viewModel.binaryDownloadState.collectAsState()
    val showBinaryDownloadDialog by viewModel.showBinaryDownloadDialog.collectAsState()
    val vpnConnectionError by viewModel.vpnConnectionError.collectAsState()
    val publicFetchState by viewModel.publicFetchState.collectAsState()
    val isPingingServers by viewModel.isPingingServers.collectAsState()
    val isCleaningServers by viewModel.isCleaningServers.collectAsState()
    val isNetProxyDetected by viewModel.isNetProxyModuleDetectedFlow.collectAsState()
    val isTproxySupported by viewModel.isTproxySupportedFlow.collectAsState()

    var showServerSheet by remember { mutableStateOf(false) }
    var showSplitTunnelSheet by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showFetchDialog by remember { mutableStateOf(false) }
    var showIptablesSheet by remember { mutableStateOf(false) }
    var iptablesRulesText by remember { mutableStateOf("") }
    var showOemFixDialog by remember { mutableStateOf(false) }
    var oemFixResultText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    BackHandler {
        when {
            showBinaryDownloadDialog -> viewModel.closeBinaryDownloadDialog()
            vpnConnectionError != null -> viewModel.dismissVpnConnectionError()
            showFetchDialog -> showFetchDialog = false
            showOemFixDialog -> showOemFixDialog = false
            showIptablesSheet -> showIptablesSheet = false
            showSplitTunnelSheet -> showSplitTunnelSheet = false
            showServerSheet -> showServerSheet = false
            else -> onBack()
        }
    }

    val buttonGlowColor by animateColorAsState(
        targetValue = when {
            isConnected -> scheme.primary
            isConnecting -> Color(0xFFF59E0B)
            else -> scheme.outlineVariant.copy(alpha = 0.35f)
        },
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "buttonGlowColor"
    )
    val buttonRingSize by animateDpAsState(
        targetValue = if (isConnected || isConnecting) 148.dp else 138.dp,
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
                    modifier = Modifier.size(40.dp).testTag("vpn_proxy_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = scheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column {
                    Text(
                        text = "VPN & Proxy",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onBackground,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = when {
                            isConnecting -> "Verifying server & starting tunnel..."
                            isConnected -> "Protected • Traffic encrypted"
                            else -> "Disconnected"
                        },
                        fontSize = 11.sp,
                        color = when {
                            isConnecting -> Color(0xFFF59E0B)
                            isConnected -> scheme.primary
                            else -> scheme.onSurfaceVariant
                        },
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            // Quick Add Node action button (+)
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
                            .padding(vertical = 22.dp, horizontal = 20.dp)
                    ) {
                        // Status Badge
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(
                                    when {
                                        isConnected -> scheme.primaryContainer
                                        isConnecting -> Color(0xFFF59E0B).copy(alpha = 0.2f)
                                        else -> scheme.surfaceContainerHigh
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (isConnected) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = null,
                                    tint = when {
                                        isConnected -> scheme.onPrimaryContainer
                                        isConnecting -> Color(0xFFF59E0B)
                                        else -> scheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        isConnecting -> "Connecting..."
                                        isConnected -> "Connected"
                                        else -> "Disconnected"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.5.sp,
                                    color = when {
                                        isConnected -> scheme.onPrimaryContainer
                                        isConnecting -> Color(0xFFF59E0B)
                                        else -> scheme.onSurfaceVariant
                                    },
                                    fontFamily = JakartaFontFamily
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        // Large Circular Power Button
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
                            }

                            // Outer ambient halo
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .border(
                                        width = if (isConnected || isConnecting) 3.dp else 1.5.dp,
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
                                    .clickable(enabled = !isConnecting) {
                                        if (activeServer == null) {
                                            showImportDialog = true
                                        } else {
                                            viewModel.setVpnTunnelEnabled(!isConnected)
                                        }
                                    }
                                    .testTag("vpn_power_toggle")
                            ) {
                                if (isConnecting) {
                                    CircularProgressIndicator(
                                        color = scheme.primary,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(42.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.PowerSettingsNew,
                                        contentDescription = if (isConnected) "Disconnect" else "Connect",
                                        tint = if (isConnected) scheme.onPrimary else scheme.primary,
                                        modifier = Modifier.size(46.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // IP & Location details
                        Text(
                            text = if (activeServer != null) "${activeServer.host}:${activeServer.port}"
                            else "No Server Selected",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = if (activeServer != null) FontFamily.Monospace else JakartaFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = when {
                                isConnected && activeServer != null -> "${activeServer.flagEmoji} ${activeServer.countryName} • ${activeServer.protocol.badge} (${activeServer.network.uppercase()})"
                                activeServer != null -> "${activeServer.flagEmoji} ${activeServer.countryName} • Tap power button to connect"
                                else -> "Tap + above to import a server or fetch via URL"
                            },
                            fontSize = 12.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily,
                            textAlign = TextAlign.Center
                        )

                        if (isConnected) {
                            Spacer(modifier = Modifier.height(14.dp))
                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "PING",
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
                                            color = Color(0xFF38BDF8),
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
                                        text = if (settings.connectWholeDevice || routedAppsCount == 0) "Whole Phone" else "$routedAppsCount Apps",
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
                            showServerSheet = true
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
                                .background(scheme.secondaryContainer)
                        ) {
                            if (activeServer != null) {
                                Text(
                                    text = activeServer.flagEmoji,
                                    fontSize = 20.sp,
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = scheme.onSecondaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeServer != null) "${activeServer.flagEmoji} ${activeServer.countryName} • ${activeServer.host}:${activeServer.port}"
                                else "Select or Import Server (${allServers.size} saved)",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (activeServer != null) {
                                    "${activeServer.protocol.badge} (${activeServer.network.uppercase()}) • ${allServers.size} servers available"
                                } else {
                                    "Tap to browse fetched servers or paste a vless:// / vmess:// link"
                                },
                                fontSize = 11.5.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily,
                                lineHeight = 15.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (activeServer != null) {
                            val badgeLatency = if (liveLatency > 0) liveLatency else activeServer.latencyMs
                            if (badgeLatency > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            when {
                                                badgeLatency < 180 -> Color(0xFF10B981).copy(alpha = 0.16f)
                                                badgeLatency < 350 -> Color(0xFFF59E0B).copy(alpha = 0.16f)
                                                else -> Color(0xFFEF4444).copy(alpha = 0.16f)
                                            }
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "$badgeLatency ms",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            badgeLatency < 180 -> Color(0xFF10B981)
                                            badgeLatency < 350 -> Color(0xFFF59E0B)
                                            else -> Color(0xFFEF4444)
                                        },
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                        }
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = "Change Server",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))

                    if (publicFetchState is PublicFetchState.TestingPings && !showFetchDialog) {
                        val st = publicFetchState as PublicFetchState.TestingPings
                        val pct = if (st.total > 0) (st.tested.toFloat() / st.total.toFloat()).coerceIn(0f, 1f) else 0f
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Pinging all servers: ${st.tested} / ${st.total}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.primary,
                                    fontFamily = JakartaFontFamily
                                )
                                Text(
                                    text = "${st.workingFound} online" + if (st.bestPingMs > 0) " • Best ${st.bestPingMs} ms" else "",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF10B981),
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.retestAllServerPings()
                                showServerSheet = true
                            },
                            enabled = !isCleaningServers && !isPingingServers,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_ping_all_proxies")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Ping All Servers",
                                tint = scheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isPingingServers) "Pinging..." else "Ping All",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { viewModel.cleanDeadOrSlowProxies() },
                            enabled = !isCleaningServers && !isPingingServers && allServers.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_clean_dead_proxies")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Clean Dead or Slow Proxies",
                                tint = scheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isCleaningServers) "Cleaning..." else "Clean Dead",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                PublicV2RayFetcher.resetState()
                                showFetchDialog = true
                            },
                            enabled = !isCleaningServers && !isPingingServers,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier
                                .weight(1.1f)
                                .testTag("btn_quick_fetch_servers")
                        ) {
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Fetch Top 150 Servers",
                                tint = scheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Fetch Top 150",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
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
                                text = "Protect Entire Phone",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = "Send all internet traffic from every app and browser through the proxy automatically",
                                fontSize = 11.5.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily,
                                lineHeight = 15.sp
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
                                text = "Choose Specific Apps",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = if (settings.connectWholeDevice) {
                                    "Entire Phone mode is ON (every app uses the proxy)"
                                } else if (routedAppsCount > 0) {
                                    "$routedAppsCount app${if (routedAppsCount == 1) "" else "s"} selected"
                                } else {
                                    "Pick which apps should use or skip the proxy"
                                },
                                fontSize = 11.5.sp,
                                color = if (settings.connectWholeDevice || routedAppsCount > 0) scheme.primary else scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily,
                                lineHeight = 15.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = { showSplitTunnelSheet = true },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = if (settings.connectWholeDevice) "All Apps" else if (routedAppsCount > 0) "$routedAppsCount Apps" else "Choose",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
            }

            // ROOT TUNNELING & ROUTING OPTIONS (Easy Language, Zero Truncation)
            item(key = "root_tunneling_suite") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("card_root_tunneling_suite")
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        // Clean non-overlapping header row
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Security,
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "PROXY ENGINE & ROUTING",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.7.sp,
                                    color = scheme.primary,
                                    fontFamily = JakartaFontFamily,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))

                            // Accurate clickable status badge (Ready vs Download Engine)
                            Surface(
                                color = if (isBinaryReady) Color(0xFF10B981).copy(alpha = 0.16f)
                                else Color(0xFFF59E0B).copy(alpha = 0.18f),
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(
                                    1.dp,
                                    if (isBinaryReady) Color(0xFF10B981).copy(alpha = 0.6f)
                                    else Color(0xFFF59E0B).copy(alpha = 0.7f)
                                ),
                                modifier = Modifier.clickable {
                                    viewModel.openBinaryDownloadDialog(connectAfter = false)
                                }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isBinaryReady) Icons.Default.CheckCircle else Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = if (isBinaryReady) Color(0xFF10B981) else Color(0xFFF59E0B),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = when {
                                            isNetProxyDetected -> "NetProxy Active"
                                            isBinaryReady -> "Ready"
                                            else -> "Download Engine"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isBinaryReady) Color(0xFF10B981) else Color(0xFFF59E0B),
                                        fontFamily = JakartaFontFamily,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // 1. CONNECTION METHOD (Easy Labels)
                        Text(
                            text = "CONNECTION METHOD",
                            fontSize = 10.5.sp,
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
                            val modes = listOf(
                                "AUTO" to "Automatic",
                                "TPROXY" to "Full (TCP+UDP)",
                                "REDIRECT" to "Standard (TCP)"
                            )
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
                                            fontFamily = JakartaFontFamily,
                                            maxLines = 1
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = scheme.primaryContainer,
                                        selectedLabelColor = scheme.onPrimaryContainer
                                    ),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }
                        }
                        Text(
                            text = when (settings.proxyMode) {
                                "TPROXY" -> "Routes both regular web/app traffic (TCP) and voice calls, games, and video streams (UDP) through the proxy."
                                "REDIRECT" -> "Compatible mode that routes web browsing and standard app connections (TCP) through the proxy."
                                else -> "Automatically chooses the best connection mode supported by your phone's system."
                            },
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(12.dp))

                        // 2. WHICH APPS USE THE PROXY (Replaces confusing Whitelist / Blacklist)
                        Text(
                            text = "WHICH APPS USE THE PROXY",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val filterModes = listOf(
                                "WHITELIST" to "Only Selected Apps",
                                "BLACKLIST" to "All Apps Except Selected"
                            )
                            filterModes.forEach { (fKey, label) ->
                                val isSelected = settings.appFilterMode == fKey
                                Surface(
                                    color = if (isSelected) scheme.primaryContainer else scheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) scheme.primary else scheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { viewModel.setAppFilterMode(fKey) }
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                                            fontFamily = JakartaFontFamily,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = if (settings.appFilterMode == "WHITELIST") {
                                "Only the apps you turn ON in 'Choose Specific Apps' will use the proxy. Every other app uses your normal internet."
                            } else {
                                "Every app on your phone uses the proxy, EXCEPT the apps you turn ON in 'Choose Specific Apps' (those will use normal internet)."
                            },
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily,
                            modifier = Modifier.padding(top = 6.dp, bottom = 12.dp)
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        // 3. EASY-TO-UNDERSTAND TOGGLES (Full multi-line descriptions, no cut-off text)
                        VpnOptionRow(
                            title = "Force Chrome & YouTube Through Proxy (Block QUIC)",
                            description = "Stops browsers, YouTube, and Instagram from bypassing the proxy over UDP port 443.",
                            checked = settings.blockQuic,
                            onCheckedChange = { viewModel.toggleBlockQuic(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Share Proxy on Wi-Fi Hotspot",
                            description = "Lets laptops or other phones connected to your Wi-Fi hotspot or USB tethering use this proxy connection.",
                            checked = settings.proxyTethering,
                            onCheckedChange = { viewModel.toggleProxyTethering(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Prevent IPv6 Location Leaks",
                            description = "Temporarily pauses IPv6 while connected so your mobile carrier cannot leak your real IP address.",
                            checked = settings.disableIpv6OnVpn,
                            onCheckedChange = { viewModel.toggleDisableIpv6(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "OnePlus / OxygenOS Firewall Fix",
                            description = "Clears background OxygenOS / ColorOS firewall blocks that can stop Google Play Store or apps from loading.",
                            checked = settings.onePlusA16FixEnabled,
                            onCheckedChange = { viewModel.toggleOnePlusA16Fix(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Private DNS Protection",
                            description = "Sends website name lookups (DNS) inside the encrypted proxy tunnel so your ISP cannot see which sites you open.",
                            checked = settings.rootDnsLeakProtection,
                            onCheckedChange = { viewModel.toggleRootDnsLeak(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Keep Home Wi-Fi Devices Reachable",
                            description = "Lets your phone still talk directly to local Wi-Fi routers, printers, and TVs (192.168.x.x) while connected.",
                            checked = settings.rootBypassLan,
                            onCheckedChange = { viewModel.toggleRootBypassLan(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "High-Speed TCP Booster (BBR)",
                            description = "Turns on Google's BBR speed optimization to improve download speeds and reduce lag on unstable networks.",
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
                                    text = "Fix Firewall",
                                    fontSize = 11.5.sp,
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
                                    text = "Check Routing",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                        }
                    }
                }
            }

            // PRIVACY & SAFETY TOGGLES
            item(key = "security_leak_protection") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "PRIVACY & SAFETY",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        VpnOptionRow(
                            title = "Internet Kill Switch",
                            description = "Immediately blocks internet traffic if the proxy disconnects unexpectedly so your real IP is never exposed.",
                            checked = settings.vpnKillSwitchEnabled,
                            onCheckedChange = { viewModel.toggleVpnGlobalKillSwitch(it) }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Hide VPN & Proxy Status from Apps",
                            description = "Prevents apps and games from detecting that a VPN or proxy is running on your phone.",
                            checked = settings.hideVpnConnection,
                            onCheckedChange = {
                                viewModel.updateProxyingSuiteOptions(hideVpnConn = it)
                            }
                        )

                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

                        VpnOptionRow(
                            title = "Match Phone Timezone to Server",
                            description = "Automatically adjusts the timezone seen by apps to match the country of your proxy server.",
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

    // =========================================================================
    // 1. ON-DEMAND XRAY ENGINE BINARY DOWNLOAD POPUP
    // =========================================================================
    if (showBinaryDownloadDialog) {
        val isBusy = binaryDownloadState is BinaryDownloadState.Downloading ||
                binaryDownloadState is BinaryDownloadState.Extracting
        val abiZip = remember { XrayBinaryDownloader.resolveZipAssetName() }

        AlertDialog(
            onDismissRequest = {
                if (!isBusy) viewModel.closeBinaryDownloadDialog()
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Download Xray Engine",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        fontFamily = JakartaFontFamily
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "To keep the Hollow app lightweight, the Xray-core proxy binary ($abiZip) is downloaded only when needed and installed with Root permissions.",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )

                    when (val st = binaryDownloadState) {
                        is BinaryDownloadState.Idle -> {
                            Surface(
                                color = scheme.surfaceContainerHighest.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Package: $abiZip",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "Status: Ready to download & install",
                                        fontSize = 11.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontFamily = JakartaFontFamily
                                    )
                                }
                            }
                        }
                        is BinaryDownloadState.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = st.statusText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = "${st.progressPercent}%",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.primary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (st.progressPercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.1f MB / %.1f MB",
                                        st.downloadedMb,
                                        st.totalMb
                                    ),
                                    fontSize = 11.sp,
                                    color = scheme.onSurfaceVariant,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                        is BinaryDownloadState.Extracting -> {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = st.statusText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.primary,
                                    fontFamily = JakartaFontFamily
                                )
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }
                        is BinaryDownloadState.Completed -> {
                            Surface(
                                color = Color(0xFF10B981).copy(alpha = 0.15f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Installed Successfully!",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981),
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = st.versionText,
                                        fontSize = 11.sp,
                                        color = scheme.onSurface,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                        is BinaryDownloadState.Error -> {
                            Surface(
                                color = scheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = st.message,
                                    fontSize = 12.sp,
                                    color = scheme.onErrorContainer,
                                    fontFamily = JakartaFontFamily,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                when (binaryDownloadState) {
                    is BinaryDownloadState.Completed -> {
                        Button(
                            onClick = { viewModel.closeBinaryDownloadDialog() },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Done", fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                        }
                    }
                    else -> {
                        Button(
                            onClick = { viewModel.startBinaryDownload() },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("btn_confirm_download_binary")
                        ) {
                            Text(
                                text = if (isBusy) "Downloading..." else "Download Now",
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
            },
            dismissButton = {
                if (!isBusy && binaryDownloadState !is BinaryDownloadState.Completed) {
                    TextButton(onClick = { viewModel.closeBinaryDownloadDialog() }) {
                        Text("Cancel", fontFamily = JakartaFontFamily)
                    }
                }
            }
        )
    }

    // =========================================================================
    // 2. EXACT CONNECTION ERROR DIALOG (Prevents Fake "Connected" & Broken Internet)
    // =========================================================================
    vpnConnectionError?.let { errorMsg ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissVpnConnectionError() },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = scheme.error,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Connection Failed",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        fontFamily = JakartaFontFamily
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Your normal internet connection was kept safe and untouched because the proxy tunnel could not start:",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily,
                        lineHeight = 17.sp
                    )
                    Surface(
                        color = scheme.errorContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMsg,
                            fontSize = 11.5.sp,
                            color = scheme.onErrorContainer,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissVpnConnectionError()
                        PublicV2RayFetcher.resetState()
                        showFetchDialog = true
                        viewModel.fetchPublicServersAndTestPings { count ->
                            if (count > 0) {
                                showFetchDialog = false
                                showServerSheet = true
                            }
                        }
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Fetch Working Servers", fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissVpnConnectionError() }) {
                    Text("Close", fontFamily = JakartaFontFamily)
                }
            }
        )
    }

    // =========================================================================
    // 3. AUTO-FETCH PUBLIC V2RAY SERVERS + PING TESTER DIALOG
    // =========================================================================
    if (showFetchDialog) {
        var feedUrl by remember { mutableStateOf(PublicV2RayFetcher.DEFAULT_EBRASHA_URL) }
        val isFetching = publicFetchState is PublicFetchState.Fetching ||
                publicFetchState is PublicFetchState.TestingPings

        AlertDialog(
            onDismissRequest = {
                if (!isFetching) showFetchDialog = false
            },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Auto-Fetch & Ping Servers",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        fontFamily = JakartaFontFamily
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Fetches ALL servers from the subscription URL, pings every server concurrently with multiple TCP handshake samples, and lists the Top 150 fastest servers:",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )

                    OutlinedTextField(
                        value = feedUrl,
                        onValueChange = { feedUrl = it },
                        enabled = !isFetching,
                        label = { Text("Server List URL", fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    when (val st = publicFetchState) {
                        is PublicFetchState.Idle -> {}
                        is PublicFetchState.Fetching -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = st.message,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = scheme.primary,
                                    fontFamily = JakartaFontFamily
                                )
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }
                        is PublicFetchState.TestingPings -> {
                            val pct = if (st.total > 0) (st.tested.toFloat() / st.total.toFloat()).coerceIn(0f, 1f) else 0f
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Multi-pinging: ${st.tested} / ${st.total}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = "${st.workingFound} online",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF10B981),
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(7.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                                if (st.bestPingMs > 0) {
                                    Text(
                                        text = "Fastest server so far: ${st.bestPingMs} ms • Listing Top 150 live",
                                        fontSize = 11.sp,
                                        color = scheme.primary,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                        is PublicFetchState.Completed -> {
                            Surface(
                                color = Color(0xFF10B981).copy(alpha = 0.15f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Listed Top ${st.workingServers.size} fastest servers (tested ${st.totalTested} total)!",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF10B981),
                                    fontFamily = JakartaFontFamily,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                        is PublicFetchState.Error -> {
                            Surface(
                                color = scheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = st.message,
                                    fontSize = 12.sp,
                                    color = scheme.onErrorContainer,
                                    fontFamily = JakartaFontFamily,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.fetchPublicServersAndTestPings(feedUrl) { count ->
                            if (count > 0) {
                                showFetchDialog = false
                                showServerSheet = true
                            }
                        }
                    },
                    enabled = !isFetching,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (isFetching) "Testing..." else "Fetch & Test Pings",
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily
                    )
                }
            },
            dismissButton = {
                if (!isFetching) {
                    TextButton(onClick = { showFetchDialog = false }) {
                        Text("Close", fontFamily = JakartaFontFamily)
                    }
                }
            }
        )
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
                        text = "Active Routing Status",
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
                    text = "Firewall Cleanup Complete",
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
                        text = oemFixResultText.ifBlank { "No blocked OEM firewall rules detected." },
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
            var filterCustomOnly by remember { mutableStateOf(false) }

            val filteredNodes = remember(allServers, selectedProtoFilter, filterCustomOnly) {
                val base = when {
                    filterCustomOnly -> allServers.filter { it.isCustom }
                    selectedProtoFilter != null -> allServers.filter { it.protocol == selectedProtoFilter }
                    else -> allServers
                }
                base.sortedWith(compareBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE })
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                // Header Row: Title & Subtitle with close affordance
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Top Servers (${filteredNodes.size})",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        Text(
                            text = when {
                                isCleaningServers -> "Removing dead & high-ping (>950ms) proxies..."
                                isPingingServers -> "Multi-pinging concurrently & sorting Top 150..."
                                else -> "Top ${filteredNodes.size} working servers • Sorted by lowest ping (ms)"
                            },
                            fontSize = 11.5.sp,
                            color = if (isPingingServers || isCleaningServers) scheme.primary else scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }

                if (publicFetchState is PublicFetchState.TestingPings) {
                    val st = publicFetchState as PublicFetchState.TestingPings
                    val pct = if (st.total > 0) (st.tested.toFloat() / st.total.toFloat()).coerceIn(0f, 1f) else 0f
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Tested ${st.tested} / ${st.total} servers",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.primary,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = "${st.workingFound} online" + if (st.bestPingMs > 0) " • Fastest: ${st.bestPingMs} ms" else "",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981),
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        LinearProgressIndicator(
                            progress = { pct },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Action Buttons Row (Clean Dead, Ping, Fetch, Add) in a dedicated horizontal scroll row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = { viewModel.cleanDeadOrSlowProxies() },
                        enabled = !isPingingServers && !isCleaningServers && allServers.isNotEmpty(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.errorContainer.copy(alpha = 0.7f),
                            contentColor = scheme.onErrorContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Clean Dead",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isCleaningServers) "Cleaning..." else "Clean Dead",
                            fontSize = 11.5.sp,
                            fontFamily = JakartaFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalButton(
                        onClick = { viewModel.retestAllServerPings() },
                        enabled = !isPingingServers && !isCleaningServers && allServers.isNotEmpty(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.surfaceVariant,
                            contentColor = scheme.onSurfaceVariant
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Ping All",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isPingingServers) "Pinging..." else "Ping All",
                            fontSize = 11.5.sp,
                            fontFamily = JakartaFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalButton(
                        onClick = {
                            showServerSheet = false
                            PublicV2RayFetcher.resetState()
                            showFetchDialog = true
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.primaryContainer,
                            contentColor = scheme.onPrimaryContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Fetch",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Fetch Top 150", fontSize = 11.5.sp, fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                    }

                    FilledTonalButton(
                        onClick = {
                            showServerSheet = false
                            showImportDialog = true
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.secondaryContainer,
                            contentColor = scheme.onSecondaryContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add",
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Add", fontSize = 11.5.sp, fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Protocol & Custom Filter Pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedProtoFilter == null && !filterCustomOnly,
                        onClick = {
                            selectedProtoFilter = null
                            filterCustomOnly = false
                        },
                        label = { Text("All (${allServers.size})", fontSize = 11.sp, fontFamily = JakartaFontFamily) },
                        shape = RoundedCornerShape(50)
                    )

                    val customCount = allServers.count { it.isCustom }
                    FilterChip(
                        selected = filterCustomOnly,
                        onClick = {
                            filterCustomOnly = true
                            selectedProtoFilter = null
                        },
                        label = { Text("Custom ($customCount)", fontSize = 11.sp, fontFamily = JakartaFontFamily) },
                        shape = RoundedCornerShape(50)
                    )

                    listOf(
                        VpnProtocol.VLESS,
                        VpnProtocol.VMESS,
                        VpnProtocol.TROJAN,
                        VpnProtocol.SHADOWSOCKS,
                        VpnProtocol.SOCKS5
                    ).forEach { proto ->
                        val count = allServers.count { it.protocol == proto }
                        if (count > 0 || selectedProtoFilter == proto) {
                            FilterChip(
                                selected = selectedProtoFilter == proto && !filterCustomOnly,
                                onClick = {
                                    selectedProtoFilter = proto
                                    filterCustomOnly = false
                                },
                                label = { Text("${proto.badge} ($count)", fontSize = 11.sp, fontFamily = JakartaFontFamily) },
                                shape = RoundedCornerShape(50)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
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
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = scheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "No Servers Loaded Yet",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Fetch all public V2Ray servers, test multi-pings concurrently, and list the Top 150 fastest servers automatically.",
                                        fontSize = 12.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontFamily = JakartaFontFamily,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                showServerSheet = false
                                                PublicV2RayFetcher.resetState()
                                                showFetchDialog = true
                                                viewModel.fetchPublicServersAndTestPings { count ->
                                                    if (count > 0) {
                                                        showFetchDialog = false
                                                        showServerSheet = true
                                                    }
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Auto-Fetch Top 150", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                showServerSheet = false
                                                showImportDialog = true
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Paste Link", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    items(filteredNodes.size, key = { idx -> filteredNodes[idx].id }) { index ->
                        val server = filteredNodes[index]
                        val isCurrent = activeServer != null && server.id == activeServer.id
                        val secTag = if (server.security.isNotBlank() && server.security != "none") {
                            "+${server.security.uppercase()}"
                        } else ""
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
                                        text = server.flagEmoji,
                                        fontSize = 18.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#${index + 1} • ${server.host}:${server.port}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${server.protocol.badge} (${server.network.uppercase()}$secTag) • ${server.countryName}",
                                        fontSize = 11.sp,
                                        color = scheme.onSurfaceVariant,
                                        fontFamily = JakartaFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                val pingMs = server.latencyMs
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            when {
                                                pingMs in 1..180 -> Color(0xFF10B981).copy(alpha = 0.15f)
                                                pingMs in 181..400 -> Color(0xFFF59E0B).copy(alpha = 0.15f)
                                                pingMs > 400 -> Color(0xFFEF4444).copy(alpha = 0.15f)
                                                else -> scheme.surfaceContainerHighest
                                            }
                                        )
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = if (pingMs > 0) "$pingMs ms" else "-- ms",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            pingMs in 1..180 -> Color(0xFF10B981)
                                            pingMs in 181..400 -> Color(0xFFF59E0B)
                                            pingMs > 400 -> Color(0xFFEF4444)
                                            else -> scheme.onSurfaceVariant
                                        },
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                IconButton(
                                    onClick = { viewModel.deleteCustomProxyServer(server.id) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Delete Server",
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
                            text = "Choose Specific Apps",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        Text(
                            text = if (settings.appFilterMode == "WHITELIST") {
                                "$routedAppsCount apps selected to USE the proxy"
                            } else {
                                "$routedAppsCount apps selected to SKIP the proxy"
                            },
                            fontSize = 11.5.sp,
                            color = scheme.primary,
                            fontFamily = JakartaFontFamily
                        )
                    }
                    Row {
                        TextButton(onClick = { viewModel.setAllAppsVpnProxy(true, userAppsOnly = true) }) {
                            Text("Select All", fontSize = 12.sp, fontFamily = JakartaFontFamily)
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
                    items(filteredApps, key = { it.instanceKey }) { appInfo ->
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
                            val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 72, appInfo.userId)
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = appInfo.appName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontFamily = JakartaFontFamily,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (appInfo.isWorkProfileApp || appInfo.isClonedApp) {
                                        val badgeLabel = if (appInfo.isClonedApp) "CLONED" else "WORK"
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(scheme.tertiaryContainer)
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = badgeLabel,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = scheme.onTertiaryContainer,
                                                fontFamily = JakartaFontFamily
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (appInfo.userId > 0) "${appInfo.packageName} • User ${appInfo.userId}" else appInfo.packageName,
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

    // IMPORT NODE URI / JSON DIALOG (with Fetch via URL option)
    if (showImportDialog) {
        var rawUri by remember { mutableStateOf("") }
        var isError by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "Add Server Node",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a vless://, vmess://, trojan://, ss:// link, or a V2Ray JSON configuration:",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily,
                        lineHeight = 17.sp
                    )
                    OutlinedTextField(
                        value = rawUri,
                        onValueChange = {
                            rawUri = it
                            isError = false
                        },
                        placeholder = { Text("vless://... or { \"outbounds\": [...] }", fontSize = 12.sp) },
                        isError = isError,
                        maxLines = 5,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isError) {
                        Text(
                            text = "Could not recognize format. Check your link or JSON and try again.",
                            color = scheme.error,
                            fontSize = 11.sp,
                            fontFamily = JakartaFontFamily
                        )
                    }

                    HorizontalDivider(
                        color = scheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )

                    OutlinedButton(
                        onClick = {
                            showImportDialog = false
                            PublicV2RayFetcher.resetState()
                            showFetchDialog = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_fetch_via_url_in_add_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Fetch via URL (Auto-Fetch & Ping)",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.primary,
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
                    Text("Add Server", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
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
            .padding(vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                fontFamily = JakartaFontFamily
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = scheme.onSurfaceVariant,
                fontFamily = JakartaFontFamily
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary
            ),
            modifier = Modifier.scale(0.85f)
        )
    }
}
