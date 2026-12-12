package com.example.ziya

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * Shared motion primitives for the child-facing screens.
 *
 * Every effect is one of two kinds:
 *  - one-shot ([kidEntrance], [kidPop], [kidShake], [KidSparkBurst]): finite, converges to a resting pose;
 *  - ambient ([kidBreathe], [kidFloat], [kidHalo], [KidAmbientLeaves]): never reaches Compose idleness.
 *
 * Ambient loops keep the frame clock busy forever, so instrumentation tests that call
 * `waitForIdle()` must switch them off through [KidMotion.ambientEnabled].
 */
internal object KidMotion {
    /** Ambient loops never idle; instrumentation tests set this to false in @Before. */
    var ambientEnabled: Boolean = true
}

/** True when ambient loops may run on this composition. */
internal val LocalKidAmbient = compositionLocalOf { KidMotion.ambientEnabled }

/** True when the child (or the system) asked for less movement. */
internal val LocalKidReduced = compositionLocalOf { false }

private fun fract(value: Float): Float = value - floor(value)

private fun easeOutBack(progress: Float): Float {
    val shifted = progress - 1f
    return 1f + 2.70158f * shifted.pow(3) + 1.70158f * shifted.pow(2)
}

/** Rise, fade and grow in on first composition. Stagger with [index] so a list cascades. */
@Composable
internal fun Modifier.kidEntrance(
    index: Int = 0,
    staggerMillis: Int = 70,
    durationMillis: Int = 460,
    rise: Dp = 20.dp,
    scaleFrom: Float = 0.9f,
): Modifier {
    if (LocalKidReduced.current) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (index > 0) delay(index * staggerMillis.toLong())
        progress.animateTo(1f, tween(durationMillis, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        val value = progress.value
        alpha = value
        val size = scaleFrom + (1f - scaleFrom) * value
        scaleX = size
        scaleY = size
        translationY = rise.toPx() * (1f - value)
    }
}

/** Elastic overshoot when [trigger] becomes non-zero: a correct answer, a collected card. */
@Composable
internal fun Modifier.kidPop(
    trigger: Int,
    from: Float = 0.7f,
    durationMillis: Int = 520,
): Modifier {
    if (LocalKidReduced.current) return this
    val progress = remember { Animatable(1f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
    }
    return this.graphicsLayer {
        val value = progress.value
        if (value >= 1f) return@graphicsLayer
        val size = from + (1f - from) * easeOutBack(value)
        scaleX = size
        scaleY = size
    }
}

/** Damped sideways wobble when [trigger] becomes non-zero: a hint, never a punishment. */
@Composable
internal fun Modifier.kidShake(
    trigger: Int,
    amplitude: Dp = 12.dp,
    durationMillis: Int = 460,
): Modifier {
    if (LocalKidReduced.current) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger == 0) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
    }
    val travel = with(LocalDensity.current) { amplitude.toPx() }
    return this.graphicsLayer {
        val value = progress.value
        if (value <= 0f || value >= 1f) return@graphicsLayer
        translationX = travel * sin(value * 4f * PI.toFloat()) * (1f - value)
    }
}

/** Ambient breathing scale for the one thing the child should look at. */
@Composable
internal fun Modifier.kidBreathe(
    enabled: Boolean = true,
    peak: Float = 1.05f,
    periodMillis: Int = 1500,
): Modifier {
    if (!enabled || !LocalKidAmbient.current || LocalKidReduced.current) return this
    val transition = rememberInfiniteTransition(label = "kid-breathe")
    val size by transition.animateFloat(
        initialValue = 1f,
        targetValue = peak,
        animationSpec = infiniteRepeatable(tween(periodMillis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "kid-breathe-scale",
    )
    return this.graphicsLayer { scaleX = size; scaleY = size }
}

/** Ambient bobbing, so a hero character never sits dead on the page. */
@Composable
internal fun Modifier.kidFloat(
    enabled: Boolean = true,
    amplitude: Dp = 6.dp,
    periodMillis: Int = 2400,
): Modifier {
    if (!enabled || !LocalKidAmbient.current || LocalKidReduced.current) return this
    val travel = with(LocalDensity.current) { amplitude.toPx() }
    val transition = rememberInfiniteTransition(label = "kid-float")
    val offset by transition.animateFloat(
        initialValue = -travel,
        targetValue = travel,
        animationSpec = infiniteRepeatable(tween(periodMillis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "kid-float-offset",
    )
    return this.graphicsLayer { translationY = offset }
}

/** Ambient soft halo behind the hero of a page. */
@Composable
internal fun Modifier.kidHalo(
    color: Color,
    enabled: Boolean = true,
    spread: Dp = 28.dp,
    periodMillis: Int = 1800,
): Modifier {
    if (!enabled || !LocalKidAmbient.current || LocalKidReduced.current) return this
    val extra = with(LocalDensity.current) { spread.toPx() }
    val transition = rememberInfiniteTransition(label = "kid-halo")
    val glow by transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(tween(periodMillis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "kid-halo-alpha",
    )
    return this.drawBehind {
        val radius = size.minDimension / 2f + extra
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = glow), Color.Transparent),
                center = center,
                radius = radius,
            ),
            radius = radius,
        )
    }
}

/** Squash while pressed. Pair with a clickable that uses the same interaction source. */
@Composable
internal fun Modifier.kidSquish(pressed: Boolean, pressedScale: Float = 0.94f): Modifier {
    val size by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 900f),
        label = "kid-squish",
    )
    return this.graphicsLayer { scaleX = size; scaleY = size }
}

