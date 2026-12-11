package com.example.ziya

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.graphics.PathParser
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.ZipFile

/** The JSON remains the source of truth, including all three original captions. */
data class StoryContent(
    val kind: String,
    val scene: String,
    val frames: List<String>,
    val sketch: List<String> = emptyList(),
    val parts: List<String> = emptyList(),
    val vertical: Boolean = false,
    val count: Int = 0,
    val durationMs: Long = 6000L,
) {
    val label: String get() = when (kind) {
        "pictograph" -> "看图变字"
        "components" -> "部件拼字"
        "count" -> "数一数"
        else -> "词语联想"
    }
}

/** Strict shared parser for packaged and downloaded story records. */
internal fun parseStoryContent(value: JSONObject): StoryContent {
    require(value.toString().length <= MAX_STORY_BYTES) { "Story payload too large" }
    for (field in listOf("kind", "scene", "layout")) {
        if (value.has(field)) require(value.get(field) is String) { "Invalid $field type" }
    }
    for (field in listOf("frames", "sketch", "parts")) {
        if (value.has(field)) require(value.get(field) is JSONArray) { "Invalid $field type" }
    }
    for (field in listOf("count", "durationMs")) {
        if (value.has(field)) require(value.get(field) is Int || value.get(field) is Long) { "Invalid $field type" }
    }
    val kind = value.getString("kind")
    require(kind in setOf("meaning", "pictograph", "components", "count")) { "Unknown story kind" }
    val scene = value.getString("scene")
    require(scene.matches(Regex("[a-z][a-z0-9-]{0,62}"))) { "Invalid scene id" }
    val framesJson = value.getJSONArray("frames")
    require(framesJson.length() == 3) { "Exactly three captions required" }
    val frames = framesJson.stringsStrict(160)
    require(frames.all { it.isNotBlank() && it.length <= 120 }) { "Invalid caption" }
    val sketch = value.optJSONArray("sketch").stringsStrict(2048)
    require(sketch.size <= 8 && sketch.sumOf { it.length } <= 8192) { "Sketch complexity exceeded" }
    sketch.forEach { data ->
        validateSketchPath(data)
    }
    val parts = value.optJSONArray("parts").stringsStrict(16)
    require(parts.size <= 4 && parts.all { it.isNotBlank() }) { "Invalid components" }
    val layout = value.optString("layout", "horizontal")
    require(layout == "horizontal" || layout == "vertical") { "Invalid component layout" }
    val rawCount = if (kind == "count") value.getLong("count") else value.optLong("count", 0)
    require(rawCount in 0L..10L) { "Invalid count" }
    require(kind != "count" || rawCount in 1L..10L) { "Count stories require a positive count" }
    val count = rawCount.toInt()
    val duration = value.optLong("durationMs", 6000L)
    require(duration in 3000L..12000L) { "Invalid duration" }
    require(kind != "pictograph" || sketch.isNotEmpty()) { "Pictograph requires paths" }
    require(kind != "components" || parts.size in 2..4) { "Components require parts" }
    return StoryContent(kind, scene, frames, sketch, parts, layout == "vertical", count, duration)
}

private const val MAX_STORY_BYTES = 16 * 1024

// Only numeric SVG path data reaches Android's native PathParser. No markup,
// URLs, scripts or external resources are interpreted by this renderer.
private fun validateSketchPath(data: String) {
    require(data.isNotBlank() && data.length <= 2048)
    val tokenPattern = Regex("[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][-+]?[0-9]+)?")
    val matches = tokenPattern.findAll(data).toList()
    require(matches.size in 1..512)
    var end = 0
    for (match in matches) {
        require(data.substring(end, match.range.first).all { it.isWhitespace() || it == ',' }) { "Invalid path syntax" }
        end = match.range.last + 1
    }
    require(data.substring(end).all { it.isWhitespace() })
    val tokens = matches.map { it.value }
    require(tokens.first() == "M" || tokens.first() == "m")
    var index = 0
    var commands = 0
    while (index < tokens.size) {
        val command = tokens[index++].singleOrNull()
        require(command != null && command in "MmLlHhVvCcSsQqTtAaZz")
        require(++commands <= 128)
        val arity = when (command.uppercaseChar()) {
            'Z' -> 0
            'H', 'V' -> 1
            'M', 'L', 'T' -> 2
            'S', 'Q' -> 4
            'C' -> 6
            else -> 7
        }
        val start = index
        while (index < tokens.size && tokens[index].first() !in "MmLlHhVvCcSsQqTtAaZz") {
            val number = tokens[index].toFloatOrNull()
            require(number != null && number.isFinite() && kotlin.math.abs(number) <= 2048f)
            if (command.uppercaseChar() == 'A') {
                val position = (index - start) % 7
                if (position == 0 || position == 1) require(number >= 0f)
                if (position == 3 || position == 4) require(tokens[index] == "0" || tokens[index] == "1")
            }
            index++
        }
        require(if (arity == 0) index == start else index > start && (index - start) % arity == 0) { "Invalid path arguments" }
    }
    require(runCatching { PathParser.createPathFromPathData(data) }.getOrNull() != null) { "Invalid vector path" }
}

internal object StoryAssets {
    private var packaged: Map<String, StoryContent>? = null
    private val images = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount.coerceAtLeast(1)
    }

    @Synchronized
    fun story(context: android.content.Context, entry: Entry, content: ContentSnapshot): StoryContent {
        content.stories[entry.char]?.let { return it }
        if (packaged == null) {
            packaged = runCatching {
                val root = JSONObject(context.assets.open("character-stories.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
                buildMap {
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val char = keys.next()
                        runCatching { put(char, parseStoryContent(root.getJSONObject(char))) }
                    }
                }
            }.getOrNull()
        }
        return packaged?.get(entry.char) ?: StoryContent("meaning", "book", listOf(
            entry.words.firstOrNull().orEmpty().ifBlank { entry.char },
            entry.meaning.ifBlank { "一起认识“${entry.char}”。" }, "一起读：“${entry.char}”。",
        ))
    }

    @Synchronized
    fun image(context: android.content.Context, name: String, content: ContentSnapshot): Bitmap? {
        val safe = name.takeIf { it.matches(Regex("[a-z][a-z0-9-]{0,62}")) } ?: "book"
        val key = "${content.version}:$safe"
        images.get(key)?.let { return it }
        val bitmap = content.archive?.takeIf { safe in content.scenes }?.let { archive -> runCatching {
            ZipFile(archive).use { zip -> zip.getEntry("story-icons/$safe.png")?.let { entry ->
                require(!entry.isDirectory && entry.size in 1..4_194_304)
                zip.getInputStream(entry).use(BitmapFactory::decodeStream)
            } }
        }.getOrNull() } ?: runCatching {
            context.assets.open("story-icons/$safe.png").use(BitmapFactory::decodeStream)
        }.getOrNull() ?: if (safe != "book") image(context, "book", content) else null
        if (bitmap != null) images.put(key, bitmap)
        return bitmap
    }
}

private fun JSONArray?.stringsStrict(maxLength: Int): List<String> = if (this == null) emptyList() else {
    require(length() <= 32)
    List(length()) { index -> get(index).also { require(it is String) }.toString().also { require(it.length <= maxLength) } }
}
