package com.example.ziya

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlin.math.sin

private val ExploreCream = Color(0xFFFAFBF5)
private val ExploreGreen = Color(0xFF34765A)
private val ExploreInk = Color(0xFF173F31)
private val ExplorePeach = Color(0xFFFFE6D4)
private val ExploreGold = Color(0xFFEFBD55)
private val ExploreMint = Color(0xFFEDF4E8)
private val ExploreMuted = Color(0xFF607361)

@Composable
private fun ExploreHeading(eyebrow: String, title: String, description: String, index: Int = 0) {
    Column(Modifier.kidEntrance(index = index), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(eyebrow, color = ExploreGreen, fontSize = 12.sp)
        Text(title, color = ExploreInk, fontSize = 25.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() })
        if (description.isNotBlank()) Text(description, color = ExploreMuted, fontSize = 14.sp)
    }
}

@Composable
private fun ExploreCard(
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFFFFEF8),
    index: Int = 0,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth().kidEntrance(index = index, staggerMillis = 55),
        color = color,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun ExploreButton(label: String, enabled: Boolean = true, icon: ZiyaGlyph? = null, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(Modifier.fillMaxWidth().kidSquish(pressed)) {
        Button(onClick = onClick, enabled = enabled, interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ExploreGreen, contentColor = Color.White),
            shape = RoundedCornerShape(16.dp)) {
            if (icon != null) {
                ZiyaIcon(icon)
                Spacer(Modifier.width(8.dp))
            }
            Text(label, fontSize = 16.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ExploreBunny(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.reading_bunny), contentDescription = "抱着故事书、陪你成长的小芽兔",
        modifier = modifier.size(96.dp).kidFloat(amplitude = 5.dp))
}

@Composable
private fun ExploreSection(title: String, note: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = ExploreInk,
            modifier = Modifier.semantics { heading() })
        if (note != null) Text(note, fontSize = 12.sp, color = ExploreMuted)
    }
}

@Composable
private fun ExploreMeter(value: Int, total: Int, label: String) {
    val target = if (total > 0) (value.toFloat() / total).coerceIn(0f, 1f) else 0f
    val fraction by animateFloatAsState(target, tween(700, easing = FastOutSlowInEasing), label = "explore-meter")
    Box(Modifier.fillMaxWidth().height(9.dp).background(Color(0xFFE0E8D7), RoundedCornerShape(20.dp))
        .semantics { contentDescription = label; progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) }) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(ExploreGreen, RoundedCornerShape(20.dp)))
    }
}

private fun stationTitle(category: String?, chapter: Int): String {
    val titles = when (category) {
        "nature" -> listOf("日月山川", "水火与森林", "天空小旅行", "风雨的故事")
        "life" -> listOf("生活寻宝记", "家里的小秘密", "我的奇妙一天")
        "people" -> listOf("你好，小伙伴", "身体的魔法", "我们在一起")
        "numbers" -> listOf("数字躲猫猫", "数一数小星星")
        "animals" -> listOf("森林里的朋友", "动物来做客")
        "actions" -> listOf("一起动起来", "小小行动家")
        else -> listOf("认识新朋友", "奇妙汉字花园")
    }
    return titles[(chapter.coerceAtLeast(1) - 1) % titles.size]
}

/** A winding dotted trail between two stations; it turns gold once the leaf above is earned. */
@Composable
private fun ExploreTrail(completed: Boolean, modifier: Modifier = Modifier) {
    val dots = remember { List(7) { it } }
    val tint = if (completed) ExploreGold else Color(0xFFC9D6C2)
    Canvas(modifier.clearAndSetSemantics { }) {
        val sway = size.width * 0.16f
        dots.forEach { index ->
            val fraction = index / (dots.size - 1f)
            val x = size.width * fraction
            val y = size.height / 2f + sin(fraction * Math.PI).toFloat() * sway
            drawCircle(tint, 3.5.dp.toPx(), Offset(x, y))
        }
    }
}

