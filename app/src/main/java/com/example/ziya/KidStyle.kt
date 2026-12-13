package com.example.ziya

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared child-facing design tokens. Every kid screen uses these so navigation, buttons,
 * hanzi size and voice affordances stay identical across the home, learn, practice,
 * completion and review pages.
 */
internal val KidCream = Color(0xFFFAFBF5)
internal val KidPaper = Color(0xFFFFFDF6)
internal val KidGreen = Color(0xFF34765A)
internal val KidGreenDark = Color(0xFF173F31)
internal val KidGreenSoft = Color(0xFFEDF5E9)
internal val KidGreenLine = Color(0xFFD9E4D5)
internal val KidGold = Color(0xFFEFBD55)
internal val KidGoldDark = Color(0xFFC99B3A)
internal val KidGoldSoft = Color(0xFFFFF3CF)
internal val KidInk = Color(0xFF29483A)
internal val KidMuted = Color(0xFF526D5E)
internal val KidDisabled = Color(0xFFE9EEE8)
internal val KidDisabledText = Color(0xFF96A397)
internal val KidSkyTop = Color(0xFFEAF6F1)
internal val KidSkyBottom = Color(0xFFFAFBF5)
internal val KidHill = Color(0xFFDCEBD6)
internal val KidCloud = Color(0xFFFFFFFF)

internal val KidCardShape = RoundedCornerShape(28.dp)
internal val KidButtonShape = RoundedCornerShape(28.dp)
internal val KidSmallShape = RoundedCornerShape(18.dp)
internal val KidHanziFont = FontFamily.Serif

/**
 * Sizing for one window. Phones keep the minimum sizes; tablets grow the character, the
 * buttons and the stage so the page still fills the screen instead of huddling in a corner.
 */
internal data class KidMetrics(
    val phonePortrait: Boolean,
    val hanzi: TextUnit,
    val optionHanzi: TextUnit,
    val stage: Dp,
    val buttonHeight: Dp,
    val buttonText: TextUnit,
    val speaker: Dp,
    val contentWidth: Dp,
    val gap: Dp,
)

internal fun kidMetrics(widthDp: Int, heightDp: Int): KidMetrics {
    // Use the available viewport: lesson bars leave less height in landscape.
    val tablet = widthDp >= 600 && heightDp >= 600
    val large = widthDp >= 840 && heightDp >= 700
    val phonePortrait = widthDp < 600 && widthDp < heightDp
    return KidMetrics(
        phonePortrait = phonePortrait,
        hanzi = when {
            large -> 220.sp
            tablet -> 190.sp
            else -> 150.sp
        },
        optionHanzi = when {
            large -> 96.sp
            tablet -> 84.sp
            else -> 64.sp
        },
        stage = when {
            phonePortrait -> 200.dp
            large -> 300.dp
            tablet -> 260.dp
            else -> 220.dp
        },
        buttonHeight = when {
            phonePortrait -> 72.dp
            large -> 120.dp
            tablet -> 108.dp
            else -> 88.dp
        },
        buttonText = when {
            phonePortrait -> 22.sp
            large -> 30.sp
            tablet -> 27.sp
            else -> 24.sp
        },
        speaker = when {
            phonePortrait -> 68.dp
            large -> 120.dp
            tablet -> 108.dp
            else -> 88.dp
        },
        contentWidth = when {
            widthDp >= 840 -> 720.dp
            widthDp >= 600 -> 600.dp
            else -> 520.dp
        },
        gap = when {
            phonePortrait -> 12.dp
            tablet -> 24.dp
            else -> 16.dp
        },
    )
}

