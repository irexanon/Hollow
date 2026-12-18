package com.hollow.app.isolation.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ============================================================================
// Material 3 Expressive Loaders, Wavy Progress, & Tactile Micro-Motion
// Mirrors the geometry & spring physics from lnkiai/m3e-canvas.
// ============================================================================

@Composable
internal fun rememberLifecycleResumed(): Boolean {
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
 * Tactile M3 Expressive press micro-detent:
 * Applies a soft 0.97f spring scale on press without consuming pointer events
 * so ripples, clicks, long-clicks, and LazyColumn scrolling work natively.
 */
fun Modifier.m3eSpringPress(pressedScale: Float = 0.97f): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = 900f
        ),
        label = "m3e_press_scale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val activeDown = event.changes.any { it.pressed && !it.isConsumed }
                    if (isPressed != activeDown) {
                        isPressed = activeDown
                    }
                    if (event.changes.none { it.pressed }) {
                        isPressed = false
                        break
                    }
                }
            }
        }
}

/**
 * Smooth spring-animated M3E connected pill corner shape helper:
 * Selected pill smoothly springs out to full capsule (20.dp); inner neighbors relax to 6.dp.
 */
@Composable
fun rememberConnectedPillShape(
    index: Int,
    lastIndex: Int,
    selected: Boolean = false
): State<RoundedCornerShape> {
    val startTarget = if (index == 0 || selected) 20.dp else 6.dp
    val endTarget = if (index == lastIndex || selected) 20.dp else 6.dp
    val startRadius by animateDpAsState(
        targetValue = startTarget,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 750f),
        label = "pill_start_radius"
    )
    val endRadius by animateDpAsState(
        targetValue = endTarget,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 750f),
        label = "pill_end_radius"
    )
    return remember {
        derivedStateOf {
            RoundedCornerShape(
                topStart = startRadius,
                bottomStart = startRadius,
                topEnd = endRadius,
                bottomEnd = endRadius
            )
        }
    }
}

private data class Vec2(val x: Float, val y: Float)

private data class SvgShapeDef(val viewBox: Float, val d: String)

/**
 * Precomputed & normalized 7-shape Material 3 Expressive loading morph sequence:
 * SOFT_BURST -> COOKIE_9 -> PENTAGON -> PILL -> SUNNY -> COOKIE_4 -> OVAL
 */
private object M3eShapeBank {
    const val SHAPE_COUNT = 7
    private const val SAMPLES_PER_CURVE = 12
    private const val POINTS_PER_SHAPE = 120

