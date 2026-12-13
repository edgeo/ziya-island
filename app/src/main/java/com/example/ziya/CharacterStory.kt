package com.example.ziya

import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.min

private val StoryGreen = Color(0xFF34765A)
private val StoryInk = Color(0xFF173F31)
private val StoryCream = Color(0xFFFAFBF5)

@Composable
fun CharacterStory(
    entry: Entry,
    active: Boolean,
    onSpeak: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: ContentSnapshot = ContentSnapshot(),
    soundEnabled: Boolean = true,
    onNarrate: (String, (Boolean) -> Unit) -> Unit = { text, complete ->
        onSpeak(text)
        complete(false) // Legacy callers have no speech completion signal: use the timer.
    },
    onStopSpeech: () -> Unit = {},
    pauseRevision: Int = 0,
    reducedMotion: Boolean = false,
    onReducedMotionChange: (Boolean) -> Unit = {},
    /** Child mode: no captions, no settings row, and touch targets sized for small fingers. */
    kid: Boolean = false,
) {
    val context = LocalContext.current
    val systemReduced = systemAnimationsDisabled(context)
    // The app owns the saved preference so it also applies to collection rewards.
    val reduced = reducedMotion || systemReduced
    // Loading and playback state belong to one entry. Re-keying disposes the old
    // story, image and timer together, so a new entry cannot show the previous
    // character's frames or keep updating its elapsed time.
    key(entry, content.version) {
        val story by produceState<StoryContent?>(null, entry, content.version) {
            value = withContext(Dispatchers.IO) { StoryAssets.story(context, entry, content) }
        }
        val loadedStory = story
        val image by produceState<Bitmap?>(null, loadedStory?.scene, content.version) {
            value = loadedStory?.let { withContext(Dispatchers.IO) { StoryAssets.image(context, it.scene, content) } }
        }
        var frame by rememberSaveable(entry.char) { mutableStateOf(0) }
        var elapsed by rememberSaveable(entry.char) { mutableStateOf(0L) }
        var playing by rememberSaveable(entry.char) { mutableStateOf(true) }
        var finished by rememberSaveable(entry.char) { mutableStateOf(false) }
        var manualPose by rememberSaveable(entry.char) { mutableStateOf(false) }
        var listening by remember { mutableStateOf(false) }
        var request by remember { mutableStateOf(0) }
        val narrate by rememberUpdatedState(onNarrate)
        val stopSpeech by rememberUpdatedState(onStopSpeech)
        val enabled = active
        var lastPauseRevision by remember { mutableStateOf(pauseRevision) }

        // Invalidate immediately on user actions, before effect cancellation runs.
        // Speech callbacks only complete their own deferred, never mutate story state.
        fun stopPlayback() {
            request++
            playing = false
            listening = false
            stopSpeech()
        }
        DisposableEffect(enabled, pauseRevision) {
            // A pause/resume can coalesce into active=true before recomposition.
            // Still invalidate the narration whose voice request was stopped on pause.
            if (!enabled || lastPauseRevision != pauseRevision) stopPlayback()
            lastPauseRevision = pauseRevision
            onDispose { stopPlayback() }
        }
        DisposableEffect(soundEnabled) {
            onDispose { stopSpeech() }
        }
        // Capture restart inputs during composition, not after the coroutine is scheduled.
        val playbackFrame = frame
        val playbackPlaying = playing
        val playbackListening = listening
        val playbackRequest = request
        LaunchedEffect(enabled, pauseRevision, playbackPlaying, playbackListening, playbackFrame, loadedStory, playbackRequest, soundEnabled) {
            val current = loadedStory ?: return@LaunchedEffect
            if (!enabled || (!playbackPlaying && !playbackListening)) return@LaunchedEffect
            val automatic = playbackPlaying
            val generation = playbackRequest
            if (request != generation) return@LaunchedEffect
            val completion = CompletableDeferred<Boolean>()
            try {
                if (soundEnabled) {
                    try {
                        narrate(current.frames[playbackFrame]) { success -> completion.complete(success) }
                    } catch (_: Exception) {
                        completion.complete(false)
                    }
                } else completion.complete(false)

                if (!automatic) {
                    completion.await()
                    if (request == generation) listening = false
                    return@LaunchedEffect
                }
                val duration = (current.durationMs / 3).coerceAtLeast(0L)
                // Only these renderer branches animate. Reduced motion renders a
                // completed pose, but does not change narration or fallback timing.
                val animationDuration = when {
                    playbackFrame != 1 -> 0L
                    current.kind == "pictograph" ->
                        if (current.sketch.isEmpty()) 0L else (current.sketch.size - 1) * 70L + 500L
                    current.kind == "components" -> 700L
                    else -> 0L
                }
                var previous = SystemClock.uptimeMillis()
                while (request == generation && playing && enabled) {
                    val result = if (completion.isCompleted) completion.await() else null
                    val ready = when (result) {
                        true -> elapsed >= animationDuration
                        false -> elapsed >= maxOf(duration, animationDuration)
                        null -> false
                    }
                    if (ready) {
                        elapsed = 0L
                        if (playbackFrame < 2) frame = playbackFrame + 1 else {
                            finished = true
                            playing = false
                        }
                        break
                    }
                    delay(32)
                    val now = SystemClock.uptimeMillis()
                    elapsed += now - previous
                    previous = now
                }
            } finally {
                completion.cancel() // Late callbacks cannot complete a later request.
            }
        }
        val content = loadedStory
        val caption = content?.frames?.get(frame).orEmpty()
        val configuration = LocalConfiguration.current
        val compactKid = kid && configuration.screenWidthDp < 600 &&
            configuration.screenWidthDp < configuration.screenHeightDp
        val controlSize = when {
            compactKid -> 52.dp
            kid -> 72.dp
            else -> 48.dp
        }
        val stageHeight = if (!compactKid && configuration.screenHeightDp < 640) 170.dp else 190.dp
        fun selectFrame(index: Int) {
            stopPlayback()
            frame = index
            elapsed = 0L
            finished = false
            manualPose = true
        }
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = StoryCream),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    if (!kid) Text(content?.label ?: "汉字故事", color = StoryGreen, fontSize = 14.sp,
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                    TextButton(
                        enabled = enabled && content != null,
                        onClick = {
                            val resume = !playing
                            stopPlayback()
                            if (resume) {
                                if (finished) frame = 0
                                elapsed = 0L
                                finished = false
                                manualPose = false
                                playing = true
                            }
                        },
                        modifier = Modifier.size(controlSize).semantics {
                            contentDescription = if (playing) "暂停" else "播放"
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = StoryGreen),
                    ) {
                        ZiyaIcon(if (playing) ZiyaGlyph.Pause else ZiyaGlyph.Play,
                            contentDescription = null)
                    }
                    TextButton(enabled = enabled && content != null, onClick = {
                        stopPlayback()
                        frame = 0
                        elapsed = 0L
                        finished = false
                        manualPose = false
                        playing = true
                    }, modifier = Modifier.size(controlSize).semantics { contentDescription = "重播" },
                        colors = ButtonDefaults.textButtonColors(contentColor = StoryGreen)) {
                        ZiyaIcon(ZiyaGlyph.Replay, contentDescription = null)
                    }
                }
                Canvas(
                    Modifier.fillMaxWidth().height(stageHeight).clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFFFFF8ED))
                        .semantics { contentDescription = "${entry.char}的${content?.label ?: "故事"}，第${frame + 1}幅，共三幅" },
                ) {
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        val scale = min(size.width / 240f, size.height / 200f)
                        native.save()
                        native.translate((size.width - 240f * scale) / 2f, (size.height - 200f * scale) / 2f)
                        native.scale(scale, scale)
                        if (content != null) drawStoryFrame(native, content, entry, image, frame, elapsed, reduced || manualPose)
                        else drawStoryBook(native)
                        native.restore()
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, androidx.compose.ui.Alignment.CenterHorizontally),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    repeat(3) { index ->
                        val selected = frame == index
                        Box(
                            Modifier
                                .size(controlSize)
                                .clickable(enabled = enabled && content != null, role = Role.Button) { selectFrame(index) }
                                .testTag("story-dot-${index + 1}")
                                .semantics {
                                    contentDescription = "第${index + 1}幅"
                                    this.selected = selected
                                },
                            contentAlignment = androidx.compose.ui.Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(if (selected) 30.dp else 24.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) StoryGreen else Color(0xFFD9E4D5))
                            )
                        }
                    }
                }
                if (!kid) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(
                            caption, color = StoryInk, fontSize = 15.sp,
                            lineHeight = 23.sp,
                            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        TextButton(enabled = enabled && content != null && soundEnabled, onClick = {
                            stopPlayback()
                            listening = true
                        }, modifier = Modifier.size(48.dp).semantics { contentDescription = "朗读" },
                            colors = ButtonDefaults.textButtonColors(contentColor = StoryGreen)) {
                            ZiyaIcon(ZiyaGlyph.Speaker, contentDescription = null)
                        }
                    }
                }
                // A custom fallback already uses the meaning as its caption; do not
                // show (and therefore re-read) the same sentence a second time.
                if (!kid && content?.kind == "meaning" && frame == 1 && entry.meaning.isNotBlank() &&
                    caption.trim() != entry.meaning.trim()
                ) {
                    Text(entry.meaning, color = StoryGreen, fontSize = 14.sp, lineHeight = 21.sp)
                }
                if (!kid) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(if (systemReduced) "已遵循系统：减少动态" else "减少动态效果",
                            color = StoryGreen, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = reduced, enabled = !systemReduced,
                            onCheckedChange = onReducedMotionChange,
                            modifier = Modifier.semantics { contentDescription = "减少动态效果" })
                    }
                }
            }
        }
    }
}

