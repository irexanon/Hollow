package com.hollow.app.isolation.feature.audit

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.data.entity.AccessAuditLog
import com.hollow.app.isolation.feature.dashboard.DashboardViewModel
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.ui.components.HollowScreenHeader
import com.hollow.app.isolation.ui.components.HollowSectionLabel
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.util.friendlyPathSummary
import com.hollow.app.ui.theme.JakartaFontFamily
import com.hollow.app.ui.theme.JetBrainsMonoFontFamily
import com.hollow.app.ui.theme.StatusActiveContainer
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusErrorContainer
import com.hollow.app.ui.theme.StatusErrorRed
import com.hollow.app.ui.theme.StatusInfoBlue
import com.hollow.app.ui.theme.StatusInfoContainer
import com.hollow.app.ui.theme.StatusWarningAmber
import com.hollow.app.ui.theme.StatusWarningContainer
import com.hollow.app.ui.theme.groupedRowShape
import kotlinx.coroutines.delay
import java.util.Calendar

private enum class LogFilterType(val label: String) {
    ALL("All"),
    SPOOFED("Spoofed"),
    BLOCKED("Blocked"),
    PROTECTED("Protected"),
    ALLOWED("Allowed")
}

private data class LogVisualStyle(
    val icon: ImageVector,
    val label: String,
    val accent: Color,
    val container: Color
)