@Composable
fun TodayScreen(
    entries: List<Entry>, progress: Progress, journey: Journey,
    onContinue: () -> Unit, onExplore: () -> Unit, onPractice: () -> Unit,
) {
    val learned = entries.count { it.char in progress.known && it.char in progress.traced }
    val next = journey.next
    val today = LocalDate.now()
    val recordedDate = runCatching { LocalDate.parse(progress.date) }.getOrNull()
    val daily = if (recordedDate == today) progress.dailyChars.size else 0
    val streak = if (recordedDate == today || recordedDate == today.minusDays(1)) progress.streak else 0
    val taskTitle = when {
        journey.readyForReview -> "今天复习一下"
        journey.complete -> "和老朋友见个面"
        else -> "今天认识一个字"
    }
    val taskCopy = when {
        journey.readyForReview -> "把这一站的汉字再记牢一点。"
        journey.complete -> "小花园里有新的惊喜，等你来看看。"
        next != null -> "和「${next.char}」交个朋友，慢慢来就好。"
        else -> "小岛正在准备新的汉字朋友。"
    }
    LazyColumn(
        Modifier.fillMaxSize().background(ExploreCream),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().kidEntrance(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("早上好，小芽", color = ExploreGreen, fontSize = 13.sp)
                    Text("今天学什么？", color = ExploreInk, fontSize = 28.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() })
                }
                ExploreBunny(Modifier.size(82.dp))
            }
        }
        item {
            ExploreCard(
                color = Color(0xFFFFF7E6),
                modifier = Modifier.testTag("today-task-card").semantics {
                    contentDescription = "今日任务：$taskTitle"
                },
                index = 1,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(20.dp), color = ExplorePeach) {
                        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(next?.char ?: if (journey.readyForReview) "复" else "✿", color = ExploreInk, fontSize = 42.sp,
                                fontWeight = FontWeight.Bold)
                            Text(if (next != null) next.pinyin else "慢慢来", color = ExploreMuted, fontSize = 11.sp)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(taskTitle, color = ExploreGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(taskCopy, color = ExploreInk, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text("一小步，也是在长大。", color = ExploreMuted, fontSize = 13.sp)
                    }
                }
                ExploreButton(
                    label = when {
                        journey.readyForReview -> "开始复习"
                        journey.complete -> "再玩一次"
                        next != null -> "开始认识"
                        else -> "去探索"
                    },
                    enabled = journey.readyForReview || journey.complete || next != null,
                    icon = if (journey.readyForReview) ZiyaGlyph.Replay else ZiyaGlyph.Play,
                    onClick = onContinue,
                )
            }
        }
        item {
            ExploreCard(color = ExploreMint, index = 2) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZiyaIcon(ZiyaGlyph.Leaf, tint = ExploreGreen)
                    Text("今天的成长", color = ExploreInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("连续 $streak 天", color = ExploreMuted, fontSize = 12.sp)
                }
                ExploreMeter(daily, 3, "今日认识 $daily 个字，目标 3 个")
                Text("今天认识了 $daily 个字 · 已收集 $learned 张字卡", color = ExploreMuted, fontSize = 13.sp)
            }
        }
        item {
            ExploreCard(color = Color(0xFFEAF2E8), index = 3) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("去小岛逛逛", color = ExploreInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("看看汉字朋友住在哪一站。", color = ExploreMuted, fontSize = 13.sp)
                    }
                    ZiyaIcon(ZiyaGlyph.Island, modifier = Modifier.size(52.dp), tint = ExploreGreen)
                }
                ExploreButton("打开识字地图", icon = ZiyaGlyph.Island, onClick = onExplore)
            }
        }
        item {
            ExploreCard(index = 4) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("想再玩一会儿？", color = ExploreInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("听音、拼词，和认识过的字见面。", color = ExploreMuted, fontSize = 13.sp)
                    }
                    ZiyaIcon(ZiyaGlyph.Ear, modifier = Modifier.size(48.dp), tint = ExploreGreen)
                }
                ExploreButton("去练一练", icon = ZiyaGlyph.Ear, onClick = onPractice)
            }
        }
    }
}