internal fun drawStoryFrame(
    canvas: AndroidCanvas, story: StoryContent, entry: Entry, image: Bitmap?,
    frame: Int, elapsed: Long, staticPose: Boolean,
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(52, 118, 90)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.CENTER
    }
    if (frame == 2) {
        paint.textSize = 148f
        val baseline = 100f - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(entry.char, 120f, baseline, paint)
        return
    }
    when {
        story.kind == "count" -> {
            repeat(story.count) { index ->
                val columns = min(story.count, 5)
                val x = 120f + (index % columns - (columns - 1) / 2f) * 40f
                val y = if (story.count > 5) 62f + index / 5 * 70f else 92f
                paint.color = if (index % 2 == 0) 0xFF7B9E62.toInt() else 0xFFE3AD55.toInt()
                canvas.drawOval(RectF(x - 13, y - 17, x + 13, y + 17), paint)
                paint.color = 0xFFFFF8E6.toInt()
                paint.strokeWidth = 2f
                canvas.drawLine(x - 5, y + 7, x + 5, y - 7, paint)
                if (frame == 1) {
                    paint.color = 0xFF34765A.toInt()
                    paint.textSize = 18f
                    canvas.drawText("${index + 1}", x, y + 39, paint)
                }
            }
        }
        frame == 1 && story.kind == "pictograph" -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            story.sketch.forEachIndexed { index, data ->
                val path = runCatching { PathParser.createPathFromPathData(data) }.getOrNull()
                if (path != null) {
                    val fraction = if (staticPose) 1f else ((elapsed - index * 70L) / 500f).coerceIn(0f, 1f)
                    if (fraction >= 1f) canvas.drawPath(path, paint)
                    else if (fraction > 0f) {
                        val measure = PathMeasure(path, false)
                        val partial = Path()
                        measure.getSegment(0f, measure.length * fraction, partial, true)
                        canvas.drawPath(partial, paint)
                    }
                }
            }
        }
        frame == 1 && story.kind == "components" -> {
            val linear = if (staticPose) 1f else (elapsed / 700f).coerceIn(0f, 1f)
            val joined = 1f - (1f - linear) * (1f - linear)
            // The vertical layout uses smaller type to leave both components visible
            // even on the 170dp stage; neither is clipped at its starting position.
            paint.textSize = if (story.vertical) 64f else 76f
            story.parts.forEachIndexed { index, part ->
                val offset = index - (story.parts.size - 1) / 2f
                val distance = if (story.vertical) 100f - joined * 38f else 120f - joined * 50f
                val x = 120f + if (story.vertical) 0f else offset * distance
                val y = 100f + if (story.vertical) offset * distance else 0f
                paint.color = if (index % 2 == 0) 0xFF397452.toInt() else 0xFFB57B35.toInt()
                canvas.drawText(part, x, y - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
        else -> {
            val association = story.kind == "meaning" && frame == 1
            canvas.save()
            if (association) {
                canvas.translate(28.8f, -7f)
                canvas.scale(.76f, .76f)
            }
            if (image != null) canvas.drawBitmap(image, null, RectF(0f, 0f, 240f, 200f), paint)
            else drawStoryBook(canvas)
            canvas.restore()
            if (association) {
                paint.color = 0xFFFFF8E9.toInt()
                canvas.drawRoundRect(RectF(12f, 149f, 228f, 194f), 14f, 14f, paint)
                val word = entry.words.firstOrNull().orEmpty().ifBlank { entry.char }
                paint.textSize = 28f
                // Fit longer candidate phrases without truncating them.
                if (paint.measureText(word) > 198f) paint.textSize *= 198f / paint.measureText(word)
                paint.textAlign = Paint.Align.LEFT
                var x = 120f - paint.measureText(word) / 2f
                val letters = word.codePoints().toArray()
                letters.forEach { code ->
                    val letter = String(Character.toChars(code))
                    paint.color = if (letter == entry.char) 0xFFB67D35.toInt() else 0xFF286347.toInt()
                    canvas.drawText(letter, x, 180f, paint)
                    x += paint.measureText(letter)
                }
            }
        }
    }
}

/** Also keeps the fallback usable if a scene PNG has not yet been packaged. */
private fun drawStoryBook(canvas: AndroidCanvas) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3.5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val outline = PathParser.createPathFromPathData(
        "M32 52 C62 43 91 46 120 62 C149 46 178 43 208 52 L208 160 C177 151 147 154 120 170 C93 154 63 151 32 160 Z"
    ) ?: return
    paint.color = 0xFFFFF3D9.toInt()
    canvas.drawPath(outline, paint)
    paint.color = 0xFF285743.toInt()
    paint.style = Paint.Style.STROKE
    canvas.drawPath(outline, paint)
    canvas.drawLine(120f, 62f, 120f, 170f, paint)
    paint.color = 0xFF98B69A.toInt()
    for (y in listOf(77f, 101f, 125f)) {
        canvas.drawLine(49f, y, 98f, y + 9, paint)
        canvas.drawLine(142f, y + 9, 191f, y, paint)
    }
}

@Composable
internal fun systemAnimationsDisabled(context: Context): Boolean {
    fun readDisabled(): Boolean = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)
    var disabled by remember(context) { mutableStateOf(readDisabled()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { disabled = readDisabled() }
        }
        context.contentResolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
        )
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return disabled
}

