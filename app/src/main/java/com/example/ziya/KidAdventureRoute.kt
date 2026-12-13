package com.example.ziya

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun KidAdventureRoute(
    journey: Journey,
    progress: Progress,
    onSpeak: (String) -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val stops = journey.batch.take(3)
    val next = journey.next
    val chestReady = journey.readyForReview || journey.complete
    val routeLabel = when {
        journey.readyForReview -> "${journey.batch.size} 个字朋友到齐啦，复习后去开宝箱！"
        journey.complete -> "字芽岛都逛完啦，去复习看看朋友们！"
        next != null -> "第 ${journey.chapter} 站 · 和小芽认识 ${next.char}"
        else -> "和小芽一起点亮字朋友，收集星星！"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 100.dp else 132.dp)
            .clip(KidCardShape)
            .background(KidGreenSoft)
            .border(2.dp, KidGreenLine, KidCardShape)
            .semantics { contentDescription = "字芽岛探险地图。$routeLabel" }
            .testTag("kid-adventure-route")
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.reading_bunny),
                contentDescription = "陪你探险的小兔子",
                modifier = Modifier.size(if (compact) 34.dp else 44.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    if (stops.isEmpty()) "字芽岛探险" else "字芽岛探险 · 点点汉字听读音",
                    color = KidGreenDark,
                    fontSize = if (compact) 14.sp else 17.sp,
                    lineHeight = if (compact) 17.sp else 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    routeLabel,
                    color = KidMuted,
                    fontSize = if (compact) 13.sp else 15.sp,
                    lineHeight = if (compact) 16.sp else 19.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            stops.forEachIndexed { index, entry ->
                val learned = entry.char in progress.known && entry.char in progress.traced
                val current = entry.char == next?.char
                AdventureStop(entry.char, learned, current, onSpeak, Modifier.weight(1f), compact)
                if (index != stops.lastIndex) {
                    RouteConnector(learned, modifier = Modifier.weight(0.25f))
                }
            }
            if (stops.isEmpty()) Spacer(Modifier.weight(1f))
            if (stops.isNotEmpty()) RouteConnector(chestReady, modifier = Modifier.weight(0.25f))
            ReviewChest(ready = chestReady, onStart = onStart, modifier = Modifier.weight(1f), compact = compact)
        }
    }
}

@Composable
private fun AdventureStop(
    character: String,
    learned: Boolean,
    current: Boolean,
    onSpeak: (String) -> Unit,
    modifier: Modifier,
    compact: Boolean,
) {
    var taps by remember(character) { mutableIntStateOf(0) }
    Column(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "听读音") {
                onSpeak(character)
                taps++
            }
            .semantics {
                contentDescription = when {
                    learned -> "$character，已经学会"
                    current -> "$character，正在学习"
                    else -> "$character，即将学习"
                }
            }
            .testTag("adventure-stop-$character"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 34.dp else 44.dp)
                .kidPop(taps, from = 1.14f)
                .kidBreathe(enabled = current, peak = 1.06f, periodMillis = 1400)
                .background(if (learned) KidGreen else if (current) KidGold else KidPaper, CircleShape)
                .border(2.dp, if (learned || current) KidGoldDark else KidGreenLine, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                character,
                color = if (learned) Color.White else if (current) KidGreenDark else KidMuted,
                fontSize = if (compact) 18.sp else 22.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            if (learned) {
                ZiyaIcon(
                    ZiyaGlyph.Check,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-2).dp)
                        .size(if (compact) 14.dp else 17.dp)
                        .background(KidGold, CircleShape)
                        .padding(1.dp),
                    tint = KidGreenDark,
                )
            }
        }
        Text(
            when {
                learned -> "已点亮"
                current -> "学到这"
                else -> "先听听"
            },
            color = KidGreenDark,
            fontSize = if (compact) 11.sp else 13.sp,
            lineHeight = if (compact) 14.sp else 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun RouteConnector(learned: Boolean, modifier: Modifier) {
    Box(
        modifier = modifier
            .height(5.dp)
            .clip(CircleShape)
            .background(if (learned) KidGold else KidGreenLine),
    )
}

@Composable
private fun ReviewChest(ready: Boolean, onStart: () -> Unit, modifier: Modifier, compact: Boolean) {
    Column(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(enabled = ready, role = Role.Button, onClickLabel = "去复习", onClick = onStart)
            .semantics {
                contentDescription = if (ready) "宝箱亮起来了，可以复习" else "复习宝箱还在等你"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 34.dp else 44.dp)
                .kidBreathe(enabled = ready, peak = 1.06f, periodMillis = 1500)
                .clip(CircleShape)
                .background(if (ready) KidGoldSoft else KidPaper)
                .border(2.dp, if (ready) KidGold else KidGreenLine, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            ZiyaIcon(
                ZiyaGlyph.Chest,
                modifier = Modifier.size(if (compact) 22.dp else 28.dp),
                tint = if (ready) KidGoldDark else KidMuted,
            )
        }
        Text(
            if (ready) "点我复习" else "复习宝箱",
            color = KidGreenDark,
            fontSize = if (compact) 11.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            lineHeight = if (compact) 14.sp else 16.sp,
        )
    }
}
