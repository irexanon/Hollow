package com.hollow.app.isolation.ui.components

import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.hollow.app.isolation.model.AuditAction
import com.hollow.app.isolation.model.HollowIconTheme
import com.hollow.app.ui.theme.ClaySecondary
import com.hollow.app.ui.theme.JakartaFontFamily
import com.hollow.app.ui.theme.StatusActiveContainer
import com.hollow.app.ui.theme.StatusActiveGreen
import com.hollow.app.ui.theme.StatusErrorContainer
import com.hollow.app.ui.theme.StatusErrorRed
import com.hollow.app.ui.theme.StatusWarningAmber
import com.hollow.app.ui.theme.StatusWarningContainer

/**
 * Unified Google Material 3 Top Screen Header used across all secondary screens:
 * - Guaranteed 48dp touch target on the back button
 * - Consistent 19sp Bold title + 12sp subtitle
 * - Optional inline title badge & trailing actions
 */
@Composable
fun HollowScreenHeader(
    title: String,
    subtitle: String? = null,
    subtitleColor: Color? = null,
    onBack: (() -> Unit)? = null,
    backTestTag: String = "top_bar_back_button",
    titleBadge: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            if (onBack != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onBack() }
                        .testTag(backTestTag)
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
                Spacer(modifier = Modifier.width(8.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = scheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (titleBadge != null) {
                        titleBadge()
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor ?: scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (actions != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = actions
            )
        }
    }
}

@Composable
fun HollowSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 6.dp, start = 4.dp, bottom = 2.dp)
    )
}

/**
 * Global in-memory LRU cache for decoded app launcher icons so LazyColumn scrolling stays 120fps.
 */
object AppIconBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(180) {}

    fun getOrDecode(
        packageName: String,
        drawable: Drawable?,
        sizePx: Int = 96,
        userId: Int = 0
    ): ImageBitmap? {
        if (drawable == null) return null
        val cacheKey = if (userId == 0) packageName else "$packageName@$userId"
        cache.get(cacheKey)?.let { return it }
        return try {
            val bmp = drawable.toBitmap(sizePx, sizePx).asImageBitmap()
            cache.put(cacheKey, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }
}

@Composable
fun rememberAppIconBitmap(
    packageName: String,
    drawable: Drawable?,
    sizePx: Int = 96,
    userId: Int = 0
): ImageBitmap? {
    return remember(packageName, userId) {
        AppIconBitmapCache.getOrDecode(packageName, drawable, sizePx, userId)
    }
}

private data class EmblemPalette(
    val bgColors: List<Color>,
    val rimColors: List<Color>,
    val ringColors: List<Color>,
    val coreColor: Color
)

@Composable
private fun rememberIsResumed(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return isResumed
}

/**
 * Renders the Hollow emblem:
 * Contrast circle with an inner dashed ring rotating while active in foreground.
 */
@Composable
fun HollowDynamicEmblem(
    @Suppress("UNUSED_PARAMETER") iconTheme: HollowIconTheme = HollowIconTheme.DYNAMIC_MATERIAL_YOU,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val isResumed = rememberIsResumed()
    val rotation = if (isResumed) {
        val infiniteTransition = rememberInfiniteTransition(label = "hollow_logo_spin")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "logo_spin_deg"
        )
        animated
    } else 0f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(scheme.onBackground)
    ) {
        Canvas(
            modifier = Modifier
                .size(size * 0.5f)
                .graphicsLayer { rotationZ = rotation }
        ) {
            val strokePx = 1.5.dp.toPx()
            val radius = (this.size.minDimension - strokePx) / 2f
            val dashEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                intervals = floatArrayOf(3.2.dp.toPx(), 2.4.dp.toPx()),
                phase = 0f
            )
            drawCircle(
                color = scheme.background,
                radius = radius,
                style = Stroke(width = strokePx, pathEffect = dashEffect, cap = StrokeCap.Round)
            )
        }
    }
}

enum class ConnectionDotStatus {
    CONNECTED, WORKING, OFFLINE
}

/**
 * Material 3 Expressive Pulse Connection Dot:
 * 8dp dot in 18dp area, pulse ring scale 1 -> 2.6, alpha 0.5 -> 0, 1400ms restart.
 */
