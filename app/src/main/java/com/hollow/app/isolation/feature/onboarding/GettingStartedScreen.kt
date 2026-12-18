package com.hollow.app.isolation.feature.onboarding

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.feature.settings.SettingsViewModel
import com.hollow.app.isolation.ui.components.GroupedList
import com.hollow.app.isolation.ui.components.HollowDynamicEmblem
import com.hollow.app.isolation.ui.components.m3eSpringPress
import com.hollow.app.isolation.ui.navigation.Motion
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.StatusActiveContainer
import com.hollow.app.ui.theme.StatusConnected
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GettingStartedScreen(
    viewModel: SettingsViewModel = viewModel(factory = AppViewModelProvider.Factory),
    isOnboardingMode: Boolean = false,
    onBack: () -> Unit = {},
    onCompleteOnboarding: () -> Unit = {}
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    val isRootActive by viewModel.isRootActive.collectAsState()
    val rootStatus by viewModel.rootStatus.collectAsState()
    val isLsposedActive by viewModel.isLsposedActive.collectAsState()

    var hasNotificationsPermission by remember {
        mutableStateOf(checkNotificationsGranted(context))
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationsPermission = granted || checkNotificationsGranted(context)
        viewModel.postNotice(
            if (granted) "Notifications allowed"
            else "Notifications denied — enable anytime in App Info"
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationsPermission = checkNotificationsGranted(context)
                viewModel.refreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    fun animateToStep(targetPage: Int) {
        scope.launch {
            pagerState.animateScrollToPage(
                page = targetPage.coerceIn(0, 1),
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    BackHandler(enabled = pagerState.currentPage > 0) {
        animateToStep(0)
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .testTag("getting_started_screen")
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 560.dp)
                .fillMaxWidth()
        ) {
            // Clean Material 3 Top Navigation & Step Header
            SetupTopBar(
                currentPage = pagerState.currentPage,
                isOnboardingMode = isOnboardingMode,
                onBackClick = {
                    if (pagerState.currentPage > 0) {
                        animateToStep(0)
                    } else {
                        onBack()
                    }
                },
                onSkipClick = onCompleteOnboarding,
                onRefreshClick = {
                    hasNotificationsPermission = checkNotificationsGranted(context)
                    viewModel.refreshDiagnostics()
                }
            )

            // Material 3 Linear Segmented Step Indicator
            SetupStepTrack(
                currentStep = pagerState.currentPage,
                totalSteps = 2,
                onSelectStep = ::animateToStep,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 4.dp)
            )

            // Main Content Pager
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                when (page) {
                    0 -> GettingStartedOverviewPage()
                    else -> PermissionsSetupPage(
                        isRootActive = isRootActive,
                        rootStatus = rootStatus,
                        isLsposedActive = isLsposedActive,
                        hasNotificationsPermission = hasNotificationsPermission,
                        isOnboardingMode = isOnboardingMode,
                        onRequestRoot = { viewModel.checkRoot() },
                        onOpenLsposed = {
                            val launchIntent = context.packageManager.getLaunchIntentForPackage("org.lsposed.manager")
                            if (launchIntent != null) {
                                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(launchIntent)
                            } else {
                                viewModel.postNotice("Open LSPosed Manager via notification or dial *#*#5776733#*#*")
                            }
                        },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationsPermission) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                openAppNotificationSettings(context)
                            }
                        },
                        onRefresh = {
                            hasNotificationsPermission = checkNotificationsGranted(context)
                            viewModel.refreshDiagnostics()
                        }
                    )
                }
            }

            // Docked Material 3 Bottom Action Bar
            HorizontalDivider(
                thickness = 1.dp,
                color = scheme.outlineVariant.copy(alpha = 0.45f)
            )
            SetupBottomBar(
                currentPage = pagerState.currentPage,
                isOnboardingMode = isOnboardingMode,
                onBackStep = { animateToStep(0) },
                onNextStep = { animateToStep(1) },
                onComplete = {
                    if (isOnboardingMode) onCompleteOnboarding() else onBack()
                }
            )
        }
    }
}

