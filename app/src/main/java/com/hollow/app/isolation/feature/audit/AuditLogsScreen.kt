package com.hollow.app.isolation.feature.audit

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.data.entity.AccessAuditLog
import com.hollow.app.isolation.feature.dashboard.DashboardViewModel
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.ui.components.AuditActionBadge
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.util.friendlyPathSummary
import com.hollow.app.ui.theme.JakartaFontFamily

private enum class LogFilterType(val label: String) {
    ALL("All Events"),
    BLOCKED("Blocked"),
    SPOOFED("Identity / GPS"),
    PROTECTED("Protected"),
    ALLOWED("Allowed")
}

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
                    log.action.name.contains(searchQuery, ignoreCase = true)
            matchesFilter && matchesSearch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("audit_logs_screen")
    ) {
        Spacer(modifier = Modifier.height(4.dp))

        // Professional Top Bar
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
                        modifier = Modifier.size(36.dp).testTag("audit_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = scheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Logs",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            fontFamily = JakartaFontFamily,
                            color = scheme.onBackground
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(scheme.primary.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${auditLogs.size}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.primary,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                    Text(
                        text = "Real-time security interceptions & privacy shields",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            if (auditLogs.isNotEmpty()) {
                IconButton(
                    onClick = { showClearConfirmDialog = true },
                    modifier = Modifier.size(36.dp).testTag("btn_clear_audit_logs")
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

        Spacer(modifier = Modifier.height(10.dp))

        // Search Input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = "Search by app, package, or event path...",
                    color = scheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontFamily = JakartaFontFamily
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
                            modifier = Modifier.size(16.dp)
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
                .testTag("audit_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Filter Chips Row
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(LogFilterType.entries) { filter ->
                val isSelected = selectedFilter == filter
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedFilter = filter },
                    label = {
                        Text(
                            text = filter.label,
                            fontFamily = JakartaFontFamily,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = scheme.primaryContainer,
                        selectedLabelColor = scheme.onPrimaryContainer,
                        containerColor = scheme.surface,
                        labelColor = scheme.onSurfaceVariant
                    ),
                    modifier = Modifier.height(30.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filteredLogs.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(scheme.surfaceContainerHigh)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (searchQuery.isNotBlank()) "No matching security events" else "No Security Activity Yet",
                        color = scheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (searchQuery.isNotBlank()) "Try searching for a different keyword or filter."
                        else "Protected apps' file interceptions, identity cloaking, and GPS spoofing events will appear here in real time.",
                        color = scheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontFamily = JakartaFontFamily,
                        modifier = Modifier.fillMaxWidth(),
                        lineHeight = 17.sp
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filteredLogs, key = { it.id }) { log ->
                    AuditLogItemCard(
                        log = log,
                        onCopy = {
                            clipboardManager.setText(AnnotatedString(log.requestedPath))
                        }
                    )
                }
            }
        }
    }

    if (showClearConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showClearConfirmDialog = false },
            title = {
                Text(
                    text = "Clear Activity History?",
                    fontWeight = FontWeight.Bold,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Text(
                    text = "This will permanently remove all ${auditLogs.size} recorded audit logs from the device database.",
                    fontSize = 13.sp,
                    fontFamily = JakartaFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAuditLogs()
                        showClearConfirmDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = scheme.error)
                ) {
                    Text("Clear All", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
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
private fun AuditLogItemCard(
    log: AccessAuditLog,
    onCopy: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val categoryIcon = getCategoryIcon(log.action, log.requestedPath)
    val accentColor = getActionAccentColor(log.action, scheme)

    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audit_log_item_${log.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            // Header Row: Category Icon + App Name + Timestamp + Action Badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accentColor.copy(alpha = 0.12f))
                    ) {
                        Icon(
                            imageVector = categoryIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = log.appName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = log.packageName,
                            fontSize = 11.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    AuditActionBadge(action = log.action)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = formatLogTimestamp(log.timestamp),
                        fontSize = 10.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Details / Path Monospace Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(scheme.surfaceContainerLow)
                    .clickable { onCopy() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = friendlyPathSummary(log.requestedPath),
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy event details",
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

private fun getCategoryIcon(action: AuditAction, path: String): ImageVector {
    return when {
        action == AuditAction.IDENTITY_SPOOFED || path.contains("Build.", ignoreCase = true) -> Icons.Default.Fingerprint
        path.contains("Location", ignoreCase = true) || path.contains("GPS", ignoreCase = true) -> Icons.Default.GpsFixed
        action == AuditAction.BLOCKED -> Icons.Default.Shield
        action == AuditAction.SPOOFED_EMPTY -> Icons.Default.VisibilityOff
        path.contains("Proxy", ignoreCase = true) || path.contains("iptables", ignoreCase = true) || path.contains("VPN", ignoreCase = true) -> Icons.Default.Public
        else -> Icons.Default.Security
    }
}

private fun getActionAccentColor(action: AuditAction, scheme: androidx.compose.material3.ColorScheme): Color {
    return when (action) {
        AuditAction.BLOCKED -> Color(0xFFEF4444)
        AuditAction.IDENTITY_SPOOFED -> Color(0xFF10B981)
        AuditAction.SPOOFED_EMPTY -> Color(0xFF06B6D4)
        AuditAction.ENCRYPTED -> Color(0xFF8B5CF6)
        AuditAction.REDIRECTED -> Color(0xFF0EA5E9)
        AuditAction.PERMITTED -> scheme.onSurfaceVariant
    }
}

private fun formatLogTimestamp(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> "Just now"
        diff < 3600_000 -> "${diff / 60_000}m ago"
        diff < 86400_000 -> android.text.format.DateFormat.format("h:mm a", timestamp).toString()
        else -> android.text.format.DateFormat.format("MMM d, h:mm a", timestamp).toString()
    }
}
