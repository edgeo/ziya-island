package com.example.ziya

import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

data class Entry(val char: String, val pinyin: String, val words: List<String>, val meaning: String, val category: String)
data class Progress(
    val known: Set<String> = emptySet(), val traced: Set<String> = emptySet(),
    val stars: Int = 0, val reviewedThrough: Int = 0, val date: String = "",
    val dailyChars: Set<String> = emptySet(), val streak: Int = 0,
    val sound: Boolean = true, val lastChar: String? = null,
    val stationEnds: List<Int> = emptyList()
)
data class Journey(val start: Int, val end: Int, val batch: List<Entry>, val next: Entry?, val readyForReview: Boolean, val complete: Boolean, val chapter: Int)
data class Question(val answer: Entry, val options: List<Entry>, val kind: String, val prompt: String, val word: String?)
data class Candidate(val id: String, val entry: Entry, val status: String, val issues: List<String>)

val categories: Map<String, String> = linkedMapOf(
    "nature" to "自然天地", "life" to "日常生活", "people" to "人物身体",
    "numbers" to "数字启蒙", "animals" to "可爱动物", "actions" to "动作表达", "custom" to "新增汉字"
)

internal fun String.hanCharacters(): List<String> = codePoints().toArray().map { String(Character.toChars(it)) }
internal fun isHan(value: String): Boolean = value.codePointCount(0, value.length) == 1 &&
    Character.UnicodeScript.of(value.codePointAt(0)) == Character.UnicodeScript.HAN

fun Progress.recordPractice(char: String, today: LocalDate = LocalDate.now()): Progress {
    require(isHan(char)) { "练习记录必须是单个汉字" }
    val sameDay = date == today.toString()
    if (sameDay && char in dailyChars) return this
    return copy(date = today.toString(), dailyChars = if (sameDay) dailyChars + char else setOf(char),
        streak = if (sameDay) streak else if (date == today.minusDays(1).toString()) streak + 1 else 1)
}

/** Saved boundaries keep a claimed short final station intact when the dictionary grows. */
fun Progress.claimedStationEnds(): List<Int> {
    val result = mutableListOf<Int>()
    var cursor = 0
    for (end in stationEnds) {
        if (end > cursor && end <= reviewedThrough && end - cursor <= 3) {
            result += end
            cursor = end
        }
    }
    while (cursor < reviewedThrough) {
        cursor += minOf(3, reviewedThrough - cursor)
        result += cursor
    }
    return result
}

fun Progress.stationBatches(entries: List<Entry>): List<List<Entry>> {
    val result = mutableListOf<List<Entry>>()
    var start = 0
    for (boundary in claimedStationEnds()) {
        val end = boundary.coerceAtMost(entries.size)
        if (end > start) result += entries.subList(start, end).toList()
        start = end
    }
    while (start < entries.size) {
        val end = minOf(start + 3, entries.size)
        result += entries.subList(start, end).toList()
        start = end
    }
    return result
}