    private val defs: List<SvgShapeDef?> = listOf(
        SvgShapeDef(
            144f,
            "M65.3162 3.5567C68.3922 -1.18556 75.6078 -1.18557 78.6837 3.55669L86.0569 14.9241C88.0791 18.0418 92.1588 19.3094 95.7112 17.9237L108.664 12.8715C114.067 10.7638 119.905 14.8195 119.478 20.3849L118.456 33.7255C118.175 37.3845 120.697 40.7029 124.422 41.5786L138.007 44.7714C143.674 46.1033 145.903 52.6655 142.137 56.9283L133.11 67.1465C130.634 69.9491 130.634 74.0509 133.11 76.8535L142.137 87.0716C145.903 91.3345 143.674 97.8967 138.007 99.2286L124.422 102.421C120.697 103.297 118.175 106.616 118.456 110.274L119.478 123.615C119.905 129.181 114.067 133.236 108.664 131.129L95.7112 126.076C92.1588 124.691 88.0791 125.958 86.0569 129.076L78.6838 140.443C75.6078 145.186 68.3922 145.186 65.3162 140.443L57.9431 129.076C55.9208 125.958 51.8412 124.691 48.2888 126.076L35.3365 131.129C29.933 133.236 24.0954 129.181 24.5219 123.615L25.5442 110.274C25.8246 106.616 23.3033 103.297 19.5775 102.421L5.99339 99.2286C0.326335 97.8967 -1.90342 91.3345 1.86259 87.0717L10.8899 76.8535C13.3658 74.0509 13.3658 69.9491 10.8899 67.1465L1.8626 56.9283C-1.90341 52.6655 0.326326 46.1033 5.99338 44.7714L19.5775 41.5786C23.3033 40.7029 25.8246 37.3845 25.5442 33.7255L24.5219 20.3849C24.0954 14.8195 29.933 10.7638 35.3364 12.8715L48.2888 17.9237C51.8412 19.3094 55.9208 18.0418 57.9431 14.9241L65.3162 3.5567Z"
        ),
        SvgShapeDef(
            144f,
            "M56.3679 6.02002C57.1442 5.3783 57.5324 5.05744 57.8867 4.78656C66.2354 -1.59552 77.7646 -1.59552 86.1133 4.78656C86.4676 5.05744 86.8558 5.3783 87.6321 6.02002C87.9786 6.30648 88.1519 6.44971 88.3233 6.58606C92.2522 9.71203 97.0693 11.4835 102.068 11.6405C102.286 11.6473 102.51 11.6501 102.957 11.6558C103.96 11.6684 104.462 11.6747 104.906 11.6973C115.361 12.2303 124.193 19.7179 126.528 30.0289C126.627 30.4666 126.721 30.9644 126.907 31.9602C126.99 32.4047 127.032 32.627 127.076 32.8427C128.097 37.789 130.661 42.2744 134.39 45.6409C134.552 45.7878 134.722 45.9353 135.062 46.2304C135.822 46.8914 136.202 47.2219 136.528 47.5275C144.198 54.7262 146.2 66.1979 141.429 75.6132C141.227 76.0128 140.981 76.4547 140.49 77.3386C140.271 77.7332 140.162 77.9304 140.059 78.1246C137.694 82.5768 136.804 87.6775 137.519 92.6782C137.55 92.8964 137.586 93.1196 137.658 93.5661C137.82 94.5662 137.901 95.0663 137.956 95.5117C139.252 106.008 133.488 116.096 123.843 120.21C123.434 120.385 122.965 120.564 122.026 120.922C121.608 121.082 121.398 121.162 121.196 121.244C116.552 123.119 112.625 126.448 109.991 130.743C109.876 130.93 109.762 131.125 109.533 131.514C109.021 132.385 108.765 132.821 108.523 133.198C102.839 142.08 92.0048 146.064 81.9992 142.952C81.5745 142.82 81.1011 142.652 80.1544 142.318C79.7318 142.168 79.5205 142.094 79.3133 142.025C74.5631 140.445 69.4369 140.445 64.6867 142.025C64.4795 142.094 64.2682 142.168 63.8456 142.318C62.8989 142.652 62.4255 142.82 62.0008 142.952C51.9952 146.064 41.1613 142.08 35.4766 133.198C35.2353 132.821 34.9791 132.385 34.4669 131.514C34.2382 131.125 34.1239 130.93 34.009 130.743C31.3752 126.448 27.4482 123.119 22.8044 121.244C22.6018 121.162 22.3924 121.082 21.9736 120.922C21.0354 120.564 20.5663 120.385 20.1569 120.21C10.5122 116.096 4.74763 106.008 6.04367 95.5117C6.09868 95.0663 6.17963 94.5662 6.34151 93.5661C6.41377 93.1196 6.4499 92.8964 6.48109 92.6783C7.19603 87.6775 6.30587 82.5768 3.94121 78.1246C3.83807 77.9304 3.72855 77.7332 3.50951 77.3386C3.01883 76.4547 2.77349 76.0128 2.57099 75.6132C-2.19995 66.1979 -0.197931 54.7262 7.47248 47.5275C7.79804 47.2219 8.17819 46.8914 8.93848 46.2304C9.27787 45.9353 9.44757 45.7878 9.61023 45.6409C13.3394 42.2744 15.9025 37.789 16.9235 32.8427C16.9681 32.627 17.0097 32.4047 17.0929 31.9602C17.2793 30.9644 17.3725 30.4666 17.4717 30.0289C19.8069 19.7179 28.6387 12.2303 39.0944 11.6973C39.5382 11.6747 40.0397 11.6684 41.0426 11.6558C41.4903 11.6501 41.7142 11.6473 41.9322 11.6405C46.9307 11.4835 51.7478 9.71203 55.6767 6.58606C55.8481 6.44971 56.0214 6.30648 56.3679 6.02002Z"
        ),
        SvgShapeDef(
            144f,
            "M49.3332 10.9681C56.3577 5.53061 59.8699 2.81189 63.6224 1.46315C69.0501 -0.487717 74.9499 -0.487717 80.3776 1.46315C84.1301 2.81189 87.6423 5.53062 94.6668 10.9681L110.03 22.8606L125.386 34.0038C132.67 39.2902 136.313 41.9334 138.747 45.2576C142.27 50.0661 144.119 55.9761 143.994 62.0207C143.907 66.1996 142.46 70.5678 139.564 79.3044L133.535 97.4958L127.969 116.136C125.358 124.884 124.052 129.258 121.769 132.66C118.466 137.581 113.667 141.201 108.144 142.936C104.327 144.135 99.9259 144.065 91.1241 143.926L72 143.623L52.8759 143.926C44.0741 144.065 39.6732 144.135 35.8555 142.936C30.3334 141.201 25.5338 137.581 22.2314 132.66C19.9483 129.258 18.6425 124.884 16.0307 116.136L10.4655 97.4958L4.43609 79.3044C1.54044 70.5678 0.0926215 66.1996 0.00597479 62.0207C-0.119358 55.9761 1.73035 50.0661 5.2525 45.2576C7.68747 41.9334 11.3298 39.2902 18.6143 34.0038L33.9696 22.8606L49.3332 10.9681Z"
        ),
        SvgShapeDef(
            144f,
            "M40.4355 21.4968C63.0979 -1.16559 99.8408 -1.16559 122.503 21.4968C145.166 44.1592 145.166 80.9021 122.503 103.565L103.565 122.503C80.9021 145.166 44.1592 145.166 21.4968 122.503C-1.16559 99.8408 -1.1656 63.0979 21.4968 40.4355L40.4355 21.4968Z"
        ),
        SvgShapeDef(
            153f,
            "M117.835 18.5569C122.594 18.8803 124.973 19.0419 126.896 19.883C129.679 21.0999 131.9 23.3213 133.117 26.1039C133.958 28.027 134.12 30.4062 134.443 35.1647L135.181 46.0237C135.312 47.9482 135.377 48.9105 135.586 49.8297C135.889 51.1579 136.414 52.4254 137.139 53.5784C137.641 54.3763 138.275 55.1029 139.544 56.5563L146.7 64.7565C149.837 68.3499 151.405 70.1466 152.17 72.1011C153.277 74.9292 153.277 78.0708 152.17 80.8989C151.405 82.8534 149.837 84.6501 146.7 88.2435L139.544 96.4437C138.275 97.8971 137.641 98.6237 137.139 99.4217C136.414 100.575 135.889 101.842 135.586 103.17C135.377 104.09 135.312 105.052 135.181 106.976L134.443 117.835C134.12 122.594 133.958 124.973 133.117 126.896C131.9 129.679 129.679 131.9 126.896 133.117C124.973 133.958 122.594 134.12 117.835 134.443L106.976 135.181C105.052 135.312 104.09 135.377 103.17 135.586C101.842 135.889 100.575 136.414 99.4217 137.139C98.6237 137.641 97.8971 138.275 96.4437 139.544L88.2435 146.7C84.6501 149.837 82.8534 151.405 80.8989 152.17C78.0708 153.277 74.9292 153.277 72.1011 152.17C70.1466 151.405 68.3499 149.837 64.7565 146.7L56.5563 139.544C55.1029 138.275 54.3763 137.641 53.5784 137.139C52.4254 136.414 51.1579 135.889 49.8297 135.586C48.9105 135.377 47.9482 135.312 46.0237 135.181L35.1647 134.443C30.4062 134.12 28.027 133.958 26.1039 133.117C23.3213 131.9 21.0999 129.679 19.883 126.896C19.0419 124.973 18.8803 122.594 18.5569 117.835L17.819 106.976C17.6882 105.052 17.6228 104.09 17.4136 103.17C17.1113 101.842 16.5863 100.575 15.8608 99.4217C15.3588 98.6237 14.7246 97.8971 13.4562 96.4437L6.29956 88.2435C3.16348 84.6501 1.59544 82.8534 0.830322 80.8989C-0.276774 78.0708 -0.276774 74.9292 0.830323 72.1011C1.59544 70.1466 3.16348 68.3499 6.29956 64.7565L13.4562 56.5563C14.7246 55.1029 15.3588 54.3763 15.8608 53.5784C16.5863 52.4254 17.1113 51.1579 17.4136 49.8297C17.6228 48.9105 17.6882 47.9482 17.819 46.0237L18.5569 35.1647C18.8803 30.4062 19.0419 28.027 19.883 26.1039C21.0999 23.3213 23.3213 21.0999 26.1039 19.883C28.027 19.0419 30.4062 18.8803 35.1647 18.5569L46.0237 17.819C47.9482 17.6882 48.9105 17.6228 49.8297 17.4136C51.1579 17.1113 52.4254 16.5863 53.5784 15.8608C54.3763 15.3588 55.1029 14.7246 56.5563 13.4562L64.7565 6.29957C68.3499 3.16348 70.1466 1.59544 72.1011 0.830323C74.9292 -0.276774 78.0708 -0.276774 80.8989 0.830323C82.8534 1.59544 84.6501 3.16348 88.2435 6.29957L96.4437 13.4562C97.8971 14.7246 98.6237 15.3588 99.4216 15.8608C100.575 16.5863 101.842 17.1113 103.17 17.4136C104.09 17.6228 105.052 17.6882 106.976 17.819L117.835 18.5569Z"
        ),
        SvgShapeDef(
            144f,
            "M89.4282 11.7931C116.492 0.0387955 143.961 27.5077 132.207 54.5718L130.263 59.0465C126.675 67.3094 126.675 76.6907 130.263 84.9535L132.207 89.4282C143.961 116.492 116.492 143.961 89.4282 132.207L84.9535 130.263C76.6907 126.675 67.3093 126.675 59.0465 130.263L54.5718 132.207C27.5077 143.961 0.0387983 116.492 11.7931 89.4282L13.7366 84.9535C17.3253 76.6907 17.3252 67.3093 13.7366 59.0465L11.7931 54.5718C0.0387955 27.5077 27.5077 0.0387993 54.5718 11.7931L59.0465 13.7366C67.3094 17.3252 76.6907 17.3252 84.9535 13.7366L89.4282 11.7931Z"
        ),
        null
    )

