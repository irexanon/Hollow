package com.hollow.app.isolation.feature.vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusWarningAmber
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyServer
import com.hollow.app.isolation.v2ray.PublicFetchState
import com.hollow.app.isolation.v2ray.VpnShareUriBuilder
import com.hollow.app.ui.theme.JakartaFontFamily
import java.util.Locale

enum class ServerListTab(val label: String) {
    FASTEST("Fastest"),
    ALL("All"),
    LOW_PING("Low Ping"),
    CUSTOM("Custom")
}

@Composable
fun VpnServersScreen(
    allServers: List<VpnProxyServer>,
    activeServer: VpnProxyServer?,
    isConnected: Boolean,
    liveLatencyMs: Int,
    downlinkBytes: Long,
    uplinkBytes: Long,
    isPingingServers: Boolean,
    pingingServerIds: Set<String>,
    publicFetchState: PublicFetchState,
    onBack: () -> Unit,
    onSelectServer: (String) -> Unit,
    onPingSingleServer: (String) -> Unit,
    onDeleteServer: (String) -> Unit,
    onDeleteServersByIds: (Set<String>) -> Unit,
    onDeleteDuplicates: () -> Unit,
    onDeleteInvalid: () -> Unit,
    onDeleteAllServers: () -> Unit,
    onUpdateServerJson: (String, String) -> Boolean,
    onPingAll: () -> Unit,
    onOpenFetchDialog: () -> Unit,
    onOpenImportDialog: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current

    var activeTab by remember { mutableStateOf(ServerListTab.FASTEST) }
    var showHeaderMenu by remember { mutableStateOf(false) }
    var showSearchBar by remember { mutableStateOf(false) }
    var showProtoFilters by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedProtoFilter by remember { mutableStateOf<VpnProtocol?>(null) }

    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedBatchIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteAllConfirm by remember { mutableStateOf(false) }

    val expandedCountries = remember { mutableStateMapOf<String, Boolean>() }

    var inspectedServer by remember { mutableStateOf<VpnProxyServer?>(null) }
    var jsonEditServer by remember { mutableStateOf<VpnProxyServer?>(null) }

    BackHandler {
        when {
            jsonEditServer != null -> jsonEditServer = null
            inspectedServer != null -> inspectedServer = null
            showDeleteAllConfirm -> showDeleteAllConfirm = false
            isSelectionMode -> {
                isSelectionMode = false
                selectedBatchIds = emptySet()
            }
            showSearchBar -> {
                showSearchBar = false
                searchQuery = ""
            }
            else -> onBack()
        }
    }

    val baseFiltered = remember(
        allServers,
        selectedProtoFilter,
        searchQuery
    ) {
        val byProto = if (selectedProtoFilter != null) {
            allServers.filter { it.protocol == selectedProtoFilter }
        } else {
            allServers
        }
        if (searchQuery.isBlank()) {
            byProto
        } else {
            val q = searchQuery.trim()
            byProto.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.host.contains(q, ignoreCase = true) ||
                    it.countryName.contains(q, ignoreCase = true) ||
                    it.city.contains(q, ignoreCase = true) ||
                    it.protocol.badge.contains(q, ignoreCase = true)
            }
        }
    }

    val filteredServers = remember(baseFiltered, activeTab) {
        when (activeTab) {
            ServerListTab.FASTEST -> baseFiltered
                .sortedBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                .take(10)
            ServerListTab.ALL -> baseFiltered
                .sortedBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
            ServerListTab.LOW_PING -> baseFiltered
                .filter { it.latencyMs in 1..250 }
                .sortedBy { it.latencyMs }
            ServerListTab.CUSTOM -> baseFiltered
                .filter { it.isCustom }
                .sortedBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
        }
    }

    val countryGroups = remember(filteredServers, activeTab) {
        if (activeTab == ServerListTab.ALL || activeTab == ServerListTab.LOW_PING) {
            filteredServers
                .groupBy { it.countryName.ifBlank { "Unknown" } }
                .entries
                .sortedBy { (_, list) ->
                    list.filter { it.latencyMs > 0 }.minOfOrNull { it.latencyMs } ?: Int.MAX_VALUE
                }
        } else {
            emptyList()
        }
    }

    val totalCountriesCount = remember(baseFiltered) {
        baseFiltered.map { it.countryName.ifBlank { "Unknown" } }.distinct().size
    }

    Scaffold(
        containerColor = scheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .fillMaxSize()
            .testTag("vpn_servers_full_screen")
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(scheme.background)
        ) {
            // Top Header: [Back] Servers + subtitle   [Speed] [Add +] [MoreVert]
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp)
            ) {
                IconButton(
                    onClick = {
                        if (isSelectionMode) {
                            isSelectionMode = false
                            selectedBatchIds = emptySet()
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("servers_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = scheme.onBackground,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 2.dp)
                ) {
                    Text(
                        text = "Servers",
                        style = MaterialTheme.typography.headlineSmall,
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isPingingServers -> "Verifying proxy latency..."
                            activeTab == ServerListTab.ALL || activeTab == ServerListTab.LOW_PING ->
                                "${filteredServers.size} ${if (filteredServers.size == 1) "server" else "servers"} • ${countryGroups.size} ${if (countryGroups.size == 1) "country" else "countries"}"
                            else ->
                                "${filteredServers.size} ${if (filteredServers.size == 1) "server" else "servers"} • $totalCountriesCount ${if (totalCountriesCount == 1) "country" else "countries"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isPingingServers) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Action 1: Speed / Ping All
                IconButton(
                    onClick = onPingAll,
                    enabled = !isPingingServers && allServers.isNotEmpty(),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("servers_action_ping_all")
                ) {
                    if (isPingingServers) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = scheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = "Test All Server Pings",
                            tint = if (allServers.isNotEmpty()) scheme.onBackground else scheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Action 2: Add Server (Paste link, JSON, or Fetch via URL)
                IconButton(
                    onClick = onOpenImportDialog,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("servers_action_add_server")
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Server",
                        tint = scheme.onBackground,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Action 3: Overflow Menu
                Box {
                    IconButton(
                        onClick = { showHeaderMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("servers_action_more")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More Server Options",
                            tint = scheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showHeaderMenu,
                        onDismissRequest = { showHeaderMenu = false },
                        containerColor = scheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (showSearchBar) "Hide search" else "Search servers",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showHeaderMenu = false
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) searchQuery = ""
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isSelectionMode) "Exit selection" else "Select multiple",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.CheckCircleOutline,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = allServers.isNotEmpty(),
                            onClick = {
                                showHeaderMenu = false
                                isSelectionMode = !isSelectionMode
                                selectedBatchIds = emptySet()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (showProtoFilters) "Hide protocol filter" else "Filter by protocol",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showHeaderMenu = false
                                showProtoFilters = !showProtoFilters
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Sort by ping results",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = !isPingingServers && allServers.isNotEmpty(),
                            onClick = {
                                showHeaderMenu = false
                                activeTab = ServerListTab.FASTEST
                                onPingAll()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Fetch public servers",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                showHeaderMenu = false
                                onOpenFetchDialog()
                            }
                        )
                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete duplicates",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = allServers.isNotEmpty(),
                            onClick = {
                                showHeaderMenu = false
                                onDeleteDuplicates()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete invalid",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = scheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = allServers.isNotEmpty(),
                            onClick = {
                                showHeaderMenu = false
                                onDeleteInvalid()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete all servers",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 14.sp,
                                    color = scheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = scheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            enabled = allServers.isNotEmpty(),
                            onClick = {
                                showHeaderMenu = false
                                showDeleteAllConfirm = true
                            }
                        )
                    }
                }
            }

            // Filter Tabs: Fastest (default, 1st) · All (country-wise, 2nd) · Low Ping · Custom
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ServerListTab.entries.forEach { tab ->
                    val isTabSelected = activeTab == tab
                    val countSuffix = when (tab) {
                        ServerListTab.FASTEST -> ""
                        ServerListTab.ALL -> " (${allServers.size})"
                        ServerListTab.LOW_PING -> " (${allServers.count { it.latencyMs in 1..250 }})"
                        ServerListTab.CUSTOM -> " (${allServers.count { it.isCustom }})"
                    }
                    FilterChip(
                        selected = isTabSelected,
                        onClick = { activeTab = tab },
                        label = {
                            Text(
                                text = "${tab.label}$countSuffix",
                                fontSize = 11.5.sp,
                                fontWeight = if (isTabSelected) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = JakartaFontFamily
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = scheme.primary,
                            selectedLabelColor = scheme.onPrimary,
                            containerColor = scheme.surface,
                            labelColor = scheme.onSurfaceVariant
                        ),
                        border = null,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("servers_tab_${tab.name.lowercase()}")
                    )
                }
            }

            // Multi-select Batch Action Bar
            AnimatedVisibility(visible = isSelectionMode) {
                Surface(
                    color = scheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "${selectedBatchIds.size} selected",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            TextButton(
                                onClick = {
                                    val visibleIds = filteredServers.map { it.id }.toSet()
                                    selectedBatchIds = if (selectedBatchIds.containsAll(visibleIds) && visibleIds.isNotEmpty()) {
                                        emptySet()
                                    } else {
                                        visibleIds
                                    }
                                }
                            ) {
                                Text(
                                    text = if (selectedBatchIds.containsAll(filteredServers.map { it.id }) && filteredServers.isNotEmpty()) "None" else "All",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 11.5.sp
                                )
                            }
                            TextButton(
                                onClick = {
                                    isSelectionMode = false
                                    selectedBatchIds = emptySet()
                                }
                            ) {
                                Text("Cancel", fontFamily = JakartaFontFamily, fontSize = 11.5.sp)
                            }
                            Button(
                                onClick = {
                                    if (selectedBatchIds.isNotEmpty()) {
                                        onDeleteServersByIds(selectedBatchIds)
                                    }
                                    isSelectionMode = false
                                    selectedBatchIds = emptySet()
                                },
                                enabled = selectedBatchIds.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.error,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                shape = RoundedCornerShape(50)
                            ) {
                                Text("Delete", fontFamily = JakartaFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Live multi-ping progress bar when active
            if (publicFetchState is PublicFetchState.TestingPings) {
                val pct = if (publicFetchState.total > 0) {
                    (publicFetchState.tested.toFloat() / publicFetchState.total.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Verifying ${publicFetchState.tested} / ${publicFetchState.total}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Text(
                            text = "${publicFetchState.workingFound} online" +
                                if (publicFetchState.bestPingMs > 0) " • ${publicFetchState.bestPingMs} ms" else "",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    LinearProgressIndicator(
                        progress = { pct },
                        color = scheme.primary,
                        trackColor = scheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }
            }

            // Optional collapsible Search Bar
            AnimatedVisibility(visible = showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search by name, host, country, or protocol...",
                            fontSize = 12.sp,
                            fontFamily = JakartaFontFamily
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear search"
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("servers_search_input")
                )
            }

            // Optional collapsible Protocol Filter Bar
            AnimatedVisibility(visible = showProtoFilters) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedProtoFilter == null,
                        onClick = { selectedProtoFilter = null },
                        label = {
                            Text(
                                text = "All Protocols",
                                fontSize = 11.5.sp,
                                fontFamily = JakartaFontFamily
                            )
                        },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = scheme.primary,
                            selectedLabelColor = scheme.onPrimary,
                            containerColor = scheme.surface,
                            labelColor = scheme.onSurfaceVariant
                        ),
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
                                selected = selectedProtoFilter == proto,
                                onClick = {
                                    selectedProtoFilter = if (selectedProtoFilter == proto) null else proto
                                },
                                label = {
                                    Text(
                                        text = "${proto.badge} ($count)",
                                        fontSize = 11.5.sp,
                                        fontFamily = JakartaFontFamily
                                    )
                                },
                                border = null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = scheme.primary,
                                    selectedLabelColor = scheme.onPrimary,
                                    containerColor = scheme.surface,
                                    labelColor = scheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(50)
                            )
                        }
                    }
                }
            }

            // Main Servers List
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .navigationBarsPadding()
                    .testTag("servers_list")
            ) {
                if (filteredServers.isEmpty()) {
                    item(key = "empty_servers") {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = scheme.surface),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 32.dp)
                            ) {
                                Surface(
                                    color = scheme.surfaceContainerHigh,
                                    shape = CircleShape,
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Public,
                                            contentDescription = null,
                                            tint = scheme.primary,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = if (allServers.isEmpty()) "No servers yet" else "No matching servers",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = scheme.onSurface,
                                    fontFamily = JakartaFontFamily
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (allServers.isEmpty()) {
                                        "Tap + above to add a server link/JSON, or fetch working public nodes from a subscription URL."
                                    } else {
                                        "Try switching tabs, pinging servers, or clearing your search filter."
                                    },
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = scheme.onSurfaceVariant,
                                    fontFamily = JakartaFontFamily,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = onOpenFetchDialog,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.testTag("empty_fetch_servers_button")
                                    ) {
                                        Text(
                                            text = "Fetch URL",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = JakartaFontFamily
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = onOpenImportDialog,
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = scheme.surfaceContainerHigh,
                                            contentColor = scheme.onSurface
                                        ),
                                        modifier = Modifier.testTag("empty_add_server_button")
                                    ) {
                                        Text(
                                            text = "Add Server",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = JakartaFontFamily
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (activeTab == ServerListTab.ALL || activeTab == ServerListTab.LOW_PING) {
                    // Country-wise collapsible groups (start collapsed unless user taps or actively searches)
                    items(countryGroups, key = { "country_${it.key}" }) { (countryName, rawCountryList) ->
                        val orderedCountryServers = remember(rawCountryList) {
                            rawCountryList.sortedBy { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }
                        }
                        val bestPing = orderedCountryServers.firstOrNull { it.latencyMs > 0 }?.latencyMs
                            ?: orderedCountryServers.firstOrNull()?.latencyMs
                            ?: 0
                        val flag = orderedCountryServers.firstOrNull { it.flagEmoji.isNotBlank() }?.flagEmoji ?: "🌐"
                        val hasSelected = orderedCountryServers.any { activeServer != null && it.id == activeServer.id }
                        val isExpanded = expandedCountries[countryName] ?: (searchQuery.isNotBlank())

                        val chevronAngle by animateFloatAsState(
                            targetValue = if (isExpanded) 90f else 0f,
                            animationSpec = tween(durationMillis = 180),
                            label = "country_chevron_$countryName"
                        )

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                color = if (hasSelected) scheme.surfaceContainerHigh else scheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        expandedCountries[countryName] = !isExpanded
                                    }
                                    .testTag("country_group_$countryName")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = flag,
                                        fontSize = 18.sp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = countryName,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = scheme.onSurface,
                                                fontFamily = JakartaFontFamily,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (hasSelected) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(6.dp)
                                                        .clip(CircleShape)
                                                        .background(scheme.primary)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${orderedCountryServers.size} ${if (orderedCountryServers.size == 1) "node" else "nodes"}",
                                            fontSize = 10.5.sp,
                                            color = scheme.onSurfaceVariant,
                                            fontFamily = JakartaFontFamily
                                        )
                                    }
                                    val pingLabel = when {
                                        bestPing > 0 -> "$bestPing ms"
                                        bestPing < 0 -> "Timeout"
                                        else -> "Untested"
                                    }
                                    val pingColor = when {
                                        bestPing in 1..180 -> StatusActiveGreen
                                        bestPing in 181..400 -> StatusWarningAmber
                                        bestPing > 400 || bestPing < 0 -> scheme.error
                                        else -> scheme.onSurfaceVariant
                                    }
                                    Text(
                                        text = pingLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = pingColor,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = Icons.Default.ChevronRight,
                                        contentDescription = if (isExpanded) "Collapse $countryName" else "Expand $countryName",
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .rotate(chevronAngle)
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = isExpanded,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 7.dp, start = 6.dp)
                                ) {
                                    orderedCountryServers.forEach { server ->
                                        val isSelected = activeServer != null && server.id == activeServer.id
                                        val isChecked = server.id in selectedBatchIds
                                        ServerListItemCard(
                                            server = server,
                                            isSelected = isSelected,
                                            isConnected = isSelected && isConnected,
                                            isTestingThisNode = server.id in pingingServerIds,
                                            isSelectionMode = isSelectionMode,
                                            isBatchChecked = isChecked,
                                            effectiveLatencyMs = if (isSelected && liveLatencyMs > 0) liveLatencyMs else server.latencyMs,
                                            downlinkBytes = if (isSelected) downlinkBytes else 0L,
                                            uplinkBytes = if (isSelected) uplinkBytes else 0L,
                                            onSelect = {
                                                if (isSelectionMode) {
                                                    selectedBatchIds = if (isChecked) {
                                                        selectedBatchIds - server.id
                                                    } else {
                                                        selectedBatchIds + server.id
                                                    }
                                                } else {
                                                    onSelectServer(server.id)
                                                    onBack()
                                                }
                                            },
                                            onLongPress = {
                                                if (!isSelectionMode) {
                                                    isSelectionMode = true
                                                    selectedBatchIds = setOf(server.id)
                                                }
                                            },
                                            onPingSingle = { onPingSingleServer(server.id) },
                                            onCopySharePayload = {
                                                val payload = VpnShareUriBuilder.buildSharePayload(server)
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("HollowX Server", payload))
                                                onShowMessage("Copied config for ${resolveServerTitle(server)}")
                                            },
                                            onEditJson = { jsonEditServer = server },
                                            onInspect = { inspectedServer = server },
                                            onDelete = { onDeleteServer(server.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // FASTEST (Top 10) or CUSTOM flat list
                    if (activeTab == ServerListTab.FASTEST) {
                        item(key = "fastest_section_label") {
                            Text(
                                text = "TOP ${filteredServers.size} FASTEST",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }

                    items(filteredServers, key = { it.id }) { server ->
                        val isSelected = activeServer != null && server.id == activeServer.id
                        val isChecked = server.id in selectedBatchIds
                        ServerListItemCard(
                            server = server,
                            isSelected = isSelected,
                            isConnected = isSelected && isConnected,
                            isTestingThisNode = server.id in pingingServerIds,
                            isSelectionMode = isSelectionMode,
                            isBatchChecked = isChecked,
                            effectiveLatencyMs = if (isSelected && liveLatencyMs > 0) liveLatencyMs else server.latencyMs,
                            downlinkBytes = if (isSelected) downlinkBytes else 0L,
                            uplinkBytes = if (isSelected) uplinkBytes else 0L,
                            onSelect = {
                                if (isSelectionMode) {
                                    selectedBatchIds = if (isChecked) {
                                        selectedBatchIds - server.id
                                    } else {
                                        selectedBatchIds + server.id
                                    }
                                } else {
                                    onSelectServer(server.id)
                                    onBack()
                                }
                            },
                            onLongPress = {
                                if (!isSelectionMode) {
                                    isSelectionMode = true
                                    selectedBatchIds = setOf(server.id)
                                }
                            },
                            onPingSingle = { onPingSingleServer(server.id) },
                            onCopySharePayload = {
                                val payload = VpnShareUriBuilder.buildSharePayload(server)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("HollowX Server", payload))
                                onShowMessage("Copied config for ${resolveServerTitle(server)}")
                            },
                            onEditJson = { jsonEditServer = server },
                            onInspect = { inspectedServer = server },
                            onDelete = { onDeleteServer(server.id) }
                        )
                    }
                }
            }
        }
    }

    // Delete All Servers Confirmation Dialog
    if (showDeleteAllConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllConfirm = false },
            shape = RoundedCornerShape(22.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "Delete all servers?",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Text(
                    text = "This removes all ${allServers.size} saved servers from HollowX. You can fetch or import them again anytime.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllConfirm = false
                        isSelectionMode = false
                        selectedBatchIds = emptySet()
                        onDeleteAllServers()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Delete All", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllConfirm = false }) {
                    Text("Cancel", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                }
            }
        )
    }

    // Per-Server Details Dialog
    inspectedServer?.let { server ->
        AlertDialog(
            onDismissRequest = { inspectedServer = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = resolveServerTitle(server),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    ServerMetaLine("Protocol", server.protocol.badge)
                    ServerMetaLine("Address", "${server.host}:${server.port}")
                    ServerMetaLine("Transport", server.network.ifBlank { "tcp" }.uppercase())
                    ServerMetaLine("Security", server.security.ifBlank { "none" }.uppercase())
                    if (server.sni.isNotBlank()) {
                        ServerMetaLine("SNI", server.sni)
                    }
                    ServerMetaLine("Region", "${server.flagEmoji} ${server.countryName}")
                    ServerMetaLine(
                        "Status",
                        when {
                            server.latencyMs > 0 -> "${server.latencyMs} ms"
                            server.latencyMs < 0 -> "Timeout"
                            else -> "Untested"
                        }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = server.id
                        inspectedServer = null
                        onSelectServer(id)
                        onBack()
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = "Use Server",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedServer = null }) {
                    Text("Close", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                }
            }
        )
    }

    // Inspect / Edit Xray Outbound JSON Dialog
    jsonEditServer?.let { server ->
        var jsonDraft by remember(server.id) { mutableStateOf(VpnShareUriBuilder.buildEditableJson(server)) }
        var jsonError by remember(server.id) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { jsonEditServer = null },
            shape = RoundedCornerShape(22.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "Inspect / Edit JSON",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = resolveServerTitle(server),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    OutlinedTextField(
                        value = jsonDraft,
                        onValueChange = {
                            jsonDraft = it
                            jsonError = false
                        },
                        isError = jsonError,
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = scheme.onSurface
                        ),
                        maxLines = 12,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .testTag("server_json_editor_field")
                    )
                    if (jsonError) {
                        Text(
                            text = "Invalid Xray JSON object. Ensure \"protocol\" and \"settings\" are valid.",
                            fontSize = 11.sp,
                            color = scheme.error,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val saved = onUpdateServerJson(server.id, jsonDraft)
                        if (saved) {
                            jsonEditServer = null
                        } else {
                            jsonError = true
                        }
                    },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Save", fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("HollowX Server JSON", jsonDraft))
                            onShowMessage("Copied JSON to clipboard")
                        }
                    ) {
                        Text("Copy", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                    }
                    TextButton(onClick = { jsonEditServer = null }) {
                        Text("Cancel", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerListItemCard(
    server: VpnProxyServer,
    isSelected: Boolean,
    isConnected: Boolean,
    isTestingThisNode: Boolean,
    isSelectionMode: Boolean,
    isBatchChecked: Boolean,
    effectiveLatencyMs: Int,
    downlinkBytes: Long,
    uplinkBytes: Long,
    onSelect: () -> Unit,
    onLongPress: () -> Unit,
    onPingSingle: () -> Unit,
    onCopySharePayload: () -> Unit,
    onEditJson: () -> Unit,
    onInspect: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var showCardMenu by remember { mutableStateOf(false) }

    val displayTitle = remember(server) { resolveServerTitle(server) }
    val specSubtitle = remember(server) { buildServerSpecLine(server) }
    val hasTraffic = isConnected && (downlinkBytes > 0L || uplinkBytes > 0L)

    val containerColor = when {
        isSelectionMode && isBatchChecked -> scheme.surfaceContainerHigh
        isSelected -> scheme.surfaceContainerHigh
        else -> scheme.surface
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onSelect,
                onLongClick = onLongPress
            )
            .testTag("server_card_${server.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
        ) {
            if (isSelectionMode) {
                Surface(
                    shape = CircleShape,
                    color = if (isBatchChecked) scheme.primary else scheme.surfaceContainerHighest,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .size(20.dp)
                ) {
                    if (isBatchChecked) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = scheme.onPrimary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = displayTitle,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isSelected) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = scheme.primary
                        ) {
                            Text(
                                text = "ACTIVE",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                                color = scheme.onPrimary,
                                fontFamily = JakartaFontFamily,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                            )
                        }
                    }
                }

                Text(
                    text = specSubtitle,
                    fontSize = 11.sp,
                    color = if (isSelected) scheme.onSurface.copy(alpha = 0.78f) else scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val bottomLineText = when {
                    isTestingThisNode -> "${server.flagEmoji} ${server.countryName}  •  Testing..."
                    hasTraffic -> {
                        val traffic = "↓ ${formatCompactBytes(downlinkBytes)} • ↑ ${formatCompactBytes(uplinkBytes)}"
                        if (effectiveLatencyMs > 0) "$traffic  •  $effectiveLatencyMs ms" else traffic
                    }
                    effectiveLatencyMs > 0 -> {
                        "${server.flagEmoji} ${server.countryName}  •  $effectiveLatencyMs ms"
                    }
                    effectiveLatencyMs < 0 -> {
                        "${server.flagEmoji} ${server.countryName}  •  Timeout"
                    }
                    else -> {
                        "${server.flagEmoji} ${server.countryName}  •  Untested"
                    }
                }

                val bottomLineColor = when {
                    isTestingThisNode -> scheme.primary
                    hasTraffic -> scheme.onSurfaceVariant
                    effectiveLatencyMs in 1..180 -> StatusActiveGreen
                    effectiveLatencyMs in 181..400 -> StatusWarningAmber
                    effectiveLatencyMs > 400 -> scheme.error
                    effectiveLatencyMs < 0 -> scheme.error
                    else -> scheme.onSurfaceVariant
                }

                Text(
                    text = bottomLineText,
                    fontSize = 10.5.sp,
                    color = bottomLineColor,
                    fontFamily = JakartaFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            if (isTestingThisNode) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    color = scheme.primary,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(16.dp)
                )
            } else if (isSelected && !isSelectionMode) {
                Icon(
                    imageVector = Icons.Default.CheckCircleOutline,
                    contentDescription = "Active Server",
                    tint = scheme.primary,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(18.dp)
                        .testTag("server_active_tick_${server.id}")
                )
            }

            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { showCardMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("server_menu_${server.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Server Actions",
                            tint = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = showCardMenu,
                        onDismissRequest = { showCardMenu = false },
                        containerColor = scheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (isSelected) "Selected" else "Connect / Select",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 12.5.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.CheckCircleOutline,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                showCardMenu = false
                                onSelect()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                val pingHint = when {
                                    effectiveLatencyMs > 0 -> " (${effectiveLatencyMs} ms)"
                                    effectiveLatencyMs < 0 -> " (Timeout)"
                                    else -> ""
                                }
                                Text(
                                    text = "Ping this server$pingHint",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 12.5.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Speed,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                showCardMenu = false
                                onPingSingle()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Copy link / config",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 12.5.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                showCardMenu = false
                                onCopySharePayload()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Inspect / Edit JSON",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 12.5.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                showCardMenu = false
                                onEditJson()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Server details",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 12.5.sp,
                                    color = scheme.onSurface
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = scheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                showCardMenu = false
                                onInspect()
                            }
                        )
                        HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.5f))
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete server",
                                    fontFamily = JakartaFontFamily,
                                    fontSize = 12.5.sp,
                                    color = scheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    tint = scheme.error,
                                    modifier = Modifier.size(17.dp)
                                )
                            },
                            onClick = {
                                showCardMenu = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerMetaLine(label: String, value: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = scheme.onSurfaceVariant,
            fontFamily = JakartaFontFamily
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurface,
            fontFamily = JakartaFontFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun resolveServerTitle(server: VpnProxyServer): String {
    val cleanName = server.name.trim()
    if (cleanName.isNotEmpty() && cleanName != server.host) {
        return cleanName
    }
    val cityPart = server.city.trim().ifBlank { server.countryName }
    val codePart = server.countryCode.trim().uppercase()
    return if (codePart.isNotEmpty() && !cityPart.endsWith(codePart, ignoreCase = true)) {
        "$cityPart-$codePart"
    } else {
        cityPart.ifBlank { server.host }
    }
}

private fun buildServerSpecLine(server: VpnProxyServer): String {
    val proto = server.protocol.badge.uppercase(Locale.US)
    val net = server.network.ifBlank { "tcp" }.uppercase(Locale.US)
    val sec = server.security.takeIf { it.isNotBlank() && !it.equals("none", ignoreCase = true) }
        ?.uppercase(Locale.US)
    val transport = if (sec != null) "$net / $sec" else net
    return "$proto · $transport  •  ${server.host}"
}

private fun formatCompactBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
