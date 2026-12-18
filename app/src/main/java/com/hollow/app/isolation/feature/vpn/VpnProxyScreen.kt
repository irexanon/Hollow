package com.hollow.app.isolation.feature.vpn

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.feature.settings.SettingsViewModel
import com.hollow.app.isolation.ui.components.GroupedList
import com.hollow.app.isolation.ui.components.HollowScreenHeader
import com.hollow.app.isolation.ui.components.HollowSectionLabel
import com.hollow.app.isolation.ui.components.M3eLoadingIndicator
import com.hollow.app.isolation.ui.components.M3eWavyLinearProgressIndicator
import com.hollow.app.isolation.ui.components.m3eSpringPress
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.components.rememberConnectedPillShape
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.v2ray.BinaryDownloadState
import com.hollow.app.isolation.v2ray.PublicFetchState
import com.hollow.app.isolation.v2ray.PublicV2RayFetcher
import com.hollow.app.isolation.v2ray.XrayBinaryDownloader
import com.hollow.app.ui.theme.ShapeCardExtraLarge
import com.hollow.app.ui.theme.ShapeCardStandard
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusErrorRed
import com.hollow.app.ui.theme.StatusInfoBlue
import com.hollow.app.ui.theme.StatusWarningAmber
import com.hollow.app.ui.theme.groupedRowShape
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnProxyScreen(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val settings by viewModel.settings.collectAsState()
    val allApps by viewModel.allInstalledApps.collectAsState()

    val activeServer = settings.activeServer
    val isV2RayRunning by viewModel.isV2RayRunning.collectAsState()
    val isConnecting by viewModel.isConnectingVpn.collectAsState()
    val isConnected = settings.vpnTunnelEnabled && isV2RayRunning && activeServer != null
    val allServers = settings.allProxyServers
    val routedAppsCount = remember(allApps) { allApps.count { it.vpnProxyEnabled } }
    val liveLatency by viewModel.liveLatencyMs.collectAsState()
    val uplinkBytes by viewModel.uplinkBytes.collectAsState()
    val downlinkBytes by viewModel.downlinkBytes.collectAsState()
    val isBinaryReady by viewModel.isBinaryReady.collectAsState()
    val binaryDownloadState by viewModel.binaryDownloadState.collectAsState()
    val showBinaryDownloadDialog by viewModel.showBinaryDownloadDialog.collectAsState()
    val vpnConnectionError by viewModel.vpnConnectionError.collectAsState()
    val publicFetchState by viewModel.publicFetchState.collectAsState()
    val isPingingServers by viewModel.isPingingServers.collectAsState()
    val pingingServerIds by viewModel.pingingServerIds.collectAsState()
    val isNetProxyDetected by viewModel.isNetProxyModuleDetectedFlow.collectAsState()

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

    val buttonRingSize by animateDpAsState(
        targetValue = if (isConnected || isConnecting) 112.dp else 104.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "buttonRingSize"
    )

    if (showServerSheet) {
        VpnServersScreen(
            allServers = allServers,
            activeServer = activeServer,
            isConnected = isConnected,
            liveLatencyMs = liveLatency,
            downlinkBytes = downlinkBytes,
            uplinkBytes = uplinkBytes,
            isPingingServers = isPingingServers,
            pingingServerIds = pingingServerIds,
            publicFetchState = publicFetchState,
            onBack = { showServerSheet = false },
            onSelectServer = { serverId ->
                viewModel.selectActiveProxyServer(serverId)
            },
            onPingSingleServer = { serverId ->
                viewModel.pingSingleServer(serverId)
            },
            onDeleteServer = { serverId ->
                viewModel.deleteCustomProxyServer(serverId)
            },
            onDeleteServersByIds = { ids ->
                viewModel.deleteProxyServersByIds(ids)
            },
            onDeleteDuplicates = { viewModel.deleteDuplicateProxyServers() },
            onDeleteInvalid = { viewModel.deleteInvalidProxyServers() },
            onDeleteAllServers = { viewModel.clearAllCustomServers() },
            onUpdateServerJson = { serverId, json ->
                viewModel.updateCustomProxyServerJson(serverId, json)
            },
            onPingAll = { viewModel.retestAllServerPings() },
            onOpenFetchDialog = {
                PublicV2RayFetcher.resetState()
                showFetchDialog = true
            },
            onOpenImportDialog = {
                showImportDialog = true
            },
            onShowMessage = { msg -> viewModel.postNotice(msg) }
        )
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background)
                .padding(horizontal = 16.dp)
                .testTag("vpn_proxy_screen")
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            HollowScreenHeader(
                title = "VPN & Proxy",
                subtitle = when {
                    isConnecting -> "Verifying server & starting tunnel..."
                    isConnected -> "Protected • Traffic encrypted"
                    else -> "Disconnected"
                },
                subtitleColor = when {
                    isConnecting -> StatusWarningAmber
                    isConnected -> scheme.primary
                    else -> scheme.onSurfaceVariant
                },
                onBack = onBack,
                backTestTag = "vpn_proxy_back_button",
                actions = {
                    IconButton(
                        onClick = { showImportDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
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
            )

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                // HERO CARD: Compact M3E Status & Power Control
                item(key = "hero_card") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surface),
                        shape = ShapeCardExtraLarge,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            val statusKey = when {
                                isConnected -> 2
                                isConnecting -> 1
                                else -> 0
                            }
                            val statusBg by animateColorAsState(
                                targetValue = when (statusKey) {
                                    2 -> scheme.primaryContainer
                                    1 -> StatusWarningAmber.copy(alpha = 0.2f)
                                    else -> scheme.surfaceContainerHigh
                                },
                                animationSpec = tween(220),
                                label = "vpn_status_bg"
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(statusBg)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                AnimatedContent(
                                    targetState = statusKey,
                                    transitionSpec = {
                                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                    },
                                    label = "vpn_status_badge"
                                ) { stateKey ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = if (stateKey == 2) Icons.Default.Lock else Icons.Default.LockOpen,
                                            contentDescription = null,
                                            tint = when (stateKey) {
                                                2 -> scheme.onPrimaryContainer
                                                1 -> StatusWarningAmber
                                                else -> scheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = when (stateKey) {
                                                1 -> "Connecting..."
                                                2 -> "Connected"
                                                else -> "Disconnected"
                                            },
                                            style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = when (stateKey) {
                                                2 -> scheme.onPrimaryContainer
                                                1 -> StatusWarningAmber
                                                else -> scheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(buttonRingSize)
                            ) {
                                if (isConnected) {
                                    val infiniteTransition = rememberInfiniteTransition(label = "vpnPulse")
                                    val pulseScale1 by infiniteTransition.animateFloat(
                                        initialValue = 1f,
                                        targetValue = 1.38f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(1800, easing = LinearEasing),
                                            repeatMode = RepeatMode.Restart
                                        ),
                                        label = "pulseScale1"
                                    )
                                    val pulseAlpha1 by infiniteTransition.animateFloat(
                                        initialValue = 0.45f,
                                        targetValue = 0f,
                                        animationSpec = infiniteRepeatable(
                                            animation = tween(1800, easing = LinearEasing),
                                            repeatMode = RepeatMode.Restart
                                        ),
                                        label = "pulseAlpha1"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(88.dp)
                                            .graphicsLayer {
                                                scaleX = pulseScale1
                                                scaleY = pulseScale1
                                                alpha = pulseAlpha1
                                            }
                                            .clip(CircleShape)
                                            .background(scheme.primary.copy(alpha = 0.2f))
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                isConnected -> scheme.primary.copy(alpha = 0.14f)
                                                isConnecting -> StatusWarningAmber.copy(alpha = 0.16f)
                                                else -> scheme.surfaceContainerLow
                                            }
                                        )
                                )

                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(88.dp)
                                        .m3eSpringPress(pressedScale = 0.95f)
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
                                        M3eLoadingIndicator(
                                            size = 40.dp,
                                            color = scheme.primary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.PowerSettingsNew,
                                            contentDescription = if (isConnected) "Disconnect" else "Connect",
                                            tint = if (isConnected) scheme.onPrimary else scheme.primary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Text(
                                text = if (activeServer != null) "${activeServer.host}:${activeServer.port}"
                                else "No Server Selected",
                                style = if (activeServer != null) {
                                    typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                } else {
                                    typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                                },
                                color = scheme.onSurface,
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
                                style = typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            if (isConnected) {
                                Spacer(modifier = Modifier.height(12.dp))
                                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                                Spacer(modifier = Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "PING",
                                            style = typography.labelSmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val effLatency = if (liveLatency > 0) liveLatency else (activeServer?.latencyMs ?: 0)
                                            Text(
                                                text = if (effLatency > 0) "$effLatency " else "-- ",
                                                style = typography.titleSmall.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = FontFamily.Monospace
                                                ),
                                                color = scheme.primary
                                            )
                                            Text(
                                                text = "ms",
                                                style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = StatusInfoBlue
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "PROTOCOL",
                                            style = typography.labelSmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = activeServer?.protocol?.badge ?: "VLESS",
                                            style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = scheme.onSurface
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "ROUTING",
                                            style = typography.labelSmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = if (settings.connectWholeDevice || routedAppsCount == 0) "Whole Phone" else "$routedAppsCount Apps",
                                            style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = scheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // M3E GROUPED STACK: Server Selector, Whole Phone Protection, Split Tunneling
                item(key = "routing_quick_group") {
                    GroupedList {
                        add {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showServerSheet = true }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .testTag("card_change_server")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(scheme.secondaryContainer)
                                ) {
                                    if (activeServer != null) {
                                        Text(
                                            text = activeServer.flagEmoji,
                                            style = typography.titleMedium,
                                            textAlign = TextAlign.Center
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Public,
                                            contentDescription = null,
                                            tint = scheme.onSecondaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (activeServer != null) "${activeServer.flagEmoji} ${activeServer.countryName} • ${activeServer.host}:${activeServer.port}"
                                        else "Select or Import Server (${allServers.size} saved)",
                                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (activeServer != null) {
                                            "${activeServer.protocol.badge} (${activeServer.network.uppercase()}) • ${allServers.size} servers available"
                                        } else {
                                            "Tap to browse fetched servers or paste a proxy link"
                                        },
                                        style = typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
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
                                                        badgeLatency < 180 -> StatusActiveGreen.copy(alpha = 0.16f)
                                                        badgeLatency < 350 -> StatusWarningAmber.copy(alpha = 0.16f)
                                                        else -> StatusErrorRed.copy(alpha = 0.16f)
                                                    }
                                                )
                                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                        ) {
                                            Text(
                                                text = "$badgeLatency ms",
                                                style = typography.labelSmall.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontFamily = FontFamily.Monospace
                                                ),
                                                color = when {
                                                    badgeLatency < 180 -> StatusActiveGreen
                                                    badgeLatency < 350 -> StatusWarningAmber
                                                    else -> StatusErrorRed
                                                }
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Change Server",
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        add {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.toggleConnectWholeDevice(!settings.connectWholeDevice) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .testTag("card_connect_whole_device")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (settings.connectWholeDevice) scheme.primaryContainer else scheme.surfaceContainerHigh)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Public,
                                        contentDescription = null,
                                        tint = if (settings.connectWholeDevice) scheme.onPrimaryContainer else scheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Protect Entire Phone",
                                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface
                                    )
                                    Text(
                                        text = "Route traffic from every app and browser automatically",
                                        style = typography.bodySmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = settings.connectWholeDevice,
                                    onCheckedChange = { viewModel.toggleConnectWholeDevice(it) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = scheme.onPrimary,
                                        checkedTrackColor = scheme.primary,
                                        uncheckedThumbColor = scheme.onSurfaceVariant,
                                        uncheckedTrackColor = scheme.surfaceContainerHigh,
                                        uncheckedBorderColor = Color.Transparent
                                    ),
                                    modifier = Modifier.testTag("switch_connect_whole_device")
                                )
                            }
                        }

                        add {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showSplitTunnelSheet = true }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .testTag("card_split_tunneling")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(scheme.secondaryContainer)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PhoneAndroid,
                                        contentDescription = null,
                                        tint = scheme.onSecondaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Choose Specific Apps",
                                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface
                                    )
                                    Text(
                                        text = if (settings.connectWholeDevice) {
                                            "Entire Phone mode is ON (every app uses the proxy)"
                                        } else if (routedAppsCount > 0) {
                                            "$routedAppsCount app${if (routedAppsCount == 1) "" else "s"} selected"
                                        } else {
                                            "Pick which apps should use or skip the proxy"
                                        },
                                        style = typography.bodySmall,
                                        color = if (settings.connectWholeDevice || routedAppsCount > 0) scheme.primary else scheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                FilledTonalButton(
                                    onClick = { showSplitTunnelSheet = true },
                                    shape = RoundedCornerShape(50),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = scheme.surfaceContainerHigh,
                                        contentColor = scheme.onSurface
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = if (settings.connectWholeDevice) "All Apps" else if (routedAppsCount > 0) "$routedAppsCount Apps" else "Choose",
                                        style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }
                            }
                        }
                    }
                }

                // PROXY ENGINE & ROUTING SUITE
                item(key = "root_tunneling_suite") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surface),
                        shape = ShapeCardStandard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_root_tunneling_suite")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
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
                                        text = "Proxy Engine & Routing",
                                        style = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))

                                Surface(
                                    color = if (isBinaryReady) StatusActiveGreen.copy(alpha = 0.16f)
                                    else StatusWarningAmber.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(50))
                                        .clickable {
                                            viewModel.openBinaryDownloadDialog(connectAfter = false)
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isBinaryReady) Icons.Default.CheckCircle else Icons.Default.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = if (isBinaryReady) StatusActiveGreen else StatusWarningAmber,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = when {
                                                isNetProxyDetected -> "NetProxy Active"
                                                isBinaryReady -> "Ready"
                                                else -> "Download Engine"
                                            },
                                            style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isBinaryReady) StatusActiveGreen else StatusWarningAmber,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "Connection Method",
                                style = typography.labelMedium,
                                color = scheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            // M3E Connected Pill Group (3dp gap, 20dp outer ends, 6dp inner corners)
                            val modes = listOf(
                                "AUTO" to "Automatic",
                                "TPROXY" to "Full (TCP+UDP)",
                                "REDIRECT" to "Standard (TCP)"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                modes.forEachIndexed { idx, (modeKey, label) ->
                                    val isSelected = settings.proxyMode == modeKey
                                    val pillShape by rememberConnectedPillShape(idx, modes.lastIndex, selected = isSelected)
                                    Surface(
                                        color = if (isSelected) scheme.primary else scheme.surfaceContainerHigh,
                                        shape = pillShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .m3eSpringPress(pressedScale = 0.96f)
                                            .minimumInteractiveComponentSize()
                                            .heightIn(min = 38.dp)
                                            .clip(pillShape)
                                            .clickable { viewModel.setProxyMode(modeKey) }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = typography.labelMedium.copy(
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                                ),
                                                color = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = when (settings.proxyMode) {
                                    "TPROXY" -> "Routes both regular web/app traffic (TCP) and voice calls, games, and video streams (UDP) through the proxy."
                                    "REDIRECT" -> "Compatible mode that routes web browsing and standard app connections (TCP) through the proxy."
                                    else -> "Automatically chooses the best connection mode supported by your phone's system."
                                },
                                style = typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                            )

                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = "Which Apps Use Proxy",
                                style = typography.labelMedium,
                                color = scheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            val filterModes = listOf(
                                "WHITELIST" to "Only Selected Apps",
                                "BLACKLIST" to "All Except Selected"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                filterModes.forEachIndexed { idx, (fKey, label) ->
                                    val isSelected = settings.appFilterMode == fKey
                                    val pillShape by rememberConnectedPillShape(idx, filterModes.lastIndex, selected = isSelected)
                                    Surface(
                                        color = if (isSelected) scheme.primary else scheme.surfaceContainerHigh,
                                        shape = pillShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .m3eSpringPress(pressedScale = 0.96f)
                                            .minimumInteractiveComponentSize()
                                            .heightIn(min = 38.dp)
                                            .clip(pillShape)
                                            .clickable { viewModel.setAppFilterMode(fKey) }
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = typography.labelMedium.copy(
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                                ),
                                                color = if (isSelected) scheme.onPrimary else scheme.onSurface,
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
                                style = typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                            )

                            HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))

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

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        scope.launch {
                                            val output = viewModel.runOemFirewallFix()
                                            oemFixResultText = output
                                            showOemFixDialog = true
                                        }
                                    },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = scheme.surfaceContainerHigh,
                                        contentColor = scheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = "Fix Firewall",
                                        style = typography.labelLarge
                                    )
                                }

                                Button(
                                    onClick = {
                                        scope.launch {
                                            iptablesRulesText = viewModel.inspectIptablesRules()
                                            showIptablesSheet = true
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .minimumInteractiveComponentSize(),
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
                                        style = typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }

                // PRIVACY & SAFETY TOGGLES
                item(key = "security_leak_protection") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HollowSectionLabel("Privacy & Safety")
                        Card(
                            colors = CardDefaults.cardColors(containerColor = scheme.surface),
                            shape = ShapeCardStandard,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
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
        }
    }

    // 1. ON-DEMAND XRAY ENGINE BINARY DOWNLOAD POPUP
    if (showBinaryDownloadDialog) {
        val isBusy = binaryDownloadState is BinaryDownloadState.Downloading ||
            binaryDownloadState is BinaryDownloadState.Extracting
        val abiZip = remember { XrayBinaryDownloader.resolveZipAssetName() }

        AlertDialog(
            onDismissRequest = {
                if (!isBusy) viewModel.closeBinaryDownloadDialog()
            },
            shape = RoundedCornerShape(22.dp),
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
                        text = "Download Xray Engine",
                        style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "To keep the Hollow app lightweight, the Xray-core proxy binary ($abiZip) is downloaded only when needed and installed with Root permissions.",
                        style = typography.bodySmall,
                        color = scheme.onSurfaceVariant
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
                                        style = typography.bodySmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = scheme.onSurface
                                    )
                                    Text(
                                        text = "Status: Ready to download & install",
                                        style = typography.bodySmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        is BinaryDownloadState.Downloading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = st.statusText,
                                        style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface
                                    )
                                    Text(
                                        text = "${st.progressPercent}%",
                                        style = typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = scheme.primary
                                    )
                                }
                                M3eWavyLinearProgressIndicator(
                                    progress = (st.progressPercent / 100f).coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        "%.1f MB / %.1f MB",
                                        st.downloadedMb,
                                        st.totalMb
                                    ),
                                    style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                        is BinaryDownloadState.Extracting -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = st.statusText,
                                    style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.primary
                                )
                                M3eWavyLinearProgressIndicator(
                                    progress = null,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        is BinaryDownloadState.Completed -> {
                            Surface(
                                color = StatusActiveGreen.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Installed Successfully!",
                                        style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = StatusActiveGreen
                                    )
                                    Text(
                                        text = st.versionText,
                                        style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = scheme.onSurface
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
                                    style = typography.bodySmall,
                                    color = scheme.onErrorContainer,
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
                            Text("Done", style = typography.labelLarge)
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
                                style = typography.labelLarge
                            )
                        }
                    }
                }
            },
            dismissButton = {
                if (!isBusy && binaryDownloadState !is BinaryDownloadState.Completed) {
                    TextButton(onClick = { viewModel.closeBinaryDownloadDialog() }) {
                        Text("Cancel", style = typography.labelLarge)
                    }
                }
            }
        )
    }

    // 2. EXACT CONNECTION ERROR DIALOG
    vpnConnectionError?.let { errorMsg ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissVpnConnectionError() },
            shape = RoundedCornerShape(22.dp),
            containerColor = scheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = scheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Connection Failed",
                        style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your normal internet connection was kept safe and untouched because the proxy tunnel could not start:",
                        style = typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    Surface(
                        color = scheme.errorContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMsg,
                            style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.onErrorContainer,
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
                        viewModel.fetchPublicServersAndTestPings(
                            onFirstBatch = {
                                showFetchDialog = false
                                showServerSheet = true
                            },
                            onFinished = { count ->
                                if (count > 0) {
                                    showFetchDialog = false
                                    showServerSheet = true
                                }
                            }
                        )
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Fetch Working Servers", style = typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissVpnConnectionError() }) {
                    Text("Close", style = typography.labelLarge)
                }
            }
        )
    }

    // 3. AUTO-FETCH PUBLIC V2RAY SERVERS + PING TESTER DIALOG
    if (showFetchDialog) {
        var feedUrl by remember { mutableStateOf(PublicV2RayFetcher.DEFAULT_EBRASHA_URL) }
        val isFetching = publicFetchState is PublicFetchState.Fetching ||
            publicFetchState is PublicFetchState.TestingPings

        AlertDialog(
            onDismissRequest = {
                showFetchDialog = false
            },
            shape = RoundedCornerShape(22.dp),
            containerColor = scheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Auto-Fetch & Ping Servers",
                        style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Fetches servers from the subscription URL, runs fast reachability and real Xray proxy verification, resolves countries, and keeps working nodes:",
                        style = typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = feedUrl,
                        onValueChange = { feedUrl = it },
                        enabled = !isFetching,
                        label = { Text("Server List URL", style = typography.labelSmall) },
                        textStyle = typography.bodyMedium,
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
                                    style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = scheme.primary
                                )
                                M3eWavyLinearProgressIndicator(
                                    progress = null,
                                    modifier = Modifier.fillMaxWidth()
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
                                        style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onSurface
                                    )
                                    Text(
                                        text = "${st.workingFound} online",
                                        style = typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = StatusActiveGreen
                                    )
                                }
                                M3eWavyLinearProgressIndicator(
                                    progress = pct,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (st.bestPingMs > 0) {
                                    Text(
                                        text = "Fastest server so far: ${st.bestPingMs} ms • ${st.workingFound} verified",
                                        style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = scheme.primary
                                    )
                                }
                            }
                        }
                        is PublicFetchState.Completed -> {
                            Surface(
                                color = StatusActiveGreen.copy(alpha = 0.15f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Verified ${st.workingServers.size} working servers (from ${st.totalParsed} parsed)!",
                                    style = typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = StatusActiveGreen,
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
                                    style = typography.bodySmall,
                                    color = scheme.onErrorContainer,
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
                        viewModel.fetchPublicServersAndTestPings(
                            url = feedUrl,
                            onFirstBatch = {
                                showFetchDialog = false
                                showServerSheet = true
                            },
                            onFinished = { count ->
                                if (count > 0) {
                                    showFetchDialog = false
                                    showServerSheet = true
                                }
                            }
                        )
                    },
                    enabled = !isFetching,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (isFetching) "Testing..." else "Fetch & Test Pings",
                        style = typography.labelLarge
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showFetchDialog = false
                        if (isFetching) showServerSheet = true
                    }
                ) {
                    Text(
                        text = if (isFetching) "Run in Background" else "Close",
                        style = typography.labelLarge
                    )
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
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Active Routing Status",
                        style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    IconButton(
                        onClick = { showIptablesSheet = false },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = "Close")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = scheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = iptablesRulesText,
                        style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = scheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // OEM FIREWALL FIX RESULT DIALOG
    if (showOemFixDialog) {
        AlertDialog(
            onDismissRequest = { showOemFixDialog = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "Firewall Cleanup Complete",
                    style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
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
                        style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = scheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showOemFixDialog = false }, shape = RoundedCornerShape(50)) {
                    Text("Done", style = typography.labelLarge)
                }
            }
        )
    }

    // PER-APP SPLIT TUNNELING MODAL SHEET
    if (showSplitTunnelSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSplitTunnelSheet = false },
            sheetState = sheetState,
            containerColor = scheme.surface,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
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
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Choose Specific Apps",
                            style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.onSurface
                        )
                        Text(
                            text = if (settings.appFilterMode == "WHITELIST") {
                                "$routedAppsCount apps selected to USE the proxy"
                            } else {
                                "$routedAppsCount apps selected to SKIP the proxy"
                            },
                            style = typography.bodySmall,
                            color = scheme.primary
                        )
                    }
                    Row {
                        TextButton(onClick = { viewModel.setAllAppsVpnProxy(true, userAppsOnly = true) }) {
                            Text("Select All", style = typography.labelMedium)
                        }
                        TextButton(onClick = { viewModel.setAllAppsVpnProxy(false) }) {
                            Text("Clear", style = typography.labelMedium)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = searchAppQuery,
                    onValueChange = { searchAppQuery = it },
                    placeholder = { Text("Search installed apps...", style = typography.bodyMedium) },
                    textStyle = typography.bodyMedium,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchAppQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchAppQuery = "" },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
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
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(filteredApps, key = { _, app -> app.instanceKey }) { idx, appInfo ->
                        val isAppRouted = appInfo.vpnProxyEnabled
                        val rowShape = groupedRowShape(idx == 0, idx == filteredApps.lastIndex)
                        Surface(
                            shape = rowShape,
                            color = if (isAppRouted) scheme.primaryContainer.copy(alpha = 0.35f)
                            else scheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .clickable {
                                    viewModel.toggleAppVpnProxy(appInfo, !isAppRouted)
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                val iconBitmap = rememberAppIconBitmap(appInfo.packageName, appInfo.icon, 72, appInfo.userId)
                                if (iconBitmap != null) {
                                    Image(
                                        bitmap = iconBitmap,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = appInfo.appName,
                                            style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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
                                                    .background(scheme.tertiaryContainer)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = badgeLabel,
                                                    style = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = scheme.onTertiaryContainer
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (appInfo.userId > 0) "${appInfo.packageName} • User ${appInfo.userId}" else appInfo.packageName,
                                        style = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = isAppRouted,
                                    onCheckedChange = { viewModel.toggleAppVpnProxy(appInfo, it) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = scheme.onPrimary,
                                        checkedTrackColor = scheme.primary,
                                        uncheckedThumbColor = scheme.onSurfaceVariant,
                                        uncheckedTrackColor = scheme.surfaceContainerHigh,
                                        uncheckedBorderColor = Color.Transparent
                                    ),
                                    modifier = Modifier.scale(0.85f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // IMPORT NODE URI / JSON DIALOG
    if (showImportDialog) {
        var rawUri by remember { mutableStateOf("") }
        var isError by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "Add Server Node",
                    style = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Paste a vless://, vmess://, trojan://, ss:// link, or a V2Ray JSON configuration:",
                        style = typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = rawUri,
                        onValueChange = {
                            rawUri = it
                            isError = false
                        },
                        placeholder = { Text("vless://... or { \"outbounds\": [...] }", style = typography.bodySmall) },
                        textStyle = typography.bodyMedium,
                        isError = isError,
                        maxLines = 5,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isError) {
                        Text(
                            text = "Could not recognize format. Check your link or JSON and try again.",
                            color = scheme.error,
                            style = typography.bodySmall
                        )
                    }

                    HorizontalDivider(
                        color = scheme.outlineVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(vertical = 2.dp)
                    )

                    FilledTonalButton(
                        onClick = {
                            showImportDialog = false
                            PublicV2RayFetcher.resetState()
                            showFetchDialog = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("btn_fetch_via_url_in_add_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = scheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Fetch via URL (Auto-Fetch & Ping)",
                            style = typography.labelLarge,
                            color = scheme.onSurface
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
                    Text("Add Server", style = typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel", style = typography.labelLarge)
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
    val typography = MaterialTheme.typography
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
                style = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = typography.bodySmall,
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
            modifier = Modifier.scale(0.85f)
        )
    }
}