    val shapes: List<List<Vec2>> by lazy {
        defs.map { def ->
            if (def == null) generateOval(POINTS_PER_SHAPE)
            else resample(normalize(svgPathToPoints(def.d), def.viewBox), POINTS_PER_SHAPE)
        }
    }

    private fun svgPathToPoints(d: String): List<Vec2> {
        val pts = mutableListOf<Vec2>()
        val cmdRegex = Regex("([MCLZmclz])([^MCLZmclz]*)")
        val numRegex = Regex("-?\\d+\\.?\\d*(?:e[+-]?\\d+)?")
        var cx = 0f
        var cy = 0f

        for (match in cmdRegex.findAll(d)) {
            val cmd = match.groupValues[1]
            val args = numRegex.findAll(match.groupValues[2]).map { it.value.toFloat() }.toList()
            when (cmd) {
                "M" -> if (args.size >= 2) {
                    cx = args[0]
                    cy = args[1]
                    pts += Vec2(cx, cy)
                }
                "L" -> {
                    var i = 0
                    while (i + 1 < args.size) {
                        cx = args[i]
                        cy = args[i + 1]
                        pts += Vec2(cx, cy)
                        i += 2
                    }
                }
                "C" -> {
                    var i = 0
                    while (i + 5 < args.size) {
                        val p0 = Vec2(cx, cy)
                        val p1 = Vec2(args[i], args[i + 1])
                        val p2 = Vec2(args[i + 2], args[i + 3])
                        val p3 = Vec2(args[i + 4], args[i + 5])
                        for (s in 1..SAMPLES_PER_CURVE) {
                            val t = s.toFloat() / SAMPLES_PER_CURVE
                            val u = 1f - t
                            val u2 = u * u
                            val t2 = t * t
                            pts += Vec2(
                                u2 * u * p0.x + 3f * u2 * t * p1.x + 3f * u * t2 * p2.x + t2 * t * p3.x,
                                u2 * u * p0.y + 3f * u2 * t * p1.y + 3f * u * t2 * p2.y + t2 * t * p3.y
                            )
                        }
                        cx = p3.x
                        cy = p3.y
                        i += 6
                    }
                }
            }
        }
        return pts
    }

