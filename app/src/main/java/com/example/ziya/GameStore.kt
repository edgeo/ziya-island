package com.example.ziya

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Learning progress plus the installed content route. Approved legacy entries are kept in the
 * document; downloaded content lives only in the ContentRepository cache, so applying an update
 * never rewrites the learning save. A rejected or foreign save is never silently replaced and no
 * model credentials are stored.
 */
class GameStore(context: Context, initialContent: ContentSnapshot = ContentSnapshot()) {
    private val assets = context.applicationContext.assets
    private val preferences = runCatching {
        context.applicationContext.getSharedPreferences("ziya-island", Context.MODE_PRIVATE)
    }.getOrNull()
    private val key = "ziya-island:v1"
    private val storageWarning = "本地存储不可用或空间不足，进度暂时无法保存，仍可继续游戏。"
    private val corruptWarning = "本地存档损坏或版本不受支持，原始数据已保留，已拒绝覆盖；仍可继续游戏。"
    private val inconsistentWarning = "本地存档进度与已学字库不一致，原始数据已保留，已从空起点开始；仍可继续游戏。"
    private val contentWarning = "在线内容缓存不可用，已改用内置内容；原有学习进度不会被覆盖。"
    private val restoreWarning = "需要重新下载在线内容以恢复学习进度。"
    private var protectedSave = false
    private var pendingRestore: JSONObject? = null
    private var pendingReviewedThrough = 0
    private var loadedRaw: String? = null
    private val builtin: List<Entry> = readArray("characters.json").objects(1000).map(::parseEntry)
    private val builtinByChar: Map<String, Entry> = builtin.associateBy { it.char }
    val builtinChars: Set<String> = builtinByChar.keys
    /** Scene id per packaged character: lets picture questions avoid same-picture distractors. */
    private val packagedScenes: Map<String, String> by lazy {
        runCatching {
            val root = JSONObject(assetText("character-stories.json"))
            buildMap {
                val keys = root.keys()
                while (keys.hasNext()) {
                    val char = keys.next()
                    runCatching { root.getJSONObject(char).optString("scene").takeIf { it.isNotBlank() } }
                        .getOrNull()?.let { put(char, it) }
                }
            }
        }.getOrDefault(emptyMap())
    }
    private var custom: List<Entry> = emptyList()

    // A single immutable view lets IO validation read a consistent installed route without
    // touching Compose state. Legacy entries remain independent of remote metadata overrides.
    private data class Installed(val content: ContentSnapshot, val route: List<Entry>)
    @Volatile private var installed = Installed(ContentSnapshot(), builtin)
    private val readingTable by lazy { JSONObject(assetText("pinyin-readings.json")) }
    private val strokeChars by lazy { readArray("stroke-characters.json").strings(100000).toSet() }
    private val phraseTable by lazy {
        // Optional phrase asset. Do not parse it until parent validation needs contextual readings.
        val text = try { assetText("pinyin-phrases.json") } catch (_: java.io.FileNotFoundException) { null }
        if (text == null) emptyMap() else JSONObject(text).let { obj ->
            obj.keys().asSequence().associateWith { obj.getJSONArray(it).strings() }
        }
    }
    private val rules = GameRules(
        readings = { char -> readingTable.optJSONArray(char)?.strings().orEmpty() },
        hasStrokes = { it in strokeChars }, phrases = { phraseTable },
        // Match StoryAssets.story, which prefers an installed remote story over the packaged one.
        sceneOf = { char -> installed.content.stories[char]?.scene ?: packagedScenes[char] }
    )

    var entries: List<Entry> by mutableStateOf(builtin)
        private set
    var progress: Progress by mutableStateOf(Progress())
        private set
    var content: ContentSnapshot by mutableStateOf(ContentSnapshot())
        private set
    var warning: String? by mutableStateOf(null)
        private set

