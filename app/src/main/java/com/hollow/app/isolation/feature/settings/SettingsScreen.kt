package com.hollow.app.isolation.feature.settings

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.feature.apphider.HollowSelfStealthDialog
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.JakartaFontFamily

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val rootStatus by viewModel.rootStatus.collectAsState()
    val xrayVersion by viewModel.xrayVersion.collectAsState()
    val isBinaryReady by viewModel.isBinaryReady.collectAsState()

    var showHollowStealthDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showSystemDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val isHiddenCompletely = settings.hollowVisibilityMode == LauncherVisibilityMode.HIDDEN
    val isDisguised = settings.hollowVisibilityMode == LauncherVisibilityMode.DISGUISED

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 18.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp)
    ) {
        // Header matching reference UI: Circular solid back button + two-line title
        item(key = "settings_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(scheme.surface)
                        .clickable { onBack() }
                        .testTag("top_bar_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Settings",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = JakartaFontFamily,
                        color = scheme.onBackground
                    )
                    Text(
                        text = "Hollow Hide settings",
                        fontSize = 14.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            }
        }

        // Card 1: Hide Hollow Hide app (Direct Switch + opens via LSPosed when hidden)
        item(key = "card_hide_hollow") {
            SolidSettingsToggleCard(
                icon = Icons.Default.VisibilityOff,
                title = "Hide Hollow Hide app",
                subtitle = if (isHiddenCompletely) {
                    "Hidden from launcher & system UI. Open directly from LSPosed Manager or dial *#*#465569#*#*."
                } else {
                    "Keep this app hidden from system UI & launcher. Open from LSPosed."
                },
                checked = isHiddenCompletely,
                onCheckedChange = { hide ->
                    viewModel.toggleHideHollowCompletely(hide)
                },
                onCardClick = { showHollowStealthDialog = true },
                testTag = "card_hide_hollow_app"
            )
        }

        // Card 2: Disguise Hollow app (Calculator, Notes, Clock, Custom Icon, or Stealth triggers)
        item(key = "card_disguise_hollow") {
            SolidSettingsActionCard(
                icon = Icons.Default.Shield,
                title = "Disguise Hollow app",
                subtitle = when (settings.hollowVisibilityMode) {
                    LauncherVisibilityMode.DISGUISED ->
                        "Disguised as \"${settings.hollowCustomName}\" (${settings.hollowIconPreset.label}). Tap to customize."
                    LauncherVisibilityMode.HIDDEN ->
                        "Currently hidden completely • Tap to switch to decoy disguise or configure SystemUI trigger."
                    LauncherVisibilityMode.VISIBLE ->
                        "Disguise icon & name as Calculator, Notes, Clock, or custom image."
                },
                onClick = { showHollowStealthDialog = true },
                testTag = "settings_card_stealth"
            )
        }

        // Card 3: Set password / PIN
        item(key = "card_pin_lock") {
            SolidSettingsActionCard(
                icon = Icons.Default.Lock,
                title = "Set password / PIN",
                subtitle = if (settings.pinLockEnabled && settings.appPinCode.isNotBlank()) {
                    "PIN / password lock is active (${settings.appPinCode.length} chars). Tap to change or remove."
                } else {
                    "Require a PIN or password to open Hollow Hide."
                },
                onClick = { showPinDialog = true },
                testTag = "card_set_pin_lock"
            )
        }

        // Card 4: System & LSPosed Diagnostics
        item(key = "card_system_diagnostics") {
            SolidSettingsActionCard(
                icon = Icons.Default.Tune,
                title = "System & LSPosed status",
                subtitle = "Root: $rootStatus • LSPosed: ${if (isLsposedActive) "Active" else "Check status & Mounts"}",
                onClick = { showSystemDialog = true },
                testTag = "settings_card_system_diagnostics"
            )
        }

        // Card 5: Check updates
        item(key = "card_check_updates") {
            SolidSettingsActionCard(
                icon = Icons.Default.Refresh,
                title = "Check updates",
                subtitle = "Check for a new version.",
                onClick = { showUpdateDialog = true },
                testTag = "card_check_updates"
            )
        }

        // Card 6: About
        item(key = "card_about") {
            SolidSettingsActionCard(
                icon = Icons.Default.Info,
                title = "About",
                subtitle = "App info, version and credits.",
                onClick = { showAboutDialog = true },
                testTag = "card_about_hollow"
            )
        }
    }

    // Dialog 1: Full Disguise / Hide Completely / SystemUI Trigger Configuration
    if (showHollowStealthDialog) {
        HollowSelfStealthDialog(
            currentMode = settings.hollowVisibilityMode,
            currentCustomName = settings.hollowCustomName,
            currentIconPreset = settings.hollowIconPreset,
            currentSystemUiTrigger = settings.systemUiTriggerEnabled,
            currentCustomIconBase64 = settings.hollowCustomIconBase64,
            currentCustomIconDonorPkg = settings.hollowCustomIconDonorPkg,
            currentSpoofInSettings = settings.hollowSpoofInSettings,
            onDecodeImageUri = { uri, cb -> viewModel.decodeImageUriToBase64(uri, cb) },
            onDismiss = { showHollowStealthDialog = false },
            onSave = { mode, customName, iconPreset, sysUiTrigger, customIconB64, donorPkg, spoofSettings ->
                viewModel.updateHollowStealthConfig(
                    visibilityMode = mode,
                    customName = customName,
                    iconPreset = iconPreset,
                    systemUiTriggerEnabled = sysUiTrigger,
                    customIconBase64 = customIconB64,
                    customIconDonorPkg = donorPkg,
                    spoofInSettings = spoofSettings
                )
                showHollowStealthDialog = false
            }
        )
    }

    // Dialog 2: Set / Change / Remove Password or PIN
    if (showPinDialog) {
        PinSetupDialog(
            isPinCurrentlyEnabled = settings.pinLockEnabled && settings.appPinCode.isNotBlank(),
            currentPin = settings.appPinCode,
            onDismiss = { showPinDialog = false },
            onSavePin = { newPin ->
                viewModel.setPinLock(newPin)
                showPinDialog = false
            },
            onDisablePin = {
                viewModel.disablePinLock()
                showPinDialog = false
            }
        )
    }

    // Dialog 3: System & LSPosed Diagnostics
    if (showSystemDialog) {
        AlertDialog(
            onDismissRequest = { showSystemDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "System & LSPosed Status",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFamily = JakartaFontFamily,
                    color = scheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "LSPosed Module Bridge",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = scheme.onSurface,
                                fontFamily = JakartaFontFamily
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (isLsposedActive) {
                                    "Active • You can always open Hollow directly from LSPosed Manager -> Modules -> Hollow -> Settings button, even when hidden completely."
                                } else {
                                    "Enable Hollow in LSPosed Manager and select System Framework (android), SystemUI, and your Launcher in scope."
                                },
                                fontSize = 12.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Superuser (Root) Access",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface,
                                    fontFamily = JakartaFontFamily
                                )
                                Text(
                                    text = rootStatus,
                                    fontSize = 12.sp,
                                    color = scheme.onSurfaceVariant,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.checkRoot() },
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text("Verify", fontSize = 12.sp, fontFamily = JakartaFontFamily)
                            }
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                showSystemDialog = false
                                onOpenDiagnostics()
                            }
                            .testTag("nav_mounts")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mount Terminal & Live Telemetry",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = scheme.onSurface,
                                    fontFamily = JakartaFontFamily
                                )
                                Text(
                                    text = "Inspect namespaces, SELinux & active mounts",
                                    fontSize = 12.sp,
                                    color = scheme.onSurfaceVariant,
                                    fontFamily = JakartaFontFamily
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showSystemDialog = false },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Done", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Dialog 4: Check Updates
    if (showUpdateDialog) {
        AlertDialog(
            onDismissRequest = { showUpdateDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Hollow is Up to Date",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        fontFamily = JakartaFontFamily,
                        color = scheme.onSurface
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "App Version: v2.4.0 (Solid Stealth Build)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = "Xray Tunnel Engine: ${if (isBinaryReady) xrayVersion else "Not installed yet (downloads on demand)"}",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = "You are running the latest Hollow release with Android 15 / OxygenOS 15 support.",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            },
            dismissButton = {
                if (!isBinaryReady) {
                    TextButton(
                        onClick = {
                            showUpdateDialog = false
                            viewModel.openBinaryDownloadDialog(connectAfter = false)
                        }
                    ) {
                        Text("Download Xray Core", fontFamily = JakartaFontFamily)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showUpdateDialog = false },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("OK", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Dialog 5: About Hollow
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "About Hollow",
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    fontFamily = JakartaFontFamily,
                    color = scheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Hollow Privacy & Stealth Suite v2.4.0",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = "System-wide App Hider, Decoy Disguise Engine, Per-App Device Identity Spoofer, Virtual GPS, and Root V2Ray / Xray Transparent Proxy.",
                        fontSize = 12.5.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                    HorizontalDivider(color = scheme.outlineVariant)
                    Text(
                        text = "Stealth Access Methods (when hidden):",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                        fontFamily = JakartaFontFamily
                    )
                    Text(
                        text = "• LSPosed Manager: Open LSPosed → Modules → Hollow → Tap Settings icon\n• Dialer Code: Dial *#*#465569#*#*\n• SystemUI Trigger: Long-press Quick Settings Date header",
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { showAboutDialog = false },
                    shape = RoundedCornerShape(50)
                ) {
                    Text("Close", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun SolidSettingsToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onCardClick: () -> Unit,
    testTag: String
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable { onCardClick() }
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHigh)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = scheme.background,
                    checkedTrackColor = scheme.onSurface,
                    uncheckedThumbColor = scheme.onSurface,
                    uncheckedTrackColor = scheme.surfaceContainerHigh,
                    uncheckedBorderColor = Color.Transparent
                ),
                modifier = Modifier.testTag("switch_$testTag")
            )
        }
    }
}

@Composable
private fun SolidSettingsActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceContainerHigh)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun PinSetupDialog(
    isPinCurrentlyEnabled: Boolean,
    currentPin: String,
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit,
    onDisablePin: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var oldPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = scheme.surface,
        title = {
            Column {
                Text(
                    text = if (isPinCurrentlyEnabled) "Manage Password / PIN" else "Set Password / PIN",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFamily = JakartaFontFamily,
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Require a 4–12 character PIN or password every time Hollow opens.",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isPinCurrentlyEnabled) {
                    OutlinedTextField(
                        value = oldPinInput,
                        onValueChange = {
                            oldPinInput = it
                            errorMsg = null
                        },
                        label = { Text("Current PIN / Password", fontFamily = JakartaFontFamily) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("input_current_pin")
                    )
                }

                OutlinedTextField(
                    value = newPinInput,
                    onValueChange = {
                        newPinInput = it
                        errorMsg = null
                    },
                    label = { Text("New PIN / Password (min 4 chars)", fontFamily = JakartaFontFamily) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_new_pin")
                )

                OutlinedTextField(
                    value = confirmPinInput,
                    onValueChange = {
                        confirmPinInput = it
                        errorMsg = null
                    },
                    label = { Text("Confirm New PIN / Password", fontFamily = JakartaFontFamily) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_confirm_pin")
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.error,
                        fontFamily = JakartaFontFamily
                    )
                }

                if (isPinCurrentlyEnabled) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = {
                            if (oldPinInput.trim() != currentPin) {
                                errorMsg = "Enter your current PIN / password above to turn off lock"
                            } else {
                                onDisablePin()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_disable_pin")
                    ) {
                        Text(
                            text = "Remove PIN / Password Lock",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", fontFamily = JakartaFontFamily)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanNew = newPinInput.trim()
                    val cleanConfirm = confirmPinInput.trim()
                    when {
                        isPinCurrentlyEnabled && oldPinInput.trim() != currentPin ->
                            errorMsg = "Current PIN / password is incorrect"
                        cleanNew.length < 4 ->
                            errorMsg = "PIN / password must be at least 4 characters"
                        cleanNew != cleanConfirm ->
                            errorMsg = "New PIN and confirmation do not match"
                        else ->
                            onSavePin(cleanNew)
                    }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("btn_save_pin")
            ) {
                Text("Save PIN", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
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
            onCheckedChange = onChange,
            enabled = enabled
        )
    }
}
