package com.hollow.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.feature.about.AboutScreen
import com.hollow.app.isolation.feature.apphider.AppHiderScreen
import com.hollow.app.isolation.feature.audit.AuditLogsScreen
import com.hollow.app.isolation.feature.dashboard.DashboardScreen
import com.hollow.app.isolation.feature.devicespoofer.DeviceSpooferScreen
import com.hollow.app.isolation.feature.onboarding.GettingStartedScreen
import com.hollow.app.isolation.feature.settings.PinUnlockResult
import com.hollow.app.isolation.feature.settings.SettingsScreen
import com.hollow.app.isolation.feature.settings.SettingsViewModel
import com.hollow.app.isolation.feature.terminal.MountTerminalScreen
import com.hollow.app.isolation.feature.vpn.VpnProxyScreen
import com.hollow.app.isolation.ui.components.m3eSpringPress
import com.hollow.app.isolation.ui.navigation.Motion
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.IsoVaultTheme

enum class NavDestination(val label: String, val depth: Int) {
    DASHBOARD("Home", 0),
    APP_HIDER("Hide App", 1),
    DEVICE_SPOOFER("Identity", 1),
    GPS_SPOOFER("GPS", 1),
    AUDIT("Logs", 1),
    SETTINGS("Settings", 1),
    MOUNTS("System", 1),
    VPN_PROXY("VPN & Proxy", 1),
    GETTING_STARTED("Getting Started", 2),
    ABOUT("About HollowX", 2)
}

class MainActivity : ComponentActivity() {
    companion object {
        @JvmStatic
        fun isLsposedModuleActiveReal(): Boolean {
            return false // Hooked by HollowLsposedEntry on Companion and outer MainActivity
        }

        internal fun resolveDeepLinkDestination(intent: Intent?): NavDestination? {
            val target = intent?.getStringExtra("navigate_to")?.trim()?.lowercase().orEmpty()
            return when (target) {
                "privacy", "audit", "logs" -> NavDestination.AUDIT
                "vpn", "vpn_proxy", "proxy" -> NavDestination.VPN_PROXY
                "identity", "device_spoofer" -> NavDestination.DEVICE_SPOOFER
                "gps", "gps_spoofer" -> NavDestination.GPS_SPOOFER
                "hide", "app_hider" -> NavDestination.APP_HIDER
                "settings" -> NavDestination.SETTINGS
                "system", "mounts", "terminal" -> NavDestination.MOUNTS
                else -> null
            }
        }
    }

    private var deepLinkTrigger by mutableStateOf<Pair<NavDestination, Int>?>(null)
    private var deepLinkNonce = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        resolveDeepLinkDestination(intent)?.let { dest ->
            deepLinkNonce++
            deepLinkTrigger = dest to deepLinkNonce
        }
        setContent {
            val viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory)
            val settings by viewModel.settings.collectAsState()