    init {
        try {
            val prefs = preferences ?: error("preferences unavailable")
            loadedRaw = prefs.getString(key, null)
        } catch (_: Exception) {
            protectedSave = true
            warning = storageWarning
        }
        val root = if (!protectedSave && loadedRaw != null) {
            try {
                JSONObject(loadedRaw!!).also { custom = decodeCustom(it) }
            } catch (_: Exception) {
                protectedSave = true
                warning = corruptWarning
                null
            }
        } else null
        val base = merge(ContentSnapshot())
        installed = Installed(ContentSnapshot(), base)
        entries = base
        // Remote characters must exist before checking a saved reviewedThrough that crosses the
        // bundled/legacy boundary. Content details never live in the learning document.
        if (runCatching { applyContent(initialContent) }.isFailure) {
            content = ContentSnapshot()
            installed = Installed(ContentSnapshot(), base)
            entries = base
            warning = contentWarning
        }
        if (root != null) {
            try {
                progress = decodeProgress(root, entries)
            } catch (_: InconsistentSave) {
                protectedSave = true
                warning = inconsistentWarning
            } catch (_: Exception) {
                // The installed route may be temporarily shorter than the save (for example when
                // the online content cache is missing). Keep the document and retry once content
                // loads; only otherwise-valid documents with a too-long reviewed prefix qualify.
                val deferred = runCatching {
                    decodeProgress(root, entries, allowShortRoute = true)
                }.getOrNull()
                if (deferred != null && deferred.reviewedThrough > entries.size) {
                    pendingRestore = root
                    pendingReviewedThrough = deferred.reviewedThrough
                    warning = restoreWarning
                } else {
                    protectedSave = true
                    warning = corruptWarning
                }
            }
        }
    }

    val awaitingContent get() = pendingRestore != null

    fun updateProgress(value: Progress) {
        if (pendingRestore != null) return
        // Freeze old partial stations before an appended character changes the size of the last station.
        val previous = progress.claimedStationEnds()
        val supplied = value.stationEnds
        // A caller copying the old progress may carry only a prefix of the real boundaries.
        // Keep the real old boundaries and append only genuinely new ends.
        val oldPrefix = supplied.filter { it <= progress.reviewedThrough }
        val inherited = oldPrefix == previous.take(oldPrefix.size)
        val ends = (if (inherited) previous + supplied.filter { it > progress.reviewedThrough } else supplied)
            .filter { it <= value.reviewedThrough }
            .toMutableList()
        var cursor = ends.lastOrNull() ?: 0
        while (cursor < value.reviewedThrough) {
            cursor = minOf(cursor + 3, value.reviewedThrough)
            ends += cursor
        }
        val next = value.copy(stationEnds = ends)
        try {
            validateProgress(next, entries.size)
        } catch (_: Exception) {
            warning = "当前进度格式无效，未保存；仍可继续游戏。"
            return
        }
        progress = next
        persist()
    }

    /**
     * Pure check that is safe to call on a network thread: it only reads the installed immutable
     * route and the packaged dictionaries. Existing remote characters may be updated in place but
     * never removed or reordered; new characters are append-only.
     */
    fun validateContent(value: ContentSnapshot) {
        val checked = sanitize(value)
        require(merge(checked).size <= MAX_ROUTE) { "内容字库超出大小限制" }
    }

    /** Main thread: install an already checked snapshot and refresh every Compose consumer. */
    fun applyContent(value: ContentSnapshot) {
        val checked = sanitize(value)
        val route = merge(checked)
        require(route.size <= MAX_ROUTE) { "内容字库超出大小限制" }
        installed = Installed(checked, route)
        content = checked
        entries = route
        val pending = pendingRestore
        if (pending == null) {
            // A previously rejected content cache is no longer relevant once a valid snapshot installs.
            if (warning == contentWarning || warning == restoreWarning) warning = null
        } else if (route.size >= pendingReviewedThrough) {
            // The route is long enough again: restore the deferred save and drop the warning.
            try {
                progress = decodeProgress(pending, route)
                pendingRestore = null
                if (warning == contentWarning || warning == restoreWarning) warning = null
            } catch (_: InconsistentSave) {
                pendingRestore = null
                protectedSave = true
                warning = inconsistentWarning
            } catch (_: Exception) {
                pendingRestore = null
                protectedSave = true
                warning = corruptWarning
            }
        }
    }

