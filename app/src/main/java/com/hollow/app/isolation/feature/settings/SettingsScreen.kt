package com.hollow.app.isolation.feature.settings

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.feature.apphider.HollowSelfStealthDialog
import com.hollow.app.isolation.model.LauncherVisibilityMode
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

    var showHollowStealthDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showDialerCodeDialog by remember { mutableStateOf(false) }
    var showSystemDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }

    val isHiddenCompletely = settings.hollowVisibilityMode == LauncherVisibilityMode.HIDDEN
    val hasCustomDialer = settings.customDialerCode.isNotBlank()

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
                        text = "HollowX configuration & updates",
                        fontSize = 14.sp,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            }
        }

        // Card 1: Hide HollowX app (Direct Switch + opens via LSPosed when hidden)
        item(key = "card_hide_hollow") {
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

        // Card 2: Disguise HollowX app (Calculator, Notes, Clock, Custom Icon, or Stealth triggers)
        item(key = "card_disguise_hollow") {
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

        // Card 3: Custom Dialer Code (user-defined secret dialer recovery code)
        item(key = "card_custom_dialer_code") {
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

        // Card 4: Set password / PIN
        item(key = "card_pin_lock") {
            SolidSettingsActionCard(
                icon = Icons.Default.Lock,
                title = "Set password / PIN",
                subtitle = if (settings.pinLockEnabled && settings.appPinCode.isNotBlank()) {
                    "PIN / password lock is active (${settings.appPinCode.length} chars). Tap to change or remove."
                } else {
                    "Require a PIN or password to open HollowX."
                },
                onClick = { showPinDialog = true },
                testTag = "card_set_pin_lock"
            )
        }

        // Card 5: System & LSPosed Diagnostics
        item(key = "card_system_diagnostics") {
            SolidSettingsActionCard(
                icon = Icons.Default.Tune,
                title = "System & LSPosed status",
                subtitle = "Root: $rootStatus • LSPosed: ${if (isLsposedActive) "Active" else "Check status & Mounts"}",
                onClick = { showSystemDialog = true },
                testTag = "settings_card_system_diagnostics"
            )
        }

        // Card 6: Getting Started & Permissions Guide
        item(key = "card_getting_started") {
            SolidSettingsActionCard(
                icon = Icons.Default.Shield,
                title = "Getting Started & Permissions",
                subtitle = "Features overview, usage guide, and Root & LSPosed permissions.",
                onClick = onOpenGettingStarted,
                testTag = "card_getting_started_settings"
            )
        }

        // Card 7: Check updates (Live GitHub Releases Updater from public repo)
        item(key = "card_check_updates") {
            val subText = when (val st = releaseUpdateState) {
                is ReleaseUpdateState.Checking -> "Checking github.com/${GithubReleaseUpdater.PUBLIC_REPO_SLUG}..."
                is ReleaseUpdateState.Checked -> if (st.info.isUpdateAvailable) {
                    "New release ${st.info.tagName} available on GitHub • Tap to install"
                } else {
                    "Up to date (v${BuildConfig.VERSION_NAME}) • Verified with ${GithubReleaseUpdater.PUBLIC_REPO_SLUG}"
                }
                is ReleaseUpdateState.Downloading -> "Downloading ${st.info.apkFileName} (${st.progressPercent}%)..."
                is ReleaseUpdateState.Installing -> "Installing ${st.info.tagName}..."
                is ReleaseUpdateState.Error -> "Current: v${BuildConfig.VERSION_NAME} • Tap to retry GitHub release check"
                ReleaseUpdateState.Idle -> "Current: v${BuildConfig.VERSION_NAME} • Check ${GithubReleaseUpdater.PUBLIC_REPO_SLUG} releases"
            }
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

        // Card 8: About HollowX (Dedicated Full Screen)
        item(key = "card_about") {
            SolidSettingsActionCard(
                icon = Icons.Default.Info,
                title = "About HollowX",
                subtitle = "v${BuildConfig.VERSION_NAME} • Architecture, modules, stealth triggers & GitHub.",
                onClick = onOpenAbout,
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

    // Dialog 4: System & LSPosed Diagnostics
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
                                    "Active • You can always open HollowX directly from LSPosed Manager -> Modules -> HollowX -> Settings button, even when hidden completely."
                                } else {
                                    "Enable HollowX in LSPosed Manager and select System Framework (android), SystemUI, and your Launcher in scope."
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

    // Dialog 5: Live GitHub Release Updater (from public repo iArshman/HollowX)
    if (showUpdateDialog) {
        GithubReleaseUpdateDialog(
            state = releaseUpdateState,
            onDismiss = { showUpdateDialog = false },
            onRetry = { viewModel.checkGithubAppUpdate() },
            onDownloadAndInstall = { info -> viewModel.downloadAndInstallGithubUpdate(info) },
            onOpenBrowserRelease = { url ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        )
    }
}

@Composable
private fun GithubReleaseUpdateDialog(
    state: ReleaseUpdateState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onDownloadAndInstall: (com.hollow.app.isolation.util.GithubReleaseInfo) -> Unit,
    onOpenBrowserRelease: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = scheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val icon = when (state) {
                    is ReleaseUpdateState.Checked -> if (state.info.isUpdateAvailable) {
                        Icons.Default.Refresh
                    } else {
                        Icons.Default.CheckCircle
                    }
                    is ReleaseUpdateState.Error -> Icons.Default.ErrorOutline
                    else -> Icons.Default.Refresh
                }
                val tint = when (state) {
                    is ReleaseUpdateState.Checked -> if (state.info.isUpdateAvailable) scheme.primary else StatusConnected
                    is ReleaseUpdateState.Error -> scheme.error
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
                        is ReleaseUpdateState.Checking, ReleaseUpdateState.Idle -> "Checking Updates..."
                        is ReleaseUpdateState.Checked -> if (state.info.isUpdateAvailable) {
                            "Update Available (${state.info.tagName})"
                        } else {
                            "HollowX is Up to Date"
                        }
                        is ReleaseUpdateState.Downloading -> "Downloading ${state.info.tagName}"
                        is ReleaseUpdateState.Installing -> "Installing ${state.info.tagName}"
                        is ReleaseUpdateState.Error -> "Update Check Failed"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFamily = JakartaFontFamily,
                    color = scheme.onSurface
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = scheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column {
                            Text(
                                text = "Installed Version",
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = scheme.onSurface
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Public Release Channel",
                                fontSize = 11.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily
                            )
                            Text(
                                text = GithubReleaseUpdater.PUBLIC_REPO_SLUG,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = scheme.onSurface
                            )
                        }
                    }
                }

                when (state) {
                    is ReleaseUpdateState.Checking, ReleaseUpdateState.Idle -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Fetching latest release from github.com/${GithubReleaseUpdater.PUBLIC_REPO_SLUG}...",
                                fontSize = 12.5.sp,
                                color = scheme.onSurfaceVariant,
                                fontFamily = JakartaFontFamily
                            )
                        }
                    }

                    is ReleaseUpdateState.Checked -> {
                        val info = state.info
                        Text(
                            text = if (info.isUpdateAvailable) {
                                "Latest Release: ${info.releaseName} (${info.tagName})"
                            } else {
                                "You are running the latest HollowX release (${info.tagName})."
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        if (info.releaseNotes.isNotBlank()) {
                            Surface(
                                color = scheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = info.releaseNotes.take(420),
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = scheme.onSurfaceVariant,
                                    fontFamily = JakartaFontFamily,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    is ReleaseUpdateState.Downloading -> {
                        Text(
                            text = "Downloading ${state.info.apkFileName} (${state.progressPercent}%)...",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface,
                            fontFamily = JakartaFontFamily
                        )
                        LinearProgressIndicator(
                            progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    is ReleaseUpdateState.Installing -> {
                        Text(
                            text = "Installing ${state.info.apkFileName}...",
                            fontSize = 12.5.sp,
                            color = scheme.onSurfaceVariant,
                            fontFamily = JakartaFontFamily
                        )
                    }

                    is ReleaseUpdateState.Error -> {
                        Text(
                            text = state.message,
                            fontSize = 12.5.sp,
                            color = scheme.error,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            }
        },
        dismissButton = {
            when (state) {
                is ReleaseUpdateState.Checked -> {
                    TextButton(onClick = { onOpenBrowserRelease(state.info.htmlUrl) }) {
                        Text("View on GitHub", fontFamily = JakartaFontFamily)
                    }
                }
                is ReleaseUpdateState.Error -> {
                    TextButton(onClick = { onOpenBrowserRelease(GithubReleaseUpdater.PUBLIC_RELEASES_URL) }) {
                        Text("Open Releases", fontFamily = JakartaFontFamily)
                    }
                }
                else -> {
                    TextButton(onClick = onDismiss) {
                        Text("Close", fontFamily = JakartaFontFamily)
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is ReleaseUpdateState.Checked -> {
                    if (state.info.isUpdateAvailable && state.info.apkDownloadUrl.isNotBlank()) {
                        Button(
                            onClick = { onDownloadAndInstall(state.info) },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Download & Install", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                        }
                    } else if (state.info.isUpdateAvailable) {
                        Button(
                            onClick = { onOpenBrowserRelease(state.info.htmlUrl) },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Download APK", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Done", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                is ReleaseUpdateState.Error -> {
                    Button(
                        onClick = onRetry,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text("Retry", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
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
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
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
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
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
        shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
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
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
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
                modifier = Modifier.size(20.dp)
            )
        }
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
        shape = RoundedCornerShape(24.dp),
        containerColor = scheme.surface,
        title = {
            Column {
                Text(
                    text = if (hasExisting) "Custom Dialer Code" else "Set Dialer Code",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    fontFamily = JakartaFontFamily,
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Choose your own numeric code (3–12 digits). Dial *#*#CODE#*#* in the Phone app to open Hollow when hidden.",
                    fontSize = 12.sp,
                    color = scheme.onSurfaceVariant,
                    fontFamily = JakartaFontFamily
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { raw ->
                        codeInput = raw.filter { it.isDigit() }.take(12)
                        errorMsg = null
                    },
                    label = { Text("Secret code digits", fontFamily = JakartaFontFamily) },
                    placeholder = { Text("e.g. 8899", fontFamily = JakartaFontFamily) },
                    prefix = {
                        Text(
                            text = "*#*#",
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurfaceVariant
                        )
                    },
                    suffix = {
                        Text(
                            text = "#*#*",
                            fontWeight = FontWeight.Bold,
                            color = scheme.onSurfaceVariant
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_custom_dialer_code")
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

                if (hasExisting) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onClearCode,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("btn_clear_dialer_code")
                    ) {
                        Text(
                            text = "Remove Dialer Code",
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
                Text("Save Code", fontFamily = JakartaFontFamily, fontWeight = FontWeight.Bold)
            }
        }
    )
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
