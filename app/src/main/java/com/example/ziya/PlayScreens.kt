package com.example.ziya

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private val PlayCream = Color(0xFFFAFBF5)
private val PlayPaper = Color(0xFFFFFDF6)
private val PlayGreen = Color(0xFF34765A)
private val PlayGreenDark = Color(0xFF173F31)
private val PlayGreenSoft = Color(0xFFEDF5E9)
private val PlayGreenLine = Color(0xFFD9E4D5)
private val PlayPeach = Color(0xFFFFE6D4)
private val PlayGold = Color(0xFFEFBD55)
private val PlayGoldDark = Color(0xFFC99B3A)
private val PlayGoldSoft = Color(0xFFFFF3CF)
private val PlayInk = Color(0xFF29483A)
private val PlayMuted = Color(0xFF526D5E)
private val PlayWrong = Color(0xFF8A6A38)
private val PlayWrongSoft = Color(0xFFF8F1DF)
private val PlayDisabled = Color(0xFFE9EEE8)
private val PlayDisabledText = Color(0xFF96A397)

private fun easeOutBack(progress: Float): Float {
    val shifted = progress - 1f
    return 1f + 2.70158f * shifted.pow(3) + 1.70158f * shifted.pow(2)
}

private val PlayCardShape = RoundedCornerShape(24.dp)
private val PlayPanelShape = RoundedCornerShape(16.dp)
private val PlaySmallShape = RoundedCornerShape(13.dp)
private val HanziFont = FontFamily.Serif

