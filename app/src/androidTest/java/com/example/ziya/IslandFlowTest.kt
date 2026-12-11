package com.example.ziya

import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.zip.ZipInputStream

/**
 * Run only on a freshly provisioned, dedicated emulator with instrumentation argument
 * dedicatedIslandEmulator=true. This test NEVER clears preferences or seeds learned state.
 * A second run needs a fresh emulator/app installation supplied by the test runner.
 * No model endpoint, AI key or network generation is used.
 */
@RunWith(AndroidJUnit4::class)
class IslandFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun store() = GameStore(context)

    @Test
    fun packagedFirstStation_hasRealMediansReadingsAndSceneImages() {
        // Read-only instrumentation smoke check; safe even without the dedicated-emulator opt-in.
        val entries = org.json.JSONArray(context.assets.open("characters.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() })
        val readings = JSONObject(context.assets.open("pinyin-readings.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() })
        val stories = JSONObject(context.assets.open("character-stories.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() })
        val scenes = org.json.JSONArray(context.assets.open("story-scenes.json")
            .bufferedReader(Charsets.UTF_8).use { it.readText() })
        val sceneNames = List(scenes.length()) { scenes.getString(it) }.toSet()
        listOf("日", "月", "山").forEachIndexed { index, char ->
            val entry = entries.getJSONObject(index)
            assertEquals(char, entry.getString("char"))
            val sounds = readings.getJSONArray(char)
            assertTrue(List(sounds.length()) { sounds.getString(it) }.contains(entry.getString("pinyin")))
            val story = stories.getJSONObject(char)
            assertEquals(3, story.getJSONArray("frames").length())
            val scene = story.getString("scene")
            assertTrue(scene in sceneNames)
            context.assets.open("story-icons/$scene.png").use { input ->
                val bitmap = android.graphics.BitmapFactory.decodeStream(input)
                assertNotNull("Scene must decode: $scene", bitmap)
                bitmap?.recycle()
            }
            assetMedians(char).forEach { median ->
                assertTrue("Expected a nonzero handwritten path", median.zipWithNext().any { (a, b) -> a != b })
            }
        }
    }

    @Test
    fun sunMoonMountain_handwrittenThenExplicitTreasure_survivesActivityRecreation() {
        requireDedicatedEmulator()
        val initial = store()
        assertTrue("Use a fresh test installation; user saves are never removed", initial.progress.known.isEmpty())
        assertTrue(initial.progress.traced.isEmpty())
        assertEquals(0, initial.progress.reviewedThrough)
        assertEquals(0, initial.progress.stars)
        assertEquals(listOf("日", "月", "山", "水"), initial.entries.take(4).map { it.char })
        assertEquals("日", initial.journey().next?.char)
        // Read the actual packaged archive before starting UI, not a mock median fixture.
        val strokes = listOf("日", "月", "山").associateWith(::assetMedians)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitForIdle()
            compose.onNodeWithTag("destination-explore", useUnmergedTree = true).performClick()
            mapDescription("学习日").assertIsEnabled()
            mapDescription("尚未解锁月").assertIsNotEnabled()
            mapDescription("尚未解锁山").assertIsNotEnabled()
            assertChestLocked()
            mapText("开始探险").performClick()

            listOf("日", "月", "山").forEachIndexed { index, char ->
                finishLesson(char, strokes.getValue(char), rejectBadInput = index == 0)
                val saved = store()
                val learned = listOf("日", "月", "山").take(index + 1).toSet()
                assertEquals(learned, saved.progress.known)
                assertEquals(learned, saved.progress.traced)
                assertEquals(index + 1, saved.progress.stars)
                assertEquals(0, saved.progress.reviewedThrough)
                assertEquals(learned, saved.progress.dailyChars)
                assertEquals(1, saved.progress.streak)
                tag("reward-home").performScrollTo().performClick()
                tag("destination-explore").performClick()
                learned.forEach(::assertMapLeaf)
                learned.forEach { mapDescription("重温$it").assertIsEnabled() }
                if (index < 2) {
                    assertChestLocked()
                    mapDescription("学习${listOf("月", "山")[index]}").assertIsEnabled()
                    if (index == 0) mapDescription("尚未解锁山").assertIsNotEnabled()
                    mapText("继续探险").performClick()
                } else {
                    assertTrue(saved.journey().readyForReview)
                    assertNull(saved.journey().next)
                    tag("treasure-open").assertDoesNotExist()
                    mapText("找字挑战").assertIsEnabled()
                    mapText("开启小挑战").performClick()
                }
            }

            // Actual randomized questions: obtain the answer only via the visible help UI.
            val seen = mutableSetOf<String>()
            repeat(3) { index ->
                tag("review-progress").assertTextEquals("${index + 1} / 3")
                tag("review-next").assertIsNotEnabled()
                val answer = answerFromVisibleHint()
                assertTrue("Station must ask each learned character once", seen.add(answer))
                answerChoice(answer)
                assertEquals(0, store().progress.reviewedThrough)
                if (index < 2) {
                    tag("treasure-open").assertDoesNotExist()
                    // The next-question button lives in the fixed review footer, outside any scroll
                    // container, so it must be clicked directly instead of performScrollTo().
                    tag("review-next").assertIsDisplayed().assertIsEnabled().performClick()
                } else tag("review-next").assertIsDisplayed().assertIsEnabled().performClick()
            }
            assertEquals(setOf("日", "月", "山"), seen)
            assertEquals(6, store().progress.stars)
            tag("treasure-open").assertExists()
            tag("treasure-flower").assertDoesNotExist()
            tag("treasure-continue").performScrollTo().assertIsNotEnabled()
            assertEquals(0, store().progress.reviewedThrough)
            assertTrue(store().journey().readyForReview)
            assertNull(store().journey().next)

            tag("treasure-open").performScrollTo().performClick()
            tag("treasure-flower").assertExists()
            tag("treasure-open").assertDoesNotExist()
            assertEquals(3, store().progress.reviewedThrough)
            assertEquals("水", store().journey().next?.char)
            val persisted = store().progress
            // Recreate the real MainActivity, not setContent or an in-memory store replacement.
            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithTag("destination-explore", useUnmergedTree = true).performClick()
            // Lifecycle resume can briefly merge/disable the screen's semantics.
            // Wait for the actual interactive map, not an arbitrary sleep.
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().size == 1
            }
            mapText("第 2 站 · 水火与森林").assertExists()
            mapDescription("学习水").assertIsEnabled()
            mapDescription("尚未解锁火").assertIsNotEnabled()
            assertEquals(persisted, store().progress)
            assertEquals(2, store().journey().chapter)
            mapText("继续探险").performClick()
            tag("lesson-step-1").assertExists()
            assertEquals("水", store().progress.lastChar)
        }
    }

    private fun finishLesson(char: String, medians: List<List<Offset>>, rejectBadInput: Boolean) {
        tag("lesson-step-1").assertExists()
        tag("story-dot-1").assertExists()
        tag("story-dot-2").assertExists()
        tag("story-dot-3").assertExists()
        compose.onAllNodesWithText("第1幅").assertCountEquals(0)
        text("减少动态效果").assertIsDisplayed()
        tag("lesson-next").assertIsEnabled().performClick()
        tag("lesson-step-2").assertExists()
        val pinyin = mapOf("日" to "rì", "月" to "yuè", "山" to "shān").getValue(char)
        // No pinyin in any unmerged text before asking for help (including option children).
        compose.onAllNodes(hasText(pinyin, substring = true), useUnmergedTree = true).assertCountEquals(0)
        tag("choice-confirm").performScrollTo().assertIsNotEnabled()
        if (rejectBadInput) {
            val wrong = compose.onAllNodes(
                hasContentDescription("选择汉字", substring = true) and
                    (hasContentDescription("选择汉字 $char").not())
            ).fetchSemanticsNodes().firstOrNull()
                ?: error("First listening question needs a distractor to verify retry")
            val description = wrong.config[SemanticsProperties.ContentDescription].single()
            compose.onNodeWithContentDescription(description).performScrollTo().performClick()
            tag("choice-confirm").performScrollTo().performClick()
            tag("choice-feedback").assertTextContains("没关系，再听听看")
            tag("choice-confirm").assertIsNotEnabled()
            compose.onNodeWithContentDescription(description).assertIsNotEnabled()
            tag("lesson-next").assertIsNotEnabled()
            assertTrue(store().progress.known.isEmpty())
        }
        tag("choice-hint").performScrollTo().performClick()
        text("读音 $pinyin").assertExists()
        answerChoice(char)
        tag("lesson-next").assertIsEnabled().performClick()
        tag("lesson-step-3").assertExists()
        tag("lesson-next").assertIsNotEnabled()
        answerChoice(char)
        tag("lesson-next").assertIsEnabled().performClick()
        tag("lesson-step-4").assertExists()
        val collect = tag("lesson-next")
        collect.assertIsNotEnabled()
        tag("stroke-canvas").performScrollTo()
        waitStroke("tracing", 0)
        tag("stroke-canvas").assert(SemanticsMatcher.expectValue(StrokeTotalKey, medians.size))
        if (rejectBadInput) {
            tag("stroke-canvas").performTouchInput { click(center) }
            waitStroke("tracing", 0)
            traceMedian(medians.first().reversed())
            waitStroke("tracing", 0)
            tag("stroke-status").assertTextContains("再试试：一根手指，沿箭头写。", substring = true)
            collect.assertIsNotEnabled()
            assertFalse(char in store().progress.traced)
            assertFalse(char in store().progress.known)
        }
        medians.forEachIndexed { index, median ->
            traceMedian(median)
            waitStroke(if (index == medians.lastIndex) "complete" else "tracing", index + 1)
            if (index != medians.lastIndex) collect.assertIsNotEnabled()
        }
        assertTrue(char in store().progress.traced)
        assertFalse("Tracing alone must not finish the lesson", char in store().progress.known)
        collect.assertIsEnabled().performClick()
        tag("reward-card-$char").assertExists()
        tag("reward-celebration").assertExists()
        tag("reward-new-friend").assertContentDescriptionEquals("认识了新朋友")
    }

    private fun answerChoice(char: String) {
        tag("choice-option-$char").performScrollTo().performClick()
        tag("choice-confirm").performScrollTo().assertIsEnabled().performClick()
        text("找对啦！").assertExists()
        tag("choice-confirm").assertIsNotEnabled()
    }

    private fun answerFromVisibleHint(): String {
        tag("choice-hint").performScrollTo().performClick()
        val readings = mapOf("rì" to "日", "yuè" to "月", "shān" to "山")
        val visible = readings.filterKeys { reading ->
            compose.onAllNodesWithText("读音 $reading").fetchSemanticsNodes().isNotEmpty()
        }.values
        assertEquals("Help must identify one station answer", 1, visible.size)
        return visible.single()
    }

    private fun assertMapLeaf(char: String) {
        // The leaf decoration is merged into the clickable map card.
        mapScroll(hasContentDescription("重温$char"))
        compose.onNodeWithTag("map-leaf-$char", useUnmergedTree = true).assertExists()
    }

    private fun assertChestLocked() {
        mapText("宝箱尚未解锁").assertIsNotEnabled()
        tag("treasure-open").assertDoesNotExist()
        assertFalse(store().journey().readyForReview)
        assertEquals(0, store().progress.reviewedThrough)
    }

    private fun waitStroke(phase: String, completed: Int) {
        compose.waitUntil(15_000) {
            val node = tag("stroke-canvas").fetchSemanticsNode()
            node.config[StrokePhaseKey] == phase && node.config[StrokeCompletedKey] == completed
        }
        tag("stroke-canvas").assert(SemanticsMatcher.expectValue(StrokeCompletedKey, completed))
    }

    /** Exact inverse of StrokePractice.kt pointerInput: no completion semantics actions. */
    private fun traceMedian(median: List<Offset>) {
        tag("stroke-canvas").performScrollTo().performTouchInput {
            val scale = width * .85f / 1024f
            val pad = width * .075f
            fun screen(point: Offset) = Offset(pad + point.x * scale, pad + (900f - point.y) * scale)
            down(screen(median.first()))
            // Interpolate each original segment; even a two-point median yields real moves.
            median.zipWithNext().forEach { (a, b) ->
                for (i in 1..8) moveTo(screen(a + (b - a) * (i / 8f)), delayMillis = 16L)
            }
            up()
        }
        compose.waitForIdle()
    }

    private fun assetMedians(char: String): List<List<Offset>> {
        ZipInputStream(context.assets.open("strokes.zip")).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name != "$char.json" && entry.name != "strokes/$char.json") continue
                val json = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                val medians = json.getJSONArray("medians")
                assertEquals(json.getJSONArray("strokes").length(), medians.length())
                assertTrue(medians.length() in 1..64)
                return List(medians.length()) { index ->
                    val points = medians.getJSONArray(index)
                    assertTrue(points.length() >= 2)
                    List(points.length()) { n ->
                        val point = points.getJSONArray(n)
                        assertEquals(2, point.length())
                        val x = point.getDouble(0).toFloat()
                        val y = point.getDouble(1).toFloat()
                        assertTrue(x.isFinite() && y.isFinite())
                        Offset(x, y)
                    }
                }
            }
        }
        error("Missing packaged strokes for $char")
    }

    private fun requireDedicatedEmulator() {
        val emulator = Build.FINGERPRINT.startsWith("generic") || Build.FINGERPRINT.contains("emulator") ||
            Build.MODEL.contains("Emulator") || Build.MODEL.contains("sdk_gphone") || Build.HARDWARE in setOf("ranchu", "goldfish")
        assumeTrue("UI acceptance requires a dedicated emulator, never a user's physical device", emulator)
        assumeTrue("Runner must opt in with -e dedicatedIslandEmulator true",
            InstrumentationRegistry.getArguments().getString("dedicatedIslandEmulator") == "true")
    }

    private fun tag(value: String) = compose.onNodeWithTag(value)
    private fun text(value: String) = compose.onNodeWithText(value)

    /**
     * The adventure map is a LazyColumn: once the test scrolls down to the station card, the top
     * header item (including its start/continue button) is disposed and can no longer be found by
     * performScrollTo(). Scroll the lazy container to the item holding the target, which also
     * brings that exact node fully into the viewport, before interacting with it.
     */
    private fun mapScroll(matcher: SemanticsMatcher) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(matcher)
    }

    private fun mapText(value: String): SemanticsNodeInteraction {
        mapScroll(hasText(value))
        return text(value)
    }

    private fun mapDescription(value: String): SemanticsNodeInteraction {
        mapScroll(hasContentDescription(value))
        return compose.onNodeWithContentDescription(value)
    }
}
