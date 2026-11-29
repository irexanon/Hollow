package com.hollow.app.isolation.feature.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hollow.app.isolation.feature.settings.SettingsViewModel
import com.hollow.app.isolation.ui.components.HollowDynamicEmblem
import com.hollow.app.isolation.ui.viewmodel.AppViewModelProvider
import com.hollow.app.ui.theme.JakartaFontFamily
import com.hollow.app.ui.theme.StatusConnected
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch {
            pagerState.animateScrollToPage(
                page = 0,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    // Continuous M3 Expressive organic wave & breathing clock
    val infiniteTransition = rememberInfiniteTransition(label = "m3_expressive_onboarding")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val morphRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "morph_rotation"
    )
    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath_scale"
    )

    val pageOffset = pagerState.currentPage + pagerState.currentPageOffsetFraction

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .testTag("getting_started_screen")
    ) {
        // Ambient Soft Wavy Ribbon Backdrop across the upper canvas
        AmbientWavyStageBackdrop(
            wavePhase = wavePhase,
            pageOffset = pageOffset,
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .align(Alignment.TopCenter)
        )

        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal M3 Top Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                if (isOnboardingMode) {
                    AnimatedContent(
                        targetState = pagerState.currentPage > 0,
                        transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(120))) },
                        label = "top_left_nav"
                    ) { canGoBack ->
                    if (canGoBack) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    scope.launch {
                                        pagerState.animateScrollToPage(
                                            page = 0,
                                            animationSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(scheme.surface)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = scheme.onSurface,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                }

                TextButton(
                    onClick = onCompleteOnboarding,
                    modifier = Modifier.testTag("btn_skip_onboarding")
                ) {
                    Text(
                        text = "Skip",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurfaceVariant
                    )
                }
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (pagerState.currentPage > 0) {
                                scope.launch {
                                    pagerState.animateScrollToPage(
                                        page = 0,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            } else {
                                onBack()
                            }
                        }
                        .testTag("top_bar_back_button")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(scheme.surface)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            hasNotificationsPermission = checkNotificationsGranted(context)
                            viewModel.refreshDiagnostics()
                        }
                        .testTag("btn_refresh_getting_started")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(scheme.surface)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh status",
                            tint = scheme.onSurface,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
            }

            // 2-Page HorizontalPager: Page 0 (Getting Started & Features), Page 1 (Permissions)
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                when (page) {
                    0 -> GettingStartedFeaturesPage(
                        wavePhase = wavePhase,
                        morphRotation = morphRotation,
                        breathScale = breathScale
                    )
                    else -> PermissionsSimplePage(
                        wavePhase = wavePhase,
                        morphRotation = morphRotation,
                        breathScale = breathScale,
                        isRootActive = isRootActive,
                        rootStatus = rootStatus,
                        isLsposedActive = isLsposedActive,
                        hasNotificationsPermission = hasNotificationsPermission,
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
                        }
                    )
                }
            }

            // Google Pixel / Material 3 Bottom Dock: Wavy Progress Dots + Full-Width Pill CTA
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 6.dp, bottom = 18.dp)
            ) {
                // Soft morphing indicator pills
                Row(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 14.dp)
                ) {
                    repeat(2) { index ->
                        val active = pagerState.currentPage == index
                        val pillWidth by animateDpAsState(
                            targetValue = if (active) 28.dp else 8.dp,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioLowBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "page_pill_w"
                        )
                        val pillColor by animateColorAsState(
                            targetValue = if (active) scheme.primary else scheme.surfaceContainerHighest,
                            animationSpec = tween(240),
                            label = "page_pill_c"
                        )
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .width(pillWidth)
                                .clip(CircleShape)
                                .background(pillColor)
                        )
                    }
                }

                val isFirstPage = pagerState.currentPage == 0
                Button(
                    onClick = {
                        if (isFirstPage) {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    page = 1,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        } else {
                            if (isOnboardingMode) onCompleteOnboarding() else onBack()
                        }
                    },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.primary,
                        contentColor = scheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag(if (isFirstPage) "btn_next_onboarding" else "btn_complete_onboarding")
                ) {
                    AnimatedContent(
                        targetState = isFirstPage,
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(initialScale = 0.95f))
                                .togetherWith(fadeOut(tween(120)))
                        },
                        label = "cta_button_label"
                    ) { onFirstPage ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = when {
                                    onFirstPage -> "Continue"
                                    isOnboardingMode -> "Start using HollowX"
                                    else -> "Done"
                                },
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = JakartaFontFamily
                            )
                            if (onFirstPage) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Page 1: Expressive Centerpiece Emblem + Unified 28.dp Material 3 Features & Usage Surface (matching Page 2).
 */