    private fun normalize(pts: List<Vec2>, viewBox: Float): List<Vec2> {
        val h = viewBox / 2f
        val centered = pts.map { Vec2((it.x - h) / h, (it.y - h) / h) }
        var x0 = Float.POSITIVE_INFINITY
        var x1 = Float.NEGATIVE_INFINITY
        var y0 = Float.POSITIVE_INFINITY
        var y1 = Float.NEGATIVE_INFINITY
        for (p in centered) {
            if (p.x < x0) x0 = p.x
            if (p.x > x1) x1 = p.x
            if (p.y < y0) y0 = p.y
            if (p.y > y1) y1 = p.y
        }
        val s = min(2f / max(1e-4f, x1 - x0), 2f / max(1e-4f, y1 - y0))
        val ox = (x0 + x1) / 2f
        val oy = (y0 + y1) / 2f
        return centered.map { Vec2((it.x - ox) * s, (it.y - oy) * s) }
    }

    private fun resample(pts: List<Vec2>, count: Int): List<Vec2> {
        if (pts.isEmpty()) return emptyList()
        val closed = pts + pts.first()
        val arc = FloatArray(closed.size)
        for (i in 1 until closed.size) {
            arc[i] = arc[i - 1] + hypot(
                (closed[i].x - closed[i - 1].x).toDouble(),
                (closed[i].y - closed[i - 1].y).toDouble()
            ).toFloat()
        }
        val total = arc.last().coerceAtLeast(1e-4f)
        val out = ArrayList<Vec2>(count)
        for (i in 0 until count) {
            val target = (i.toFloat() / count) * total
            var j = 1
            while (j < arc.size - 1 && arc[j] < target) j++
            val denom = arc[j] - arc[j - 1]
            val t = if (denom > 1e-6f) (target - arc[j - 1]) / denom else 0f
            out += Vec2(
                closed[j - 1].x + t * (closed[j].x - closed[j - 1].x),
                closed[j - 1].y + t * (closed[j].y - closed[j - 1].y)
            )
        }
        return out
    }