/** Pure rules: reading/phrase tables are supplied by the platform, never opened per question. */
class GameRules(
    private val readings: (String) -> List<String>,
    private val hasStrokes: (String) -> Boolean = { true },
    private val phrases: () -> Map<String, List<String>> = { emptyMap() },
    /** Story scene of a character, used to keep picture distractors visually unambiguous. */
    private val sceneOf: (String) -> String? = { null }
) {
    private val unsuitable = Regex("色情|情色|淫|裸体|性交|性爱|性器官|做爱|约炮|强奸|嫖娼|赌博|博彩|毒品|吸毒|杀|虐待|枪|炸弹|爆炸|砍人|砍头|斩首|血腥|暴力|殴打|打架|打人|打死")
    private fun clean(s: String) = Normalizer.normalize(s.trim(), Normalizer.Form.NFC)

    fun wordReadings(word: String): List<String> {
        val chars = word.hanCharacters()
        val table = phrases()
        val result = mutableListOf<String>()
        var i = 0
        while (i < chars.size) {
            var consumed = 0
            for (length in chars.size - i downTo 2) {
                val match = table[chars.subList(i, i + length).joinToString("")]
                if (match != null && match.size == length) {
                    result.addAll(match); consumed = length; break
                }
            }
            if (consumed == 0) { result.add(readings(chars[i]).firstOrNull().orEmpty()); consumed = 1 }
            i += consumed
        }
        return result
    }

    fun validate(raw: Entry, requireStrokes: Boolean = true): Pair<Entry, List<String>> {
        val e = Entry(clean(raw.char), clean(raw.pinyin).lowercase(Locale.ROOT), raw.words.map(::clean), clean(raw.meaning), clean(raw.category).ifEmpty { "custom" })
        val issues = mutableListOf<String>()
        val validChar = isHan(e.char)
        val sounds = if (validChar) readings(e.char) else emptyList()
        if (!validChar) issues += "汉字必须是单个汉字。"
        else if (sounds.isEmpty()) issues += "本地词典中没有这个汉字的读音，请更换常用汉字。"
        if (requireStrokes && validChar && !hasStrokes(e.char)) issues += "尚未收录这个字的笔顺，请选择有笔顺的常用字。"
        if (e.pinyin.isEmpty() || e.pinyin !in sounds) issues += "拼音必须与本地词典中的带调拼音一致。"
        if (e.words.size !in 1..3) issues += "组词必须是包含 1 至 3 个词语的字符串数组。"
        for (word in e.words) {
            val chars = word.hanCharacters()
            if (chars.size !in 2..6 || chars.any { !isHan(it) } || e.char.isEmpty() || e.char !in chars) {
                issues += "组词“${word}”必须由 2 至 6 个汉字组成，并包含该汉字。"
            } else {
                val soundsInWord = wordReadings(word)
                if (chars.indices.any { chars[it] == e.char && soundsInWord[it] != e.pinyin })
                    issues += "组词“${word}”中该字的读音与所填拼音不一致，请注意多音字和轻声。"
            }
        }
        if (e.meaning.codePointCount(0, e.meaning.length) !in 3..60) issues += "释义长度必须是 3 至 60 个字符。"
        if (e.category !in categories) issues += "请选择有效的汉字分类。"
        if (unsuitable.containsMatchIn((listOf(e.char) + e.words + e.meaning).joinToString(" "))) issues += "内容含有明显不适合儿童的词语，请进行人工适龄审核。"
        return e to issues
    }

    fun prepare(raw: List<Entry>, existing: List<Entry>, pending: List<Candidate> = emptyList()): List<Candidate> {
        require(raw.size <= 20) { "每次请提供一个最多包含 20 条汉字的数组。" }
        val seen = (existing.map { it.char } + pending.filter { it.status == "pending" }.map { it.entry.char }).toMutableSet()
        return raw.map {
            val (e, errors) = validate(it)
            val duplicate = e.char in seen
            if (isHan(e.char)) seen += e.char
            Candidate(UUID.randomUUID().toString(), e, if (errors.isNotEmpty()) "invalid" else if (duplicate) "duplicate" else "pending",
                errors + if (duplicate) listOf("该汉字已存在于字库或待审核列表中。") else emptyList())
        }
    }

    fun approve(candidates: List<Candidate>, ids: Set<String>, existing: List<Entry>): Pair<List<Entry>, List<Candidate>> {
        val seen = existing.map { it.char }.toMutableSet()
        val added = mutableListOf<Entry>()
        val remaining = mutableListOf<Candidate>()
        candidates.forEach { c ->
            if (c.id !in ids || c.status != "pending") remaining += c
            else {
                val (e, errors) = validate(c.entry)
                when {
                    errors.isNotEmpty() -> remaining += c.copy(entry = e, status = "invalid", issues = errors)
                    !seen.add(e.char) -> remaining += c.copy(entry = e, status = "duplicate", issues = listOf("该汉字已在正式字库中，不能重复添加。"))
                    else -> added += e
                }
            }
        }
        return added to remaining
    }

    fun journey(entries: List<Entry>, progress: Progress): Journey {
        val start = progress.reviewedThrough.coerceIn(0, entries.size)
        val end = (start + 3).coerceAtMost(entries.size)
        val batch = entries.subList(start, end)
        val next = batch.firstOrNull { it.char !in progress.known || it.char !in progress.traced }
        val complete = start >= entries.size
        return Journey(start, end, batch, next, !complete && next == null, complete,
            progress.claimedStationEnds().count { it <= start } + 1)
    }

    fun round(targets: List<Entry>, mode: String = "mixed", pool: List<Entry>, random: Random = Random.Default): List<Question> {
        require(mode in setOf("mixed", "pinyin", "word", "picture"))
        return targets.distinctBy { it.char }.shuffled(random).mapIndexed { index, answer ->
            val requested = if (mode == "mixed") listOf("pinyin", "word", "picture")[index % 3] else mode
            // A picture question needs a real scene; otherwise it degrades to listening.
            val scene = if (requested == "picture") sceneOf(answer.char) else null
            val word = if (requested == "word") answer.words.firstOrNull { answer.char in it } else null
            val kind = when {
                scene != null -> "picture"
                word != null -> "word"
                else -> "pinyin"
            }
            val answerSounds = (readings(answer.char) + answer.pinyin).toSet()
            val distractors = pool.distinctBy { it.char }.filter { other ->
                other.char != answer.char && (readings(other.char) + other.pinyin).none { it in answerSounds } &&
                    (word == null || other.char !in word) &&
                    (scene == null || sceneOf(other.char) != scene)
            }.shuffled(random).take(2)
            Question(answer, (listOf(answer) + distractors).shuffled(random), kind,
                when (kind) {
                    "word" -> word!!.replaceFirst(answer.char, "□")
                    // The picture itself is the prompt; a pinyin prompt would leak the answer.
                    "picture" -> ""
                    else -> answer.pinyin
                }, word)
        }
    }
}