@Composable
private fun GettingStartedFeaturesPage(
    wavePhase: Float,
    morphRotation: Float,
    breathScale: Float
) {
    val scheme = MaterialTheme.colorScheme

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Upper Hero Stage: Soft Morphing M3 Scallop Halo + HollowX Emblem + Title (Preserved)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 14.dp)
        ) {
            SoftScallopCenterpiece(
                wavePhase = wavePhase,
                morphRotation = morphRotation,
                breathScale = breathScale,
                accentColor = scheme.onSurface
            ) {
                HollowDynamicEmblem(size = 42.dp)
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "Welcome to HollowX",
                style = MaterialTheme.typography.headlineLarge,
                color = scheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Core privacy modules & quick usage guide for per-app isolation.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }

        // Unified Material 3 Grouped Features + Usage Surface
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    FeatureGroupedRow(
                        icon = Icons.Default.VisibilityOff,
                        title = "App Stealth & Disguise",
                        subtitle = "Hide apps from launcher, recents & Play Store, or disguise HollowX with a decoy icon.",
                        usageText = "Use: Open Hide App → pick any app → choose Hidden or Disguised.",
                        pillText = "Hide App"
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    FeatureGroupedRow(
                        icon = Icons.Default.Fingerprint,
                        title = "Hardware Identity Spoofer",
                        subtitle = "Spoof IMEI, Android ID, MAC, Build model, Carrier & block Root detection per app.",
                        usageText = "Use: Open Identity → select target app → apply preset or custom ID.",
                        pillText = "Identity"
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    FeatureGroupedRow(
                        icon = Icons.Default.GpsFixed,
                        title = "Virtual GPS Teleport",
                        subtitle = "Mock coordinates per app with mock-location cloak & automatic timezone sync.",
                        usageText = "Use: Open GPS → pick target app → set coordinates or city preset.",
                        pillText = "GPS"
                    )

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    FeatureGroupedRow(
                        icon = Icons.Default.Public,
                        title = "Xray Split Proxy",
                        subtitle = "Route selected apps or whole device over VLESS, VMess, Trojan & Shadowsocks.",
                        usageText = "Use: Open VPN & Proxy → install Xray core → import node & connect.",
                        pillText = "VPN & Proxy"
                    )
                }
            }

            // Quiet Usage Workflow Pill (matches Page 2's bottom tip card)
            Surface(
                color = scheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "How to use: Enable HollowX in LSPosed Manager, check target apps in scope, configure rules inside HollowX, then force-stop the target app once.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    fontFamily = JakartaFontFamily,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun FeatureGroupedRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    usageText: String,
    pillText: String
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(scheme.surfaceContainerHigh)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = title,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(scheme.surfaceContainerHigh)
                        .padding(horizontal = 9.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = pillText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurfaceVariant,
                        fontFamily = JakartaFontFamily
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = scheme.onSurfaceVariant,
                fontFamily = JakartaFontFamily
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = usageText,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface.copy(alpha = 0.86f),
                fontFamily = JakartaFontFamily
            )
        }
    }
}

/**
 * Page 2: Clean Material 3 Permissions Setup with Wavy Progress Ring & Grouped Card.
 */