@Composable
fun PulseConnectionDot(
    status: ConnectionDotStatus = ConnectionDotStatus.CONNECTED,
    customColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val color = customColor ?: when (status) {
        ConnectionDotStatus.CONNECTED -> com.hollow.app.ui.theme.StatusConnected
        ConnectionDotStatus.WORKING -> com.hollow.app.ui.theme.StatusWorking
        ConnectionDotStatus.OFFLINE -> scheme.error
    }

    val isResumed = rememberIsResumed()
    val scale: Float
    val alpha: Float
    if (isResumed) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse_ring_anim")
        val animScale by infiniteTransition.animateFloat(
            initialValue = 1f,
            targetValue = 2.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "scale"
        )
        val animAlpha by infiniteTransition.animateFloat(
            initialValue = 0.5f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "alpha"
        )
        scale = animScale
        alpha = animAlpha
    } else {
        scale = 1f
        alpha = 0f
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(18.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    this.alpha = alpha
                }
                .clip(CircleShape)
                .background(color)
        )
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
fun StatusBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = JakartaFontFamily,
                softWrap = false,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AuditActionBadge(action: AuditAction) {
    val scheme = MaterialTheme.colorScheme
    val (color, text) = when (action) {
        AuditAction.ENCRYPTED -> Pair(StatusActiveGreen, "Protected")
        AuditAction.REDIRECTED -> Pair(StatusWarningAmber, "Routed")
        AuditAction.BLOCKED -> Pair(StatusErrorRed, "Blocked")
        AuditAction.SPOOFED_EMPTY -> Pair(com.hollow.app.ui.theme.StatusInfoBlue, "Hidden")
        AuditAction.PERMITTED -> Pair(scheme.onSurfaceVariant, "Allowed")
        AuditAction.IDENTITY_SPOOFED -> Pair(StatusActiveGreen, "Spoofed")
    }
    StatusBadge(text = text, color = color)
}

@Composable
fun CyberStatCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(accentColor.copy(alpha = 0.14f))
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    fontFamily = JakartaFontFamily,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (subtitle.isNotBlank()) "$value • $subtitle" else value,
                    fontSize = 11.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontFamily = JakartaFontFamily
                )
            }
        }
    }
}