            IsoVaultTheme(
                darkTheme = settings.darkTheme,
                dynamicColor = settings.dynamicColor
            ) {
                MainAppContainer(
                    viewModel = viewModel,
                    deepLinkTrigger = deepLinkTrigger,
                    onConsumeDeepLink = { deepLinkTrigger = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resolveDeepLinkDestination(intent)?.let { dest ->
            deepLinkNonce++
            deepLinkTrigger = dest to deepLinkNonce
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainAppContainer(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    deepLinkTrigger: Pair<NavDestination, Int>? = null,
    onConsumeDeepLink: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    var currentScreen by rememberSaveable { mutableStateOf(NavDestination.DASHBOARD) }
    val snackbarHostState = remember { SnackbarHostState() }
    val statusMessage by viewModel.statusMessage.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val isSessionUnlocked by viewModel.isSessionUnlocked.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Automatically re-lock PIN session when the app leaves the foreground (excluding config changes)
    DisposableEffect(lifecycleOwner, settings.pinLockEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && settings.pinLockEnabled) {
                val activity = context as? Activity
                if (activity?.isChangingConfigurations != true) {
                    viewModel.lockSession()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(deepLinkTrigger) {
        deepLinkTrigger?.let { (dest, _) ->
            currentScreen = dest
            onConsumeDeepLink()
        }
    }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Gate access with PIN / Password Lock Screen if enabled and not yet unlocked in this session
    if (settings.pinLockEnabled && settings.appPinCode.isNotBlank() && !isSessionUnlocked) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = scheme.background
        ) { lockPadding ->
            HollowPinLockScreen(
                isNumericOnly = settings.pinIsNumeric,
                onVerifyPin = { entered -> viewModel.verifyPinForUnlock(entered) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(lockPadding)
            )
        }
        return
    }

    // Show first-launch Getting Started, Permissions & Guidelines screen until completed or skipped
    if (!settings.hasCompletedOnboarding) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = scheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { onboardingPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(onboardingPadding)
            ) {
                GettingStartedScreen(
                    viewModel = viewModel,
                    isOnboardingMode = true,
                    onCompleteOnboarding = {
                        viewModel.completeOnboarding()
                        currentScreen = NavDestination.DASHBOARD
                    }
                )
            }
        }
        return
    }

    BackHandler(enabled = currentScreen != NavDestination.DASHBOARD) {
        currentScreen = if (currentScreen == NavDestination.ABOUT || currentScreen == NavDestination.GETTING_STARTED) {
            NavDestination.SETTINGS
        } else {
            NavDestination.DASHBOARD
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = scheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = currentScreen,
                transitionSpec = {
                    if (targetState.depth != initialState.depth) {
                        val forward = targetState.depth > initialState.depth
                        Motion.sharedAxisEnter(forward).togetherWith(Motion.sharedAxisExit(forward))
                    } else {
                        Motion.fadeThroughEnter().togetherWith(Motion.fadeThroughExit())
                    }
                },
                label = "nav_animated_content",
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
            ) { screen ->
                val showScreenTopBar = screen == NavDestination.DASHBOARD

                Column(modifier = Modifier.fillMaxSize()) {
                    if (showScreenTopBar) {
                        TopAppBar(
                            windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    com.hollow.app.isolation.ui.components.HollowDynamicEmblem(
                                        size = 26.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = "HollowX",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = scheme.onBackground
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = { currentScreen = NavDestination.SETTINGS },
                                    modifier = Modifier.testTag("top_bar_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Settings,
                                        contentDescription = "Settings",
                                        tint = scheme.onBackground,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = scheme.background,
                                titleContentColor = scheme.onBackground
                            )
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (screen) {
                            NavDestination.DASHBOARD -> DashboardScreen(
                                onNavigateToAppHider = { currentScreen = NavDestination.APP_HIDER },
                                onNavigateToDeviceSpoofer = { currentScreen = NavDestination.DEVICE_SPOOFER },
                                onNavigateToGpsSpoofer = { currentScreen = NavDestination.GPS_SPOOFER },
                                onNavigateToTerminal = { currentScreen = NavDestination.MOUNTS },
                                onNavigateToAudit = { currentScreen = NavDestination.AUDIT },
                                onNavigateToVpnProxy = { currentScreen = NavDestination.VPN_PROXY }
                            )
                            NavDestination.APP_HIDER -> AppHiderScreen(
                                onBack = { currentScreen = NavDestination.DASHBOARD }
                            )
                            NavDestination.DEVICE_SPOOFER -> DeviceSpooferScreen(
                                onBack = { currentScreen = NavDestination.DASHBOARD }
                            )
                            NavDestination.GPS_SPOOFER -> com.hollow.app.isolation.feature.gps.GpsSpooferScreen(
                                onBack = { currentScreen = NavDestination.DASHBOARD }
                            )
                            NavDestination.VPN_PROXY -> VpnProxyScreen(
                                viewModel = viewModel,
                                onBack = { currentScreen = NavDestination.DASHBOARD }
                            )
                            NavDestination.MOUNTS -> MountTerminalScreen(
                                viewModel = viewModel,
                                onBack = { currentScreen = NavDestination.DASHBOARD }
                            )
                            NavDestination.AUDIT -> AuditLogsScreen(
                                onBack = { currentScreen = NavDestination.DASHBOARD }
                            )
                            NavDestination.SETTINGS -> SettingsScreen(
                                viewModel = viewModel,
                                onBack = { currentScreen = NavDestination.DASHBOARD },
                                onOpenDiagnostics = { currentScreen = NavDestination.MOUNTS },
                                onOpenGettingStarted = { currentScreen = NavDestination.GETTING_STARTED },
                                onOpenAbout = { currentScreen = NavDestination.ABOUT }
                            )
                            NavDestination.GETTING_STARTED -> GettingStartedScreen(
                                viewModel = viewModel,
                                isOnboardingMode = false,
                                onBack = { currentScreen = NavDestination.SETTINGS }
                            )
                            NavDestination.ABOUT -> AboutScreen(
                                onBack = { currentScreen = NavDestination.SETTINGS }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HollowPinLockScreen(
    isNumericOnly: Boolean,
    onVerifyPin: (String) -> PinUnlockResult,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var enteredPin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var useTextPasswordMode by remember { mutableStateOf(!isNumericOnly) }

    fun submitCandidate(candidate: String) {
        if (candidate.isEmpty()) {
            errorText = if (useTextPasswordMode) "Enter your password or PIN" else "Enter your PIN"
            return
        }
        when (val result = onVerifyPin(candidate)) {
            PinUnlockResult.Success -> {
                errorText = null
            }
            PinUnlockResult.Invalid -> {
                errorText = if (useTextPasswordMode) "Incorrect password or PIN" else "Incorrect PIN"
                enteredPin = ""
            }
            is PinUnlockResult.LockedOut -> {
                errorText = "Too many attempts. Try again in ${result.remainingSeconds}s"
                enteredPin = ""
            }
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .background(scheme.background)
            .padding(horizontal = 24.dp)
            .testTag("pin_lock_screen")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surface)
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "Locked",
                tint = scheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "HollowX Locked",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onBackground
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (useTextPasswordMode) "Enter your password to unlock HollowX"
            else "Enter your PIN and tap Unlock",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        if (useTextPasswordMode) {
            OutlinedTextField(
                value = enteredPin,
                onValueChange = {
                    enteredPin = it
                    errorText = null
                },
                placeholder = {
                    Text(
                        "Password / PIN",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submitCandidate(enteredPin) }),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = scheme.primary,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = scheme.surface,
                    unfocusedContainerColor = scheme.surface
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (errorText != null) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.error
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = { submitCandidate(enteredPin) },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.onBackground,
                    contentColor = scheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("btn_unlock_pin")
            ) {
                Text(
                    text = "Unlock",
                    style = MaterialTheme.typography.labelLarge
                )
            }
            if (isNumericOnly) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(onClick = { useTextPasswordMode = false }) {
                    Text("Use PIN Keypad", style = MaterialTheme.typography.labelMedium)
                }
            }
        } else {
            val visibleSlots = maxOf(6, enteredPin.length).coerceAtMost(12)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(visibleSlots) { idx ->
                    val filled = idx < enteredPin.length
                    val dotSize by animateDpAsState(
                        targetValue = if (filled) 11.dp else 8.dp,
                        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
                        label = "pin_dot_size_$idx"
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (filled) scheme.onBackground else scheme.surfaceContainerHigh,
                        label = "pin_dot_color_$idx"
                    )
                    Box(
                        modifier = Modifier
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = errorText ?: " ",
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) scheme.error else Color.Transparent
            )

            Spacer(modifier = Modifier.height(12.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("ABC", "0", "DEL")
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                rows.forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        row.forEach { key ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                                shape = RoundedCornerShape(18.dp),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                modifier = Modifier
                                    .size(width = 72.dp, height = 54.dp)
                                    .m3eSpringPress(pressedScale = 0.94f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        errorText = null
                                        when (key) {
                                            "DEL" -> {
                                                if (enteredPin.isNotEmpty()) {
                                                    enteredPin = enteredPin.dropLast(1)
                                                }
                                            }
                                            "ABC" -> {
                                                useTextPasswordMode = true
                                            }
                                            else -> {
                                                if (enteredPin.length < 12) {
                                                    enteredPin += key
                                                }
                                            }
                                        }
                                    }
                                    .testTag("pin_key_$key")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    if (key == "DEL") {
                                        Icon(
                                            imageVector = Icons.Default.Clear,
                                            contentDescription = "Backspace",
                                            tint = scheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    } else {
                                        Text(
                                            text = key,
                                            style = if (key == "ABC") MaterialTheme.typography.labelMedium
                                            else MaterialTheme.typography.titleLarge,
                                            color = if (key == "ABC") scheme.onSurfaceVariant else scheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { submitCandidate(enteredPin) },
                enabled = enteredPin.length >= 4,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.onBackground,
                    contentColor = scheme.background
                ),
                modifier = Modifier
                    .width(240.dp)
                    .height(48.dp)
                    .testTag("btn_unlock_pin")
            ) {
                Text(
                    text = "Unlock",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
