package com.example.ziya

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Spoken prompts that are not tied to a character. Each one has bundled audio. */
internal object KidPrompts {
    const val Picture = "看图，选汉字。"
    const val Retry = "没关系，再试一次。"
}

/**
 * Home: one big character to meet today, one big button to start, one big button to review.
 * Nothing here needs reading.
 */
@Composable
fun KidHomeScreen(
    entries: List<Entry>,
    progress: Progress,
    journey: Journey,
    onStart: () -> Unit,
    onReview: () -> Unit,
    onSpeak: (String) -> Unit,
) {
    val learned = entries.filter { it.char in progress.known && it.char in progress.traced }
    val next = journey.next
    val recorded = runCatching { LocalDate.parse(progress.date) }.getOrNull()
    val daily = if (recorded == LocalDate.now()) progress.dailyChars.size else 0
    val startLabel = when {
        journey.readyForReview -> "开始复习"
        journey.complete -> "再玩一次"
        next != null -> "开始学习"
        else -> "再玩一次"
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("kid-home"),
    ) {
        val reduced = systemAnimationsDisabled(LocalContext.current)
        CompositionLocalProvider(LocalKidReduced provides reduced) {
            KidBackdrop(modifier = Modifier.matchParentSize())
            // Wide windows (tablet, unfolded phone) put the character beside the buttons so both
            // stay on one screen; a tall phone stacks them. Either way nothing needs scrolling.
            val wide = maxWidth > maxHeight
            val m = kidMetrics(maxWidth.value.toInt(), maxHeight.value.toInt())
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(m.gap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.semantics(mergeDescendants = true) {
                            contentDescription = "今天认识了 ${daily.coerceAtMost(3)} 个字"
                        },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(3) { index ->
                            val lit = index < daily
                            ZiyaIcon(
                                ZiyaGlyph.Leaf,
                                modifier = Modifier
                                    .size(34.dp)
                                    .kidPop(trigger = if (lit) daily else 0)
                                    .kidBreathe(enabled = lit),
                                tint = if (lit) KidGreen else KidGreenLine,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    ZiyaIcon(ZiyaGlyph.Star, modifier = Modifier.size(34.dp), tint = KidGold)
                    Text(
                        text = "${progress.stars}",
                        color = KidGreenDark,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.semantics { contentDescription = "${progress.stars} 颗星星" },
                    )
                }

                val characterCard = @Composable {
                    KidCard(modifier = Modifier.kidEntrance().testTag("kid-home-card")) {
                        if (next != null) {
                            Text(next.pinyin, color = KidGreen, fontSize = m.buttonText,
                                fontWeight = FontWeight.Bold)
                            KidHanzi(next.char, m.hanzi,
                                modifier = Modifier.kidFloat().testTag("kid-home-char"))
                            Text(next.words.firstOrNull().orEmpty(), color = KidMuted,
                                fontSize = m.buttonText * 0.85f,
                                fontWeight = FontWeight.Bold)
                        } else {
                            ZiyaIcon(
                                if (journey.readyForReview) ZiyaGlyph.Chest else ZiyaGlyph.Flower,
                                modifier = Modifier.size(120.dp),
                                tint = KidGold,
                            )
                            Text(if (journey.readyForReview) "开宝箱" else "去花园", color = KidGreenDark,
                                fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        // The speaker only exists when there is a character to hear.
                        if (next != null) {
                            KidSpeakerButton(
                                onClick = { onSpeak(next.char) },
                                tag = "kid-home-speak",
                                description = "听今天的字",
                                size = m.speaker,
                            )
                        }
                    }
                }

                val actions = @Composable {
                    Column(
                        modifier = Modifier.fillMaxWidth().kidEntrance(index = 1),
                        verticalArrangement = Arrangement.spacedBy(m.gap),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        KidBigButton(startLabel, onStart, icon = ZiyaGlyph.Play, tag = "kid-home-start",
                            height = m.buttonHeight, textSize = m.buttonText)
                        KidBigButton(
                            label = "复习",
                            onClick = onReview,
                            enabled = learned.isNotEmpty(),
                            icon = ZiyaGlyph.Replay,
                            gold = true,
                            tag = "kid-home-review",
                            height = m.buttonHeight,
                            textSize = m.buttonText,
                        )
                        Text(
                            text = if (learned.isEmpty()) "还没有学过的字" else "已学 ${learned.size} 个字",
                            color = KidMuted,
                            fontSize = m.buttonText * 0.8f,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (wide) {
                    Row(
                        modifier = Modifier.widthIn(max = m.contentWidth * 2).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(m.gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { characterCard() }
                        Box(Modifier.weight(1f)) { actions() }
                    }
                } else {
                    Column(
                        modifier = Modifier.widthIn(max = m.contentWidth).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(m.gap),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        characterCard()
                        actions()
                    }
                }
            }
            KidAmbientLeaves(modifier = Modifier.matchParentSize())
        }
    }
}

/**
 * Learn: the animated story scene explains the meaning, the huge character stays on screen,
 * and the speaker replays the reading. One big button moves on.
 */
@Composable
fun KidLearnScreen(
    entry: Entry,
    active: Boolean,
    content: ContentSnapshot,
    soundEnabled: Boolean,
    onSpeak: (String) -> Unit,
    onNarrate: (String, (Boolean) -> Unit) -> Unit,
    onStopSpeech: () -> Unit,
    pauseRevision: Int,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("kid-learn"),
    ) {
        val reduced = systemAnimationsDisabled(LocalContext.current)
        CompositionLocalProvider(LocalKidReduced provides reduced) {
            KidBackdrop(modifier = Modifier.matchParentSize())
            val wide = maxWidth > maxHeight
            val m = kidMetrics(maxWidth.value.toInt(), maxHeight.value.toInt())
            val scene = @Composable {
                CharacterStory(
                    entry = entry,
                    active = active,
                    onSpeak = onSpeak,
                    modifier = Modifier.fillMaxWidth().kidEntrance().testTag("kid-learn-scene"),
                    content = content,
                    soundEnabled = soundEnabled,
                    onNarrate = onNarrate,
                    onStopSpeech = onStopSpeech,
                    pauseRevision = pauseRevision,
                    kid = true,
                )
            }
            val character = @Composable {
                KidCard {
                    Text(entry.pinyin, color = KidGreen, fontSize = m.buttonText,
                        fontWeight = FontWeight.Bold)
                    KidHanzi(entry.char, m.hanzi,
                        modifier = Modifier.kidFloat().testTag("kid-learn-char"))
                    Text(entry.meaning, color = KidMuted, fontSize = m.buttonText * 0.75f,
                        lineHeight = m.buttonText * 1.05f,
                        textAlign = TextAlign.Center)
                    KidSpeakerButton(
                        onClick = { onSpeak(entry.char) },
                        tag = "kid-learn-speak",
                        description = "再听一遍 ${entry.char}",
                        size = m.speaker,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(m.gap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (wide) {
                    Row(
                        modifier = Modifier.widthIn(max = m.contentWidth * 2).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(m.gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { scene() }
                        Box(Modifier.weight(1f)) { character() }
                    }
                } else {
                    Column(
                        modifier = Modifier.widthIn(max = m.contentWidth).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(m.gap),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        scene()
                        character()
                    }
                }
            }
            KidAmbientLeaves(modifier = Modifier.matchParentSize())
        }
    }
}

/**
 * Practice: one tap answers. A wrong tap never costs anything: the tile is marked, a specific
 * hint is shown and spoken, and the child can try again.
 */
@Composable
fun KidQuestionScreen(
    question: Question,
    content: ContentSnapshot,
    wrong: Set<String>,
    solved: Boolean,
    onSelect: (String) -> Unit,
    onSpeak: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // The scene is resolved from the story that owns the answer, so a picture question can
    // never show another character's picture.
    val story by produceState<StoryContent?>(null, question.answer.char, content.version) {
        value = withContext(Dispatchers.IO) { StoryAssets.story(context, question.answer, content) }
    }
    val scene = story?.scene
    val isPicture = question.kind == "picture" && scene != null
    val image by produceState<Bitmap?>(null, scene, content.version) {
        value = scene?.let { withContext(Dispatchers.IO) { StoryAssets.image(context, it, content) } }
    }
    val lastWrong = question.options.lastOrNull { it.char in wrong }
    // "Listen again" replays exactly what the prompt said when the question appeared.
    val spokenPrompt = when {
        isPicture -> KidPrompts.Picture
        question.kind == "word" ->
            question.word?.takeIf { it.isNotBlank() }
                ?: question.answer.words.firstOrNull { it.isNotBlank() } ?: question.answer.char
        else -> question.answer.char
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("kid-question"),
    ) {
        val reduced = systemAnimationsDisabled(LocalContext.current)
        CompositionLocalProvider(LocalKidReduced provides reduced) {
            KidBackdrop(modifier = Modifier.matchParentSize())
            val wide = maxWidth > maxHeight
            val m = kidMetrics(maxWidth.value.toInt(), maxHeight.value.toInt())
            val prompt = @Composable {
                Column(
                    modifier = Modifier.fillMaxWidth().kidEntrance(),
                    verticalArrangement = Arrangement.spacedBy(m.gap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (isPicture) {
                        KidStage(
                            modifier = Modifier.testTag("kid-picture-scene").kidShadow(elevation = 6.dp),
                            height = m.stage,
                        ) {
                            val bitmap = image
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "看图选字",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(12.dp),
                                )
                            } else {
                                // Never fall back to the answer character: the picture is the prompt.
                                Image(
                                    painter = painterResource(R.drawable.reading_bunny),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(m.stage * 0.6f),
                                )
                            }
                        }
                    } else {
                        KidStage(
                            modifier = Modifier.testTag("kid-listen-scene").kidShadow(elevation = 6.dp),
                            height = m.stage,
                        ) {
                            Image(
                                painter = painterResource(R.drawable.reading_bunny),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(m.stage * 0.7f),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        KidSpeakerButton(
                            onClick = { onSpeak(spokenPrompt) },
                            size = m.speaker,
                            tag = "kid-question-speak",
                            description = "再听一遍题目",
                        )
                        Text(
                            text = if (isPicture) "看图选字" else "听音选字",
                            color = KidGreenDark,
                            fontSize = m.buttonText * 1.15f,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
            val answers = @Composable {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(m.gap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The hint sits above the tiles: the footer button never covers it.
                    when {
                        solved -> KidHintBar("答对啦！", icon = ZiyaGlyph.Star, tag = "kid-question-solved",
                            textSize = m.buttonText * 0.9f)
                        lastWrong != null -> KidHintBar(
                            text = if (isPicture) {
                                val word = lastWrong.words.firstOrNull { it.isNotBlank() }
                                if (word != null) "「${lastWrong.char}」是$word" else "「${lastWrong.char}」是${lastWrong.meaning}"
                            }
                            else "「${lastWrong.char}」读 ${lastWrong.pinyin}",
                            tag = "kid-question-hint",
                            textSize = m.buttonText * 0.9f,
                        )
                        else -> Text("点一个汉字", color = KidMuted, fontSize = m.buttonText * 0.85f,
                            fontWeight = FontWeight.Bold)
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val tileWidth = (maxWidth - 12.dp * (question.options.size - 1)) / question.options.size
                        val availableHanzi = with(LocalDensity.current) { ((tileWidth - 24.dp) / 1.12f).toSp() }
                        val hanziSize = minOf(m.optionHanzi.value, availableHanzi.value).coerceAtLeast(40f).sp
                        Row(
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "选择一个汉字" },
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            question.options.forEachIndexed { index, option ->
                                KidChoiceTile(
                                    option = option,
                                    wrong = option.char in wrong,
                                    correct = solved && option.char == question.answer.char,
                                    locked = solved,
                                    onSelect = onSelect,
                                    modifier = Modifier.weight(1f).kidEntrance(index = index),
                                    hanziSize = hanziSize,
                                )
                            }
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(m.gap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (wide) {
                    Row(
                        modifier = Modifier.widthIn(max = m.contentWidth * 2).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(m.gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { prompt() }
                        Box(Modifier.weight(1f)) { answers() }
                    }
                } else {
                    Column(
                        modifier = Modifier.widthIn(max = m.contentWidth).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(m.gap),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        prompt()
                        answers()
                    }
                }
            }
            KidAmbientLeaves(modifier = Modifier.matchParentSize())
        }
    }
}

/** One answer tile: a huge character, a state badge, and nothing to read. */
@Composable
internal fun KidChoiceTile(
    option: Entry,
    wrong: Boolean,
    correct: Boolean,
    locked: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    hanziSize: TextUnit = 64.sp,
) {
    val enabled = !wrong && !locked
    val background = when {
        correct -> KidGreenSoft
        wrong -> KidGoldSoft
        else -> KidPaper
    }
    val border = when {
        correct -> KidGreen
        wrong -> KidGold
        else -> KidGreenLine
    }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(wrong) { if (wrong) tick++ }
    LaunchedEffect(correct) { if (correct) tick++ }
    Box(
        modifier = modifier
            .kidShake(trigger = tick)
            .kidPop(trigger = tick)
            .heightIn(min = 132.dp)
            .kidShadow(elevation = if (correct) 14.dp else 6.dp)
            .clip(KidCardShape)
            .background(background)
            .border(if (correct) 4.dp else 2.dp, border, KidCardShape)
            .clickable(enabled = enabled, role = Role.Button) { onSelect(option.char) }
            .semantics(mergeDescendants = true) {
                contentDescription = when {
                    correct -> "答对了 ${option.char}"
                    wrong -> "${option.char} 试过了"
                    else -> "选择汉字 ${option.char}"
                }
            }
            .testTag("choice-option-${option.char}")
            .padding(8.dp),
        contentAlignment = Alignment.Center,
    ) {
        KidHanzi(
            option.char,
            if (correct) hanziSize * 1.12f else hanziSize,
            modifier = Modifier.kidFloat(amplitude = 4.dp),
            color = if (wrong) KidGoldDark else KidInk,
        )
        if (correct) {
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(option.pinyin, color = KidGreen, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                option.words.firstOrNull()?.let {
                    Text(it, color = KidMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (correct) {
            KidSparkBurst(progress = rememberBurstProgress(active = correct),
                modifier = Modifier.matchParentSize())
        }
        if (correct || wrong) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp)
                    .kidPop(trigger = tick)
                    .clip(CircleShape)
                    .background(if (correct) KidGreen else KidGold),
                contentAlignment = Alignment.Center,
            ) {
                ZiyaIcon(
                    if (correct) ZiyaGlyph.Check else ZiyaGlyph.Replay,
                    modifier = Modifier.size(22.dp),
                    tint = if (correct) Color.White else KidGreenDark,
                )
            }
        }
    }
}

/**
 * Completion: the collected character, the star reward and two big buttons.
 * The celebration itself reuses the existing reward animation in the shell.
 */
@Composable
fun KidDoneScreen(
    entry: Entry,
    newFriend: Boolean,
    onContinue: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = false,
) {
    val systemReduced = systemAnimationsDisabled(LocalContext.current)
    val reduced = reduceMotion || systemReduced
    val progress = remember(entry.char) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(entry.char, reduced) {
        if (reduced) progress.snapTo(1f)
        else if (progress.value < 1f) progress.animateTo(1f, tween(900, easing = LinearEasing))
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("kid-done"),
    ) {
        CompositionLocalProvider(LocalKidReduced provides reduced) {
            KidBackdrop(modifier = Modifier.matchParentSize())
            val m = kidMetrics(maxWidth.value.toInt(), maxHeight.value.toInt())
            val wide = maxWidth > maxHeight
            val reward = @Composable {
                Box(
                    modifier = Modifier.widthIn(max = m.contentWidth).fillMaxWidth()
                        .height(m.stage * 1.2f).testTag("reward-celebration"),
                    contentAlignment = Alignment.Center,
                ) {
                    RewardBurst(phase = if (reduced) 1f else progress.value, reduced = reduced,
                        modifier = Modifier.fillMaxSize())
                    Column(
                        modifier = Modifier
                            .kidPop(trigger = if (newFriend) 1 else 0)
                            .clip(KidCardShape)
                            .background(KidGreenSoft)
                            .border(4.dp, Color.White, KidCardShape)
                            .padding(horizontal = 28.dp, vertical = 12.dp)
                            .testTag("reward-card-${entry.char}")
                            .semantics { contentDescription = "字卡 ${entry.char}，读音 ${entry.pinyin}" },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(entry.pinyin, color = KidGreen, fontSize = m.buttonText,
                            fontWeight = FontWeight.Bold)
                        KidHanzi(entry.char, m.hanzi * 0.8f)
                    }
                }
            }
            val actions = @Composable {
                Column(
                    modifier = Modifier.widthIn(max = m.contentWidth).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(m.gap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.kidEntrance(index = 1).testTag("reward-new-friend").semantics {
                            contentDescription = if (newFriend) "认识了新朋友" else "又练了一次"
                        },
                    ) {
                        ZiyaIcon(ZiyaGlyph.Star, modifier = Modifier.size(m.buttonText.value.dp * 1.6f),
                            tint = KidGold)
                        Text(if (newFriend) "多了一个字" else "记得更牢啦", color = KidGreenDark,
                            fontSize = m.buttonText, fontWeight = FontWeight.ExtraBold)
                    }
                    Text("「${entry.char}」学会啦！", color = KidGreenDark, fontSize = m.buttonText * 1.25f,
                        fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                        modifier = Modifier.kidEntrance(index = 2))
                    Column(
                        modifier = Modifier.fillMaxWidth().kidEntrance(index = 3),
                        verticalArrangement = Arrangement.spacedBy(m.gap),
                    ) {
                        KidBigButton("继续", onContinue, icon = ZiyaGlyph.ArrowForward, tag = "reward-continue",
                            height = m.buttonHeight, textSize = m.buttonText)
                        KidBigButton("回首页", onHome, icon = ZiyaGlyph.Island, gold = true, tag = "reward-home",
                            height = m.buttonHeight, textSize = m.buttonText)
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(m.gap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (wide) {
                    Row(
                        modifier = Modifier.widthIn(max = m.contentWidth * 2).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(m.gap),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) { reward() }
                        Box(Modifier.weight(1f)) { actions() }
                    }
                } else {
                    reward()
                    actions()
                }
            }
            KidAmbientLeaves(modifier = Modifier.matchParentSize())
        }
    }
}

/** Review: every learned character as a big, tappable, replayable card. */
@Composable
fun KidReviewScreen(
    learned: List<Entry>,
    onSpeak: (String) -> Unit,
    onStartReview: () -> Unit,
    onHome: () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("kid-review"),
    ) {
        val reduced = systemAnimationsDisabled(LocalContext.current)
        CompositionLocalProvider(LocalKidReduced provides reduced) {
            KidBackdrop(modifier = Modifier.matchParentSize())
            val m = kidMetrics(maxWidth.value.toInt(), maxHeight.value.toInt())
            val wide = maxWidth > maxHeight
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(m.gap),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().kidEntrance(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("我的字卡", color = KidGreenDark, fontSize = m.buttonText * 1.15f,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.semantics {
                            contentDescription = "我的字卡，已学 ${learned.size} 个字"
                        })
                    Spacer(Modifier.weight(1f))
                    Text("已学 ${learned.size} 个", color = KidMuted, fontSize = m.buttonText * 0.75f,
                        fontWeight = FontWeight.Bold)
                }
                if (learned.isEmpty()) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(
                            painter = painterResource(R.drawable.reading_bunny),
                            contentDescription = null,
                            modifier = Modifier.size(m.stage * 0.7f),
                        )
                        Text("还没有学过的字", color = KidMuted, fontSize = m.buttonText * 0.9f,
                            fontWeight = FontWeight.Bold)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        modifier = Modifier.weight(1f).testTag("review-grid"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        itemsIndexed(learned, key = { _, item -> item.char }) { index, entry ->
                            Column(
                                modifier = Modifier
                                    .kidEntrance(index = index, staggerMillis = 45)
                                    .heightIn(min = 176.dp)
                                    .clip(KidCardShape)
                                    .background(KidPaper)
                                    .border(2.dp, KidGreenLine, KidCardShape)
                                    .kidTappable(onClick = { onSpeak(entry.char) })
                                    .semantics { contentDescription = "听 ${entry.char} 的读音" }
                                    .testTag("review-card-${entry.char}")
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(entry.pinyin, color = KidGreen, fontSize = m.buttonText * 0.7f,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("review-pinyin-${entry.char}"))
                                KidHanzi(entry.char, m.optionHanzi,
                                    modifier = Modifier.testTag("review-hanzi-${entry.char}"))
                                ZiyaIcon(ZiyaGlyph.Speaker,
                                    modifier = Modifier.size(m.buttonText.value.dp).testTag("review-speaker-${entry.char}"),
                                    tint = KidGreen)
                            }
                        }
                    }
                }
                val startReview = @Composable {
                    KidBigButton(
                        label = "开始复习",
                        onClick = onStartReview,
                        enabled = learned.isNotEmpty(),
                        icon = ZiyaGlyph.Replay,
                        gold = true,
                        tag = "kid-review-start",
                        height = m.buttonHeight,
                        textSize = m.buttonText,
                    )
                }
                val home = @Composable {
                    KidBigButton("回首页", onHome, icon = ZiyaGlyph.Island, tag = "kid-review-home",
                        height = m.buttonHeight, textSize = m.buttonText)
                }
                if (wide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(m.gap),
                    ) {
                        Box(Modifier.weight(1f)) { startReview() }
                        Box(Modifier.weight(1f)) { home() }
                    }
                } else {
                    Column(
                        modifier = Modifier.widthIn(max = m.contentWidth).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(m.gap),
                    ) {
                        startReview()
                        home()
                    }
                }
            }
            KidAmbientLeaves(modifier = Modifier.matchParentSize())
        }
    }
}
