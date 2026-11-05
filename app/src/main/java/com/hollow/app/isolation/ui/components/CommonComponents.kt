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

    val cardBgColor = when {
        isFullyActive -> Color(0xFF111111)
        isPartialActive -> Color(0xFF16130E)
        else -> Color(0xFF171010)
    }

    val cardBorderColor = when {
        isFullyActive -> Color.White.copy(alpha = 0.10f)
        isPartialActive -> Color(0xFFF59E0B).copy(alpha = 0.35f)
        else -> Color(0xFFEF4444).copy(alpha = 0.35f)
    }

    val iconBoxBgColor = when {
        isFullyActive -> Color(0xFF1A1A1A)
        isPartialActive -> Color(0xFF281F11)
        else -> Color(0xFF2A1414)
    }

    val iconBoxBorderColor = when {
        isFullyActive -> Color.White.copy(alpha = 0.05f)
        isPartialActive -> Color(0xFFF59E0B).copy(alpha = 0.25f)
        else -> Color(0xFFEF4444).copy(alpha = 0.25f)
    }

    val statusIcon = when {
        isFullyActive -> Icons.Default.Shield
        isPartialActive -> Icons.Default.Warning
        else -> Icons.Default.ErrorOutline
    }

    val statusIconTint = when {
        isFullyActive -> Color.White
        isPartialActive -> Color(0xFFFBBF24)
        else -> Color(0xFFF87171)
    }

    val glowColor = when {
        isFullyActive -> Color.White
        isPartialActive -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }

    val titleText = when {
        isChecking -> "Checking Root & LSPosed..."
        isFullyActive -> "Your Privacy, Your Rules"
        isRootActive && !isLsposedActive -> "LSPosed Module Not Active"
        !isRootActive && isLsposedActive -> "Root Access Not Active"
        else -> "Root & LSPosed Not Active"
    }

    val subtitleText = when {
        isChecking -> "LIVE DETECTION RUNNING..."
        isFullyActive -> "WORKING • ROOT & LSPOSED ACTIVE"
        isRootActive && !isLsposedActive -> "ENABLE HOLLOW IN LSPOSED & REBOOT"
        !isRootActive && isLsposedActive -> "GRANT ROOT IN MAGISK / KERNELSU"
        else -> "ACTIVATE ROOT & LSPOSED MODULE TO START"
    }

    val subtitleColor = when {
        isChecking -> Color.White.copy(alpha = 0.60f)
        isFullyActive -> Color.White.copy(alpha = 0.50f)
        isPartialActive -> Color(0xFFFBBF24)
        else -> Color(0xFFF87171)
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
        Box(modifier = Modifier.fillMaxWidth()) {
            // Ambient radial glow matching status state
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.06f), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = size.width * 0.45f
                    ),
                    radius = size.width * 0.45f,
                    center = Offset(0f, 0f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = 0.04f), Color.Transparent),
                        center = Offset(size.width, size.height),
                        radius = size.width * 0.5f
                    ),
                    radius = size.width * 0.5f,
                    center = Offset(size.width, size.height)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(iconBoxBgColor)
                        .border(1.dp, iconBoxBorderColor, RoundedCornerShape(14.dp))
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = "Privacy Status",
                        tint = statusIconTint,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(16.dp))
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = titleText,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = JakartaFontFamily,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PulseConnectionDot(
                            status = when {
                                isFullyActive -> ConnectionDotStatus.CONNECTED
                                isPartialActive -> ConnectionDotStatus.WORKING
                                else -> ConnectionDotStatus.OFFLINE
                            },
                            customColor = when {
                                isFullyActive -> Color(0xFF26AF6D)
                                isPartialActive -> Color(0xFFFBBF24)
                                else -> Color(0xFFEF4444)
                            },
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = subtitleText,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp,
                            fontFamily = JakartaFontFamily,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1A1A1A))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                        .clickable { onRefresh() }
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Live Status",
                        tint = if (isChecking) Color.White else Color(0xFF8A8A8A),
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer {
                                rotationZ = if (isChecking) spinDeg else 0f
                            }
                    )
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
