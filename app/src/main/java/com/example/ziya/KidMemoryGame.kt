package com.example.ziya

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

private data class MemoryRound(
    val cards: List<String>,
    val matched: Set<String> = emptySet(),
    val open: List<Int> = emptyList(),
)

private val memoryRoundSaver = listSaver<MemoryRound, String>(
    save = { round ->
        listOf(round.cards.joinToString("|"), round.matched.joinToString("|"), round.open.joinToString(","))
    },
    restore = { saved ->
        MemoryRound(
            cards = saved[0].split("|").filter(String::isNotEmpty),
            matched = saved[1].split("|").filter(String::isNotEmpty).toSet(),
            open = saved[2].split(",").filter(String::isNotEmpty).map(String::toInt),
        )
    },
)

private fun newMemoryRound(learned: List<Entry>, shuffle: (List<String>) -> List<String>): MemoryRound {
    val pool = learned.map { it.char }.distinct()
    val picked = if (pool.size > 3) pool.shuffled().take(3) else pool
    return MemoryRound(shuffle(picked + picked))
}

@Composable
internal fun KidMemoryGame(
    learned: List<Entry>,
    onSpeak: (String) -> Unit,
    onStopSpeech: () -> Unit,
    onClose: () -> Unit,
    shuffleCards: (List<String>) -> List<String> = { it.shuffled() },
) {
    var round by rememberSaveable(learned, stateSaver = memoryRoundSaver) {
        mutableStateOf(newMemoryRound(learned, shuffleCards))
    }
    var gameId by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(round.open, gameId) {
        if (round.open.size == 2) {
            delay(850)
            round = round.copy(open = emptyList())
        }
    }

    val reduced = LocalKidReduced.current || systemAnimationsDisabled(LocalContext.current)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalKidReduced provides reduced) {
            BoxWithConstraints {
                KidCard(
                    Modifier.padding(12.dp).widthIn(max = 700.dp).heightIn(max = maxHeight - 24.dp)
                        .testTag("memory-game"),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        KidIconButton(ZiyaGlyph.Replay, "再玩一次", {
                            onStopSpeech()
                            round = newMemoryRound(learned, shuffleCards)
                            gameId++
                        }, tag = "memory-replay")
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("翻翻乐", color = KidGreenDark, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                            Text("${round.matched.size} / ${round.cards.size / 2} 对",
                                Modifier.testTag("memory-matches"), color = KidGreen, fontSize = 18.sp,
                                fontWeight = FontWeight.Bold)
                        }
                        KidIconButton(ZiyaGlyph.Close, "关闭翻翻乐", onClose, tag = "memory-close")
                    }
                    BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                        val tileHeight = ((maxHeight - 64.dp) / 2).coerceIn(80.dp, 148.dp)
                        val complete = round.cards.isNotEmpty() && round.matched.size * 2 == round.cards.size
                        key(gameId) {
                            Column(
                                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    when {
                                        round.cards.isEmpty() -> "先去认识一个字吧！"
                                        complete -> "太棒啦，字朋友都找到伙伴了！"
                                        round.open.size == 2 -> "记住它们的位置，再试试！"
                                        round.open.size == 1 -> "找找另一个「${round.cards[round.open.first()]}」"
                                        else -> "翻开叶子，找出相同的字"
                                    },
                                    modifier = if (complete) Modifier.testTag("memory-complete") else Modifier,
                                    color = KidGreenDark, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                )
                                val columns = if (round.cards.size == 4) 2 else 3
                                round.cards.indices.chunked(columns).forEach { indices ->
                                    Row(
                                        Modifier.fillMaxWidth(indices.size / 3f),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        indices.forEach { index ->
                                            MemoryCard(
                                                round = round,
                                                index = index,
                                                modifier = Modifier.weight(1f).heightIn(min = tileHeight),
                                                onClick = {
                                                    if (round.canFlip(index)) {
                                                        onSpeak(round.cards[index])
                                                        round = round.flip(index)
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun MemoryRound.canFlip(index: Int) =
    open.size < 2 && index !in open && cards[index] !in matched

private fun MemoryRound.flip(index: Int): MemoryRound {
    val char = cards[index]
    if (open.isNotEmpty() && cards[open.first()] == char) {
        return copy(matched = matched + char, open = emptyList())
    }
    return copy(open = open + index)
}

@Composable
private fun MemoryCard(round: MemoryRound, index: Int, modifier: Modifier, onClick: () -> Unit) {
    val char = round.cards[index]
    val matched = char in round.matched
    val revealed = matched || index in round.open
    val reduced = LocalKidReduced.current
    val target = if (revealed) 180f else 0f
    val turn = if (reduced) target else animateFloatAsState(target, tween(230), label = "翻牌").value
    val showFront = turn >= 90f
    val face = when {
        matched -> "$char，已配对"
        revealed -> "$char，已翻开"
        else -> "未翻开"
    }
    Box(
        modifier.kidPop(if (matched) 1 else 0)
            .graphicsLayer {
                rotationY = if (showFront) turn - 180f else turn
                cameraDistance = 16f * density
            }
            .clip(KidSmallShape)
            .background(if (matched) KidGoldSoft else if (showFront) KidPaper else KidGreen)
            .border(3.dp, if (matched) KidGold else KidGreenLine, KidSmallShape)
            .testTag("memory-card-$index")
            .semantics { contentDescription = "第 ${index + 1} 张，$face" }
            .clickable(enabled = round.canFlip(index), role = Role.Button, onClickLabel = "翻牌", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (showFront) {
            KidHanzi(char, 52.sp)
            if (matched) ZiyaIcon(ZiyaGlyph.Star, tint = KidGoldDark,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp))
        } else {
            ZiyaIcon(ZiyaGlyph.Leaf, modifier = Modifier.size(52.dp), tint = KidGoldSoft)
        }
        if (matched && !reduced) KidSparkBurst(rememberBurstProgress(true), Modifier.matchParentSize())
    }
}
