package com.example.ziya

import android.content.Context
import android.util.AtomicFile
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.*

// Stable instrumentation contract. Stroke counts cover handwriting in the current round.
val StrokeCompletedKey = SemanticsPropertyKey<Int>("StrokeCompleted")
val StrokeTotalKey = SemanticsPropertyKey<Int>("StrokeTotal")
val StrokeRoundKey = SemanticsPropertyKey<Int>("StrokeRound")
val StrokePhaseKey = SemanticsPropertyKey<String>("StrokePhase")
private data class NativeStroke(val outline: Path, val median: List<StrokePoint>)

private object NativeStrokeData {
    private const val MAX_CACHED_CHARS = 6
    private val lock = Any()
    // Access-order LRU: keep recently used characters warm without pinning the whole dictionary.
    private val cache = object : LinkedHashMap<String, List<NativeStroke>>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<NativeStroke>>?): Boolean =
            size > MAX_CACHED_CHARS
    }

    // Entire copy, ZipFile lookup, JSON parsing and SVG parsing run on Dispatchers.IO.
    fun load(context: Context, char: String): List<NativeStroke> = synchronized(lock) {
        cache[char]?.let { return@synchronized it }
        require(char.isNotBlank() && !char.contains('/') && !char.contains('\\'))
        val atomic = AtomicFile(File(context.cacheDir, "native-strokes-v1.zip"))
        if (!atomic.baseFile.exists()) {
            val output = atomic.startWrite()
            try {
                context.assets.open("strokes.zip").use { it.copyTo(output) }
                atomic.finishWrite(output)
            } catch (error: Exception) {
                atomic.failWrite(output)
                throw error
            }
        }
        val json = ZipFile(atomic.baseFile).use { zip ->
            val item = zip.getEntry("$char.json") ?: zip.getEntry("strokes/$char.json")
                ?: error("暂未收录这个字的笔顺")
            require(item.size <= 2_000_000L)
            zip.getInputStream(item).bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        }
        val paths = json.getJSONArray("strokes")
        val medians = json.getJSONArray("medians")
        require(paths.length() in 1..64 && medians.length() == paths.length())
        val data = List(paths.length()) { index ->
            val svg = paths.getString(index)
            require(svg.trimStart().startsWith("M"))
            val points = medians.getJSONArray(index)
            require(points.length() >= 2)
            val median = List(points.length()) { n ->
                val point = points.getJSONArray(n)
                require(point.length() == 2)
                val x = point.getDouble(0).toFloat()
                val y = point.getDouble(1).toFloat()
                require(x.isFinite() && y.isFinite())
                StrokePoint(x, y)
            }
            NativeStroke(PathParser().parsePathString(svg).toPath(), median)
        }
        cache[char] = data
        data
    }
}