    private fun generateOval(count: Int): List<Vec2> {
        return List(count) { i ->
            val t = (i.toFloat() / count) * 2f * PI.toFloat()
            Vec2(cos(t), 0.74f * sin(t))
        }
    }
}

private class MorphSpring(stiffness: Float = 200f, dampingRatio: Float = 0.6f) {
    private val k = stiffness
    private val c = dampingRatio * 2f * sqrt(stiffness)
    var pos = 0f
    var vel = 0f
    var target = 1f

    fun step(dtSec: Float) {
        val sub = dtSec / 10f
        repeat(10) {
            val accel = -k * (pos - target) - c * vel
            vel += accel * sub
            pos += vel * sub
        }
    }
}

/**
 * Material 3 Expressive Shape-Morphing Loading Indicator.
 * Morphs through 7 M3 shapes every 650ms with spring physics and dual rotation.
 */
@Composable
fun M3eLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    contained: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val isResumed = rememberLifecycleResumed()
    val springState = remember { MorphSpring() }
    var elapsedMs by remember { mutableFloatStateOf(0f) }
    var morphPos by remember { mutableFloatStateOf(0f) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }
    var morphTarget by remember { mutableStateOf(1) }
    var prevCycle by remember { mutableStateOf(0) }

    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs == 0L) lastNs = frameNs
                val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.08f)
                lastNs = frameNs
                if (dt > 0f) {
                    elapsedMs += dt * 1000f
                    val cycle = (elapsedMs / 650f).toInt()
                    if (cycle > prevCycle) {
                        morphTarget += cycle - prevCycle
                        springState.target = morphTarget.toFloat()
                        prevCycle = cycle
                    }
                    springState.step(dt)
                    val base = (morphTarget - 1).toFloat()
                    val perShape = springState.pos - base
                    val fraction = (elapsedMs % 650f) / 650f
                    rotationDeg = ((140f * base) + (50f * fraction) + (90f * perShape)) % 360f
                    morphPos = springState.pos
                }
            }
        }
    }

    val path = remember { Path() }
    Box(modifier = modifier.size(size)) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val cX = this.size.width / 2f
            val cY = this.size.height / 2f
            val radius = this.size.minDimension / 2f
            if (contained) {
                drawCircle(color = containerColor, radius = radius, center = Offset(cX, cY))
            }

            val shapes = M3eShapeBank.shapes
            val idx = floor(morphPos).toInt()
            val from = ((idx % M3eShapeBank.SHAPE_COUNT) + M3eShapeBank.SHAPE_COUNT) % M3eShapeBank.SHAPE_COUNT
            val to = (from + 1) % M3eShapeBank.SHAPE_COUNT
            val t = (morphPos - idx).coerceIn(0f, 1f)
            val a = shapes[from]
            val b = shapes[to]
            val shapeScale = radius * (if (contained) 0.68f else 0.80f)

            path.reset()
            for (i in a.indices) {
                val px = cX + (a[i].x + (b[i].x - a[i].x) * t) * shapeScale
                val py = cY + (a[i].y + (b[i].y - a[i].y) * t) * shapeScale
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()

            rotate(degrees = rotationDeg, pivot = Offset(cX, cY)) {
                drawPath(path = path, color = color)
            }
        }
    }
}