/** A hanzi is always the visual hero: serif, bold, centred, never smaller than 40sp. */
@Composable
internal fun KidHanzi(
    char: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = KidInk,
) {
    Text(
        text = char,
        color = color,
        fontFamily = KidHanziFont,
        fontSize = size,
        lineHeight = size * 1.1f,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

/** Paper card with a soft outline; children read the shape, not the border. */
@Composable
internal fun KidCard(
    modifier: Modifier = Modifier,
    color: Color = KidPaper,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .kidEntrance()
            .fillMaxWidth()
            .kidShadow()
            .clip(KidCardShape)
            .background(color)
            .border(2.dp, KidGreenLine, KidCardShape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

/** Soft drop shadow that keeps a paper card floating above the sky. */
internal fun Modifier.kidShadow(elevation: Dp = 10.dp): Modifier =
    this.shadow(elevation, KidCardShape, clip = false, ambientColor = KidGreen.copy(alpha = 0.18f),
        spotColor = KidGreen.copy(alpha = 0.22f))

/**
 * Island backdrop: sky gradient, drifting clouds and two rolling hills at the bottom.
 * Draws behind whatever sits on top, and never affects the accessibility tree.
 */
@Composable
internal fun KidBackdrop(modifier: Modifier = Modifier) {
    val clouds = remember {
        listOf(
            Triple(0.14f, 0.12f, 1f),
            Triple(0.62f, 0.08f, 0.75f),
            Triple(0.86f, 0.2f, 0.9f),
        )
    }
    // drawBehind adds no semantics node, so the screen's own testTag stays the merge anchor.
    Box(modifier.drawBehind {
        drawRect(
            brush = Brush.verticalGradient(listOf(KidSkyTop, KidSkyBottom)),
            size = size,
        )
        clouds.forEach { (x, y, scale) ->
            val base = Offset(size.width * x, size.height * y)
            val puff = 26.dp.toPx() * scale
            drawCircle(KidCloud.copy(alpha = 0.85f), puff, base)
            drawCircle(KidCloud.copy(alpha = 0.85f), puff * 0.72f, base + Offset(puff * 0.95f, puff * 0.18f))
            drawCircle(KidCloud.copy(alpha = 0.85f), puff * 0.62f, base + Offset(-puff * 0.9f, puff * 0.24f))
        }
        drawOval(
            color = KidHill,
            topLeft = Offset(-size.width * 0.25f, size.height * 0.84f),
            size = Size(size.width * 1.1f, size.height * 0.4f),
        )
        drawOval(
            color = KidHill.copy(alpha = 0.7f),
            topLeft = Offset(size.width * 0.35f, size.height * 0.9f),
            size = Size(size.width * 0.95f, size.height * 0.35f),
        )
    })
}

/** Wide primary action or one of two side-by-side actions on a phone. */
@Composable
internal fun KidBigButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ZiyaGlyph? = null,
    gold: Boolean = false,
    tag: String? = null,
    height: Dp = 88.dp,
    textSize: TextUnit = 24.sp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val compact = height < 80.dp
    Box(
        modifier = modifier
            .then(if (enabled) Modifier.kidBreathe(peak = 1.03f, periodMillis = 1700) else Modifier)
            .kidSquish(pressed),
        contentAlignment = Alignment.Center,
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = height)
                .shadow(if (enabled) 8.dp else 0.dp, KidButtonShape, clip = false,
                    ambientColor = (if (gold) KidGoldDark else KidGreenDark).copy(alpha = 0.3f),
                    spotColor = (if (gold) KidGoldDark else KidGreenDark).copy(alpha = 0.38f))
                .then(if (tag != null) Modifier.testTag(tag) else Modifier),
            shape = KidButtonShape,
            contentPadding = if (compact) PaddingValues(8.dp) else ButtonDefaults.ContentPadding,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (gold) KidGold else KidGreen,
                contentColor = if (gold) KidGreenDark else Color.White,
                disabledContainerColor = KidDisabled,
                disabledContentColor = KidDisabledText,
            ),
        ) {
            if (icon != null) {
                ZiyaIcon(icon, modifier = Modifier.size(textSize.value.dp * 1.5f))
                Spacer(Modifier.width(if (compact) 6.dp else 12.dp))
            }
            Text(label, fontSize = textSize, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        }
    }
}

/** Replayable voice affordance. Tapping always repeats the same audio. */
@Composable
internal fun KidSpeakerButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    tag: String? = null,
    description: String = "再听一遍",
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(KidGreen)
            .kidHalo(color = KidGold)
            .kidTappable(onClick = onClick)
            .semantics { contentDescription = description }
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        ZiyaIcon(ZiyaGlyph.Speaker, modifier = Modifier.size(size * 0.55f), tint = Color.White)
    }
}

/** Circular icon button for navigation and parent controls: 72dp, never a bare small icon. */
@Composable
internal fun KidIconButton(
    icon: ZiyaGlyph,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = null,
    tint: Color = KidGreen,
) {
    Box(
        modifier = modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(KidPaper)
            .border(2.dp, KidGreenLine, CircleShape)
            .kidTappable(onClick = onClick)
            .semantics { contentDescription = description }
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        ZiyaIcon(icon, modifier = Modifier.size(38.dp), tint = tint)
    }
}

/** Fixed footer that holds the single big action of a lesson or review step. */
@Composable
internal fun KidFooter(content: @Composable () -> Unit) {
    Surface(color = KidCream) {
        Column(
            Modifier
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) { content() }
    }
}

/** Step dots replace step labels: a child follows position, not text. */
@Composable
internal fun KidProgressDots(total: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "第 ${current + 1} 步，共 $total 步"
        },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(total) { index ->
            val dotSize by animateDpAsState(
                targetValue = if (index == current) 22.dp else 16.dp,
                animationSpec = spring(dampingRatio = 0.5f, stiffness = 600f),
                label = "kid-dot-size",
            )
            val dotColor by animateColorAsState(
                targetValue = when {
                    index == current -> KidGreen
                    index < current -> KidGold
                    else -> KidGreenLine
                },
                animationSpec = tween(300),
                label = "kid-dot-color",
            )
            Box(
                Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
    }
}

/** Warm, never red: a wrong answer is a hint, not a failure. */
@Composable
internal fun KidHintBar(
    text: String,
    modifier: Modifier = Modifier,
    icon: ZiyaGlyph = ZiyaGlyph.Replay,
    tag: String? = null,
    textSize: TextUnit = 20.sp,
) {
    Row(
        modifier = modifier
            .kidEntrance()
            .fillMaxWidth()
            .clip(KidSmallShape)
            .background(KidGoldSoft)
            .border(2.dp, KidGold, KidSmallShape)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ZiyaIcon(icon, modifier = Modifier.size(32.dp), tint = KidGoldDark)
        Text(text, color = KidGoldDark, fontSize = textSize, lineHeight = textSize * 1.4f,
            fontWeight = FontWeight.Bold)
    }
}

/** Fixed-height stage used by the learn and practice pages for illustrations. */
@Composable
internal fun KidStage(
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(KidCardShape)
            .background(Color(0xFFFFF8ED)),
        contentAlignment = Alignment.Center,
    ) { content() }
}
