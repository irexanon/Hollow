package com.hollow.app.isolation.ui.components

import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

/**
 * Global in-memory LRU cache for decoded app launcher icons so LazyColumn scrolling stays 120fps.
 */
object AppIconBitmapCache {
    private val cache = object : LruCache<String, ImageBitmap>(180) {}

    fun getOrDecode(packageName: String, drawable: Drawable?, sizePx: Int = 96): ImageBitmap? {
        if (drawable == null) return null
        cache.get(packageName)?.let { return it }
        return try {
            val bmp = drawable.toBitmap(sizePx, sizePx).asImageBitmap()
            cache.put(packageName, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }
}

@Composable
fun rememberAppIconBitmap(packageName: String, drawable: Drawable?, sizePx: Int = 96): ImageBitmap? {
    return remember(packageName) {
        AppIconBitmapCache.getOrDecode(packageName, drawable, sizePx)
    }
}

private data class EmblemPalette(
    val bgColors: List<Color>,
    val rimColors: List<Color>,
    val ringColors: List<Color>,
    val coreColor: Color
)

/**
 * Renders the HTML Demo Hollow Logo:
 * A 28dp white circle with an inner 14dp dashed ring in #09090B spinning continuously every 4s.
 */
@Composable
fun HollowDynamicEmblem(
    @Suppress("UNUSED_PARAMETER") iconTheme: HollowIconTheme = HollowIconTheme.DYNAMIC_MATERIAL_YOU,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "hollow_logo_spin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "logo_spin_deg"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White)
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
                color = Color(0xFF09090B),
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

    val infiniteTransition = rememberInfiniteTransition(label = "pulse_ring_anim")
    val scale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 2.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scale"
    )
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "alpha"
    )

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
        AuditAction.ENCRYPTED -> Pair(scheme.primary, "Saved Privately")
        AuditAction.REDIRECTED -> Pair(scheme.secondary, "Kept Private")
        AuditAction.BLOCKED -> Pair(ClaySecondary, "Blocked")
        AuditAction.SPOOFED_EMPTY -> Pair(scheme.tertiary, "Hidden")
        AuditAction.PERMITTED -> Pair(scheme.onSurfaceVariant, "Allowed")
        AuditAction.IDENTITY_SPOOFED -> Pair(scheme.tertiary, "Identity Spoofed")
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
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, scheme.outlineVariant),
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
    onRefresh: () -> Unit = onToggle,
    modifier: Modifier = Modifier
) {
    val isFullyActive = isLsposedActive && isRootActive
    val isPartialActive = isLsposedActive || isRootActive

    val infiniteTransition = rememberInfiniteTransition(label = "refresh_spin")
    val spinDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin_deg"
    )

    val cardBgColor = Color(0xFF131313)
    val cardBorderColor = Color(0xFF212121)

    val (titleLine1, titleLine2) = when {
        isChecking -> Pair("Your Privacy", "Your Rules")
        isFullyActive -> Pair("Your Privacy", "Your Rules")
        isRootActive && !isLsposedActive -> Pair("LSPosed Module", "Not Active")
        !isRootActive && isLsposedActive -> Pair("Root Access", "Not Active")
        else -> Pair("Root & LSPosed", "Not Active")
    }

    val pillText = when {
        isChecking -> "Checking..."
        isFullyActive -> "Working"
        else -> "Inactive"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = cardBgColor),
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, cardBorderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .clickable { onToggle() }
            .testTag("lsposed_status_banner")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 138.dp)
        ) {
            // Clean Minimalist Ambient Glow Canvas (Zero dots)
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val shieldCenterX = w * 0.80f
                val shieldCenterY = h * 0.50f

                // Subtle monochromatic ambient glow behind the privacy shield
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(shieldCenterX, shieldCenterY),
                        radius = w * 0.38f
                    ),
                    radius = w * 0.38f,
                    center = Offset(shieldCenterX, shieldCenterY)
                )
            }

            // Main Foreground Content
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp)
            ) {
                // Left Column: Stacked Title and Clean Status Pill (No dots)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = titleLine1,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily,
                        color = Color.White,
                        lineHeight = 24.sp
                    )
                    Text(
                        text = titleLine2,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily,
                        color = Color.White,
                        lineHeight = 24.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Clean Status Pill (No dots, clean text capsule)
                    Surface(
                        color = Color(0xFF1E1E1E),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color(0xFF2B2B2B)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onToggle() }
                    ) {
                        Text(
                            text = pillText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = JakartaFontFamily,
                            color = if (isFullyActive) Color.White else Color(0xFF8A8A8A),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                // Right Section: Faceted Metallic Privacy Shield Emblem
                Box(
                    modifier = Modifier
                        .size(width = 76.dp, height = 76.dp)
                        .padding(end = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    HollowPrivacyHeroShield(
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            // Top-Right Refresh Button
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 12.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF191919))
                    .border(1.dp, Color(0xFF2B2B2B), CircleShape)
                    .clickable { onRefresh() }
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Live Status",
                    tint = if (isChecking) Color.White else Color(0xFF8A8A8A),
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            rotationZ = if (isChecking) spinDeg else 0f
                        }
                )
            }
        }
    }
}

@Composable
fun HollowPrivacyHeroShield(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val sw = w * 0.40f
        val sh = h * 0.46f

        val topY = cy - sh
        val shoulderY = cy - sh * 0.45f
        val bottomY = cy + sh
        val midY = cy + sh * 0.40f

        // 1. Left Metallic Half of Shield
        val leftHalf = Path().apply {
            moveTo(cx, topY)
            lineTo(cx - sw, shoulderY)
            cubicTo(
                cx - sw, midY,
                cx - sw * 0.4f, bottomY - sh * 0.15f,
                cx, bottomY
            )
            lineTo(cx, topY)
            close()
        }
        drawPath(
            path = leftHalf,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFC0C0C0)),
                start = Offset(cx - sw, topY),
                end = Offset(cx, bottomY)
            )
        )

        // 2. Right Metallic Half of Shield
        val rightHalf = Path().apply {
            moveTo(cx, topY)
            lineTo(cx + sw, shoulderY)
            cubicTo(
                cx + sw, midY,
                cx + sw * 0.4f, bottomY - sh * 0.15f,
                cx, bottomY
            )
            lineTo(cx, topY)
            close()
        }
        drawPath(
            path = rightHalf,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFA6A6A6), Color(0xFF6E6E6E)),
                start = Offset(cx + sw, topY),
                end = Offset(cx, bottomY)
            )
        )

        // 3. Center Spine Highlight
        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(cx, topY),
            end = Offset(cx, bottomY),
            strokeWidth = 1.2f.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 4. Inner Hollow Privacy Keyhole / Core Cutout
        val keyholePath = Path().apply {
            val kr = 4.2f.dp.toPx()
            val kcy = cy - 2.5f.dp.toPx()
            addOval(Rect(cx - kr, kcy - kr, cx + kr, kcy + kr))
            moveTo(cx - 2.5f.dp.toPx(), kcy + 1.8f.dp.toPx())
            lineTo(cx - 4.0f.dp.toPx(), kcy + 10.5f.dp.toPx())
            lineTo(cx + 4.0f.dp.toPx(), kcy + 10.5f.dp.toPx())
            lineTo(cx + 2.5f.dp.toPx(), kcy + 1.8f.dp.toPx())
            close()
        }
        drawPath(
            path = keyholePath,
            color = Color(0xFF131313)
        )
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
        border = BorderStroke(1.dp, scheme.outlineVariant),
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
