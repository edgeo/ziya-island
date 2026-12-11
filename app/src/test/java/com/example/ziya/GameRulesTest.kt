package com.example.ziya

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class GameRulesTest {
    private fun entry(char: String, pinyin: String = "shān", word: String = "高$char") =
        Entry(char, pinyin, listOf(word), "小朋友认识的汉字。", "nature")
    private val sounds = mapOf(
        "山" to listOf("shān"), "水" to listOf("shuǐ"), "火" to listOf("huǒ"),
        "木" to listOf("mù"), "土" to listOf("tǔ"), "日" to listOf("rì"),
        "月" to listOf("yuè"), "天" to listOf("tiān"), "云" to listOf("yún"),
        "行" to listOf("xíng", "háng"), "航" to listOf("háng"),
        "银" to listOf("yín"), "步" to listOf("bù"), "高" to listOf("gāo")
    )
    private val rules = GameRules({ sounds[it].orEmpty() })
    private val entries = listOf("山", "水", "火", "木", "土", "日", "月", "天", "云")
        .map { entry(it, sounds.getValue(it).first()) }

    @Test fun mapRequiresBothRecognitionAndTracingBeforeReview() {
        val known = entries.take(3).map { it.char }.toSet()
        val locked = rules.journey(entries, Progress(known = known, traced = known - "火"))
        assertEquals(0, locked.start)
        assertEquals("火", locked.next?.char)
        assertFalse(locked.readyForReview)
        val ready = rules.journey(entries, Progress(known = known, traced = known))
        assertTrue(ready.readyForReview)
        assertEquals(0, ready.start) // Knowing the letters alone never unlocks the next station.
        val claimed = rules.journey(entries, Progress(known = known, traced = known, reviewedThrough = 3))
        assertEquals(3, claimed.start)
        assertEquals(2, claimed.chapter)
    }

    @Test fun completionHasNoExtraReview() {
        val j = rules.journey(entries, Progress(reviewedThrough = entries.size))
        assertTrue(j.complete)
        assertFalse(j.readyForReview)
        assertNull(j.next)
        assertTrue(j.batch.isEmpty())
    }

    @Test fun allPolyphonicOverlapIsExcludedAndOptionsNeverExceedThree() {
        val answer = entry("行", "xíng", "步行")
        val pool = entries + answer + entry("航", "háng", "航行")
        for (mode in listOf("pinyin", "word", "mixed")) {
            val q = rules.round(listOf(answer), mode, pool, Random(7)).single()
            assertTrue(q.options.size <= 3)
            assertEquals(1, q.options.count { it.char == "行" })
            assertFalse(q.options.any { it.char == "航" }) // Overlaps an alternate answer reading.
        }
        val only = rules.round(listOf(answer), "pinyin", listOf(answer, entry("航", "háng")), Random(1)).single()
        assertEquals(listOf(answer), only.options)
    }

    @Test fun wordQuestionMasksOnlyFirstOccurrence() {
        val answer = entry("山", "shān", "山山水水")
        val q = rules.round(listOf(answer), "word", entries, Random(1)).single()
        assertEquals("□山水水", q.prompt)
        assertEquals("山山水水", q.word)
        assertFalse(q.options.any { it.char == "水" })
    }

    @Test fun dailyDuplicatesDoNotIncreaseCountOrStreak() {
        val today = LocalDate.of(2026, 12, 9)
        val first = Progress().recordPractice("山", today)
        assertEquals(first, first.recordPractice("山", today))
        val second = first.recordPractice("水", today)
        assertEquals(setOf("山", "水"), second.dailyChars)
        assertEquals(1, second.streak)
        assertEquals(emptySet<String>(), second.known)
        assertEquals(0, second.stars)
    }

    @Test fun nextDayResetsDailySetAndAllowsSameCharacter() {
        val today = LocalDate.of(2026, 12, 9)
        val yesterday = Progress().recordPractice("山", today.minusDays(1))
        val next = yesterday.recordPractice("山", today)
        assertEquals(setOf("山"), next.dailyChars)
        assertEquals(2, next.streak)
        assertEquals(today.toString(), next.date)
        assertEquals(1, next.recordPractice("山", today.plusDays(2)).streak)
        assertEquals(1, next.recordPractice("山", today.minusDays(1)).streak)
    }

    @Test fun legacyStationEndsIncludePartialTail() {
        val p = Progress(reviewedThrough = 5)
        assertEquals(listOf(3, 5), p.claimedStationEnds())
        assertEquals(listOf(3, 2, 3, 1), p.stationBatches(entries).map { it.size })
        assertEquals(3, rules.journey(entries, p).chapter)
    }

    @Test fun appendedCharactersDoNotMoveClaimedShortStation() {
        val p = Progress(reviewedThrough = 7, stationEnds = listOf(3, 4, 7))
        assertEquals(listOf(3, 4, 7), p.claimedStationEnds())
        assertEquals(listOf(3, 1, 3, 2), p.stationBatches(entries).map { it.size })
        val j = rules.journey(entries, p)
        assertEquals(7, j.start)
        assertEquals(4, j.chapter)
        assertEquals(entries.takeLast(2), j.batch)
        assertEquals(listOf(3, 4, 7, 9), p.copy(reviewedThrough = 9).claimedStationEnds())
        assertTrue(Progress().stationBatches(emptyList()).isEmpty())
    }

    @Test fun phrasesUseLongestMatchThenCharacterFallback() {
        val contextual = GameRules({ sounds[it].orEmpty() }, phrases = {
            mapOf("银行" to listOf("yín", "háng"), "银行行" to listOf("yín", "háng", "xíng"))
        })
        assertEquals(listOf("yín", "háng", "xíng", "shān"), contextual.wordReadings("银行行山"))
        val valid = entry("行", "háng", "银行")
        assertTrue(contextual.validate(valid).second.isEmpty())
        assertTrue(contextual.validate(valid.copy(pinyin = "xíng")).second.isNotEmpty())
    }

    @Test fun candidatesKeepReasonsAndApprovedDuplicatesCannotEnterLibrary() {
        val valid = entry("山", "shān")
        val pending = rules.prepare(listOf(valid, valid, valid.copy(meaning = "短")), emptyList())
        assertEquals(listOf("pending", "duplicate", "invalid"), pending.map { it.status })
        assertTrue(pending.last().issues.isNotEmpty())
        val (added, remaining) = rules.approve(pending, pending.map { it.id }.toSet(), listOf(valid))
        assertTrue(added.isEmpty())
        assertEquals("duplicate", remaining.first().status)
        assertTrue(remaining.first().issues.isNotEmpty())
        val noStrokes = GameRules({ sounds[it].orEmpty() }, hasStrokes = { false })
        assertTrue(noStrokes.validate(valid).second.isNotEmpty())
        assertTrue(noStrokes.validate(valid, requireStrokes = false).second.isEmpty())
    }
}