private fun cubicBezierEasing(x1: Float, y1: Float, x2: Float, y2: Float): (Float) -> Float {
    val ax = 3f * x1 - 3f * x2 + 1f
    val bx = 3f * x2 - 6f * x1
    val cx = 3f * x1
    val ay = 3f * y1 - 3f * y2 + 1f
    val by = 3f * y2 - 6f * y1
    val cy = 3f * y1
    return { x ->
        when {
            x <= 0f -> 0f
            x >= 1f -> 1f
            else -> {
                var lo = 0f
                var hi = 1f
                var t = x
                repeat(16) {
                    val v = ((ax * t + bx) * t + cx) * t
                    if (kotlin.math.abs(v - x) < 1e-4f) return@repeat
                    if (v < x) lo = t else hi = t
                    t = (lo + hi) * 0.5f
                }
                ((ay * t + by) * t + cy) * t
            }
        }
    }
}

private fun segEase(t: Float, from: Float, to: Float, ease: (Float) -> Float): Float {
    return ease(((t - from) / (to - from)).coerceIn(0f, 1f))
}

/**
 * Material 3 Expressive Wavy Linear Progress Indicator (determinate or indeterminate).
 * Renders an animated sine-wave active segment, 4.dp gap, flat track, and determinate end stop dot.
 */