@Composable
fun AdventureScreen(
    entries: List<Entry>, progress: Progress, journey: Journey,
    onContinue: () -> Unit, onLesson: (Entry) -> Unit
) {
    val learned = entries.filter { it.char in progress.known && it.char in progress.traced }
    val stations = progress.stationBatches(entries)
    // Use the final actual station, including a final one- or two-character station.
    val batch = if (journey.complete) stations.lastOrNull().orEmpty() else journey.batch
    val current = batch.firstOrNull { it.char !in progress.known || it.char !in progress.traced }
    val done = batch.count { it.char in progress.known && it.char in progress.traced }
    val canReview = batch.isNotEmpty() && done == batch.size && (journey.readyForReview || journey.complete)
    val chapter = if (journey.complete) stations.size.coerceAtLeast(1) else journey.chapter.coerceAtLeast(1)
    // Cumulative claimed boundaries: earlier stations stay complete even if the dictionary grows.
    val ends = stations.runningFold(0) { end, station -> end + station.size }.drop(1)
    val today = LocalDate.now()
    val recordedDate = runCatching { LocalDate.parse(progress.date) }.getOrNull()
    val daily = if (recordedDate == today) progress.dailyChars.size else 0
    val streak = if (recordedDate == today || recordedDate == today.minusDays(1)) progress.streak.coerceAtLeast(0) else 0
    LazyColumn(Modifier.fillMaxSize().background(ExploreCream).testTag("explore-map"), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            ExploreCard(color = Color(0xFFFFF7E6), index = 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ZiyaIcon(ZiyaGlyph.Island, tint = ExploreGreen)
                            Text("第 $chapter 站 · 成长小径", color = ExploreGreen, fontSize = 12.sp)
                        }
                        Text(when { canReview -> "宝箱就在前面啦"; current != null -> "和「${current.char}」交个朋友"; else -> "新的冒险，等你来" },
                            color = ExploreInk, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    }
                    ExploreBunny()
                }
                ExploreButton(when { canReview && journey.complete -> "再玩一次 · 找字挑战"; canReview -> "开启小挑战"; progress.known.isNotEmpty() || progress.traced.isNotEmpty() -> "继续探险"; else -> "开始探险" },
                    enabled = current != null || canReview, icon = if (canReview) ZiyaGlyph.Chest else ZiyaGlyph.Play, onClick = onContinue)
                if (entries.isEmpty()) Text("小岛还没有汉字。请家长添加汉字朋友，再一起出发。", color = ExploreMuted)
            }
        }
        item {
            ExploreCard(color = ExploreMint, index = 1) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZiyaIcon(ZiyaGlyph.Leaf, tint = ExploreGreen)
                    Text("${learned.size} 片叶子", color = ExploreInk, fontWeight = FontWeight.Bold)
                }
                Text("今日 ${daily.coerceAtMost(3)} / 3 字 · 连续 $streak 天", color = ExploreMuted, fontSize = 13.sp)
                ExploreMeter(daily, 3, "今日练习 $daily 个字，目标 3 个")
            }
        }
        if (batch.isNotEmpty()) item {
            ExploreCard(color = Color(0xFFEAF2E8), index = 2) {
                ExploreSection("第 $chapter 站 · ${stationTitle(batch.firstOrNull()?.category, chapter)}", "当前小径 · $done / ${batch.size} 片叶子")
                ExploreMeter(done, batch.size, "本站已学会 $done 个字，共 ${batch.size} 个")
                batch.forEachIndexed { index, entry ->
                    val completed = entry.char in progress.known && entry.char in progress.traced
                    val active = entry.char == current?.char
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (index % 2 == 0) Arrangement.Start else Arrangement.End) {
                        Column(Modifier.widthIn(max = 232.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (active) Text("你在这里 ↓", color = ExploreGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Surface(onClick = { onLesson(entry) }, enabled = completed || active,
                                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(min = 88.dp)
                                    .shadow(if (active) 10.dp else 4.dp, RoundedCornerShape(25.dp), clip = false,
                                        ambientColor = ExploreGreen.copy(alpha = 0.2f), spotColor = ExploreGreen.copy(alpha = 0.28f))
                                    .semantics { contentDescription = "${if (completed) "重温" else if (active) "学习" else "尚未解锁"}${entry.char}" },
                                shape = RoundedCornerShape(25.dp),
                                color = if (completed) ExploreGold else if (active) ExploreGreen else Color(0xFFE0E5D8)) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Text(entry.char, fontSize = 42.sp, color = if (active) Color.White else ExploreInk)
                                    Column {
                                        Text(entry.pinyin, color = if (active) Color.White else ExploreInk)
                                        Text(entry.words.firstOrNull().orEmpty(), color = if (active) Color.White else ExploreMuted, fontSize = 14.sp)
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            val ink = if (active) Color.White else ExploreGreen
                                            ZiyaIcon(if (completed) ZiyaGlyph.Leaf else if (active) ZiyaGlyph.Pencil else ZiyaGlyph.Lock,
                                                contentDescription = if (completed) "已学会${entry.char}，获得一片叶子" else null,
                                                modifier = if (completed) Modifier.testTag("map-leaf-${entry.char}") else Modifier,
                                                tint = ink)
                                            Text(if (completed) "重温" else if (active) "${(if (entry.char in progress.known) 1 else 0) + (if (entry.char in progress.traced) 1 else 0)} / 2" else "未解锁",
                                                color = ink, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (index != batch.lastIndex) {
                        ExploreTrail(
                            completed = completed,
                            modifier = Modifier.fillMaxWidth().height(34.dp),
                        )
                    }
                }
                ExploreButton(if (canReview) "找字挑战" else "宝箱尚未解锁", canReview,
                    icon = if (canReview) ZiyaGlyph.Chest else ZiyaGlyph.Lock, onClick = onContinue)
            }
        }
        item {
            ExploreCard(index = 3) {
                ExploreSection("我的汉字花园", "已学会 ${learned.size} / ${entries.size} 字 · ${progress.stars} 颗星星")
                ExploreMeter(learned.size, entries.size, "共学会 ${learned.size} 个汉字")
                ZiyaIcon(ZiyaGlyph.Flower, tint = ExploreGreen)
            }
        }
        if (stations.size > 1) item { ExploreSection("小岛小径") }
        itemsIndexed(stations.withIndex().filter { it.index + 1 != chapter }, key = { _, item -> "station-${item.index}" }) { row, indexed ->
            val number = indexed.index + 1
            val old = number < chapter || journey.complete
            ExploreCard(index = row + 4) {
                ExploreSection("第 $number 站 · ${stationTitle(indexed.value.firstOrNull()?.category, number)}", if (old) "重温小径" else "未解锁")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    indexed.value.forEach { entry ->
                        OutlinedButton(onClick = { onLesson(entry) }, enabled = entry.char in progress.known && entry.char in progress.traced,
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp), contentPadding = PaddingValues(4.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(entry.char, fontSize = 26.sp, color = ExploreInk)
                                val earned = entry.char in progress.known && entry.char in progress.traced
                                ZiyaIcon(if (earned) ZiyaGlyph.Leaf else ZiyaGlyph.Lock,
                                    contentDescription = if (earned) "已学会${entry.char}，获得一片叶子" else null,
                                    modifier = if (earned) Modifier.testTag("map-leaf-${entry.char}") else Modifier,
                                    tint = ExploreGreen)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZiyaIcon(ZiyaGlyph.Chest, tint = ExploreGreen)
                    Text(if (number <= ends.size && ends[number - 1] <= progress.reviewedThrough) "已开启" else "待开启", color = ExploreMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun PracticeScreen(
    learned: List<Entry>, onPractice: (String) -> Unit,
    onContinue: () -> Unit = {}, onLesson: (Entry) -> Unit = {}
) {
    LazyColumn(Modifier.fillMaxSize().background(ExploreCream), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { ExploreHeading("一起玩", "小芽的练习小屋", "", index = 0) }
        item {
            ExploreCard(color = ExploreMint, index = 1) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExploreBunny()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (learned.isEmpty()) "先认识一位汉字朋友吧" else "${learned.size} 位汉字朋友，等你来", color = ExploreInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(if (learned.isEmpty()) "探险 → 认字 → 描写" else "每轮最多 5 字", color = ExploreMuted, fontSize = 14.sp)
                    }
                }
                if (learned.isEmpty()) ExploreButton("开始探险", onClick = onContinue)
            }
        }
        itemsIndexed(listOf("pinyin", "word")) { index, mode ->
            ExploreCard(color = if (mode == "pinyin") ExploreMint else ExplorePeach, index = index + 2) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ZiyaIcon(if (mode == "pinyin") ZiyaGlyph.Ear else ZiyaGlyph.Puzzle,
                        modifier = Modifier.size(48.dp), tint = ExploreGreen)
                    ExploreSection(if (mode == "pinyin") "听音找朋友" else "词语拼拼乐")
                }
                ExploreButton(if (learned.isEmpty()) "学会汉字后开启" else if (mode == "pinyin") "开始听音" else "开始拼词", learned.isNotEmpty(),
                    icon = if (learned.isEmpty()) ZiyaGlyph.Lock else ZiyaGlyph.Play) { onPractice(mode) }
            }
        }
        if (learned.isNotEmpty()) item {
            ExploreCard(index = 4) {
                ExploreSection("最近认识的朋友")
                learned.takeLast(8).chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { entry ->
                            OutlinedButton(onClick = { onLesson(entry) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                contentPadding = PaddingValues(4.dp)) { Text(entry.char, fontSize = 24.sp) }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private fun searchKey(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace("ü", "u")

@Composable
fun LibraryScreen(
    entries: List<Entry>, learned: Set<String>, onSpeak: (String) -> Unit, onLesson: (Entry) -> Unit,
    nextChar: String? = null, customChars: Set<String> = emptySet(),
    onDetailOpened: (String) -> Unit = {}, onDetailClosed: () -> Unit = {}
) {
    var filter by rememberSaveable { mutableStateOf("known") }
    var category by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var detailChar by rememberSaveable { mutableStateOf<String?>(null) }
    val queryKey = searchKey(query.trim())
    val visible = entries.filter {
        (when (filter) { "known" -> it.char in learned; "custom" -> it.char in customChars; else -> true }) &&
            (category.isEmpty() || it.category == category) &&
            searchKey(listOf(it.char, it.pinyin).plus(it.words).joinToString(" ")).contains(queryKey)
    }
    LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize().background(ExploreCream),
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(3) }) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ExploreHeading("字卡收藏", "我的汉字朋友", "")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZiyaIcon(ZiyaGlyph.Cards, tint = ExploreGreen)
                    Text("已收集 ${entries.count { it.char in learned }} / ${entries.size} 张", color = ExploreGreen)
                }
                ExploreMeter(entries.count { it.char in learned }, entries.size, "已收集汉字")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("known" to "已收集", "all" to "全部汉字", "custom" to "新朋友").forEach { (id, label) ->
                        FilterChip(selected = filter == id, onClick = { filter = id },
                            label = { Text(label, fontSize = 12.sp) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                    }
                }
                OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text("搜索汉字、拼音、词语") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("清除") } })
                // Wrapping rows keep every category reachable without a horizontally clipped toolbar.
                val choices = listOf("" to "全部分类") + entries.map { it.category }.distinct().map { it to (categories[it] ?: "新朋友") }
                choices.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { (id, label) ->
                            FilterChip(selected = category == id, onClick = { category = id }, label = { Text(label, fontSize = 12.sp) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Text("${visible.size} 张字卡", color = ExploreMuted, fontSize = 12.sp)
            }
        }
        itemsIndexed(visible, key = { _, entry -> entry.char }) { index, entry ->
            val collected = entry.char in learned
            val unlocked = collected || entry.char == nextChar
            Surface(onClick = { detailChar = entry.char; onDetailOpened(entry.char) }, enabled = unlocked, shape = RoundedCornerShape(18.dp),
                color = if (unlocked) ExploreMint else Color(0xFFEDF0E6),
                modifier = Modifier.fillMaxWidth().heightIn(min = 164.dp)
                    .kidEntrance(index = index, staggerMillis = 35, rise = 12.dp)
                    .semantics { contentDescription = "${if (collected) "查看已学习字卡" else if (unlocked) "认识" else "尚未解锁"}${entry.char}" }) {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.pinyin, color = ExploreMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                    Text(entry.char, color = if (unlocked) ExploreInk else ExploreMuted, fontSize = 42.sp)
                    Text(entry.words.firstOrNull().orEmpty(), color = ExploreMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
                    ZiyaIcon(if (collected) ZiyaGlyph.Leaf else if (unlocked) ZiyaGlyph.Play else ZiyaGlyph.Lock,
                        contentDescription = if (collected) "已收集" else if (unlocked) "下一位朋友" else "尚未解锁",
                        tint = ExploreGreen)
                }
            }
        }
        if (visible.isEmpty()) item(span = { GridItemSpan(3) }) {
            ExploreCard(index = 0) {
                ExploreBunny(Modifier.align(Alignment.CenterHorizontally))
                ExploreSection(if (query.isNotBlank()) "换个词找找看" else if (entries.isEmpty()) "新的朋友，还在路上" else "这里还没有字卡",
                    if (query.isNotBlank()) "汉字 · 拼音 · 词语" else "认字 + 描写 → 收集字卡")
                if (query.isNotEmpty() || category.isNotEmpty()) TextButton(onClick = { query = ""; category = "" }) { Text("清除搜索与分类") }
            }
        }
    }
    val detail = entries.firstOrNull { it.char == detailChar && (it.char in learned || it.char == nextChar) }
    // Event-only hooks: no automatic speech on recomposition/restoration and no disposal
    // callback that could stop audio after the next screen has already started speaking.
    val closeDetail = { detailChar = null; onDetailClosed() }
    if (detail != null) Dialog(onDismissRequest = closeDetail) {
        Surface(shape = RoundedCornerShape(26.dp), color = ExploreCream) {
            Column(Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ZiyaIcon(ZiyaGlyph.Cards, tint = ExploreGreen)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExploreBunny()
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(detail.pinyin, color = ExploreMuted, fontSize = 20.sp)
                        Text(detail.char, color = ExploreInk, fontSize = 76.sp)
                    }
                }
                Text(detail.meaning, color = ExploreInk, fontSize = 16.sp)
                ExploreButton("听「${detail.char}」", icon = ZiyaGlyph.Speaker) { onSpeak(detail.char) }
                detail.words.forEach { word ->
                    OutlinedButton(onClick = { onSpeak(word) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .semantics { contentDescription = "朗读$word" }) {
                        ZiyaIcon(ZiyaGlyph.Speaker)
                        Spacer(Modifier.width(8.dp))
                        Text(word)
                    }
                }
                ExploreButton(if (detail.char in learned) "再玩一次" else "认识这个字", icon = ZiyaGlyph.Book) {
                    closeDetail()
                    onLesson(detail)
                }
                TextButton(onClick = closeDetail, modifier = Modifier.heightIn(min = 48.dp)) {
                    ZiyaIcon(ZiyaGlyph.Close)
                    Spacer(Modifier.width(8.dp))
                    Text("关闭字卡")
                }
            }
        }
    }
}

@Composable
fun GardenScreen(entries: List<Entry>, progress: Progress, onReview: (List<Entry>) -> Unit) {
    val batches = progress.stationBatches(entries)
    val ends = batches.runningFold(0) { end, batch -> end + batch.size }.drop(1)
    // Persisted boundaries keep a claimed short final station intact after additions.
    val opened = batches.withIndex().filter { ends[it.index] <= progress.reviewedThrough }
    val flowers = opened.size
    val learned = entries.count { it.char in progress.known && it.char in progress.traced }
    val badges = listOf(
        Triple("初次相遇", "认识第一个汉字", learned > 0),
        Triple("第一朵花", "完成第一站挑战", flowers > 0),
        Triple("汉字好朋友", "认识 10 个汉字", learned >= 10),
        Triple("小小园艺家", "让 5 朵小花盛开", flowers >= 5)
    )
    LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize().background(ExploreCream),
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(3) }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ExploreHeading("挑战 → 开花", "小芽的成长花园", "")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(Triple("$learned", "片叶子", ZiyaGlyph.Leaf),
                        Triple("${progress.stars}", "颗星星", ZiyaGlyph.Star),
                        Triple("$flowers", "朵小花", ZiyaGlyph.Flower)).forEach { (count, label, glyph) ->
                        Surface(Modifier.weight(1f), shape = RoundedCornerShape(16.dp), color = Color(0xFFFFF7E6)) {
                            Column(Modifier.padding(vertical = 16.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                ZiyaIcon(glyph, tint = ExploreGreen)
                                Text(count, fontSize = 22.sp, color = ExploreInk, fontWeight = FontWeight.Bold)
                                Text(label, fontSize = 11.sp, color = ExploreMuted)
                            }
                        }
                    }
                }
                ExploreCard(color = ExploreMint) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExploreBunny()
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(if (flowers > 0) "小花都在为你鼓掌！" else "第一朵小花，等你来", color = ExploreInk, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Text(if (flowers > 0) "点花重温" else "探险 → 挑战 → 开花", color = ExploreMuted, fontSize = 13.sp)
                        }
                    }
                }
                ExploreSection("我的小花田", "$flowers / ${batches.size} 朵已盛开")
                if (batches.isEmpty()) Text("花田还在等第一颗种子。请家长添加汉字朋友，再开启探险。", color = ExploreMuted)
            }
        }
        itemsIndexed(batches.withIndex().toList(), key = { _, item -> "plot-${item.index}" }) { row, (index, batch) ->
            val bloomed = ends[index] <= progress.reviewedThrough
            Surface(onClick = { onReview(batch) }, enabled = bloomed,
                shape = RoundedCornerShape(18.dp), color = if (bloomed) Color(0xFFFFF3CF) else ExploreMint,
                modifier = Modifier.fillMaxWidth().heightIn(min = 154.dp).semantics {
                    contentDescription = "第 ${index + 1} 站，${batch.joinToString("、") { it.char }}，${if (bloomed) "小花已开放，点按重温" else "小花尚未开放"}"
                }.kidEntrance(index = row, staggerMillis = 35, rise = 12.dp)) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZiyaIcon(if (bloomed) ZiyaGlyph.Flower else ZiyaGlyph.Lock,
                        modifier = Modifier.size(48.dp), tint = if (bloomed) Color(0xFFAB7426) else ExploreMuted)
                    Text("第 ${index + 1} 站", color = ExploreInk, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text(batch.joinToString(" · ") { it.char }, color = ExploreInk, fontSize = 15.sp, textAlign = TextAlign.Center)
                    Text(if (bloomed) "点我重温" else "等待开花", color = ExploreMuted, fontSize = 11.sp)
                }
            }
        }
        item(span = { GridItemSpan(3) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExploreSection("成长纪念章")
                badges.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (name, copy, earned) ->
                            ExploreCard(Modifier.weight(1f), if (earned) Color(0xFFFFF3CF) else ExploreMint) {
                                ZiyaIcon(if (earned) ZiyaGlyph.Check else ZiyaGlyph.Lock,
                                    contentDescription = if (earned) "已点亮" else "等待点亮", tint = ExploreGreen)
                                Text(name, color = ExploreInk, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(copy, color = ExploreMuted, fontSize = 12.sp)
                            }
                        }
                    }
                }
                ExploreSection("已开宝箱回顾", if (opened.isEmpty()) "完成挑战，开启宝箱" else null)
                opened.forEach { (index, batch) ->
                    OutlinedButton(onClick = { onReview(batch) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) {
                        ZiyaIcon(ZiyaGlyph.Chest, tint = ExploreGreen)
                        Spacer(Modifier.width(8.dp))
                        Text("回顾第 ${index + 1} 站 · ${batch.joinToString("、") { it.char }}", color = ExploreInk, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