    fun journey(): Journey = rules.journey(entries, progress)
    fun round(targets: List<Entry>, mode: String = "mixed", pool: List<Entry> = entries): List<Question> =
        rules.round(targets, mode, pool)

    /**
     * Bundled 60 characters (a remote same-character record only updates metadata) + previously
     * approved legacy entries (their own record always wins) + remote characters that exist in
     * neither. Remote-only entries therefore keep their position and only ever append.
     */
    private fun merge(value: ContentSnapshot): List<Entry> {
        val customChars = custom.mapTo(HashSet()) { it.char }
        val overrides = value.entries.associateBy { it.char }
        val merged = ArrayList<Entry>(builtin.size + custom.size + value.entries.size)
        builtin.forEach { merged += overrides[it.char] ?: it }
        merged += custom
        val present = merged.mapTo(HashSet()) { it.char }
        value.entries.forEach { entry ->
            if (entry.char !in present && entry.char !in customChars) {
                merged += entry
                present += entry.char
            }
        }
        return merged
    }

    private fun sanitize(value: ContentSnapshot): ContentSnapshot {
        require(value.version >= 0) { "内容版本无效" }
        require(value.entries.size <= MAX_REMOTE_ENTRIES) { "在线汉字数量超出限制" }
        require(value.stories.size <= MAX_STORIES) { "在线故事数量超出限制" }
        require(value.scenes.size <= MAX_SCENES) { "在线场景数量超出限制" }
        value.archive?.let { archive ->
            // The repository owns download integrity; a present archive must still be a sane file.
            if (archive.exists()) {
                require(archive.isFile && archive.length() >= 1L && archive.length() <= MAX_ARCHIVE_BYTES) {
                    "内容压缩包大小无效"
                }
            }
        }
        val seen = HashSet<String>(value.entries.size)
        val cleaned = value.entries.map { raw ->
            // Unique, single Han characters only, with well-formed Unicode text in every field.
            require(isHan(raw.char)) { "内容汉字必须是单个汉字" }
            require(wellFormed(raw.char) && wellFormed(raw.pinyin) && wellFormed(raw.meaning) &&
                wellFormed(raw.category) && raw.words.all(::wellFormed)) { "内容含有无效 Unicode 文本" }
            require(seen.add(raw.char)) { "内容汉字重复：${raw.char}" }
            val known = builtinByChar[raw.char]
            // An unchanged copy of a bundled record is always acceptable; new or modified
            // characters still go through the packaged reading/phrase/stroke rules.
            if (raw == known) raw else {
                val (entry, issues) = rules.validate(raw)
                require(issues.isEmpty()) { "汉字“${raw.char}”未通过内容校验：${issues.joinToString("；")}" }
                entry
            }
        }
        val previous = installed.content.entries
        val nextChars = cleaned.mapTo(HashSet()) { it.char }
        require(previous.all { it.char in nextChars }) { "不能删除已有的在线汉字" }
        val customChars = custom.mapTo(HashSet()) { it.char }
        val appendedBefore = previous.filter { it.char !in builtinChars && it.char !in customChars }.map { it.char }
        val appendedNow = cleaned.filter { it.char !in builtinChars && it.char !in customChars }.map { it.char }
        require(appendedNow.take(appendedBefore.size) == appendedBefore) { "不能重排已有的在线汉字" }
        val storyChars = builtinChars + customChars + cleaned.map { it.char }
        value.stories.keys.forEach { char ->
            require(isHan(char) && char in storyChars) { "故事键必须指向内置、在线或历史自定义汉字" }
        }
        value.scenes.forEach { scene -> require(SCENE_ID.matches(scene)) { "场景标识无效" } }
        return value.copy(entries = cleaned)
    }

