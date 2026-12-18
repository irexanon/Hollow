package com.hollow.app.isolation.feature.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.feature.apphider.HollowSelfStealthDialog
import com.hollow.app.isolation.model.LauncherVisibilityMode
import com.hollow.app.isolation.mount.MountManager
import com.hollow.app.isolation.ui.components.HollowScreenHeader
import com.hollow.app.isolation.ui.components.M3eLoadingIndicator
import com.hollow.app.isolation.ui.components.M3eWavyLinearProgressIndicator
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.isolation.util.GithubReleaseUpdater
import com.hollow.app.isolation.util.ReleaseUpdateState
import com.hollow.app.ui.theme.JakartaFontFamily
import com.hollow.app.ui.theme.StatusConnected

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    onBack: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    onOpenGettingStarted: () -> Unit = {},
    onOpenAbout: () -> Unit = {}
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val rootStatus by viewModel.rootStatus.collectAsState()
    val releaseUpdateState by viewModel.releaseUpdateState.collectAsState()
    val overlayStatus by viewModel.android14OverlayStatus.collectAsState()
    val isBackupBusy by viewModel.isBackupBusy.collectAsState()

    var showHollowStealthDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showDialerCodeDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showOverlaysDialog by remember { mutableStateOf(false) }
    var showSystemDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportStealthBackup(uri)
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importStealthBackup(uri)
        }
    }

    val exportSepolicyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportSepolicyModuleZip(uri)
        }
    }

    val isHiddenCompletely = settings.hollowVisibilityMode == LauncherVisibilityMode.HIDDEN
    val hasCustomDialer = settings.customDialerCode.isNotBlank()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .padding(horizontal = 16.dp)
            .testTag("settings_screen"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)
    ) {
        item(key = "settings_header") {
            HollowScreenHeader(
                title = "Settings",
                subtitle = "HollowX configuration & updates",
                onBack = onBack,
                backTestTag = "top_bar_back_button"
            )
        }

        item(key = "section_stealth_security") {
            com.hollow.app.isolation.ui.components.HollowSectionLabel(text = "Stealth & Security")
        }

        item(key = "group_stealth_security") {
            com.hollow.app.isolation.ui.components.GroupedList(containerColor = scheme.surface) {
                add {
                    SolidSettingsToggleCard(
                        icon = Icons.Default.VisibilityOff,
                        title = "Hide HollowX app",
                        subtitle = if (isHiddenCompletely) {
                            if (hasCustomDialer) {
                                "Hidden from launcher & system UI. Open via LSPosed or dial *#*#${settings.customDialerCode}#*#*."
                            } else {
                                "Hidden from launcher & system UI. Open directly from LSPosed Manager or Quick Settings."
                            }
                        } else {
                            "Keep HollowX hidden from system UI & launcher. Open from LSPosed."
                        },
                        checked = isHiddenCompletely,
                        onCheckedChange = { hide ->
                            viewModel.toggleHideHollowCompletely(hide)
                        },
                        onCardClick = { showHollowStealthDialog = true },
                        testTag = "card_hide_hollow_app"
                    )
                }
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.Shield,
                        title = "Disguise HollowX app",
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
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.PhoneAndroid,
                        title = "Custom dialer code",
                        subtitle = if (hasCustomDialer) {
                            "Dial *#*#${settings.customDialerCode}#*#* in Phone app to open HollowX. Tap to change or remove."
                        } else {
                            "Set your own secret dialer code (*#*#CODE#*#*) to open HollowX when hidden."
                        },
                        onClick = { showDialerCodeDialog = true },
                        testTag = "card_custom_dialer_code"
                    )
                }
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.Lock,
                        title = "Set password / PIN",
                        subtitle = if (settings.pinLockEnabled && settings.appPinCode.isNotBlank()) {
                            "PIN / password lock is active. Tap to change or remove."
                        } else {
                            "Require a PIN or password to open HollowX."
                        },
                        onClick = { showPinDialog = true },
                        testTag = "card_set_pin_lock"
                    )
                }
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.Refresh,
                        title = "Backup & restore stealth rules",
                        subtitle = "Export or import hidden apps, 9-surface scopes & custom icons (.zip).",
                        onClick = { showBackupDialog = true },
                        testTag = "card_backup_restore_stealth"
                    )
                }
                add {
                    val overlaySub = when {
                        !overlayStatus.apiSupported ->
                            "Android 14+ optional system-wide icon overlays (using client hooks on API ${overlayStatus.sdkInt})."
                        !settings.android14IconOverlaysEnabled ->
                            "Disabled • Using client-side drawable disguise hooks."
                        overlayStatus.sepolicyMarkerActive ->
                            "Active (${overlayStatus.activeOverlayCount} overlay(s)) • SELinux boot rule loaded."
                        else ->
                            "Enabled • Flash SELinux rule zip in root manager for persistent system icons."
                    }
                    SolidSettingsActionCard(
                        icon = Icons.Default.Settings,
                        title = "Android 14+ system icon overlays",
                        subtitle = overlaySub,
                        onClick = {
                            viewModel.refreshOverlayStatus()
                            showOverlaysDialog = true
                        },
                        testTag = "card_android14_icon_overlays"
                    )
                }
            }
        }

        item(key = "section_system_app") {
            com.hollow.app.isolation.ui.components.HollowSectionLabel(text = "System & App")
        }

        item(key = "group_system_app") {
            val subText = when (val st = releaseUpdateState) {
                is ReleaseUpdateState.Checking -> "Checking for updates..."
                is ReleaseUpdateState.Checked -> if (st.info.isUpdateAvailable) {
                    "Update ${st.info.tagName} available"
                } else {
                    "Up to date (v${BuildConfig.VERSION_NAME})"
                }
                is ReleaseUpdateState.Downloading -> "Downloading update (${st.progressPercent}%)..."
                is ReleaseUpdateState.Installing -> "Installing update..."
                is ReleaseUpdateState.Error -> "Update check failed — tap to retry"
                ReleaseUpdateState.Idle -> "Version ${BuildConfig.VERSION_NAME}"
            }
            com.hollow.app.isolation.ui.components.GroupedList(containerColor = scheme.surface) {
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.Tune,
                        title = "System & LSPosed status",
                        subtitle = "Root: $rootStatus • LSPosed: ${if (isLsposedActive) "Active" else "Check status & Mounts"}",
                        onClick = { showSystemDialog = true },
                        testTag = "settings_card_system_diagnostics"
                    )
                }
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.Shield,
                        title = "Getting Started & Permissions",
                        subtitle = "Features overview, usage guide, and Root & LSPosed permissions.",
                        onClick = onOpenGettingStarted,
                        testTag = "card_getting_started_settings"
                    )
                }
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.Refresh,
                        title = "Check updates",
                        subtitle = subText,
                        onClick = {
                            showUpdateDialog = true
                            viewModel.checkGithubAppUpdate()
                        },
                        testTag = "card_check_updates"
                    )
                }
                add {
                    SolidSettingsActionCard(
                        icon = Icons.Default.Info,
                        title = "About",
                        subtitle = "Version ${BuildConfig.VERSION_NAME}",
                        onClick = onOpenAbout,
                        testTag = "card_about_hollow"
                    )
                }
            }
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
            currentCustomDialerCode = settings.customDialerCode,
            onDecodeImageUri = { uri, cb -> viewModel.decodeImageUriToBase64(uri, cb) },
            onDismiss = { showHollowStealthDialog = false },
            onSave = { mode, customName, iconPreset, sysUiTrigger, customIconB64, donorPkg, spoofSettings, customDialer ->
                viewModel.updateHollowStealthConfig(
                    visibilityMode = mode,
                    customName = customName,
                    iconPreset = iconPreset,
                    systemUiTriggerEnabled = sysUiTrigger,
                    customIconBase64 = customIconB64,
                    customIconDonorPkg = donorPkg,
                    spoofInSettings = spoofSettings,
                    customDialerCode = customDialer
                )
                showHollowStealthDialog = false
            }
        )
    }

    // Dialog 2: Custom Secret Dialer Code Setup
    if (showDialerCodeDialog) {
        DialerCodeSetupDialog(
            currentCode = settings.customDialerCode,
            onDismiss = { showDialerCodeDialog = false },
            onSaveCode = { newCode ->
                viewModel.setCustomDialerCode(newCode)
                showDialerCodeDialog = false
            },
            onClearCode = {
                viewModel.clearCustomDialerCode()
                showDialerCodeDialog = false
            }
        )
    }

    // Dialog 3: Set / Change / Remove Password or PIN
    if (showPinDialog) {
        PinSetupDialog(
            isPinCurrentlyEnabled = settings.pinLockEnabled && settings.appPinCode.isNotBlank(),
            onVerifyCurrentPin = { entered -> viewModel.verifyCurrentPin(entered) },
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

    // Dialog 4: System & LSPosed Diagnostics
    if (showSystemDialog) {
        AlertDialog(
            onDismissRequest = { showSystemDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = scheme.surface,
            title = {
                Text(
                    text = "System & LSPosed Status",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "LSPosed Module Bridge",
                                style = MaterialTheme.typography.titleSmall,
                                color = scheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isLsposedActive) {
                                    "Active • You can always open HollowX directly from LSPosed Manager -> Modules -> HollowX -> Settings button, even when hidden completely."
                                } else {
                                    "Enable HollowX in LSPosed Manager and select System Framework (android), SystemUI, and your Launcher in scope."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Superuser (Root) Access",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = rootStatus,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = { viewModel.checkRoot() },
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = scheme.surfaceContainerHighest,
                                    contentColor = scheme.onSurface
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text("Verify", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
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
                                .padding(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mount Terminal & Live Telemetry",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = scheme.onSurface
                                )
                                Text(
                                    text = "Inspect namespaces, SELinux & active mounts",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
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
                    Text("Done", style = MaterialTheme.typography.labelLarge)
                }
            }
        )
    }

    // Dialog 5: Clean Minimal App Updater
    if (showUpdateDialog) {
        GithubReleaseUpdateDialog(
            state = releaseUpdateState,
            onDismiss = { showUpdateDialog = false },
            onRetry = { viewModel.checkGithubAppUpdate() },
            onDownloadAndInstall = { info -> viewModel.downloadAndInstallGithubUpdate(info) }
        )
    }

    // Dialog 6: Stealth Rules Zip Backup & Restore
    if (showBackupDialog) {
        StealthBackupDialog(
            isBusy = isBackupBusy,
            onDismiss = { showBackupDialog = false },
            onExportClick = {
                exportBackupLauncher.launch("hollowx-stealth-backup.zip")
            },
            onImportClick = {
                importBackupLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
            }
        )
    }

    // Dialog 7: Android 14+ System Icon Overlays & SELinux Module
    if (showOverlaysDialog) {
        Android14OverlaysDialog(
            enabled = settings.android14IconOverlaysEnabled,
            status = overlayStatus,
            onDismiss = { showOverlaysDialog = false },
            onToggleEnabled = { viewModel.setAndroid14IconOverlaysEnabled(it) },
            onExportSepolicyZip = {
                exportSepolicyLauncher.launch("hollow_sepolicy.zip")
            },
            onClearAllOverlays = { viewModel.clearAllSystemIconOverlays() }
        )
    }
}

@Composable
fun GithubReleaseUpdateDialog(
    state: ReleaseUpdateState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit = {},
    onDownloadAndInstall: (com.hollow.app.isolation.util.GithubReleaseInfo) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isUpdateAvailable = state is ReleaseUpdateState.Checked &&
        state.info.isUpdateAvailable &&
        state.info.apkDownloadUrl.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = scheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = when {
                    state is ReleaseUpdateState.Checking || state is ReleaseUpdateState.Idle -> Icons.Default.Refresh
                    isUpdateAvailable || state is ReleaseUpdateState.Downloading || state is ReleaseUpdateState.Installing -> Icons.Default.Refresh
                    state is ReleaseUpdateState.Error -> Icons.Default.ErrorOutline
                    else -> Icons.Default.CheckCircle
                }
                val tint = when {
                    isUpdateAvailable -> scheme.primary
                    state is ReleaseUpdateState.Error -> scheme.error
                    state is ReleaseUpdateState.Checked -> StatusConnected
                    else -> scheme.onSurface
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = when (state) {
                        is ReleaseUpdateState.Checking, ReleaseUpdateState.Idle -> "Checking for updates"
                        is ReleaseUpdateState.Checked -> if (isUpdateAvailable) {
                            "Update available"
                        } else {
                            "HollowX is up to date"
                        }
                        is ReleaseUpdateState.Downloading -> "Downloading update"
                        is ReleaseUpdateState.Installing -> "Installing update"
                        is ReleaseUpdateState.Error -> "Update check failed"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (state) {
                    is ReleaseUpdateState.Checking, ReleaseUpdateState.Idle -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            M3eLoadingIndicator(
                                size = 22.dp,
                                color = scheme.primary
                            )
                            Text(
                                text = "Checking for a newer version...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }

                    is ReleaseUpdateState.Checked -> {
                        val info = state.info
                        if (isUpdateAvailable) {
                            Surface(
                                color = scheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}  →  ${info.tagName}",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = scheme.onSurface
                                    )
                                    if (info.publishedAt.isNotBlank()) {
                                        Text(
                                            text = info.publishedAt,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (info.releaseNotes.isNotBlank()) {
                                Text(
                                    text = info.releaseNotes.take(260),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Text(
                                text = "You're running the latest version (v${BuildConfig.VERSION_NAME}).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }

                    is ReleaseUpdateState.Downloading -> {
                        Text(
                            text = "Downloading ${state.info.tagName} (${state.progressPercent}%)...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                        M3eWavyLinearProgressIndicator(
                            progress = (state.progressPercent / 100f).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is ReleaseUpdateState.Installing -> {
                        Text(
                            text = "Installing ${state.info.tagName}...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                    }

                    is ReleaseUpdateState.Error -> {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        dismissButton = {
            if (isUpdateAvailable) {
                TextButton(onClick = onDismiss) {
                    Text("Later", style = MaterialTheme.typography.labelLarge)
                }
            } else if (state is ReleaseUpdateState.Checking || state is ReleaseUpdateState.Idle) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            } else if (state is ReleaseUpdateState.Error) {
                TextButton(onClick = onDismiss) {
                    Text("Close", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        confirmButton = {
            when (state) {
                is ReleaseUpdateState.Checked -> {
                    if (isUpdateAvailable) {
                        Button(
                            onClick = { onDownloadAndInstall(state.info) },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Update", style = MaterialTheme.typography.labelLarge)
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Done", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                is ReleaseUpdateState.Error -> {
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Retry", style = MaterialTheme.typography.labelLarge)
                    }
                }
                else -> {}
            }
        }
    )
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCardClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.surfaceContainerHigh)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                uncheckedThumbColor = scheme.onSurface,
                uncheckedTrackColor = scheme.surfaceContainerHigh,
                uncheckedBorderColor = Color.Transparent
            ),
            modifier = Modifier.testTag("switch_$testTag")
        )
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.surfaceContainerHigh)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun DialerCodeSetupDialog(
    currentCode: String,
    onDismiss: () -> Unit,
    onSaveCode: (String) -> Unit,
    onClearCode: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var codeInput by remember { mutableStateOf(currentCode) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val hasExisting = currentCode.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = scheme.surface,
        icon = {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PhoneAndroid,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = if (hasExisting) "Custom Dialer Code" else "Set Dialer Code",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Choose a 3–12 digit code. Dial *#*#CODE#*#* in the Phone app to open HollowX when hidden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { raw ->
                        codeInput = raw.filter { it.isDigit() }.take(12)
                        errorMsg = null
                    },
                    label = { Text("Secret code digits", style = MaterialTheme.typography.bodyMedium) },
                    placeholder = { Text("e.g. 8899", style = MaterialTheme.typography.bodyMedium) },
                    prefix = {
                        Text(
                            text = "*#*#",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant
                        )
                    },
                    suffix = {
                        Text(
                            text = "#*#*",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    isError = errorMsg != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = scheme.primary,
                        unfocusedBorderColor = scheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_custom_dialer_code")
                )

                AnimatedVisibility(visible = errorMsg != null) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.error
                    )
                }

                if (hasExisting) {
                    FilledTonalButton(
                        onClick = onClearCode,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.errorContainer,
                            contentColor = scheme.onErrorContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_clear_dialer_code")
                    ) {
                        Text(
                            text = "Remove Dialer Code",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = codeInput.filter { it.isDigit() }
                    if (clean.length < 3) {
                        errorMsg = "Enter at least 3 digits"
                    } else {
                        onSaveCode(clean)
                    }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier.testTag("btn_save_dialer_code")
            ) {
                Text("Save Code", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
private fun PinSetupDialog(
    isPinCurrentlyEnabled: Boolean,
    onVerifyCurrentPin: (String) -> Boolean,
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit,
    onDisablePin: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var oldPinInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val visualTransform = if (showPasswords) {
        VisualTransformation.None
    } else {
        PasswordVisualTransformation()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = scheme.surface,
        icon = {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = scheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = if (isPinCurrentlyEnabled) "Manage App Lock" else "Set App Lock",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Require a 4–12 character PIN or password every time HollowX opens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (isPinCurrentlyEnabled) {
                    OutlinedTextField(
                        value = oldPinInput,
                        onValueChange = {
                            oldPinInput = it
                            errorMsg = null
                        },
                        label = { Text("Current PIN / Password", style = MaterialTheme.typography.bodyMedium) },
                        singleLine = true,
                        visualTransformation = visualTransform,
                        trailingIcon = {
                            IconButton(onClick = { showPasswords = !showPasswords }) {
                                Icon(
                                    imageVector = if (showPasswords) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPasswords) "Hide PIN" else "Show PIN"
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = scheme.primary,
                            unfocusedBorderColor = scheme.outlineVariant
                        ),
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
                    label = { Text("New PIN / Password (min 4)", style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    visualTransformation = visualTransform,
                    trailingIcon = if (!isPinCurrentlyEnabled) {
                        {
                            IconButton(onClick = { showPasswords = !showPasswords }) {
                                Icon(
                                    imageVector = if (showPasswords) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPasswords) "Hide PIN" else "Show PIN"
                                )
                            }
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = scheme.primary,
                        unfocusedBorderColor = scheme.outlineVariant
                    ),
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
                    label = { Text("Confirm New PIN / Password", style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    visualTransformation = visualTransform,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = scheme.primary,
                        unfocusedBorderColor = scheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_confirm_pin")
                )

                AnimatedVisibility(visible = errorMsg != null) {
                    Text(
                        text = errorMsg.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.error
                    )
                }

                if (isPinCurrentlyEnabled) {
                    FilledTonalButton(
                        onClick = {
                            if (!onVerifyCurrentPin(oldPinInput)) {
                                errorMsg = "Enter your current PIN / password above to turn off lock"
                            } else {
                                onDisablePin()
                            }
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.errorContainer,
                            contentColor = scheme.onErrorContainer
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_disable_pin")
                    ) {
                        Text(
                            text = "Remove App Lock",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanNew = newPinInput.trim()
                    val cleanConfirm = confirmPinInput.trim()
                    when {
                        isPinCurrentlyEnabled && !onVerifyCurrentPin(oldPinInput) ->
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
                Text("Save PIN", style = MaterialTheme.typography.labelLarge)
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
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                uncheckedThumbColor = scheme.onSurfaceVariant,
                uncheckedTrackColor = scheme.surfaceContainerHigh,
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
private fun StealthBackupDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = scheme.surface,
        title = {
            Column {
                Text(
                    text = "Backup & Restore Stealth",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Save or restore hidden app lists, 9-surface Hide Scopes, disguised names, custom PNG icons, and self-stealth preferences.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Your password / PIN lock credentials are never included in exported zip backups.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                if (isBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        M3eLoadingIndicator(size = 20.dp, color = scheme.primary)
                        Text(
                            text = "Processing backup archive...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                    }
                } else {
                    Button(
                        onClick = onExportClick,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_export_stealth_backup")
                    ) {
                        Text("Export Stealth Backup (.zip)", style = MaterialTheme.typography.labelLarge)
                    }

                    FilledTonalButton(
                        onClick = onImportClick,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = scheme.surfaceContainerHigh,
                            contentColor = scheme.onSurface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_import_stealth_backup")
                    ) {
                        Text("Import Stealth Backup (.zip)", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
private fun Android14OverlaysDialog(
    enabled: Boolean,
    status: MountManager.Android14OverlayStatus,
    onDismiss: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onExportSepolicyZip: () -> Unit,
    onClearAllOverlays: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = scheme.surface,
        title = {
            Column {
                Text(
                    text = "Android 14+ Icon Overlays",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Registers FabricatedOverlays via idmap2d so disguised icons appear across SystemUI, Settings, Share Sheet, and unhooked apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        val sepolicyLabel = when {
                            status.sepolicyMarkerActive -> "Active (boot marker verified)"
                            status.installedMarkerFound -> "Installed • Reboot required to load rule"
                            else -> "Not detected (optional for idmap2d under Enforcing SELinux)"
                        }
                        Text(
                            text = "Platform: Android API ${status.sdkInt} (${if (status.apiSupported) "Supported" else "Client fallback"})",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = scheme.onSurface
                        )
                        Text(
                            text = "SELinux (${status.selinuxMode}): $sepolicyLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                        Text(
                            text = "Active system overlays: ${status.activeOverlayCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }

                ToggleRow(
                    title = "Enable Fabricated Overlays",
                    description = "Override system icon resources on API 34+",
                    checked = enabled,
                    enabled = status.apiSupported,
                    onChange = onToggleEnabled
                )

                FilledTonalButton(
                    onClick = onExportSepolicyZip,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_export_sepolicy_zip")
                ) {
                    Text("Export SELinux Module (.zip)", style = MaterialTheme.typography.labelLarge)
                }

                FilledTonalButton(
                    onClick = onClearAllOverlays,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.errorContainer,
                        contentColor = scheme.onErrorContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_clear_icon_overlays")
                ) {
                    Text("Clear All Icon Overlays", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(50)
            ) {
                Text("Done", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