@Composable
private fun PermissionsSimplePage(
    wavePhase: Float,
    morphRotation: Float,
    breathScale: Float,
    isRootActive: Boolean,
    rootStatus: String,
    isLsposedActive: Boolean,
    hasNotificationsPermission: Boolean,
    onRequestRoot: () -> Unit,
    onOpenLsposed: () -> Unit,
    onRequestNotifications: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val grantedCount = listOf(isRootActive, isLsposedActive, hasNotificationsPermission).count { it }
    val allGranted = grantedCount == 3
    val heroAccent by animateColorAsState(
        targetValue = if (allGranted) StatusConnected else scheme.onSurface,
        animationSpec = tween(320),
        label = "perm_accent"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Upper Hero Stage: Soft Scallop Shield + Readiness Pill
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 14.dp)
        ) {
            SoftScallopCenterpiece(
                wavePhase = wavePhase,
                morphRotation = morphRotation,
                breathScale = breathScale,
                accentColor = heroAccent
            ) {
                Icon(
                    imageVector = if (allGranted) Icons.Default.Check else Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (allGranted) StatusConnected else scheme.onSurface,
                    modifier = Modifier.size(34.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = if (allGranted) "You're all set" else "Permissions & Access",
                style = MaterialTheme.typography.headlineLarge,
                color = scheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Enable these core permissions so HollowX can hook target apps and route traffic.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Single Clean Material 3 Grouped Surface (24.dp radius matching Settings/Dashboard)
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = scheme.surface),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    PermissionGroupedRow(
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

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    PermissionGroupedRow(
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

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = scheme.outlineVariant.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )

                    PermissionGroupedRow(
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

            // Quiet footer note inside a soft pill container
            Surface(
                color = scheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Tip: Force-stop a target app once after editing its Hide, Identity, or GPS rules so hooks reload cleanly.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    fontFamily = JakartaFontFamily,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun PermissionGroupedRow(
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
    val pillBg by animateColorAsState(
        targetValue = if (granted) StatusConnected.copy(alpha = 0.14f) else scheme.primary,
        animationSpec = tween(240),
        label = "row_pill_bg"
    )
    val pillFg by animateColorAsState(
        targetValue = if (granted) StatusConnected else scheme.onPrimary,
        animationSpec = tween(240),
        label = "row_pill_fg"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 15.dp)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    if (granted) StatusConnected.copy(alpha = 0.12f)
                    else scheme.surfaceContainerHigh
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (granted) StatusConnected else scheme.onSurface,
                modifier = Modifier.size(21.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                fontFamily = JakartaFontFamily
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.5.sp,
                color = scheme.onSurfaceVariant,
                fontFamily = JakartaFontFamily
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Surface(
            color = pillBg,
            shape = RoundedCornerShape(50),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(50))
                .clickable { onClick() }
        ) {
            AnimatedContent(
                targetState = granted,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f))
                        .togetherWith(fadeOut(tween(120)))
                },
                label = "perm_row_pill"
            ) { isGranted ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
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
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = pillFg,
                        fontFamily = JakartaFontFamily,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Soft Scallop Centerpiece:
 * Concentric organic morphing 10-lobe wave cookies with subtle breathing and rotation.
 */
@Composable
private fun SoftScallopCenterpiece(
    wavePhase: Float,
    morphRotation: Float,
    breathScale: Float,
    accentColor: Color,
    content: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val outerPath = remember { Path() }
    val innerPath = remember { Path() }
    val surfaceHigh = scheme.surface
    val surfaceInner = scheme.surfaceContainerHigh
    val borderTint = scheme.outlineVariant

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(116.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = breathScale
                    scaleY = breathScale
                }
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f

            // Soft radial glow behind the wavy cookie
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = size.minDimension * 0.56f
                ),
                center = Offset(cx, cy),
                radius = size.minDimension * 0.56f
            )

            // Outer soft undulating 10-lobe wave
            val outerBaseR = size.minDimension * 0.44f
            val outerAmp = size.minDimension * 0.036f
            val points = 96
            val rotRad = Math.toRadians(morphRotation.toDouble()).toFloat()

            outerPath.reset()
            for (i in 0 until points) {
                val theta = (2.0 * PI * i / points).toFloat()
                val r = outerBaseR + outerAmp * cos(8f * (theta + rotRad) + wavePhase)
                val px = cx + r * cos(theta)
                val py = cy + r * sin(theta)
                if (i == 0) outerPath.moveTo(px, py) else outerPath.lineTo(px, py)
            }
            outerPath.close()

            drawPath(path = outerPath, color = surfaceHigh)
            drawPath(
                path = outerPath,
                color = borderTint,
                style = Stroke(width = 1.dp.toPx())
            )

            // Inner counter-rotating soft wave cushion
            val innerBaseR = size.minDimension * 0.32f
            val innerAmp = size.minDimension * 0.024f
            innerPath.reset()
            for (i in 0 until points) {
                val theta = (2.0 * PI * i / points).toFloat()
                val r = innerBaseR + innerAmp * sin(6f * (theta - rotRad) - wavePhase)
                val px = cx + r * cos(theta)
                val py = cy + r * sin(theta)
                if (i == 0) innerPath.moveTo(px, py) else innerPath.lineTo(px, py)
            }
            innerPath.close()

            drawPath(path = innerPath, color = surfaceInner)
            drawPath(
                path = innerPath,
                color = accentColor.copy(alpha = 0.22f),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        content()
    }
}

/**
 * Soft flowing background sine-wave ribbons behind the top hero section that gently shift as the user swipes.
 */
@Composable
private fun AmbientWavyStageBackdrop(
    wavePhase: Float,
    pageOffset: Float,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val ribbonPath1 = remember { Path() }
    val ribbonPath2 = remember { Path() }
    val lineColor1 = scheme.onSurface.copy(alpha = 0.045f)
    val lineColor2 = scheme.onSurface.copy(alpha = 0.028f)
    val fillTint = scheme.onSurface.copy(alpha = 0.022f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val step = 12f
        val shift = pageOffset * 1.4f

        ribbonPath1.reset()
        ribbonPath1.moveTo(0f, 0f)
        var x = 0f
        while (x <= w + step) {
            val cx = x.coerceAtMost(w)
            val norm = cx / w
            val y = h * 0.56f +
                sin(norm * 2.0 * PI + wavePhase + shift).toFloat() * 16.dp.toPx() +
                cos(norm * 1.2 * PI - wavePhase * 0.6f).toFloat() * 7.dp.toPx()
            ribbonPath1.lineTo(cx, y)
            x += step
        }
        ribbonPath1.lineTo(w, 0f)
        ribbonPath1.close()

        drawPath(
            path = ribbonPath1,
            brush = Brush.verticalGradient(
                colors = listOf(fillTint, Color.Transparent),
                startY = 0f,
                endY = h
            )
        )

        // Two delicate wavy contour lines
        ribbonPath1.reset()
        ribbonPath2.reset()
        x = 0f
        while (x <= w + step) {
            val cx = x.coerceAtMost(w)
            val norm = cx / w
            val y1 = h * 0.56f +
                sin(norm * 2.0 * PI + wavePhase + shift).toFloat() * 16.dp.toPx() +
                cos(norm * 1.2 * PI - wavePhase * 0.6f).toFloat() * 7.dp.toPx()
            val y2 = h * 0.68f +
                sin(norm * 2.4 * PI - wavePhase * 0.85f + shift + 0.9f).toFloat() * 13.dp.toPx()

            if (x == 0f) {
                ribbonPath1.moveTo(cx, y1)
                ribbonPath2.moveTo(cx, y2)
            } else {
                ribbonPath1.lineTo(cx, y1)
                ribbonPath2.lineTo(cx, y2)
            }
            x += step
        }

        drawPath(
            path = ribbonPath1,
            color = lineColor1,
            style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawPath(
            path = ribbonPath2,
            color = lineColor2,
            style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

private fun checkNotificationsGranted(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

private fun openAppNotificationSettings(context: android.content.Context) {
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