@Composable
fun AuditLogsScreen(
    viewModel: DashboardViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val clipboardManager = LocalClipboardManager.current
    val auditLogs by viewModel.recentAuditLogs.collectAsState()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(LogFilterType.ALL) }
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var selectedLog by remember { mutableStateOf<AccessAuditLog?>(null) }
    var copyFeedbackMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copyFeedbackMessage) {
        if (copyFeedbackMessage != null) {
            delay(2000L)
            copyFeedbackMessage = null
        }
    }

    val filterCounts = remember(auditLogs) {
        var spoofed = 0
        var blocked = 0
        var protected = 0
        var allowed = 0
        auditLogs.forEach { log ->
            when (log.action) {
                AuditAction.IDENTITY_SPOOFED, AuditAction.SPOOFED_EMPTY -> spoofed++
                AuditAction.BLOCKED -> blocked++
                AuditAction.ENCRYPTED, AuditAction.REDIRECTED -> protected++
                AuditAction.PERMITTED -> allowed++
            }
        }
        mapOf(
            LogFilterType.ALL to auditLogs.size,
            LogFilterType.SPOOFED to spoofed,
            LogFilterType.BLOCKED to blocked,
            LogFilterType.PROTECTED to protected,
            LogFilterType.ALLOWED to allowed
        )
    }

    val filteredLogs = remember(auditLogs, selectedFilter, searchQuery) {
        auditLogs.filter { log ->
            val matchesFilter = when (selectedFilter) {
                LogFilterType.ALL -> true
                LogFilterType.BLOCKED -> log.action == AuditAction.BLOCKED
                LogFilterType.SPOOFED -> log.action == AuditAction.IDENTITY_SPOOFED || log.action == AuditAction.SPOOFED_EMPTY
                LogFilterType.PROTECTED -> log.action == AuditAction.ENCRYPTED || log.action == AuditAction.REDIRECTED
                LogFilterType.ALLOWED -> log.action == AuditAction.PERMITTED
            }
            val matchesSearch = searchQuery.isBlank() ||
                    log.appName.contains(searchQuery, ignoreCase = true) ||
                    log.packageName.contains(searchQuery, ignoreCase = true) ||
                    log.requestedPath.contains(searchQuery, ignoreCase = true) ||
                    log.details.contains(searchQuery, ignoreCase = true) ||
                    log.operation.contains(searchQuery, ignoreCase = true) ||
                    log.action.name.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    val groupedByDate = remember(filteredLogs) {
        filteredLogs.groupBy { formatDateSectionHeader(it.timestamp) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 16.dp)
            .testTag("audit_logs_screen")
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        HollowScreenHeader(
            title = "Activity Logs",
            subtitle = if (auditLogs.isEmpty()) {
                "Real-time security & spoofing audit trail"
            } else if (filteredLogs.size == auditLogs.size) {
                "${auditLogs.size} recorded event${if (auditLogs.size == 1) "" else "s"}"
            } else {
                "Showing ${filteredLogs.size} of ${auditLogs.size} events"
            },
            onBack = onBack,
            backTestTag = "audit_back_button",
            actions = {
                if (filteredLogs.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            val exportText = buildString {
                                appendLine("HollowX Activity Logs (${filteredLogs.size} events)")
                                appendLine("----------------------------------------")
                                filteredLogs.forEach { log ->
                                    appendLine(formatLogForClipboard(log))
                                }
                            }
                            clipboardManager.setText(AnnotatedString(exportText))
                            copyFeedbackMessage = "Copied ${filteredLogs.size} log${if (filteredLogs.size == 1) "" else "s"}"
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_export_audit_logs")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy visible logs",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
                if (auditLogs.isNotEmpty()) {
                    IconButton(
                        onClick = { showClearConfirmDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_clear_audit_logs")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Clear History",
                            tint = scheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Compact 3-Tile Tappable Telemetry Summary Strip
        if (auditLogs.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .testTag("audit_summary_strip")
            ) {
                LogSummaryTile(
                    label = "Total",
                    count = filterCounts[LogFilterType.ALL] ?: 0,
                    dotColor = scheme.onSurface,
                    isSelected = selectedFilter == LogFilterType.ALL,
                    onClick = { selectedFilter = LogFilterType.ALL },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                LogSummaryTile(
                    label = "Spoofed",
                    count = filterCounts[LogFilterType.SPOOFED] ?: 0,
                    dotColor = StatusActiveGreen,
                    isSelected = selectedFilter == LogFilterType.SPOOFED,
                    onClick = {
                        selectedFilter = if (selectedFilter == LogFilterType.SPOOFED) LogFilterType.ALL else LogFilterType.SPOOFED
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                LogSummaryTile(
                    label = "Blocked",
                    count = filterCounts[LogFilterType.BLOCKED] ?: 0,
                    dotColor = StatusErrorRed,
                    isSelected = selectedFilter == LogFilterType.BLOCKED,
                    onClick = {
                        selectedFilter = if (selectedFilter == LogFilterType.BLOCKED) LogFilterType.ALL else LogFilterType.BLOCKED
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Borderless Pill Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = "Search app, package, or event...",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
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
                .testTag("audit_search_input")
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Filter Chips Row with Live Category Counts
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(LogFilterType.entries) { filter ->
                val isSelected = selectedFilter == filter
                val count = filterCounts[filter] ?: 0
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedFilter = filter },
                    label = {
                        Text(
                            text = if (count > 0) "${filter.label} ($count)" else filter.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                    },
                    shape = RoundedCornerShape(50),
                    border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = scheme.primary,
                        selectedLabelColor = scheme.onPrimary,
                        containerColor = scheme.surface,
                        labelColor = scheme.onSurfaceVariant
                    ),
                    modifier = Modifier.heightIn(min = 36.dp)
                )
            }
        }

        // Instant Copy Feedback Banner
        AnimatedVisibility(
            visible = copyFeedbackMessage != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            copyFeedbackMessage?.let { msg ->
                Surface(
                    color = StatusActiveContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = StatusActiveGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = StatusActiveGreen
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredLogs.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surface),
                    shape = RoundedCornerShape(24.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(scheme.surfaceContainerHigh)
                        ) {
                            Icon(
                                imageVector = if (searchQuery.isNotBlank() || selectedFilter != LogFilterType.ALL) {
                                    Icons.Default.Search
                                } else {
                                    Icons.Default.Shield
                                },
                                contentDescription = null,
                                tint = scheme.onSurface,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "No matching events"
                                selectedFilter != LogFilterType.ALL -> "No ${selectedFilter.label.lowercase()} events"
                                else -> "No activity recorded yet"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = when {
                                searchQuery.isNotBlank() || selectedFilter != LogFilterType.ALL ->
                                    "Try clearing your search or switching back to all events."
                                else ->
                                    "App stealth changes, identity spoofing, GPS teleports, and VPN events will stream here live."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp
                        )
                        if (searchQuery.isNotBlank() || selectedFilter != LogFilterType.ALL) {
                            Spacer(modifier = Modifier.height(16.dp))
                            FilledTonalButton(
                                onClick = {
                                    searchQuery = ""
                                    selectedFilter = LogFilterType.ALL
                                },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = scheme.surfaceContainerHigh,
                                    contentColor = scheme.onSurface
                                )
                            ) {
                                Text(
                                    text = "Reset Filters",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                groupedByDate.forEach { (dateHeader, logsInDay) ->
                    item(key = "header_$dateHeader") {
                        HollowSectionLabel(
                            text = dateHeader,
                            modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
                        )
                    }
                    itemsIndexed(
                        items = logsInDay,
                        key = { _, log -> log.id }
                    ) { index, log ->
                        val isTop = index == 0
                        val isBottom = index == logsInDay.lastIndex
                        AuditLogTimelineRow(
                            log = log,
                            shape = groupedRowShape(isTop = isTop, isBottom = isBottom),
                            onClick = { selectedLog = log }
                        )
                        if (!isBottom) {
                            Spacer(modifier = Modifier.height(2.dp))
                        } else {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }

    selectedLog?.let { log ->
        AuditLogDetailBottomSheet(
            log = log,
            onCopyReport = {
                clipboardManager.setText(AnnotatedString(formatLogForClipboard(log)))
                copyFeedbackMessage = "Copied event details"
            },
            onDismiss = { selectedLog = null }
        )
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            containerColor = scheme.surface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Clear Activity Logs?",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
            },
            text = {
                Text(
                    text = "This permanently removes all ${auditLogs.size} recorded events from device storage.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAuditLogs()
                        showClearConfirmDialog = false
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError
                    )
                ) {
                    Text("Clear All", fontWeight = FontWeight.Bold, fontFamily = JakartaFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmDialog = false }) {
                    Text("Cancel", fontFamily = JakartaFontFamily)
                }
            }
        )
    }
}

@Composable
private fun LogSummaryTile(
    label: String,
    count: Int,
    dotColor: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) scheme.surfaceContainerHigh else scheme.surface
        ),
        shape = RoundedCornerShape(18.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
    ) {
        Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = count.toString(),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                fontFamily = JakartaFontFamily,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AuditLogTimelineRow(
    log: AccessAuditLog,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val style = resolveLogVisualStyle(log, scheme)
    val summaryText = remember(log.id, log.details, log.requestedPath) {
        log.details.trim().ifBlank { friendlyPathSummary(log.requestedPath) }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable { onClick() }
            .testTag("audit_log_item_${log.id}")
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
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(style.container)
            ) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = null,
                    tint = style.accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = log.appName.ifBlank { log.packageName },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = formatLogTimestamp(log.timestamp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(7.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = style.container,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = style.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = style.accent,
                            fontFamily = JakartaFontFamily,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }

                    if (log.operation.isNotBlank()) {
                        Surface(
                            color = scheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = log.operation.uppercase(),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFontFamily,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    Text(
                        text = log.packageName,
                        fontSize = 10.sp,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.78f),
                        fontFamily = JetBrainsMonoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Inspect event",
                tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuditLogDetailBottomSheet(
    log: AccessAuditLog,
    onCopyReport: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val style = resolveLogVisualStyle(log, scheme)
    var copiedLocal by remember(log.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.background,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(scheme.surfaceContainerHighest)
            )
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .verticalScroll(rememberScrollState())
        ) {
            // Sheet Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(style.container)
                ) {
                    Icon(
                        imageVector = style.icon,
                        contentDescription = null,
                        tint = style.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = log.appName.ifBlank { log.packageName },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = log.packageName,
                        fontSize = 11.5.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JetBrainsMonoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(scheme.surface)
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Close",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Structured Metadata Card
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(20.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Status",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant
                        )
                        Surface(
                            color = style.container,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = style.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = style.accent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = scheme.surfaceContainerHigh)

                    DetailMetaRow(
                        label = "Operation",
                        value = log.operation.ifBlank { "EVENT" }.uppercase(),
                        isMono = true
                    )

                    DetailMetaRow(
                        label = "Timestamp",
                        value = formatFullTimestamp(log.timestamp),
                        isMono = false
                    )

                    if (log.details.isNotBlank()) {
                        HorizontalDivider(color = scheme.surfaceContainerHigh)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "DETAILS",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                            Text(
                                text = log.details,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurface,
                                lineHeight = 20.sp
                            )
                        }
                    }

                    if (log.requestedPath.isNotBlank()) {
                        HorizontalDivider(color = scheme.surfaceContainerHigh)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "EVENT TARGET / PATH",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = log.requestedPath,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = scheme.onSurface,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    if (log.targetResolvedPath.isNotBlank() && log.targetResolvedPath != log.requestedPath) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "RESOLVED TARGET",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                            Surface(
                                color = scheme.surfaceContainerLow,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = log.targetResolvedPath,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = scheme.onSurface,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Action Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = {
                        onCopyReport()
                        copiedLocal = true
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = if (copiedLocal) Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (copiedLocal) "Copied" else "Copy Full Log",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailMetaRow(
    label: String,
    value: String,
    isMono: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontFamily = if (isMono) JetBrainsMonoFontFamily else JakartaFontFamily
            ),
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun resolveLogVisualStyle(
    log: AccessAuditLog,
    scheme: androidx.compose.material3.ColorScheme
): LogVisualStyle {
    val path = "${log.requestedPath} ${log.details} ${log.operation}"
    val icon = when {
        path.contains("GPS", ignoreCase = true) || path.contains("Location", ignoreCase = true) -> Icons.Default.GpsFixed
        path.contains("VPN", ignoreCase = true) || path.contains("Proxy", ignoreCase = true) || path.contains("iptables", ignoreCase = true) -> Icons.Default.Public
        log.action == AuditAction.SPOOFED_EMPTY || path.contains("Hide", ignoreCase = true) || path.contains("Disguise", ignoreCase = true) || path.contains("Stealth", ignoreCase = true) -> Icons.Default.VisibilityOff
        log.action == AuditAction.IDENTITY_SPOOFED || path.contains("Build.", ignoreCase = true) || path.contains("Identity", ignoreCase = true) || path.contains("IMEI", ignoreCase = true) -> Icons.Default.Fingerprint
        log.action == AuditAction.BLOCKED -> Icons.Default.Shield
        log.action == AuditAction.ENCRYPTED -> Icons.Default.Lock
        else -> Icons.Default.Security
    }

    return when (log.action) {
        AuditAction.BLOCKED -> LogVisualStyle(
            icon = icon,
            label = "Blocked",
            accent = StatusErrorRed,
            container = StatusErrorContainer
        )
        AuditAction.IDENTITY_SPOOFED -> LogVisualStyle(
            icon = icon,
            label = "Spoofed",
            accent = StatusActiveGreen,
            container = StatusActiveContainer
        )
        AuditAction.SPOOFED_EMPTY -> LogVisualStyle(
            icon = icon,
            label = "Hidden",
            accent = StatusInfoBlue,
            container = StatusInfoContainer
        )
        AuditAction.ENCRYPTED -> LogVisualStyle(
            icon = icon,
            label = "Protected",
            accent = StatusActiveGreen,
            container = StatusActiveContainer
        )
        AuditAction.REDIRECTED -> LogVisualStyle(
            icon = icon,
            label = "Routed",
            accent = StatusWarningAmber,
            container = StatusWarningContainer
        )
        AuditAction.PERMITTED -> LogVisualStyle(
            icon = icon,
            label = "Allowed",
            accent = scheme.onSurfaceVariant,
            container = scheme.surfaceContainerHigh
        )
    }
}

private fun formatDateSectionHeader(timestamp: Long): String {
    val nowCal = Calendar.getInstance()
    val logCal = Calendar.getInstance().apply { timeInMillis = timestamp }
    val sameYear = nowCal.get(Calendar.YEAR) == logCal.get(Calendar.YEAR)
    val dayDiff = nowCal.get(Calendar.DAY_OF_YEAR) - logCal.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "TODAY"
        sameYear && dayDiff == 1 -> "YESTERDAY"
        sameYear -> DateFormat.format("MMM d", timestamp).toString().uppercase()
        else -> DateFormat.format("MMM d, yyyy", timestamp).toString().uppercase()
    }
}

private fun formatLogTimestamp(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> "Just now"
        diff < 3_600_000 -> "${diff / 60_000}m ago"
        diff < 86_400_000 -> DateFormat.format("h:mm a", timestamp).toString()
        else -> DateFormat.format("MMM d, h:mm a", timestamp).toString()
    }
}

private fun formatFullTimestamp(timestamp: Long): String {
    return DateFormat.format("MMM d, yyyy • h:mm:ss a", timestamp).toString()
}

private fun formatLogForClipboard(log: AccessAuditLog): String {
    return buildString {
        append("[${formatFullTimestamp(log.timestamp)}] ")
        append("${log.action.name} (${log.operation.ifBlank { "EVENT" }}) | ")
        append("${log.appName} (${log.packageName}) | ")
        if (log.details.isNotBlank()) {
            append("${log.details} | ")
        }
        append(log.requestedPath)
        if (log.targetResolvedPath.isNotBlank() && log.targetResolvedPath != log.requestedPath) {
            append(" -> ${log.targetResolvedPath}")
        }
    }
}