    private fun persist() {
        // Never write over the original document while a valid save is waiting for its content.
        if (protectedSave || pendingRestore != null) return
        try {
            val prefs = preferences ?: error("preferences unavailable")
            // A changed document may belong to another store or a newer app: do not overwrite it.
            if (prefs.getString(key, null) != loadedRaw) {
                protectedSave = true
                warning = corruptWarning
                return
            }
            val p = progress
            val json = JSONObject().put("version", 1)
                .put("progress", JSONObject().put("version", 1)
                    .put("known", JSONArray(p.known.toList())).put("traced", JSONArray(p.traced.toList()))
                    .put("stars", p.stars).put("reviewedThrough", p.reviewedThrough)
                    .put("stationEnds", JSONArray(p.claimedStationEnds()))
                    .put("date", p.date).put("dailyChars", JSONArray(p.dailyChars.toList()))
                    .put("streak", p.streak).put("sound", p.sound)
                    .put("lastChar", p.lastChar ?: JSONObject.NULL))
                .put("customEntries", JSONArray(custom.map(::entryJson)))
                .toString()
            val saved = try {
                prefs.edit().putString(key, json).commit()
            } finally {
                // Android updates the in-process map before the disk write. Remember what is
                // actually visible so a failed disk write is never mistaken for a foreign save.
                loadedRaw = prefs.getString(key, null)
            }
            warning = if (saved) null else storageWarning
        } catch (_: Exception) {
            loadedRaw = runCatching { preferences?.getString(key, null) }.getOrNull() ?: loadedRaw
            warning = storageWarning
        }
    }

    private class InconsistentSave : Exception()

    /** Approved legacy entries predate the content catalogue; they keep their own record. */
    private fun decodeCustom(root: JSONObject): List<Entry> {
        documentVersion(root)
        val approved = linkedMapOf<String, Entry>()
        val raw = if (root.has("customEntries") && !root.isNull("customEntries"))
            root.getJSONArray("customEntries") else JSONArray()
        require(raw.length() <= 1000)
        for (index in 0 until raw.length()) {
            // Approved legacy entries need not have stroke data, but must still pass content validation.
            val (entry, issues) = rules.validate(parseEntry(raw.getJSONObject(index)), requireStrokes = false)
            require(issues.isEmpty()) { "已批准词条“${entry.char}”无效：${issues.joinToString("；")}" }
            require(entry.char !in builtinChars)
            require(approved[entry.char] == null || approved[entry.char] == entry)
            approved[entry.char] = entry
        }
        return approved.values.toList()
    }

    private fun decodeProgress(
        root: JSONObject, dictionary: List<Entry>, allowShortRoute: Boolean = false
    ): Progress {
        documentVersion(root)
        val p = root.getJSONObject("progress")
        documentVersion(p)
        val reviewedThrough = p.optionalCount("reviewedThrough")
        // A missing stationEnds array is a legacy document and may be rebuilt from progress.
        // A present but empty array with progress is corrupt and must not be reset silently.
        val hasEnds = p.has("stationEnds") && !p.isNull("stationEnds")
        val stationEnds = if (!hasEnds) emptyList() else p.getJSONArray("stationEnds").let { array ->
            require(array.length() <= 10000)
            (0 until array.length()).map { index -> positiveCount(array.get(index)) }
        }
        if (hasEnds) require(stationEnds.isNotEmpty() || reviewedThrough == 0)
        val state = Progress(
            known = p.optionalStrings("known", 10000).toSet(),
            traced = p.optionalStrings("traced", 10000).toSet(),
            stars = p.optionalCount("stars"), reviewedThrough = reviewedThrough,
            date = p.optionalText("date") ?: "",
            dailyChars = p.optionalStrings("dailyChars", 10000).toSet(),
            streak = p.optionalCount("streak"),
            sound = if (p.has("sound") && !p.isNull("sound")) p.get("sound").let { require(it is Boolean); it } else true,
            lastChar = p.optionalText("lastChar"),
            stationEnds = stationEnds
        )
        validateProgress(state, dictionary.size, allowShortRoute)
        if (!allowShortRoute && !hasLearnedPrefix(state, dictionary)) throw InconsistentSave()
        return state
    }

