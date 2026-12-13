package com.example.ziya

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Component-only regressions: callbacks stay in memory and never open the saved game. */
@RunWith(AndroidJUnit4::class)
class KidLandscapeTest {
    @get:Rule val compose = createComposeRule()

    private val entry = Entry("日", "rì", listOf("日月"), "圆圆的太阳，照亮大地。", "nature")
    private val reviewEntries = listOf(
        entry,
        Entry("月", "yuè", listOf("月亮"), "夜空中的月亮。", "nature"),
        Entry("山", "shān", listOf("高山"), "高高的山。", "nature"),
        Entry("水", "shuǐ", listOf("河水"), "清清的水。", "nature"),
        Entry("火", "huǒ", listOf("火苗"), "温暖的火。", "nature"),
        Entry("木", "mù", listOf("树木"), "树木向上长。", "nature"),
        Entry("土", "tǔ", listOf("泥土"), "脚下的泥土。", "nature"),
        Entry("人", "rén", listOf("人们"), "我们都是人。", "life"),
        Entry("口", "kǒu", listOf("开口"), "用口说话。", "life"),
        Entry("田", "tián", listOf("田地"), "田里长庄稼。", "nature"),
        Entry("云", "yún", listOf("白云"), "天上的白云。", "nature"),
        Entry("雨", "yǔ", listOf("下雨"), "雨滴落下来。", "nature"),
    )
    private var previousAmbientEnabled = true

    @Before fun disableAmbientMotion() {
        previousAmbientEnabled = KidMotion.ambientEnabled
        KidMotion.ambientEnabled = false
    }

    @After fun restoreAmbientMotion() {
        KidMotion.ambientEnabled = previousAmbientEnabled
    }