@Composable
fun M3eWavyLinearProgressIndicator(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    trackThickness: Dp = 4.dp,
    wavelength: Dp = 36.dp,
    amplitude: Dp = 2.5.dp
) {
    val isResumed = rememberLifecycleResumed()
    var animMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        var startNs = 0L
        while (true) {
            withFrameNanos { ns ->
                if (startNs == 0L) startNs = ns
                animMs = (ns - startNs) / 1_000_000L
            }
        }
    }

    val l1Head = remember { cubicBezierEasing(0.2f, 0f, 0.8f, 1f) }
    val l1Tail = remember { cubicBezierEasing(0.4f, 0f, 1f, 1f) }
    val l2Head = remember { cubicBezierEasing(0f, 0f, 0.65f, 1f) }
    val l2Tail = remember { cubicBezierEasing(0.1f, 0f, 0.45f, 1f) }
    val activePath1 = remember { Path() }
    val activePath2 = remember { Path() }
    val trackPath = remember { Path() }

    val totalHeight = trackThickness + amplitude * 2 + 2.dp

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(totalHeight)
    ) {
        val strokePx = trackThickness.toPx()
        val ampBase = amplitude.toPx()
        val wlPx = wavelength.toPx().coerceAtLeast(8f)
        val midY = size.height / 2f
        val inset = strokePx / 2f
        val spanW = (size.width - strokePx).coerceAtLeast(1f)
        val gapPx = 4.dp.toPx() + strokePx
        val phase = -((animMs / 1000f) * 38.dp.toPx() * 2f * PI.toFloat()) / wlPx
        val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun appendWave(path: Path, x0: Float, x1: Float, amp: Float) {
            if (x1 - x0 <= 0.5f) return
            val step = if (amp > 0f) 2.5f else max(4f, x1 - x0)
            var x = x0
            var first = true
            while (true) {
                val xx = min(x, x1)
                val y = if (amp > 0f) midY + amp * sin((2f * PI.toFloat() * xx) / wlPx + phase) else midY
                if (first) {
                    path.moveTo(xx, y)
                    first = false
                } else {
                    path.lineTo(xx, y)
                }
                if (xx >= x1) break
                x += step
            }
        }

        activePath1.reset()
        activePath2.reset()
        trackPath.reset()

        if (progress != null) {
            val v = progress.coerceIn(0f, 1f)
            val effectiveAmp = if (v < 0.08f || v > 0.95f) 0f else ampBase
            val endX = inset + spanW * v
            appendWave(activePath1, inset, endX, effectiveAmp)

            val trackStart = if (v <= 0f) inset else min(inset + spanW - strokePx, endX + gapPx)
            if (inset + spanW - trackStart > 0.5f) {
                appendWave(trackPath, trackStart, inset + spanW, 0f)
            }

            drawPath(path = trackPath, color = trackColor, style = strokeStyle)
            if (!activePath1.isEmpty) {
                drawPath(path = activePath1, color = color, style = strokeStyle)
            }
            // M3 Determinate Stop Indicator Dot
            drawCircle(
                color = color,
                radius = strokePx / 2f,
                center = Offset(size.width - inset, midY)
            )
        } else {
            val cycleMs = (animMs % 1800L).toFloat()
            val h1 = segEase(cycleMs, 0f, 750f, l1Head)
            val t1 = segEase(cycleMs, 333f, 1183f, l1Tail)
            val h2 = segEase(cycleMs, 1000f, 1567f, l2Head)
            val t2 = segEase(cycleMs, 1267f, 1800f, l2Tail)

            val s1Start = inset + spanW * t1
            val s1End = inset + spanW * h1
            val s2Start = inset + spanW * t2
            val s2End = inset + spanW * h2

            appendWave(activePath1, s1Start, s1End, ampBase)
            appendWave(activePath2, s2Start, s2End, ampBase)

            val segments = listOf(s1Start to s1End, s2Start to s2End)
                .filter { it.second - it.first > 0.5f }
                .sortedBy { it.first }
            var cursor = inset
            for ((segStart, segEnd) in segments) {
                val to = segStart - gapPx
                if (to - cursor > 0.5f) {
                    appendWave(trackPath, cursor, to, 0f)
                }
                cursor = max(cursor, segEnd + gapPx)
            }
            if (inset + spanW - cursor > 0.5f) {
                appendWave(trackPath, cursor, inset + spanW, 0f)
            }

            if (!trackPath.isEmpty) drawPath(path = trackPath, color = trackColor, style = strokeStyle)
            if (!activePath1.isEmpty) drawPath(path = activePath1, color = color, style = strokeStyle)
            if (!activePath2.isEmpty) drawPath(path = activePath2, color = color, style = strokeStyle)
        }
    }
}

/**
 * Material 3 Expressive Wavy Circular Progress Indicator.
 */