// 题目状态与流程由外壳管理。
@Composable
fun ChoiceScreen(
    question: Question,
    selected: String?,
    wrong: Set<String>,
    solved: Boolean,
    hint: Boolean,
    onSelect: (String) -> Unit,
    onCheck: () -> Unit,
    onHint: () -> Unit,
    onSpeak: (String) -> Unit,
) {
    val answer = question.answer
    val isWord = question.kind == "word"
    val fullWord = question.word
        ?.takeIf { it.isNotBlank() }
        ?: answer.words.firstOrNull { it.isNotBlank() }
        ?: answer.char
    val maskedWord = visibleMaskedWord(question.prompt, fullWord, answer.char)
    val spokenText = if (isWord) fullWord else answer.char
    val wrongPicked = selected != null && selected in wrong
    val canConfirm = !solved && selected != null && !wrongPicked

    val title = if (isWord) "把汉字送回词语里" else "听一听，选汉字"
    val subtitle = if (isWord) {
        "补上空格"
    } else {
        "点喇叭，选汉字"
    }

    PlayPage(tag = "choice-screen") {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PlayCardShape)
                .background(PlayPaper)
                .border(1.dp, PlayGreenLine, PlayCardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = title,
                    color = PlayGreenDark,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("choice-title"),
                )
                Text(
                    text = subtitle,
                    color = PlayMuted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            // 小兔出题区：听音题不主动露出拼音，词语题只显示挖空后的题面。
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.reading_bunny),
                    contentDescription = "小兔陪你认字",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(62.dp),
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(PlayGreenSoft)
                        .padding(horizontal = 11.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isWord) "小兔出题 · 补词语" else "小兔出题 · 听音找字",
                            color = PlayMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!isWord) Text(
                            text = "听一听，找一找",
                            color = PlayInk,
                            fontFamily = if (isWord) HanziFont else FontFamily.Default,
                            fontSize = if (isWord) 27.sp else 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 34.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        if (isWord && !solved) {
                            Text(
                                text = "补上缺少的汉字",
                                color = PlayMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                        // 拼音只在主动求助或答对后出现，避免未作答时泄露答案。
                        if (solved || hint) {
                            Text(
                                text = "读音 ${answer.pinyin}",
                                color = PlayGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(PlayGreen)
                            .clickable(
                                role = Role.Button,
                                onClick = { onSpeak(spokenText) },
                            )
                            .semantics { contentDescription = "听题目读音" }
                            .testTag("choice-audio"),
                        contentAlignment = Alignment.Center,
                    ) {
                        ZiyaIcon(ZiyaGlyph.Speaker, modifier = Modifier.size(44.dp), tint = Color.White)
                    }
                }
            }

            if (isWord) {
                Column(
                    modifier = Modifier.fillMaxWidth().testTag("choice-word-grid"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (if (solved) fullWord else maskedWord).toList().chunked(4).forEach { characters ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            characters.forEach { character ->
                                Box(
                                    modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                                        .background(PlayGreenSoft, PlaySmallShape)
                                        .border(2.dp, PlayGreenLine, PlaySmallShape).padding(6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(character.toString(), color = PlayInk, fontFamily = HanziFont,
                                        fontSize = 36.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // 选项最多三个一行；两个选项时等分，三个选项时保持 360dp 下的大字触控区。
            val optionColumns = question.options.size.coerceIn(1, 3)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "选择一个汉字" }
                    .testTag("choice-options"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                question.options.chunked(optionColumns).forEach { rowOptions ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowOptions.forEach { option ->
                            ChoiceOption(
                                option = option,
                                number = question.options.indexOf(option) + 1,
                                selected = selected == option.char,
                                wrong = option.char in wrong,
                                correct = solved && selected == option.char,
                                locked = solved,
                                onSelect = onSelect,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(optionColumns - rowOptions.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            ChoiceFeedback(
                solved = solved,
                wrongPicked = wrongPicked,
                selected = selected,
                answer = answer,
                isWord = isWord,
                fullWord = fullWord,
            )

            TextButton(
                onClick = onHint,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("choice-hint")
                    .semantics {
                        contentDescription = if (hint) "收起提示" else "帮帮我，显示提示"
                    },
                shape = RoundedCornerShape(12.dp),
            ) {
                ZiyaIcon(ZiyaGlyph.Help, modifier = Modifier.size(28.dp), tint = PlayGreen)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hint) "收起提示" else "帮帮我",
                    color = PlayGreen,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (hint) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(PlayPanelShape)
                        .background(PlayGreenSoft)
                        .padding(12.dp)
                        .testTag("choice-hint-panel"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "给你一点小提示",
                        color = PlayGreen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    HintRow(label = "读音", value = answer.pinyin)
                    HintRow(label = "字义", value = answer.meaning)
                }
            }

            Button(
                onClick = onCheck,
                enabled = canConfirm,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("choice-confirm"),
                shape = PlayPanelShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PlayGreen,
                    contentColor = Color.White,
                    disabledContainerColor = PlayDisabled,
                    disabledContentColor = PlayDisabledText,
                ),
            ) {
                Text(
                    text = when {
                        solved -> "答对啦"
                        wrongPicked -> "换一个答案再确认"
                        selected == null -> "确认答案"
                        else -> "选好啦，确认"
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            if (solved) {
                Text(
                    text = "答对啦，继续下一步",
                    color = PlayGreen,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ChoiceOption(
    option: Entry,
    number: Int,
    selected: Boolean,
    wrong: Boolean,
    correct: Boolean,
    locked: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = !wrong && !locked
    val background = when {
        wrong -> PlayGoldSoft
        correct -> Color(0xFFE1F1DF)
        selected -> Color(0xFFE5F0E4)
        else -> Color(0xFFF4F3E8)
    }
    val borderColor = when {
        wrong -> Color(0xFFEADBB7)
        correct -> Color(0xFF8CC49B)
        selected -> Color(0xFF6FA37C)
        else -> Color(0xFFDDE3CF)
    }
    val charColor = when {
        wrong -> PlayWrong
        correct -> Color(0xFF2F714E)
        selected -> Color(0xFF2F714E)
        else -> Color(0xFF35513E)
    }
    val mark = when {
        wrong -> "↻"
        correct -> "✓"
        selected -> "●"
        else -> null
    }
    val markColor = when {
        wrong -> PlayGoldDark
        correct -> PlayGreen
        else -> PlayGreen
    }
    val state = when {
        wrong -> "已尝试，不能选择"
        correct -> "答对了"
        selected -> "已选择"
        locked -> "本题已答对"
        else -> "待选择"
    }

    Box(
        modifier = modifier
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(background)
            .border(2.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, role = Role.Button) { onSelect(option.char) }
            .semantics(mergeDescendants = true) {
                contentDescription = "选择汉字 ${option.char}"
                stateDescription = state
                this.selected = selected
                if (!enabled) disabled()
            }
            .testTag("choice-option-${option.char}")
            .padding(9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = number.toString().padStart(2, '0'),
            color = PlayMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Text(
            text = option.char,
            color = charColor,
            fontFamily = HanziFont,
            fontSize = 52.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 58.sp,
            textAlign = TextAlign.Center,
        )
        if (mark != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(23.dp)
                    .clip(CircleShape)
                    .background(markColor),
                contentAlignment = Alignment.Center,
            ) {
                if (correct || wrong) {
                    ZiyaIcon(if (correct) ZiyaGlyph.Check else ZiyaGlyph.Replay,
                        modifier = Modifier.size(18.dp), tint = Color.White)
                } else {
                    Text(text = mark, color = Color.White, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun ChoiceFeedback(
    solved: Boolean,
    wrongPicked: Boolean,
    selected: String?,
    answer: Entry,
    isWord: Boolean,
    fullWord: String,
) {
    val background = when {
        solved -> Color(0xFFE9F3E5)
        wrongPicked -> PlayWrongSoft
        else -> Color(0xFFF2F4EC)
    }
    val textColor = when {
        solved -> Color(0xFF34734D)
        wrongPicked -> PlayWrong
        else -> Color(0xFF63796A)
    }
    val message = when {
        solved -> "找对啦！"
        wrongPicked -> "没关系，再听听看"
        selected != null -> "选好啦，点下面确认。"
        else -> "点一个汉字，再确认答案。"
    }
    val reinforcement = if (isWord) fullWord else answer.words.firstOrNull() ?: answer.char

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PlaySmallShape)
            .background(background)
            .padding(horizontal = 11.dp, vertical = 9.dp)
            .testTag("choice-feedback")
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (solved || wrongPicked) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (solved) Color(0xFF4A9260) else PlayGoldDark),
                    contentAlignment = Alignment.Center,
                ) {
                    ZiyaIcon(if (solved) ZiyaGlyph.Check else ZiyaGlyph.Replay,
                        modifier = Modifier.size(18.dp), tint = Color.White)
                }
            }
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                color = textColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 19.sp,
            )
            if (solved) {
                Text(
                    text = "★",
                    color = PlayGoldDark,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        if (solved) {
            Text(
                text = "读音 ${answer.pinyin} · $reinforcement",
                color = Color(0xFF34734D),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 19.sp,
            )
        }
    }
}

@Composable
private fun HintRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = PlayMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            color = PlayInk,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }
}

// 重复学习不重复发星，是否为新朋友由外壳传入。
@Composable
fun CharacterReward(
    entry: Entry,
    newFriend: Boolean,
    onContinue: () -> Unit,
    onHome: () -> Unit,
    reduceMotion: Boolean = false,
) {
    val systemReduced = systemAnimationsDisabled(LocalContext.current)
    val reduced = reduceMotion || systemReduced
    // One clock per character/entry. Recomposition and preference changes never replay it.
    val progress = remember(entry.char) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(entry.char, reduced) {
        if (reduced) progress.snapTo(1f)
        else if (progress.value < 1f) progress.animateTo(1f, tween(900, easing = LinearEasing))
    }
    val phase = if (reduced) 1f else progress.value
    CompositionLocalProvider(LocalKidReduced provides reduced) {
        PlayPage(tag = "reward-screen") {
            Box(modifier = Modifier.fillMaxWidth()) {
                KidAmbientLeaves(modifier = Modifier.matchParentSize())
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(PlayCardShape)
                        .background(PlayPaper)
                        .border(1.dp, PlayGreenLine, PlayCardShape)
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(214.dp).testTag("reward-celebration"),
                        contentAlignment = Alignment.Center,
                    ) {
                        RewardBurst(phase = phase, reduced = reduced, modifier = Modifier.fillMaxSize())
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                        Image(
                            painter = painterResource(id = R.drawable.reading_bunny),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(64.dp).graphicsLayer {
                                // A single 12dp hop, landing at 360ms alongside the card.
                                val hop = (phase / 0.4f).coerceIn(0f, 1f)
                                translationY = -12.dp.toPx() * sin(hop * Math.PI).toFloat()
                                rotationZ = -4f * sin(hop * Math.PI).toFloat()
                            },
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 170.dp, height = 180.dp)
                                .graphicsLayer {
                                    val pop = (phase / 0.4f).coerceIn(0f, 1f)
                                    val scale = if (pop < 0.65f) {
                                        0.84f + 0.20f * (1f - (1f - pop / 0.65f) * (1f - pop / 0.65f))
                                    } else 1.04f - 0.04f * ((pop - 0.65f) / 0.35f)
                                    scaleX = scale
                                    scaleY = scale
                                    translationY = 14.dp.toPx() * (1f - pop) * (1f - pop)
                                }
                                .clip(RoundedCornerShape(22.dp))
                                .background(PlayGreenSoft)
                                .border(3.dp, Color.White, RoundedCornerShape(22.dp))
                                .semantics {
                                    contentDescription = "字卡 ${entry.char}，读音 ${entry.pinyin}"
                                }
                                .testTag("reward-card-${entry.char}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = entry.pinyin,
                                    color = PlayGreen,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = entry.char,
                                    color = PlayInk,
                                    fontFamily = HanziFont,
                                    fontSize = 88.sp,
                                    lineHeight = 96.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(PlayGreen),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "✓",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.clearAndSetSemantics { },
                                )
                            }
                        }
                        }
                    }

                    Text(
                        text = "“${entry.char}”学会啦！",
                        color = PlayGreenDark,
                        fontSize = 24.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.kidEntrance(index = 1).testTag("reward-title"),
                    )
                    Text(
                        text = if (newFriend) {
                            "你的汉字图鉴，又多了一位好朋友。"
                        } else {
                            "再练一次，记得更牢啦。"
                        },
                        color = PlayMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                    )

                    if (newFriend) {
                        ZiyaIcon(ZiyaGlyph.Leaf, contentDescription = "认识了新朋友",
                            modifier = Modifier.size(40.dp).testTag("reward-new-friend").graphicsLayer {
                                // Resolve the new-friend leaf over the final 270ms; never create an award here.
                                val settle = ((phase - 0.70f) / 0.30f).coerceIn(0f, 1f)
                                scaleX = 0.8f + 0.2f * settle
                                scaleY = scaleX
                                translationY = -5.dp.toPx() * (1f - settle)
                            }, tint = PlayGreen)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SummaryTile(
                            icon = "★",
                            value = if (newFriend) "+1" else "重温",
                            caption = if (newFriend) "星星奖励" else "老朋友更熟啦",
                            modifier = Modifier
                                .weight(1f)
                                .kidEntrance(index = 2)
                                .testTag("reward-star"),
                        )
                        SummaryTile(
                            icon = "▣",
                            value = "字卡",
                            caption = "收进汉字图鉴",
                            modifier = Modifier.weight(1f).kidEntrance(index = 3),
                        )
                    }

                    Text(
                        text = entry.words.joinToString(" · "),
                        color = Color(0xFF8A9974),
                        fontFamily = HanziFont,
                        fontSize = 20.sp,
                        lineHeight = 28.sp,
                        textAlign = TextAlign.Center,
                    )

                    Button(
                        onClick = onContinue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("reward-continue"),
                        shape = PlayPanelShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PlayGreen,
                            contentColor = Color.White,
                        ),
                    ) {
                        ZiyaIcon(ZiyaGlyph.ArrowForward, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "继续",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    TextButton(
                        onClick = onHome,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("reward-home"),
                    ) {
                        ZiyaIcon(ZiyaGlyph.ArrowBack, modifier = Modifier.size(32.dp), tint = PlayGreen)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "回到地图",
                            color = PlayGreen,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

// Fixed seeds and normalized paths are cached, not randomized or allocated each frame.
private data class RewardParticle(val angle: Float, val radius: Float, val leaf: Boolean)

@Composable
internal fun RewardBurst(phase: Float, reduced: Boolean, modifier: Modifier = Modifier) {
    val particles = remember {
        listOf(
            RewardParticle(-155f, 0.92f, false), RewardParticle(-122f, 1f, true),
            RewardParticle(-85f, 0.94f, false), RewardParticle(-48f, 1f, true),
            RewardParticle(-15f, 0.96f, false), RewardParticle(25f, 1f, true),
            RewardParticle(65f, 0.95f, false), RewardParticle(115f, 1f, true),
            RewardParticle(155f, 0.98f, false),
        )
    }
    val star = remember {
        Path().apply {
            repeat(10) { i ->
                val angle = (i * 36 - 90) * Math.PI / 180
                val radius = if (i % 2 == 0) 1f else 0.43f
                val x = cos(angle).toFloat() * radius
                val y = sin(angle).toFloat() * radius
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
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
    Canvas(modifier.clearAndSetSemantics { }) {
        if (reduced) return@Canvas
        val travel = (phase / 0.72f).coerceIn(0f, 1f)
        val ease = 1f - (1f - travel) * (1f - travel) * (1f - travel)
        val settle = ((phase - 0.55f) / 0.45f).coerceIn(0f, 1f)
        val appear = (phase / 0.08f).coerceIn(0f, 1f)
        particles.forEachIndexed { index, particle ->
            val radians = particle.angle * Math.PI / 180
            val distance = (0.6f + 0.4f * ease) * particle.radius
            val x = center.x + cos(radians).toFloat() * size.width * 0.46f * distance
            val y = center.y + sin(radians).toFloat() * size.height * 0.47f * distance + 4.dp.toPx() * settle
            val radius = (if (particle.leaf) 6.dp else 5.dp).toPx() * (1f - 0.2f * settle)
            translate(x, y) {
                rotate(particle.angle + index * 17f + 24f * ease, Offset.Zero) {
                    scale(radius, radius, Offset.Zero) {
                        drawPath(
                            if (particle.leaf) leaf else star,
                            (if (particle.leaf) PlayGreen else PlayGold).copy(alpha = appear * (1f - 0.35f * settle)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryTile(
    icon: String,
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(17.dp))
            .background(Color(0xFFFFFCF1))
            .border(1.dp, Color(0xFFEEE6CF), RoundedCornerShape(17.dp))
            .padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(
            text = icon,
            color = PlayGoldDark,
            fontSize = 19.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            text = value,
            color = Color(0xFF6A7952),
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = caption,
            color = Color(0xFF9C9C85),
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
        )
    }
}

// answers 中每字均已答对并记星；这里只展示，站点开箱前隐藏结算。
@Composable
fun TreasureScreen(
    practice: Boolean,
    opened: Boolean,
    newFlower: Boolean,
    missedCount: Int,
    onOpen: () -> Unit,
    onHome: () -> Unit,
    onRetry: () -> Unit,
    answers: List<Entry> = emptyList(),
    onSpeak: (String) -> Unit = {},
) {
    val showResults = practice || opened
    val showFlower = !practice && opened && newFlower
    val title = when {
        practice -> "老朋友，都记得呢！"
        !opened -> "真棒！宝箱在等你"
        newFlower -> "你的小花，开啦！"
        else -> "汉字朋友，都记住啦！"
    }
    val description = when {
        practice -> "记得更牢啦"
        !opened -> "点宝箱，看看吧"
        else -> "探险完成！"
    }

    PlayPage(tag = "treasure-screen") {
        Box(modifier = Modifier.fillMaxWidth()) {
            KidAmbientLeaves(modifier = Modifier.matchParentSize())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PlayCardShape)
                    .background(PlayPaper)
                    .border(1.dp, PlayGreenLine, PlayCardShape)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (practice) "✧ 今日重温 · 完成啦 ✧" else "✦ 挑战完成 ✦",
                    color = PlayGoldDark,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = title,
                    color = PlayGreenDark,
                    fontSize = 24.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("treasure-title"),
                )
                Text(
                    text = description,
                    color = PlayMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                )

                if (practice) {
                    Image(
                        painter = painterResource(id = R.drawable.reading_bunny),
                        contentDescription = "小芽为你庆祝",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(122.dp)
                            .testTag("practice-result-bunny"),
                    )
                    Text(
                        text = "今天又和汉字朋友见面啦",
                        color = PlayGreen,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .width(220.dp)
                            .height(210.dp)
                            .clip(RoundedCornerShape(28.dp))
                            .background(
                                Brush.linearGradient(
                                    if (opened) listOf(Color(0xFFF1F6E4), Color(0xFFF1F6E4))
                                    else listOf(Color(0xFFFFF2C6), PlayPeach),
                                ),
                            )
                            .border(
                                2.dp,
                                if (opened) Color(0xFFD2E0B7) else Color(0xFFE6C879),
                                RoundedCornerShape(28.dp),
                            )
                            .then(
                                if (opened) Modifier else Modifier.clickable(role = Role.Button, onClick = onOpen),
                            )
                            .semantics {
                                contentDescription = when {
                                    !opened -> "打开宝箱"
                                    showFlower -> "已经获得一朵小花"
                                    else -> "宝箱已打开"
                                }
                            }
                            .testTag(
                                when {
                                    !opened -> "treasure-open"
                                    showFlower -> "treasure-flower"
                                    else -> "treasure-opened"
                                },
                            )
                            .padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        KidSparkBurst(
                            progress = rememberBurstProgress(active = opened, durationMillis = 900),
                            modifier = Modifier.matchParentSize(),
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            ZiyaIcon(
                                icon = if (showFlower) ZiyaGlyph.Flower else ZiyaGlyph.Chest,
                                modifier = Modifier
                                    .size(140.dp)
                                    .kidPop(trigger = if (opened) 1 else 0),
                                tint = if (showFlower) PlayGreen else Color(0xFF92651D),
                            )
                            if (opened && !showFlower) {
                                ZiyaIcon(
                                    ZiyaGlyph.Check,
                                    modifier = Modifier.size(24.dp).kidPop(trigger = 1),
                                    tint = PlayGreen,
                                )
                            }
                            Text(
                                text = when {
                                    !opened -> "点我打开"
                                    showFlower -> "得到一朵小花"
                                    else -> "重温成功"
                                },
                                color = when {
                                    !opened -> Color(0xFFB3872E)
                                    showFlower -> PlayGoldDark
                                    else -> PlayGreen
                                },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ResultChip(
                        icon = "★",
                        text = if (showResults) "+${answers.size} 颗星星" else "星星奖励",
                        modifier = Modifier.weight(1f).kidEntrance(index = 0),
                    )
                    ResultChip(
                        icon = if (showFlower) "✿" else "✓",
                        text = when {
                            practice -> "重温完成"
                            !opened -> "一份小惊喜"
                            newFlower -> "新小花 +1"
                            else -> "重温成功"
                        },
                        modifier = Modifier
                            .weight(1f)
                            .kidEntrance(index = 1)
                            .testTag(if (showFlower) "treasure-new-flower" else "treasure-flower-state"),
                    )
                }

                if (showResults) {
                    Column(
                        modifier = Modifier.fillMaxWidth().testTag("treasure-answers"),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        answers.forEachIndexed { index, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(PlaySmallShape)
                                    .background(PlayGreenSoft)
                                    .kidEntrance(index = index + 2, staggerMillis = 60)
                                    .clickable(role = Role.Button) { onSpeak(entry.char) }
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "朗读汉字 ${entry.char}，读音 ${entry.pinyin}，答对，已获得一颗星星"
                                    }
                                    .testTag("treasure-answer-${entry.char}")
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = entry.char,
                                    color = PlayInk,
                                    fontFamily = HanziFont,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = entry.pinyin,
                                    modifier = Modifier.weight(1f),
                                    color = PlayGreen,
                                    fontSize = 14.sp,
                                )
                                ZiyaIcon(ZiyaGlyph.Check, modifier = Modifier.size(24.dp), tint = PlayGreen)
                                Text("+1 ★", color = PlayGreen, fontSize = 14.sp)
                                ZiyaIcon(ZiyaGlyph.Speaker, modifier = Modifier.size(28.dp), tint = PlayGreen)
                            }
                        }
                    }
                }

                if (showResults && missedCount > 0) {
                    TextButton(
                        onClick = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .background(PlayGreenSoft, PlaySmallShape)
                            .testTag("treasure-retry"),
                        shape = PlaySmallShape,
                    ) {
                        ZiyaIcon(ZiyaGlyph.Replay, modifier = Modifier.size(32.dp), tint = PlayGreen)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "再练一次（$missedCount）",
                            color = PlayGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Button(
                    onClick = onHome,
                    enabled = practice || opened,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("treasure-continue"),
                    shape = PlayPanelShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PlayGreen,
                        contentColor = Color.White,
                        disabledContainerColor = PlayDisabled,
                        disabledContentColor = PlayDisabledText,
                    ),
                ) {
                    ZiyaIcon(if (practice) ZiyaGlyph.ArrowBack else ZiyaGlyph.ArrowForward,
                        modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (practice) "回字卡" else "继续探险",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                if (!opened && !practice) {
                    Text(
                        text = "先打开宝箱，再继续吧",
                        color = PlayMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                    )
                    // 未开宝箱时也给一个温和的退出入口，外壳可据此弹出休息确认。
                    TextButton(
                        onClick = onHome,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("treasure-rest"),
                    ) {
                        ZiyaIcon(ZiyaGlyph.ArrowBack, modifier = Modifier.size(32.dp), tint = PlayGreen)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "先休息一下",
                            color = PlayGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultChip(
    icon: String,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(Color(0xFFFFFCF1))
            .border(1.dp, Color(0xFFEEE6CF), RoundedCornerShape(15.dp))
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = icon,
            color = PlayGoldDark,
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            color = Color(0xFF8B793F),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 18.sp,
        )
    }
}

// 仅 open && bloom 时显示小花。
@Composable
private fun ChestArt(
    open: Boolean,
    bloom: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalKidReduced.current
    val opening = remember { Animatable(if (open) 1f else 0f) }
    val bloomProgress = remember { Animatable(if (open && bloom) 1f else 0f) }
    LaunchedEffect(open, reduced) {
        val target = if (open) 1f else 0f
        if (reduced) opening.snapTo(target)
        else opening.animateTo(target, tween(620, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(open, bloom, reduced) {
        when {
            !open || !bloom -> bloomProgress.snapTo(0f)
            reduced -> bloomProgress.snapTo(1f)
            else -> {
                delay(380)
                bloomProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
            }
        }
    }
    Canvas(modifier = modifier.kidBreathe(enabled = !open, peak = 1.06f, periodMillis = 1100)) {
        val w = size.width
        val h = size.height
        val progress = opening.value.coerceIn(0f, 1f)
        val lidTop = h * (0.29f - 0.11f * progress)

        drawOval(
            color = Color(0x22000000),
            topLeft = Offset(w * 0.17f, h * 0.88f),
            size = Size(w * 0.66f, h * 0.08f),
        )

        drawRoundRect(
            color = PlayGold,
            topLeft = Offset(w * 0.17f, h * 0.43f),
            size = Size(w * 0.66f, h * 0.45f),
            cornerRadius = CornerRadius(w * 0.07f),
        )
        drawRoundRect(
            color = Color(0xFFFFF3CC),
            topLeft = Offset(w * 0.45f, h * 0.43f),
            size = Size(w * 0.10f, h * 0.45f),
            cornerRadius = CornerRadius(w * 0.02f),
        )

        if (progress > 0.15f) {
            // 开盖光束：先亮后散，颜色用 PlayGold。
            val beam = ((progress - 0.15f) / 0.85f).coerceIn(0f, 1f)
            val beamAlpha = (if (beam < 0.4f) beam / 0.4f else 1f - (beam - 0.4f) / 0.6f) * 0.6f
            val radius = w * (0.24f + 0.36f * beam)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(PlayGold.copy(alpha = beamAlpha), Color.Transparent),
                    center = Offset(w * 0.50f, h * 0.40f),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(w * 0.50f, h * 0.40f),
            )
        }

        if (progress > 0f) {
            drawOval(
                color = PlayGreenDark.copy(alpha = progress),
                topLeft = Offset(w * 0.25f, h * 0.36f),
                size = Size(w * 0.50f, h * 0.12f),
            )
        }

        rotate(
            degrees = -13f - 35f * easeOutBack(progress),
            pivot = Offset(w * 0.18f, h * 0.42f),
        ) {
            drawRoundRect(
                color = PlayGoldDark,
                topLeft = Offset(w * 0.13f, lidTop),
                size = Size(w * 0.74f, h * 0.20f),
                cornerRadius = CornerRadius(w * 0.07f),
            )
            drawRoundRect(
                color = Color(0xFFFFEBC0),
                topLeft = Offset(w * 0.45f, lidTop),
                size = Size(w * 0.10f, h * 0.20f),
                cornerRadius = CornerRadius(w * 0.02f),
            )
        }

        val bloomValue = bloomProgress.value
        if (bloom && bloomValue > 0f) {
            scale(easeOutBack(bloomValue.coerceIn(0f, 1f)), easeOutBack(bloomValue.coerceIn(0f, 1f)), Offset(w * 0.50f, h * 0.38f)) {
                val center = Offset(w * 0.50f, h * 0.17f)
                drawLine(
                    color = PlayGreen,
                    start = Offset(w * 0.50f, h * 0.38f),
                    end = Offset(w * 0.50f, h * 0.21f),
                    strokeWidth = w * 0.024f,
                    cap = StrokeCap.Round,
                )
                drawOval(
                    color = PlayGreen,
                    topLeft = Offset(w * 0.34f, h * 0.27f),
                    size = Size(w * 0.13f, h * 0.07f),
                )
                drawOval(
                    color = PlayGreen,
                    topLeft = Offset(w * 0.53f, h * 0.31f),
                    size = Size(w * 0.13f, h * 0.07f),
                )
                repeat(5) { index ->
                    val angle = Math.toRadians((index * 72 - 90).toDouble())
                    drawCircle(
                        color = PlayPeach,
                        radius = w * 0.055f,
                        center = Offset(
                            center.x + cos(angle).toFloat() * w * 0.078f,
                            center.y + sin(angle).toFloat() * w * 0.078f,
                        ),
                    )
                }
                drawCircle(color = PlayGold, radius = w * 0.052f, center = center)
            }
        } else if (open && !bloom) {
            // 重温站点：不开新花，用绿色对勾表达“都记住啦”。
            drawCircle(
                color = PlayGreen,
                radius = w * 0.078f,
                center = Offset(w * 0.73f, h * 0.23f),
            )
            drawLine(
                color = Color.White,
                start = Offset(w * 0.695f, h * 0.23f),
                end = Offset(w * 0.72f, h * 0.255f),
                strokeWidth = w * 0.018f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color.White,
                start = Offset(w * 0.72f, h * 0.255f),
                end = Offset(w * 0.762f, h * 0.205f),
                strokeWidth = w * 0.018f,
                cap = StrokeCap.Round,
            )
        }

        if (progress < 1f) {
            drawCircle(
                color = Color(0xFFFFF8E1).copy(alpha = 1f - progress),
                radius = w * 0.048f,
                center = Offset(w * 0.50f, h * 0.56f),
            )
            drawCircle(
                color = PlayGoldDark.copy(alpha = 1f - progress),
                radius = w * 0.019f,
                center = Offset(w * 0.50f, h * 0.56f),
            )
        }
    }
}


@Composable
private fun PlayPage(
    tag: String,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PlayCream)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 16.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = body,
        )
    }
}

private fun visibleMaskedWord(prompt: String, fullWord: String, answer: String): String {
    // 优先使用外壳传入的挖空题面；若题面意外包含答案字，则回退到本地安全挖空。
    val cleanPrompt = prompt.trim()
    val looksMasked = cleanPrompt.any { it == '□' || it == '＿' || it == '_' }
    if (cleanPrompt.isNotEmpty() && looksMasked && answer !in cleanPrompt) return cleanPrompt
    return maskWord(fullWord, answer)
}

private fun maskWord(fullWord: String, answer: String): String {
    if (fullWord.isBlank()) return "□"
    if (answer.isBlank()) return fullWord
    val masked = fullWord.replace(answer, "□")
    return if (masked == fullWord && fullWord == answer) "□" else masked
}