/** Hanzi Writer uses a 1024-unit square with baseline -124 and top 900, y upwards. */
@Composable
fun StrokePractice(
    entry: Entry,
    active: Boolean,
    onComplete: () -> Unit,
    modifier: Modifier,
    onReset: () -> Unit = {},
    onSpeak: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    val completeCallback by rememberUpdatedState(onComplete)
    val resetCallback by rememberUpdatedState(onReset)
    val currentlyActive by rememberUpdatedState(active)
    val char = entry.char
    var data by remember(char) { mutableStateOf<List<NativeStroke>?>(null) }
    var failed by remember(char) { mutableStateOf(false) }
    var retry by remember(char) { mutableIntStateOf(0) }
    var round by remember(char) { mutableIntStateOf(1) }
    var completed by remember(char) { mutableIntStateOf(0) }
    var reported by remember(char) { mutableStateOf(false) }
    var ink by remember(char) { mutableStateOf<List<StrokePoint>>(emptyList()) }
    var demo by remember(char) { mutableStateOf(false) }
    var demoIndex by remember(char) { mutableIntStateOf(0) }
    var demoFraction by remember(char) { mutableFloatStateOf(0f) }
    var feedback by remember(char) { mutableStateOf("从圆点出发，沿箭头写。") }
    // Bumped once per accepted stroke so the burst replays; the shell gate is unaffected.
    var burst by remember(char) { mutableIntStateOf(0) }
    // Explicit restarts clear the canvas before the shell is told to close its completion gate.
    // Persisted `traced` records stay untouched here; that state belongs to the shell.
    fun resetProgress(status: String) {
        round = 1
        completed = 0
        reported = false
        demo = false
        demoIndex = 0
        demoFraction = 0f
        ink = emptyList()
        feedback = status
        resetCallback()
    }
    LaunchedEffect(char, retry) {
        data = null
        failed = false
        try {
            data = withContext(Dispatchers.IO) { NativeStrokeData.load(context, char) }
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (_: Exception) { failed = true }
    }
    LaunchedEffect(active) {
        if (!active) { ink = emptyList(); demo = false }
    }
    LaunchedEffect(demo, active, data) {
        if (demo && active) {
            try {
                // Demo playback only animates guides. It never advances `completed` or calls
                // onComplete, so the shell gate stays closed until real handwriting happens.
                for (i in data.orEmpty().indices) {
                    demoIndex = i
                    for (frame in 0..30) { demoFraction = frame / 30f; delay(25) }
                    delay(180)
                }
                feedback = "轮到你啦！从圆点开始。"
            } finally { demo = false; demoFraction = 0f }
        }
    }
    val strokes = data.orEmpty()
    val total = strokes.size
    val phase = when {
        failed -> "unavailable"
        data == null -> "loading"
        !active -> "paused"
        demo -> "demo"
        total > 0 && completed >= total -> "complete"
        else -> "tracing"
    }
    val green = Color(0xFF34765A)
    val orange = Color(0xFFE29A50)
    val finished = phase == "complete"
    val burstProgress = rememberBurstProgress(active = burst > 0, durationMillis = if (finished) 1000 else 650)
    BoxWithConstraints(modifier.background(Color(0xFFFAFBF5), RoundedCornerShape(24.dp)).padding(12.dp)) {
        // Reserve space for status + buttons. Never crop a square into a short rectangle.
        val availableHeight = if (constraints.hasBoundedHeight) (maxHeight - 182.dp).coerceAtLeast(1.dp) else 320.dp
        val side = minOf(maxWidth, availableHeight, 320.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("跟着写「$char」两遍", color = Color(0xFF173F31), style = MaterialTheme.typography.titleMedium)
            Box(Modifier.size(side)) {
            Canvas(Modifier.size(side).testTag("stroke-canvas")
                .background(Color.White, RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFFDCE5D8), RoundedCornerShape(16.dp))
                .semantics {
                    contentDescription = "「$char」逐笔跟写田字格"
                    stateDescription = "$phase；第 $round/2 遍；已跟写 $completed 笔，共 $total 笔"
                    this[StrokeCompletedKey] = completed
                    this[StrokeTotalKey] = total
                    this[StrokeRoundKey] = round
                    this[StrokePhaseKey] = phase
                    if (!active || demo || total == 0 || completed >= total) disabled()
                }
                .pointerInput(char, active, demo, round, completed, data) {
                    if (!active || demo || strokes.isEmpty() || completed >= strokes.size) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        // Re-read the target after the down event: two quick consecutive gestures must
                        // never index past the last stroke while recomposition is still pending.
                        val target = strokes.getOrNull(completed)?.median ?: return@awaitEachGesture
                        if (!currentlyActive || demo || completed >= strokes.size) return@awaitEachGesture
                        val id = down.id
                        val scale = size.width * .85f / 1024f
                        val padding = size.width * .075f
                        // Exact inverse of map() below: screen = (pad + s*x, pad + (900 - y)*s).
                        fun point(p: Offset) = StrokePoint((p.x - padding) / scale, 900f - (p.y - padding) / scale)
                        val samples = mutableListOf(point(down.position))
                        var invalid = false
                        down.consume()
                        ink = samples.toList()
                        try {
                            var released = false
                            while (!released) {
                                // Capture and consume at Initial so the surrounding vertical scroll
                                // cannot steal a valid handwriting gesture on a real phone.
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.size != 1) invalid = true
                                val change = event.changes.firstOrNull { it.id == id }
                                if (change != null) {
                                    if (change.position.x !in 0f..size.width.toFloat() || change.position.y !in 0f..size.height.toFloat()) invalid = true
                                    if (samples.size < 4096) samples.add(point(change.position)) else invalid = true
                                    released = !change.pressed
                                } else released = true
                                event.changes.forEach { it.consume() }
                                ink = if (invalid) emptyList() else samples.toList()
                            }
                            if (!invalid && currentlyActive && !demo && completed < strokes.size &&
                                StrokeMatcher.matches(samples, target)
                            ) {
                                completed++
                                burst++
                                if (completed == strokes.size) {
                                    if (round == 1) {
                                        round = 2
                                        completed = 0
                                        feedback = "第一遍写完啦！再写一遍。"
                                    } else {
                                        feedback = "两遍都写完啦！"
                                        if (!reported) { reported = true; completeCallback() }
                                    }
                                } else feedback = "真棒！找下一个圆点。"
                            } else if (!invalid) feedback = "再试试：一根手指，沿箭头写。"
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            // A cancelled gesture is never credited as a finished stroke.
                            throw cancel
                        } finally {
                            ink = emptyList()
                        }
                    }
                }) {
                val s = size.width * .85f / 1024f
                val pad = size.width * .075f
                fun map(p: StrokePoint) = Offset(pad + p.x * s, pad + (900f - p.y) * s)
                fun line(points: List<StrokePoint>, color: Color, width: Float) {
                    if (points.size < 2) return
                    val path = Path().apply {
                        val first = map(points.first()); moveTo(first.x, first.y)
                        points.drop(1).forEach { val p = map(it); lineTo(p.x, p.y) }
                    }
                    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round))
                }
                drawLine(Color(0xFFE5EADF), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height))
                drawLine(Color(0xFFE5EADF), Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
                strokes.forEachIndexed { index, stroke ->
                    // Android/Compose SVG parser outputs Hanzi Writer units (y up, -124..900).
                    // Matrix uses row-vector math: translate then scale gives
                    // x' = pad + s*x and y' = pad + (900 - y)*s, exactly matching map()
                    // and the inverse used by the pointer sampler above. No font approximation.
                    val transformed = Path().apply {
                        addPath(stroke.outline)
                        transform(androidx.compose.ui.graphics.Matrix().apply {
                            translate(pad, pad + 900f * s)
                            scale(s, -s)
                        })
                    }
                    val filled = if (demo) index < demoIndex else index < completed
                    drawPath(transformed, if (filled) green else Color(0xFFDEE6DA))
                }
                if (demo && demoIndex < total) {
                    val points = StrokeMatcher.resample(strokes[demoIndex].median, 80)
                    line(points.take((points.size * demoFraction).toInt().coerceAtLeast(1)), green, 25f * s)
                } else if (completed < total) {
                    val guide = strokes[completed].median
                    line(guide, orange.copy(alpha = .65f), 8f * s)
                    drawCircle(orange, 20f * s, map(guide.first()))
                    val sampled = StrokeMatcher.resample(guide, 20)
                    val tip = map(sampled[5]); val previous = map(sampled[3])
                    val angle = atan2(tip.y - previous.y, tip.x - previous.x)
                    val arm = 32f * s
                    for (delta in listOf(-.6f, .6f)) {
                        drawLine(orange, tip, tip - Offset(cos(angle + delta) * arm, sin(angle + delta) * arm), 10f * s, StrokeCap.Round)
                    }
                }
                line(ink, green, 18f * s)
            }
            // Sparks ride above the grid and stay out of the accessibility tree.
            KidSparkBurst(progress = burstProgress, modifier = Modifier.matchParentSize())
            }
            Text("第 $round/2 遍 · 已跟写 $completed 笔，共 $total 笔", Modifier.kidPop(trigger = burst).testTag("stroke-progress").semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(completed.toFloat(), 0f..max(1, total).toFloat(), max(0, total - 1))
            }, color = green)
            Text(when {
                failed -> "笔顺没准备好，请重试。"
                data == null -> "笔顺准备中…"
                !active -> "暂停中，进度已保留。"
                demo -> "先看笔顺，演示不算完成。"
                else -> feedback
            }, Modifier.testTag("stroke-status").semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, minLines = 2)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (failed) {
                    Button(onClick = { retry++ }, enabled = active,
                        modifier = Modifier.heightIn(min = 48.dp)) {
                        ZiyaIcon(ZiyaGlyph.Replay, modifier = Modifier.size(24.dp))
                        Text("重试")
                    }
                } else {
                    Button(onClick = {
                        // Demo still resets the shell gate; only handwriting completes it.
                        resetProgress("先看笔顺，演示不算完成。")
                        demoIndex = 0
                        demoFraction = 0f
                        demo = true
                    }, enabled = active && total > 0 && !demo,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("stroke-demo"),
                        contentPadding = PaddingValues(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = green)) {
                        ZiyaIcon(ZiyaGlyph.Play, modifier = Modifier.size(24.dp))
                        Text(if (demo) "演示中" else "演示")
                    }
                    OutlinedButton(onClick = {
                        resetProgress("从第一笔的圆点开始。")
                    }, enabled = active && total > 0 && !demo,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("stroke-replay"),
                        contentPadding = PaddingValues(8.dp)) {
                        ZiyaIcon(ZiyaGlyph.Replay, modifier = Modifier.size(24.dp))
                        Text("重写")
                    }
                }
                OutlinedButton(onClick = onSpeak, enabled = active,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("stroke-audio")
                        .semantics { contentDescription = "听跟写说明" },
                    contentPadding = PaddingValues(12.dp)) {
                    ZiyaIcon(ZiyaGlyph.Speaker, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}