@Composable
private fun SetupTopBar(
    currentPage: Int,
    isOnboardingMode: Boolean,
    onBackClick: () -> Unit,
    onSkipClick: () -> Unit,
    onRefreshClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        if (isOnboardingMode) {
            AnimatedContent(
                targetState = currentPage > 0,
                transitionSpec = {
                    (fadeIn(tween(200, easing = Motion.EmphasizedDecelerate)) + scaleIn(initialScale = 0.88f))
                        .togetherWith(fadeOut(tween(140, easing = Motion.EmphasizedAccelerate)))
                },
                label = "onboarding_top_back"
            ) { canGoBack ->
                if (canGoBack) {
                    FilledTonalIconButton(
                        onClick = onBackClick,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = scheme.surfaceContainer,
                            contentColor = scheme.onSurface
                        ),
                        modifier = Modifier.m3eSpringPress(pressedScale = 0.92f)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Previous step",
                            modifier = Modifier.size(19.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }
        } else {
            FilledTonalIconButton(
                onClick = onBackClick,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = scheme.surfaceContainer,
                    contentColor = scheme.onSurface
                ),
                modifier = Modifier
                    .m3eSpringPress(pressedScale = 0.92f)
                    .testTag("top_bar_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        AnimatedContent(
            targetState = currentPage,
            transitionSpec = {
                fadeIn(tween(220, easing = Motion.EmphasizedDecelerate))
                    .togetherWith(fadeOut(tween(140, easing = Motion.EmphasizedAccelerate)))
            },
            label = "setup_step_title"
        ) { step ->
            Text(
                text = if (step == 0) "Step 1 of 2" else "Step 2 of 2",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant
            )
        }

        if (isOnboardingMode) {
            TextButton(
                onClick = onSkipClick,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag("btn_skip_onboarding")
            ) {
                Text(
                    text = "Skip",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSurfaceVariant
                )
            }
        } else {
            FilledTonalIconButton(
                onClick = onRefreshClick,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = scheme.surfaceContainer,
                    contentColor = scheme.onSurface
                ),
                modifier = Modifier
                    .m3eSpringPress(pressedScale = 0.92f)
                    .testTag("btn_refresh_getting_started")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh status",
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun SetupStepTrack(
    currentStep: Int,
    totalSteps: Int,
    onSelectStep: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        repeat(totalSteps) { index ->
            val reached = index <= currentStep
            val trackColor by animateColorAsState(
                targetValue = if (reached) scheme.primary else scheme.surfaceContainerHighest,
                animationSpec = tween(260, easing = Motion.Emphasized),
                label = "step_track_color_$index"
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .height(20.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { onSelectStep(index) }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(trackColor)
                )
            }
        }
    }
}

@Composable
private fun SetupBottomBar(
    currentPage: Int,
    isOnboardingMode: Boolean,
    onBackStep: () -> Unit,
    onNextStep: () -> Unit,
    onComplete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    AnimatedContent(
        targetState = currentPage == 0,
        transitionSpec = {
            fadeIn(tween(220, easing = Motion.EmphasizedDecelerate))
                .togetherWith(fadeOut(tween(150, easing = Motion.EmphasizedAccelerate)))
        },
        label = "setup_bottom_bar",
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.background)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) { onFirstPage ->
        if (onFirstPage) {
            Button(
                onClick = onNextStep,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .m3eSpringPress(pressedScale = 0.985f)
                    .testTag("btn_next_onboarding")
            ) {
                Text(
                    text = "Continue",
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onBackStep,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, scheme.outlineVariant),
                    modifier = Modifier
                        .weight(0.38f)
                        .height(52.dp)
                        .m3eSpringPress(pressedScale = 0.98f)
                ) {
                    Text(
                        text = "Back",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface
                    )
                }

                Button(
                    onClick = onComplete,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(0.62f)
                        .height(52.dp)
                        .m3eSpringPress(pressedScale = 0.985f)
                        .testTag("btn_complete_onboarding")
                ) {
                    Text(
                        text = if (isOnboardingMode) "Get Started" else "Done",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun GettingStartedOverviewPage() {
    val scheme = MaterialTheme.colorScheme
    var revealContent by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(60)
        revealContent = true
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Clean Material 3 Hero Block
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = scheme.surfaceContainerLow,
                tonalElevation = 2.dp,
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    HollowDynamicEmblem(size = 34.dp)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Welcome to HollowX",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Per-app isolation, identity spoofing, virtual GPS, and split VPN routing in one workspace.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp)
            )
        }

        // Core Capabilities Grouped Stack
        AnimatedVisibility(
            visible = revealContent,
            enter = fadeIn(tween(280, easing = Motion.EmphasizedDecelerate)) +
                slideInVertically(Motion.expressiveSpatialOffsetSpec()) { it / 10 }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                GroupedList(containerColor = scheme.surface) {
                    add {
                        FeatureCapabilityRow(
                            icon = Icons.Default.VisibilityOff,
                            title = "App Stealth & Disguise",
                            description = "Hide apps from launcher and recents, or disguise HollowX behind a decoy icon."
                        )
                    }
                    add {
                        FeatureCapabilityRow(
                            icon = Icons.Default.Fingerprint,
                            title = "Hardware Identity Spoofer",
                            description = "Spoof IMEI, Android ID, MAC, device build, and block root checks per app."
                        )
                    }
                    add {
                        FeatureCapabilityRow(
                            icon = Icons.Default.GpsFixed,
                            title = "Virtual GPS Teleport",
                            description = "Set custom coordinates per app with mock-location cloak and timezone sync."
                        )
                    }
                    add {
                        FeatureCapabilityRow(
                            icon = Icons.Default.Public,
                            title = "Xray Split Proxy",
                            description = "Route individual apps or the whole device over VLESS, VMess, and Trojan."
                        )
                    }
                }

                // Clean M3 Tonal Workflow Note
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = scheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = scheme.surfaceContainerHigh,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = scheme.onSurface,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "How it works: Enable HollowX in LSPosed, check target apps in scope, configure rules here, then force-stop the app once.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureCapabilityRow(
    icon: ImageVector,
    title: String,
    description: String
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionsSetupPage(
    isRootActive: Boolean,
    rootStatus: String,
    isLsposedActive: Boolean,
    hasNotificationsPermission: Boolean,
    isOnboardingMode: Boolean,
    onRequestRoot: () -> Unit,
    onOpenLsposed: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRefresh: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val grantedCount = listOf(isRootActive, isLsposedActive, hasNotificationsPermission).count { it }
    val allGranted = grantedCount == 3

    val grantedContainer = if (isDark) StatusActiveContainer else StatusConnected.copy(alpha = 0.14f)
    val heroContainer by animateColorAsState(
        targetValue = if (allGranted) grantedContainer else scheme.surfaceContainerLow,
        animationSpec = tween(280, easing = Motion.Emphasized),
        label = "perm_hero_bg"
    )
    val heroBorder by animateColorAsState(
        targetValue = if (allGranted) StatusConnected.copy(alpha = 0.45f) else scheme.outlineVariant,
        animationSpec = tween(280, easing = Motion.Emphasized),
        label = "perm_hero_border"
    )
    val heroTint by animateColorAsState(
        targetValue = if (allGranted) StatusConnected else scheme.onSurface,
        animationSpec = tween(280, easing = Motion.Emphasized),
        label = "perm_hero_tint"
    )
    val heroScale by animateFloatAsState(
        targetValue = if (allGranted) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "perm_hero_scale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Material 3 Status Hero Block
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = heroContainer,
                border = BorderStroke(1.dp, heroBorder),
                modifier = Modifier.size((64 * heroScale).dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = allGranted,
                        transitionSpec = {
                            (fadeIn(tween(220)) + scaleIn(initialScale = 0.78f))
                                .togetherWith(fadeOut(tween(140)))
                        },
                        label = "perm_hero_icon"
                    ) { ready ->
                        Icon(
                            imageVector = if (ready) Icons.Default.CheckCircle else Icons.Default.Shield,
                            contentDescription = null,
                            tint = heroTint,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Readiness Count Pill
            Surface(
                shape = RoundedCornerShape(50),
                color = if (allGranted) grantedContainer else scheme.surfaceContainerHigh
            ) {
                AnimatedContent(
                    targetState = grantedCount,
                    transitionSpec = {
                        fadeIn(tween(180)).togetherWith(fadeOut(tween(120)))
                    },
                    label = "perm_count_pill"
                ) { count ->
                    Text(
                        text = if (count == 3) "All 3 permissions ready" else "$count of 3 ready",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (count == 3) StatusConnected else scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            AnimatedContent(
                targetState = allGranted,
                transitionSpec = {
                    fadeIn(tween(220, easing = Motion.EmphasizedDecelerate))
                        .togetherWith(fadeOut(tween(140, easing = Motion.EmphasizedAccelerate)))
                },
                label = "perm_headline"
            ) { ready ->
                Text(
                    text = if (ready) "Ready to Protect" else "Permissions & Access",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onBackground,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Grant root and module permissions below so HollowX can isolate apps and route traffic.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 420.dp)
            )
        }

        // Clean M3 Permissions Checklist Stack
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            GroupedList(
                containerColor = scheme.surface,
                modifier = Modifier.animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
            ) {
                add {
                    PermissionChecklistRow(
                        icon = Icons.Default.Shield,
                        title = "Root Access",
                        subtitle = if (isRootActive) {
                            "Superuser granted (UID 0)"
                        } else {
                            "For Xray TPROXY routing & launcher refresh ($rootStatus)"
                        },
                        granted = isRootActive,
                        grantedLabel = "Granted",
                        actionLabel = "Grant",
                        onClick = onRequestRoot,
                        testTag = "card_perm_root"
                    )
                }
                add {
                    PermissionChecklistRow(
                        icon = Icons.Default.Tune,
                        title = "LSPosed Module",
                        subtitle = if (isLsposedActive) {
                            "Module active • Keep target apps checked in scope"
                        } else {
                            "Enable HollowX in LSPosed Manager & select target apps"
                        },
                        granted = isLsposedActive,
                        grantedLabel = "Active",
                        actionLabel = "Open",
                        onClick = onOpenLsposed,
                        testTag = "card_perm_lsposed"
                    )
                }
                add {
                    PermissionChecklistRow(
                        icon = Icons.Default.Notifications,
                        title = "Notifications",
                        subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            "Live Xray VPN status & failover alerts"
                        } else {
                            "Enabled automatically on Android 12 and below"
                        },
                        granted = hasNotificationsPermission,
                        grantedLabel = "Allowed",
                        actionLabel = "Allow",
                        onClick = onRequestNotifications,
                        testTag = "card_perm_notifications"
                    )
                }
            }

            // Quiet M3 Tonal Tip Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.surfaceContainerLow,
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Tip: Force-stop a target app once after editing its Hide, Identity, or GPS rules so hooks reload cleanly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (isOnboardingMode) {
                TextButton(
                    onClick = onRefresh,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Re-check permission status",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    grantedLabel: String,
    actionLabel: String,
    onClick: () -> Unit,
    testTag: String
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.background.luminance() < 0.5f
    val grantedBg = if (isDark) StatusActiveContainer else StatusConnected.copy(alpha = 0.14f)

    val iconBg by animateColorAsState(
        targetValue = if (granted) grantedBg else scheme.surfaceContainerHigh,
        animationSpec = tween(240),
        label = "perm_icon_bg"
    )
    val iconFg by animateColorAsState(
        targetValue = if (granted) StatusConnected else scheme.onSurface,
        animationSpec = tween(240),
        label = "perm_icon_fg"
    )
    val pillBg by animateColorAsState(
        targetValue = if (granted) grantedBg else scheme.primary,
        animationSpec = tween(240),
        label = "perm_pill_bg"
    )
    val pillFg by animateColorAsState(
        targetValue = if (granted) StatusConnected else scheme.onPrimary,
        animationSpec = tween(240),
        label = "perm_pill_fg"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = iconBg,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconFg,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Surface(
            color = pillBg,
            shape = RoundedCornerShape(50)
        ) {
            AnimatedContent(
                targetState = granted,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.9f))
                        .togetherWith(fadeOut(tween(120)))
                },
                label = "perm_row_pill"
            ) { isGranted ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    if (isGranted) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = pillFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = if (isGranted) grantedLabel else actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = pillFg,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun checkNotificationsGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