    private fun launch(height: Dp, content: @Composable () -> Unit) {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalKidAmbient provides false, LocalKidReduced provides true) {
                    Box(Modifier.size(1280.dp, height).testTag("landscape-viewport")) {
                        content()
                    }
                }
            }
        }
        val viewport = node("landscape-viewport").getUnclippedBoundsInRoot()
        assertEquals("Runner must provide a 1280dp landscape viewport", 1280f, (viewport.right - viewport.left).value, 1f)
        assertEquals("Runner must provide the requested available height", height.value, (viewport.bottom - viewport.top).value, 1f)
    }

    private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

    // assertIsDisplayed accepts partial intersections; compare original bounds as well.
    private fun fullyInside(
        child: SemanticsNodeInteraction,
        parent: SemanticsNodeInteraction = node("landscape-viewport"),
    ) {
        child.assertIsDisplayed()
        val bounds = child.getUnclippedBoundsInRoot()
        val container = parent.getUnclippedBoundsInRoot()
        val tolerance = 1.dp
        assertTrue("Expected positive bounds, got $bounds", bounds.right > bounds.left && bounds.bottom > bounds.top)
        assertTrue("Expected $bounds fully inside $container",
            bounds.left >= container.left - tolerance && bounds.top >= container.top - tolerance &&
                bounds.right <= container.right + tolerance && bounds.bottom <= container.bottom + tolerance)
    }

    private fun completeReviewCard(entry: Entry) {
        val card = node("review-card-${entry.char}")
        fullyInside(card, node("review-grid"))
        val pinyin = node("review-pinyin-${entry.char}").assertTextEquals(entry.pinyin)
        val hanzi = node("review-hanzi-${entry.char}").assertTextEquals(entry.char)
        fullyInside(pinyin, card)
        fullyInside(hanzi, card)
        fullyInside(node("review-speaker-${entry.char}"), card)
    }

    @Test fun review_twelveCards_firstCardAndActionsFitInitially_andCallbacksWork() {
        val spoken = mutableListOf<String>()
        var starts = 0
        var homes = 0
        var memoryGames = 0
        launch(600.dp) {
            KidReviewScreen(reviewEntries, { spoken.add(it) }, { starts++ }, { homes++ }, { memoryGames++ })
        }

        fullyInside(compose.onNodeWithText("我的字卡", useUnmergedTree = true))
        fullyInside(node("review-grid"))
        completeReviewCard(reviewEntries.first())
        fullyInside(node("kid-review-start"))
        fullyInside(node("kid-review-home"))
        fullyInside(node("kid-review-memory"))

        node("review-card-${reviewEntries.first().char}").performClick()
        node("review-heard-count").assertTextContains("1/12", substring = true)
        node("review-card-${reviewEntries.first().char}")
            .assertContentDescriptionEquals("${reviewEntries.first().char} 已点亮，再听一次")
        node("kid-review-start").assertIsEnabled().performClick()
        node("kid-review-home").assertIsEnabled().performClick()
        node("kid-review-memory").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(listOf(reviewEntries.first().char), spoken)
            assertEquals(1, starts)
            assertEquals(1, homes)
            assertEquals(1, memoryGames)
        }
    }

    @Test fun memoryGame_mismatchMatchReplayAndCloseWorkInTabletLandscape() {
        val entries = reviewEntries.take(3)
        val spoken = mutableListOf<String>()
        var stops = 0
        var closes = 0
        compose.mainClock.autoAdvance = false
        launch(600.dp) {
            KidMemoryGame(
                entries,
                onSpeak = { spoken.add(it) },
                onStopSpeech = { stops++ },
                onClose = { closes++ },
                shuffleCards = { it },
            )
        }

        fun card(index: Int) = node("memory-card-$index")
        fun tap(index: Int) {
            card(index).performClick()
            compose.mainClock.advanceTimeByFrame()
        }
        fun description(index: Int): String = card(index).fetchSemanticsNode().config[
            SemanticsProperties.ContentDescription
        ].joinToString()
        fun hidden(index: Int) = description(index).contains("未翻开")
        val cardIndices = 0 until entries.size * 2

        tap(0)
        tap(1)
        card(2).assertIsNotEnabled()
        assertTrue("Third card should remain hidden during mismatch", hidden(2))
        compose.mainClock.advanceTimeBy(850)
        compose.mainClock.advanceTimeByFrame()
        assertTrue("Mismatched cards should hide after the timeout", hidden(0) && hidden(1))

        listOf(0 to 3, 1 to 4, 2 to 5).forEach { (first, second) ->
            tap(first)
            tap(second)
            assertTrue("Matching cards should stay face up", description(first).contains("已配对") && description(second).contains("已配对"))
        }
        node("memory-complete").assertIsDisplayed()
        node("memory-matches").assertTextEquals("3 / 3 对")
        assertTrue("Tapping cards should read their characters", spoken.containsAll(entries.map { it.char }))

        node("memory-replay").assertIsEnabled().performClick()
        compose.mainClock.advanceTimeByFrame()
        node("memory-matches").assertTextEquals("0 / 3 对")
        assertTrue("Replay should hide every card", cardIndices.all(::hidden))
        node("memory-close").assertIsEnabled().performClick()
        compose.runOnIdle { assertTrue(stops >= 1); assertEquals(1, closes) }
    }

    @Test fun memoryGameAndReviewMarks_surviveSavedStateRestore_withoutLearnedProgress() {
        val restoration = StateRestorationTester(compose)
        val entries = reviewEntries.take(3)
        restoration.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalKidAmbient provides false, LocalKidReduced provides true) {
                    var memoryOpen by rememberSaveable { mutableStateOf(false) }
                    Box(Modifier.size(1280.dp, 600.dp)) {
                        KidReviewScreen(entries, {}, {}, {}, onPlayMemory = { memoryOpen = true })
                        if (memoryOpen) {
                            KidMemoryGame(
                                entries,
                                onSpeak = {},
                                onStopSpeech = {},
                                onClose = { memoryOpen = false },
                                shuffleCards = { it },
                            )
                        }
                    }
                }
            }
        }

        node("review-card-${entries.first().char}").performClick()
        val litDescription = node("review-card-${entries.first().char}")
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()
        assertTrue("The review card should light before saving", litDescription.contains("已点亮"))
        val litCount = node("review-heard-count").fetchSemanticsNode().config[
            SemanticsProperties.Text
        ].joinToString { it.text }
        assertTrue("The lit counter should increment before saving", litCount.contains("1/3"))
        node("kid-review-memory").performClick()
        node("memory-card-0").performClick()
        node("memory-card-3").performClick()
        node("memory-card-1").performClick()
        node("memory-matches").assertTextEquals("1 / 3 对")
        node("memory-card-1").assertContentDescriptionEquals("第 2 张，月，已翻开")

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(litDescription, node("review-card-${entries.first().char}")
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first())
        assertEquals(litCount, node("review-heard-count").fetchSemanticsNode().config[
            SemanticsProperties.Text
        ].joinToString { it.text })
        node("memory-matches").assertTextEquals("1 / 3 对")
        node("memory-card-0").assertContentDescriptionEquals("第 1 张，日，已配对")
        node("memory-card-1").assertContentDescriptionEquals("第 2 张，月，已翻开")
    }

    @Test fun adventureRoute_marksOnlyKnownAndTracedCharactersAsLearned() {
        val journey = Journey(0, 3, reviewEntries.take(3), reviewEntries.first(), false, false, 1)
        val progress = Progress(known = setOf("日", "月"), traced = setOf("月", "山"))
        val spoken = mutableListOf<String>()
        launch(600.dp) {
            KidAdventureRoute(journey, progress, { spoken.add(it) }, {})
        }

        node("adventure-stop-日").assertContentDescriptionEquals("日，正在学习")
        node("adventure-stop-月").assertContentDescriptionEquals("月，已经学会")
        node("adventure-stop-山").assertContentDescriptionEquals("山，即将学习")
        listOf("日", "月", "山").forEach { node("adventure-stop-$it").performClick() }
        compose.runOnIdle { assertEquals(listOf("日", "月", "山"), spoken) }
    }

    @Test fun home_showsExpeditionStopsAndMainActionsInTabletLandscape() {
        val journey = Journey(0, 3, reviewEntries.take(3), reviewEntries.first(), false, false, 1)
        var starts = 0
        var reviews = 0
        launch(600.dp) {
            KidHomeScreen(
                entries = reviewEntries,
                progress = Progress(stars = 2),
                journey = journey,
                onStart = { starts++ },
                onReview = { reviews++ },
                onSpeak = {},
                onPlayMemory = {},
            )
        }

        fullyInside(node("kid-adventure-route"), node("kid-home-card"))
        listOf("日", "月", "山").forEach { fullyInside(node("adventure-stop-$it"), node("kid-adventure-route")) }
        fullyInside(node("kid-home-char"))
        fullyInside(node("kid-home-speak"))
        fullyInside(node("kid-home-start"))
        fullyInside(node("kid-home-memory").assertIsEnabled())
        fullyInside(node("kid-home-review"))
        node("kid-home-start").assertIsEnabled().performClick()
        node("kid-home-review").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, starts); assertEquals(0, reviews) }
    }

    @Test fun review_moreCards_areReachableByGridScroll() {
        // Adaptive columns can fit all twelve cards; add another page to exercise scrolling.
        val learned = reviewEntries + listOf(
            "天" to "tiān", "风" to "fēng", "雪" to "xuě", "花" to "huā",
            "草" to "cǎo", "树" to "shù", "石" to "shí", "鸟" to "niǎo",
            "鱼" to "yú", "虫" to "chóng", "牛" to "niú", "马" to "mǎ",
        ).map { (char, pinyin) -> Entry(char, pinyin, listOf(char), "认识汉字$char。", "nature") }
        val spoken = mutableListOf<String>()
        launch(600.dp) {
            KidReviewScreen(learned, { spoken.add(it) }, {}, {}, {})
        }

        node("review-card-${learned.last().char}").assertIsNotDisplayed()
        node("review-grid").performScrollToIndex(learned.lastIndex)
        // Later cards have a staggered entrance; idle may precede the delayed animation.
        compose.waitUntil(5_000) {
            val card = node("review-card-${learned.last().char}").getUnclippedBoundsInRoot()
            val grid = node("review-grid").getUnclippedBoundsInRoot()
            card.top >= grid.top - 1.dp && card.bottom <= grid.bottom + 1.dp
        }
        completeReviewCard(learned.last())
        node("review-card-${learned.last().char}").performClick()
        compose.runOnIdle { assertEquals(listOf(learned.last().char), spoken) }
    }

    @Test fun reward_cardAndBothActionsFitInitially_andCallbacksWork() {
        var continues = 0
        var homes = 0
        launch(680.dp) {
            KidDoneScreen(entry, newFriend = true, onContinue = { continues++ },
                onHome = { homes++ }, reduceMotion = true)
        }

        fullyInside(node("reward-card-${entry.char}"))
        fullyInside(node("reward-continue"))
        fullyInside(node("reward-home"))
        node("reward-continue").assertIsEnabled().performClick()
        node("reward-home").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, continues)
            assertEquals(1, homes)
        }
    }

    @Test fun learn_speakerFitsInitially_andSpeaksWithoutScrolling() {
        val spoken = mutableListOf<String>()
        val narrated = mutableListOf<String>()
        val story = StoryContent("meaning", "sun", listOf("圆圆的太阳。", "太阳照亮大地。", "我们认识了日。"),
            durationMs = 0L)
        launch(600.dp) {
            KidLearnScreen(entry, active = true,
                content = ContentSnapshot(stories = mapOf(entry.char to story)),
                soundEnabled = true, onSpeak = { spoken.add(it) },
                onNarrate = { text, complete -> narrated.add(text); complete(false) },
                onStopSpeech = {}, pauseRevision = 0)
        }
        // Wait for asynchronous story loading and its finite, zero-duration playback.
        compose.waitUntil(10_000) {
            compose.runOnIdle { narrated.size == story.frames.size }
        }
        fullyInside(node("kid-learn-char"))
        fullyInside(node("kid-learn-speak"))
        node("kid-learn-speak").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(story.frames, narrated)
            assertEquals(listOf(entry.char), spoken)
        }
    }

    @Test fun strokePractice_in500dpHeight_hasSquareCanvasAndVisibleActions() {
        var spoken = 0
        launch(600.dp) {
            Box(Modifier.size(600.dp, 500.dp).testTag("stroke-viewport")) {
                StrokePractice(entry, active = true, onComplete = {}, modifier = Modifier.fillMaxSize(),
                    onSpeak = { spoken++ })
            }
        }
        compose.waitUntil(10_000) {
            node("stroke-canvas").fetchSemanticsNode().config[StrokePhaseKey] != "loading"
        }
        node("stroke-canvas").assert(SemanticsMatcher.expectValue(StrokePhaseKey, "tracing"))
        fullyInside(node("stroke-viewport"))
        val canvas = node("stroke-canvas")
        fullyInside(canvas, node("stroke-viewport"))
        val bounds = canvas.getUnclippedBoundsInRoot()
        assertEquals("Handwriting canvas must remain square", (bounds.right - bounds.left).value, (bounds.bottom - bounds.top).value, 1f)
        for (tag in listOf("stroke-demo", "stroke-replay", "stroke-audio")) {
            fullyInside(node(tag), node("stroke-viewport"))
            node(tag).assertIsEnabled()
        }
        node("stroke-audio").performClick()
        compose.runOnIdle { assertEquals(1, spoken) }
    }
}