@Composable
fun M3eWavyCircularProgressIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    progress: Float? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    trackThickness: Dp = 3.5.dp,
    amplitude: Dp = 1.5.dp
) {
    val isResumed = rememberLifecycleResumed()
    var animMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isResumed) {
        if (!isResumed) return@LaunchedEffect
        var startNs = 0L
        while (true) {
            withFrameNanos { ns ->
                if (startNs == 0L) startNs = ns
                animMs = (ns - startNs) / 1_000_000L
            }
        }
    }

    val circEase = remember { cubicBezierEasing(0.4f, 0f, 0.2f, 1f) }
    val activePath = remember { Path() }
    val trackPath = remember { Path() }

    Canvas(modifier = modifier.size(size)) {
        val strokePx = trackThickness.toPx()
        val amp = amplitude.toPx()
        val r = (this.size.minDimension / 2f - strokePx / 2f - amp).coerceAtLeast(2f)
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val k = max(4, ((2f * PI.toFloat() * r) / 18.dp.toPx()).roundToInt()).toFloat()
        val gapDeg = ((4.dp.toPx() + strokePx) / (2f * PI.toFloat() * r)) * 360f
        val phase = -((animMs / 1000f) * 2f * PI.toFloat())
        val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)

        fun buildArc(path: Path, a0: Float, a1: Float, ampVal: Float) {
            path.reset()
            if (a1 - a0 <= 0.1f) return
            val step = if (ampVal > 0f) 2.5f else 6f
            var deg = a0
            var first = true
            while (true) {
                val aa = min(deg, a1)
                val rad = (aa * PI.toFloat()) / 180f
                val rr = if (ampVal > 0f) r + ampVal * sin(k * rad + phase) else r
                val px = cx + rr * cos(rad)
                val py = cy + rr * sin(rad)
                if (first) {
                    path.moveTo(px, py)
                    first = false
                } else {
                    path.lineTo(px, py)
                }
                if (aa >= a1) break
                deg += step
            }
        }

        if (progress != null) {
            val v = progress.coerceIn(0f, 1f)
            val sweep = 360f * v
            val useAmp = if (v < 0.05f || v > 0.95f) 0f else amp
            buildArc(activePath, -90f, -90f + sweep, useAmp)
            val trackFrom = -90f + sweep + (if (v > 0f) gapDeg else 0f)
            val trackTo = 270f - (if (v < 1f) gapDeg else 0f)
            if (v < 1f && trackTo > trackFrom) {
                buildArc(trackPath, trackFrom, trackTo, 0f)
                drawPath(path = trackPath, color = trackColor, style = strokeStyle)
            }
            if (!activePath.isEmpty) drawPath(path = activePath, color = color, style = strokeStyle)
        } else {
            val rotMs = 1332L
            val rotsPerCycle = 5
            val baseRot = 286f
            val jumpRot = 290f
            val rotOffset = (baseRot + jumpRot) % 360f
            val cycleMs = rotMs * rotsPerCycle
            val inCycle = (animMs % cycleMs).toFloat()
            val rotIndex = (inCycle / rotMs).toInt()
            val inRot = inCycle % rotMs
            val baseAngle = (baseRot * inCycle) / cycleMs * rotsPerCycle
            val head = segEase(inRot, 0f, 666f, circEase) * jumpRot
            val tail = segEase(inRot, 666f, 1332f, circEase) * jumpRot
            val offset = (rotIndex * rotOffset) % 360f
            val startAngle = tail + offset + baseAngle - 90f
            val sweep = max(8f, head - tail)

            buildArc(activePath, startAngle, startAngle + sweep, amp)
            val trackFrom = startAngle + sweep + gapDeg
            val trackTo = startAngle + 360f - gapDeg
            if (trackTo - trackFrom > 2f) {
                buildArc(trackPath, trackFrom, trackTo, 0f)
                drawPath(path = trackPath, color = trackColor, style = strokeStyle)
            }
            if (!activePath.isEmpty) drawPath(path = activePath, color = color, style = strokeStyle)
        }
    }
}
