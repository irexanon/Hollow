package com.hollow.app.isolation.feature.cloner

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.pkg.InstalledAppInfo
import com.hollow.app.isolation.ui.components.rememberAppIconBitmap
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.JakartaFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppClonerScreen(
    viewModel: AppClonerViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val allApps by viewModel.allInstalledApps.collectAsState()
    val sandboxSlots by viewModel.sandboxSlots.collectAsState()
    val selectedUserId by viewModel.selectedSandboxUserId.collectAsState()
    val isBusy by viewModel.isBusy.collectAsState()
    val isRootAvailable by viewModel.isRootAvailable.collectAsState()

    var showCreateSlotDialog by remember { mutableStateOf(false) }
    var showCloneSheet by remember { mutableStateOf(false) }
    var slotToDelete by remember { mutableStateOf<MountManager.SecondaryUserInfo?>(null) }
    var appToWipe by remember { mutableStateOf<InstalledAppInfo?>(null) }
    var appToUnclone by remember { mutableStateOf<InstalledAppInfo?>(null) }

    BackHandler { onBack() }

    val selectedSlot = remember(sandboxSlots, selectedUserId) {
        sandboxSlots.firstOrNull { it.userId == selectedUserId } ?: sandboxSlots.firstOrNull()
    }

    val totalSandboxedCount = remember(allApps) {
        allApps.count { it.isHollowSandboxApp }
    }

    val appsInSelectedSlot = remember(allApps, selectedSlot) {
        val targetUid = selectedSlot?.userId ?: return@remember emptyList()
        allApps.filter { it.isHollowSandboxApp && it.userId == targetUid }
    }

    val appsCountByUser = remember(allApps) {
        allApps.filter { it.isHollowSandboxApp }.groupingBy { it.userId }.eachCount()
    }

    Scaffold(
        containerColor = scheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            if (isRootAvailable && selectedSlot != null) {
                ExtendedFloatingActionButton(
                    onClick = { showCloneSheet = true },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Clone App"
                        )
                    },
                    text = {
                        Text(
                            text = "Clone App",
                            fontWeight = FontWeight.Bold,
                            fontFamily = JakartaFontFamily
                        )
                    },
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    modifier = Modifier.testTag("fab_clone_app")
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
                .testTag("app_cloner_screen")
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            // Top Header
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
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("app_cloner_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = scheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "App Cloner",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = JakartaFontFamily
                        )
                        Text(
                            text = "${sandboxSlots.size} sandbox slot${if (sandboxSlots.size == 1) "" else "s"} • $totalSandboxedCount cloned app${if (totalSandboxedCount == 1) "" else "s"}",
                            fontSize = 12.sp,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }

                IconButton(
                    onClick = { viewModel.refreshSandboxEnvironment() },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("btn_refresh_sandbox")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Sandbox Slots",
                        tint = scheme.primary
                    )
                }

                if (isRootAvailable) {
                    Button(
                        onClick = { showCreateSlotDialog = true },
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("btn_new_sandbox_slot")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "New Sandbox Slot",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "New Slot",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            }

            if (isBusy) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Dedicated Isolation Notice Card
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.primaryContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dedicated Hollow Sandbox",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Runs in isolated secondary users (HollowSandbox_N), 100% separate from Island Work Profile and OEM Phone Cloner.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            }

            if (!isRootAvailable) {
                Spacer(modifier = Modifier.height(14.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.errorContainer.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Root Required",
                            tint = scheme.error
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Root Access Required",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = "Grant Root permission to Hollow in Magisk, KernelSU, or APatch to create dedicated Hollow Sandbox users and clone apps.",
                                fontSize = 12.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
                return@Column
            }

            if (sandboxSlots.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "SANDBOX SLOTS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(sandboxSlots, key = { it.userId }) { slot ->
                        val isSelected = selectedSlot?.userId == slot.userId
                        val slotCount = appsCountByUser[slot.userId] ?: 0
                        Surface(
                            color = if (isSelected) scheme.primaryContainer else scheme.surface,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) scheme.primary else scheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { viewModel.selectSandboxSlot(slot.userId) }
                                .testTag("sandbox_slot_chip_${slot.userId}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                            ) {
                                Column {
                                    Text(
                                        text = slot.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                                        fontFamily = JakartaFontFamily
                                    )
                                    Text(
                                        text = "User ${slot.userId} • $slotCount app${if (slotCount == 1) "" else "s"}",
                                        fontSize = 11.sp,
                                        color = if (isSelected) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                                        fontFamily = JakartaFontFamily
                                    )
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                IconButton(
                                    onClick = { slotToDelete = slot },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("btn_delete_slot_${slot.userId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Remove ${slot.name}",
                                        tint = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (sandboxSlots.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(scheme.primaryContainer)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = null,
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No Sandbox Slots Created",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Create an isolated HollowSandbox user to clone any app cleanly without affecting Island Work Profile or your phone's built-in App Cloner.",
                            fontSize = 13.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { showCreateSlotDialog = true },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("empty_create_sandbox_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Create HollowSandbox_1",
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
            } else if (appsInSelectedSlot.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(scheme.surface)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PhoneAndroid,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "${selectedSlot?.name ?: "Sandbox"} is Empty",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Clone any installed app into User ${selectedSlot?.userId ?: ""} to give it isolated storage, device ID spoofing, GPS, and VPN routing.",
                            fontSize = 12.5.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { showCloneSheet = true },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("empty_clone_app_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Clone App into Sandbox",
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(appsInSelectedSlot, key = { it.instanceKey }) { appInfo ->
                        SandboxedAppCard(
                            appInfo = appInfo,
                            enabled = !isBusy,
                            onLaunch = { viewModel.launchSandboxedApp(appInfo) },
                            onWipe = { appToWipe = appInfo },
                            onUnclone = { appToUnclone = appInfo }
                        )
                    }
                }
            }
        }
    }

    if (showCreateSlotDialog) {
        var customSlotName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateSlotDialog = false },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "New Hollow Sandbox",
                    fontWeight = FontWeight.Bold,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Creates an isolated secondary Android user named HollowSandbox_<name> with its own /data/user/<uid>/ storage.",
                        fontSize = 12.5.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                    OutlinedTextField(
                        value = customSlotName,
                        onValueChange = { customSlotName = it },
                        label = { Text("Slot Name (optional)", fontFamily = JakartaFontFamily) },
                        placeholder = { Text("e.g. Banking or Alt1", fontSize = 12.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.createSandboxSlot(customSlotName)
                        showCreateSlotDialog = false
                    },
                    modifier = Modifier.testTag("confirm_create_sandbox_btn")
                ) {
                    Text("Create", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateSlotDialog = false }) {
                    Text("Cancel", fontFamily = JakartaFontFamily)
                }
            }
        )
    }

    slotToDelete?.let { targetSlot ->
        AlertDialog(
            onDismissRequest = { slotToDelete = null },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Remove ${targetSlot.name}?",
                    fontWeight = FontWeight.Bold,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Text(
                    text = "This permanently deletes User ${targetSlot.userId} and all cloned apps and app data inside this Hollow Sandbox slot. Island Work Profile and your phone's App Cloner will not be touched.",
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeSandboxSlot(targetSlot.userId)
                        slotToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError
                    )
                ) {
                    Text("Delete Slot", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { slotToDelete = null }) {
                    Text("Cancel", fontFamily = JakartaFontFamily)
                }
            }
        )
    }

    appToWipe?.let { targetApp ->
        AlertDialog(
            onDismissRequest = { appToWipe = null },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Wipe ${targetApp.appName} Data?",
                    fontWeight = FontWeight.Bold,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Text(
                    text = "Clears all accounts, cache, and local files for ${targetApp.appName} inside Sandbox User ${targetApp.userId}. Main profile data remains untouched.",
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.wipeAppData(targetApp)
                        appToWipe = null
                    }
                ) {
                    Text("Wipe Data", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { appToWipe = null }) {
                    Text("Cancel", fontFamily = JakartaFontFamily)
                }
            }
        )
    }

    appToUnclone?.let { targetApp ->
        AlertDialog(
            onDismissRequest = { appToUnclone = null },
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = "Uninstall from Sandbox?",
                    fontWeight = FontWeight.Bold,
                    fontFamily = JakartaFontFamily
                )
            },
            text = {
                Text(
                    text = "Removes ${targetApp.appName} from Sandbox User ${targetApp.userId}. The copy installed on your Main profile will remain intact.",
                    fontSize = 13.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.uncloneApp(targetApp)
                        appToUnclone = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.error,
                        contentColor = scheme.onError
                    )
                ) {
                    Text("Uninstall", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { appToUnclone = null }) {
                    Text("Cancel", fontFamily = JakartaFontFamily)
                }
            }
        )
    }

    if (showCloneSheet && selectedSlot != null) {
        CloneCandidateBottomSheet(
            targetSlot = selectedSlot,
            allApps = allApps,
            alreadyClonedPackages = appsInSelectedSlot.map { it.packageName }.toSet(),
            isBusy = isBusy,
            onClone = { appInfo ->
                viewModel.cloneAppToSelectedSlot(appInfo)
                showCloneSheet = false
            },
            onDismiss = { showCloneSheet = false }
        )
    }
}

@Composable
private fun SandboxedAppCard(
    appInfo: InstalledAppInfo,
    enabled: Boolean,
    onLaunch: () -> Unit,
    onWipe: () -> Unit,
    onUnclone: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sandbox_app_card_${appInfo.instanceKey}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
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
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.primaryContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            tint = scheme.onPrimaryContainer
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
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = JakartaFontFamily,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(scheme.primaryContainer)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "USER ${appInfo.userId}",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onPrimaryContainer,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                    Text(
                        text = appInfo.packageName,
                        fontSize = 11.sp,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val activeBadges = buildList {
                if (appInfo.hideCloneEnvironment) add("Anti-MultiUser Cloak")
                if (appInfo.isIdentitySpoofed) add("Identity Spoofed")
                if (appInfo.spoofLocationEnabled) add("GPS")
                if (appInfo.vpnProxyEnabled) add("VPN")
                if (appInfo.isHiddenOrDisguised) add("Stealth")
            }
            if (activeBadges.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    activeBadges.take(4).forEach { badge ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(scheme.secondaryContainer.copy(alpha = 0.6f))
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = scheme.onSecondaryContainer,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onLaunch,
                    enabled = enabled,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("btn_launch_sandbox_${appInfo.instanceKey}")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Launch",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily
                    )
                }

                OutlinedButton(
                    onClick = onWipe,
                    enabled = enabled,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("btn_wipe_sandbox_${appInfo.instanceKey}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = "Wipe App Data",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Wipe",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = JakartaFontFamily
                    )
                }

                IconButton(
                    onClick = onUnclone,
                    enabled = enabled,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("btn_unclone_sandbox_${appInfo.instanceKey}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Uninstall from Sandbox",
                        tint = scheme.error
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloneCandidateBottomSheet(
    targetSlot: MountManager.SecondaryUserInfo,
    allApps: List<InstalledAppInfo>,
    alreadyClonedPackages: Set<String>,
    isBusy: Boolean,
    onClone: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var includeSystemApps by remember { mutableStateOf(false) }

    val candidates = remember(allApps, alreadyClonedPackages, searchQuery, includeSystemApps) {
        allApps.filter { app ->
            app.userId == 0 &&
                !app.isWorkProfileApp &&
                !app.isClonedApp &&
                !app.isHollowSandboxApp &&
                app.packageName !in alreadyClonedPackages &&
                app.packageName != "com.hollow.app" &&
                (includeSystemApps || !app.isSystemApp) &&
                (searchQuery.isBlank() ||
                    app.appName.contains(searchQuery, ignoreCase = true) ||
                    app.packageName.contains(searchQuery, ignoreCase = true))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Clone into ${targetSlot.name}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = "Target: Isolated User ${targetSlot.userId}",
                        fontSize = 12.sp,
                        color = scheme.primary,
                        fontFamily = JakartaFontFamily
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Close",
                        tint = scheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search installed apps to clone...", fontSize = 13.sp) },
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
                            Icon(imageVector = Icons.Default.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = scheme.primary,
                    unfocusedBorderColor = scheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("clone_candidate_search")
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !includeSystemApps,
                    onClick = { includeSystemApps = false },
                    label = { Text("Downloaded", fontSize = 12.sp, fontFamily = JakartaFontFamily) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = scheme.primaryContainer,
                        selectedLabelColor = scheme.onPrimaryContainer
                    )
                )
                FilterChip(
                    selected = includeSystemApps,
                    onClick = { includeSystemApps = true },
                    label = { Text("Include System", fontSize = 12.sp, fontFamily = JakartaFontFamily) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = scheme.primaryContainer,
                        selectedLabelColor = scheme.onPrimaryContainer
                    )
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(candidates, key = { it.packageName }) { candidate ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(scheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        val iconBitmap = rememberAppIconBitmap(
                            packageName = candidate.packageName,
                            drawable = candidate.icon,
                            sizePx = 72,
                            userId = 0
                        )
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = candidate.appName,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = candidate.appName,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = candidate.packageName,
                                fontSize = 10.5.sp,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onClone(candidate) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("btn_clone_pkg_${candidate.packageName}")
                        ) {
                            Text(
                                text = "Clone",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }
                }
            }
        }
    }
}