    private fun validateProgress(p: Progress, size: Int, allowShortRoute: Boolean = false) {
        require(p.stars >= 0 && p.reviewedThrough >= 0 &&
            (allowShortRoute || p.reviewedThrough <= size) && p.streak >= 0)
        require(p.known.size <= 10000 && p.traced.size <= 10000 && p.dailyChars.size <= 10000)
        require((p.known + p.traced + p.dailyChars).all(::isHan))
        require(p.lastChar == null || isHan(p.lastChar))
        if (p.date.isEmpty()) require(p.dailyChars.isEmpty() && p.streak == 0)
        else {
            require(Regex("\\d{4}-\\d{2}-\\d{2}").matches(p.date))
            require(LocalDate.parse(p.date).year > 0 && p.dailyChars.isNotEmpty() && p.streak > 0)
        }
        if (p.stationEnds.isNotEmpty()) {
            var previous = 0
            p.stationEnds.forEach { end -> require(end > previous && end - previous <= 3); previous = end }
            require(previous == p.reviewedThrough)
        }
    }

    /** A reviewed prefix is only meaningful if every character in it was both learned and traced. */
    private fun hasLearnedPrefix(p: Progress, dictionary: List<Entry>) =
        dictionary.take(p.reviewedThrough).all { it.char in p.known && it.char in p.traced }

    private fun documentVersion(root: JSONObject) {
        require(root.count("version") == 1 && positiveCount(root.get("version")) == 1)
    }

    private fun wellFormed(value: String) = value.none { it.isISOControl() } &&
        String(value.toByteArray(Charsets.UTF_8), Charsets.UTF_8) == value

    private fun assetText(name: String) = assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
    private fun readArray(name: String) = JSONArray(assetText(name))
    private fun parseEntry(obj: JSONObject) = Entry(obj.text("char"), obj.text("pinyin"),
        obj.getJSONArray("words").strings(10), obj.text("meaning"), obj.text("category"))
    private fun entryJson(e: Entry) = JSONObject().put("char", e.char).put("pinyin", e.pinyin)
        .put("words", JSONArray(e.words)).put("meaning", e.meaning).put("category", e.category)
    private fun JSONObject.text(key: String): String = get(key).let { require(it is String); it }
    private fun JSONObject.optionalText(key: String): String? =
        if (!has(key) || isNull(key)) null else text(key)
    private fun positiveCount(value: Any): Int {
        require(value is Number && value.toDouble() == value.toInt().toDouble() && value.toInt() >= 0)
        return value.toInt()
    }
    private fun JSONObject.count(key: String) = positiveCount(get(key))
    private fun JSONObject.optionalCount(key: String) =
        if (!has(key) || isNull(key)) 0 else count(key)
    private fun JSONObject.optionalStrings(key: String, limit: Int): List<String> =
        if (!has(key) || isNull(key)) emptyList() else getJSONArray(key).strings(limit)
    private fun JSONArray.objects(limit: Int): List<JSONObject> {
        require(length() <= limit)
        return (0 until length()).map { getJSONObject(it) }
    }
    private fun JSONArray.strings(limit: Int = 1000): List<String> {
        require(length() <= limit)
        return (0 until length()).map { index -> get(index).let { require(it is String); it } }
    }

    private companion object {
        const val MAX_REMOTE_ENTRIES = 10000
        const val MAX_ROUTE = 10000
        const val MAX_STORIES = 10000
        const val MAX_SCENES = 10000
        const val MAX_ARCHIVE_BYTES = 128L * 1024 * 1024
        val SCENE_ID = Regex("[a-z][a-z0-9-]{0,62}")
    }
}