/** Clickable plus press squash, with the default ripple kept. */
@Composable
internal fun Modifier.kidTappable(
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    role: Role? = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    return this
        .kidSquish(pressed, pressedScale)
        .clickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = enabled,
            role = role,
            onClick = onClick,
        )
}

/** One-shot 0..1 progress for a burst, replayed whenever [active] turns on. */
@Composable
internal fun rememberBurstProgress(active: Boolean, durationMillis: Int = 700): Float {
    val progress = remember { Animatable(if (active) 1f else 0f) }
    LaunchedEffect(active) {
        if (active) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis, easing = LinearEasing))
        } else {
            progress.snapTo(0f)
        }
    }
    return progress.value
}

/** One-shot sparkle burst, drawn behind or over the thing that was just earned. */
@Composable
internal fun KidSparkBurst(
    progress: Float,
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(KidGold, KidGreen, KidGoldDark),
    count: Int = 12,
) {
    val sparks = remember(count, colors) {
        List(count) { index ->
            RewardSpark(
                angle = -180f + 360f * (index + 0.5f) / count,
                reach = 0.72f + 0.28f * fract((index + 1) * 0.6180339f * 3.7f),
                size = 4f + 4f * fract((index + 1) * 0.6180339f * 9.1f),
                tint = index % colors.size,
            )
        }
    }
    val star = remember {
        Path().apply {
            repeat(10) { point ->
                val angle = (point * 36 - 90) * PI / 180
                val radius = if (point % 2 == 0) 1f else 0.43f
                val x = cos(angle).toFloat() * radius
                val y = sin(angle).toFloat() * radius
                if (point == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }
    Canvas(modifier.clearAndSetSemantics { }) {
        if (progress <= 0f || progress >= 1f) return@Canvas
        val travel = (progress / 0.7f).coerceIn(0f, 1f)
        val ease = 1f - (1f - travel).pow(3)
        val fade = (1f - (progress - 0.6f) / 0.4f).coerceIn(0f, 1f)
        sparks.forEachIndexed { index, spark ->
            val radians = spark.angle * PI / 180
            val distance = (0.35f + 0.65f * ease) * spark.reach
            val x = center.x + cos(radians).toFloat() * size.width * 0.5f * distance
            val y = center.y + sin(radians).toFloat() * size.height * 0.5f * distance
            val radius = spark.size.dp.toPx() * (1f - 0.3f * progress)
            translate(x, y) {
                rotate(spark.angle + index * 23f + 90f * ease, Offset.Zero) {
                    scale(radius, radius, Offset.Zero) {
                        drawPath(star, colors[spark.tint].copy(alpha = fade))
                    }
                }
            }
        }
    }
}

private data class RewardSpark(val angle: Float, val reach: Float, val size: Float, val tint: Int)

private class AmbientLeaf(
    val x: Float,
    val speed: Float,
    val sway: Float,
    val size: Float,
    val phase: Float,
    val spin: Float,
    val tint: Int,
)

/** Ambient drifting leaves: the island is alive even before the child touches anything. */
@Composable
internal fun KidAmbientLeaves(
    modifier: Modifier = Modifier,
    count: Int = 9,
    colors: List<Color> = listOf(KidGreenLine, KidGoldSoft, KidGreenSoft),
) {
    if (!LocalKidAmbient.current || LocalKidReduced.current) return
    val leaves = remember(count, colors) {
        List(count) { index ->
            val seed = fract((index + 1) * 0.6180339f)
            AmbientLeaf(
                x = 0.06f + 0.88f * fract(seed * 7.13f),
                speed = 0.5f + 0.6f * fract(seed * 3.71f),
                sway = 0.02f + 0.05f * fract(seed * 5.33f),
                size = 10f + 10f * fract(seed * 9.17f),
                phase = fract(seed * 11.7f),
                spin = if (index % 2 == 0) 1f else -1f,
                tint = index % colors.size,
            )
        }
    }
    val leaf = remember {
        Path().apply {
            moveTo(-1f, 0f)
            cubicTo(-0.3f, -1f, 0.65f, -0.7f, 1f, 0f)
            cubicTo(0.3f, 1f, -0.65f, 0.7f, -1f, 0f)
            close()
        }
    }
    val transition = rememberInfiniteTransition(label = "kid-ambient")
    val time by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)),
        label = "kid-ambient-time",
    )
    // drawBehind adds no semantics node, so a screen's own testTag stays the merge anchor.
    Box(modifier.drawBehind {
        leaves.forEach { item ->
            val travel = fract(time * item.speed + item.phase)
            val y = size.height * (1.1f - 1.2f * travel)
            val sway = sin((travel * 3f + item.phase) * 2f * PI.toFloat()) * item.sway * size.width
            val x = size.width * item.x + sway
            val fade = when {
                travel < 0.12f -> travel / 0.12f
                travel > 0.85f -> (1f - travel) / 0.15f
                else -> 1f
            }
            val radius = item.size.dp.toPx()
            translate(x, y) {
                rotate(item.spin * travel * 360f + sway * 0.2f, Offset.Zero) {
                    scale(radius, radius, Offset.Zero) {
                        drawPath(leaf, colors[item.tint].copy(alpha = 0.6f * fade))
                    }
                }
            }
        }
    })
}