@Composable
fun LsposedStatusBanner(
    isLsposedActive: Boolean,
    isRootActive: Boolean = false,
    isChecking: Boolean = false,
    onToggle: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onRefresh: () -> Unit = onToggle,
    modifier: Modifier = Modifier
) {
    val isFullyActive = isLsposedActive && isRootActive
    val isResumed = rememberIsResumed()

    val wavePhase: Float
    val ringRotation: Float
    if (isResumed) {
        val infiniteTransition = rememberInfiniteTransition(label = "hero_banner_anim")
        val animWave by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2f * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dot_wave_phase"
        )
        val animRing by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ring_spin_deg"
        )
        wavePhase = animWave
        ringRotation = animRing
    } else {
        wavePhase = 0f
        ringRotation = 0f
    }

    val scheme = MaterialTheme.colorScheme
    val cardBgColor = scheme.surface

    val (titleLine1, titleLine2) = when {
        isChecking -> Pair("Your Privacy", "Your Rules")
        isFullyActive -> Pair("Your Privacy", "Your Rules")
        isRootActive && !isLsposedActive -> Pair("LSPosed Module", "Not Active")
        !isRootActive && isLsposedActive -> Pair("Root Access", "Not Active")
        else -> Pair("Root & LSPosed", "Not Active")
    }

    val isPartial = !isChecking && !isFullyActive && (isLsposedActive || isRootActive)

    val pillText = when {
        isChecking -> "Checking..."
        isFullyActive -> "Working"
        isPartial -> "Partial"
        else -> "Inactive"
    }
    val pillBgColor = when {
        isChecking -> scheme.surfaceContainerHigh
        isFullyActive -> StatusActiveContainer
        isPartial -> StatusWarningContainer
        else -> StatusErrorContainer
    }
    val pillTextColor = when {
        isChecking -> scheme.onSurfaceVariant
        isFullyActive -> StatusActiveGreen
        isPartial -> StatusWarningAmber
        else -> StatusErrorRed
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = cardBgColor),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .clickable { onToggle() }
            .testTag("lsposed_status_banner")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(144.dp)
        ) {
            // 05 — Pattern Dots Background with Diagonal Cut & Animated White Dot Matrix
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height

                // Right-side darker diagonal panel (05 — Pattern Dots style)
                val darkPanelPath = Path().apply {
                    moveTo(w * 0.56f, 0f)
                    lineTo(w, 0f)
                    lineTo(w, h)
                    lineTo(w * 0.42f, h)
                    close()
                }
                drawPath(
                    path = darkPanelPath,
                    color = scheme.surfaceContainerLow
                )

                // Subtle diagonal separator highlight
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            scheme.onSurface.copy(alpha = 0.02f),
                            scheme.onSurface.copy(alpha = 0.08f),
                            scheme.onSurface.copy(alpha = 0.02f)
                        ),
                        start = Offset(w * 0.56f, 0f),
                        end = Offset(w * 0.42f, h)
                    ),
                    start = Offset(w * 0.56f, 0f),
                    end = Offset(w * 0.42f, h),
                    strokeWidth = 1.dp.toPx()
                )

                // Animated Dot Pattern across the right half
                val spacing = 11.dp.toPx()
                val baseDotRadius = 1.25.dp.toPx()
                val startX = w * 0.44f
                val emblemCenterX = w * 0.77f
                val emblemCenterY = h * 0.44f
                val maxDist = w * 0.36f

                var x = startX
                var col = 0
                while (x < w - 8.dp.toPx()) {
                    var y = 10.dp.toPx()
                    var row = 0
                    while (y < h - 8.dp.toPx()) {
                        // Keep dots inside the right diagonal zone
                        val diagBoundaryX = w * 0.56f - (y / h) * (w * 0.14f)
                        if (x >= diagBoundaryX) {
                            val dx = x - emblemCenterX
                            val dy = y - emblemCenterY
                            val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                            val radialFactor = (1f - (dist / maxDist).coerceIn(0f, 1f))
                            val pulse = (kotlin.math.sin(wavePhase - dist * 0.045f + (col + row) * 0.35f) + 1f) * 0.5f
                            val dotAlpha = (0.07f + radialFactor * 0.24f * (0.45f + 0.55f * pulse)).coerceIn(0.05f, 0.38f)
                            val radiusScale = 0.85f + 0.35f * pulse

                            drawCircle(
                                color = scheme.onSurface.copy(alpha = dotAlpha),
                                radius = baseDotRadius * radiusScale,
                                center = Offset(x, y)
                            )
                        }
                        y += spacing
                        row++
                    }
                    x += spacing
                    col++
                }
            }

            // Main Foreground Content
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp)
            ) {
                // Left Column: Stacked Title
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = titleLine1,
                        style = MaterialTheme.typography.headlineSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = titleLine2,
                        style = MaterialTheme.typography.headlineSmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Right Dot Section: Shield Icon + Working / Inactive Pill inside the Dot Matrix Area
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Box(
                        modifier = Modifier.size(64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(
                            modifier = Modifier
                                .size(60.dp)
                                .graphicsLayer { rotationZ = ringRotation }
                        ) {
                            val strokePx = 1.5.dp.toPx()
                            val radius = (this.size.minDimension - strokePx) / 2f
                            val dashEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                intervals = floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                                phase = 0f
                            )
                            drawCircle(
                                color = scheme.onSurface.copy(alpha = 0.28f),
                                radius = radius,
                                style = Stroke(width = strokePx, pathEffect = dashEffect, cap = StrokeCap.Round)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(scheme.surfaceContainerHigh)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = scheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Status Pill (Working / Partial / Inactive) inside the Dot Section
                    Surface(
                        color = pillBgColor,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onToggle() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = pillText,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = pillTextColor
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProSegmentedTabRow(
    options: List<Pair<String, ImageVector?>>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { index, (label, icon) ->
                val selected = selectedIndex == index
                val bgColor = if (selected) scheme.primary else Color.Transparent
                val contentColor = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bgColor)
                        .clickable { onSelect(index) }
                        .padding(vertical = 9.dp, horizontal = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (icon != null) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = label,
                            color = contentColor,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontFamily = JakartaFontFamily
                        )
                    }
                }
            }
        }
    }
}
