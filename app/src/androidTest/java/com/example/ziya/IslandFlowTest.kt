package com.example.ziya

import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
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
    // Ambient loops never reach Compose idleness; the flow below relies on waitForIdle().
    @Before fun disableAmbientMotion() { KidMotion.ambientEnabled = false }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val portraitPhone get() = context.resources.configuration.run {
        screenWidthDp < 600 && screenHeightDp >= 820
    }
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
            waitForHome("日")
            tag("kid-home-review").assertIsNotEnabled()

            listOf("日", "月", "山").forEachIndexed { index, char ->
                tag("kid-home-start").assertIsEnabled().performClick()
                finishLesson(char, strokes.getValue(char), rejectBadInput = index == 0)
                val saved = store()
                val learned = listOf("日", "月", "山").take(index + 1).toSet()
                assertEquals(learned, saved.progress.known)
                assertEquals(learned, saved.progress.traced)
                assertEquals(index + 1, saved.progress.stars)
                assertEquals(0, saved.progress.reviewedThrough)
                assertEquals(learned, saved.progress.dailyChars)
                assertEquals(1, saved.progress.streak)
                assertPhoneLayout("kid-done", "reward-home")
                visibleTag("reward-home").performClick()
                tag("kid-home").assertExists()
                tag("kid-home-review").assertIsEnabled()
                // The review page lists exactly the characters learned so far.
                tag("kid-home-review").performClick()
                tag("kid-review").assertExists()
                assertPhoneLayout("kid-review", "kid-review-start", "kid-review-memory", "kid-review-home")
                assertPhoneLayout("review-grid", "review-card-$char", "review-pinyin-$char",
                    "review-hanzi-$char", "review-speaker-$char")
                learned.forEach { tag("review-card-$it").assertExists() }
                tag("kid-review-home").performClick()
                tag("kid-home").assertExists()
            }
            assertTrue(store().journey().readyForReview)
            assertNull(store().journey().next)
            tag("treasure-open").assertDoesNotExist()

            // The station round is started from the same big button a child uses.
            tag("kid-home-start").assertIsEnabled().performClick()
            val seen = mutableSetOf<String>()
            val station = listOf("日", "月", "山")
            repeat(3) { index ->
                tag("review-next").assertIsNotEnabled()
                val answer = answerAnyOf(station)
                assertTrue("Station must ask each learned character once", seen.add(answer))
                assertEquals(0, store().progress.reviewedThrough)
                tag("treasure-open").assertDoesNotExist()
                // The next-question button lives in the fixed footer, outside any scroll container.
                tag("review-next").assertIsDisplayed().assertIsEnabled().performClick()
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
            waitForHome("水")
            val restored = store()
            assertEquals(persisted, restored.progress)
            val journey = restored.journey()
            assertEquals(2, journey.chapter)
            assertEquals("水", journey.next?.char)
            tag("kid-home-start").assertIsEnabled().performClick()
            tag("lesson-step-1").assertExists()
            assertEquals("水", store().progress.lastChar)
        }
    }

    private fun waitForHome(expectedChar: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("kid-home").fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        tag("kid-home").assertExists()
        tag("kid-home-char").assertTextEquals(expectedChar)
        assertPhoneLayout("kid-home", "kid-home-char", "kid-home-speak", "kid-home-start",
            "kid-home-memory", "kid-home-review")
    }

    private fun visibleTag(value: String) = if (portraitPhone) tag(value) else tag(value).performScrollTo()

    private fun assertPhoneLayout(viewportTag: String, vararg contentTags: String) {
        if (!portraitPhone) return
        val viewport = tag(viewportTag).fetchSemanticsNode().boundsInRoot
        contentTags.forEach { value ->
            val node = compose.onNodeWithTag(value, useUnmergedTree = true).fetchSemanticsNode()
            val bounds = Rect(node.positionInRoot, node.size.toSize())
            val visible = viewport.intersect(node.boundsInRoot)
            assertTrue("$value $bounds must be fully visible in $viewportTag $viewport, visible=$visible",
                !visible.isEmpty && bounds.left >= visible.left - .5f && bounds.top >= visible.top - .5f &&
                    bounds.right <= visible.right + .5f && bounds.bottom <= visible.bottom + .5f)
        }
    }

    private fun assertPhoneChoices(viewportTag: String): Array<String> {
        if (!portraitPhone) return emptyArray()
        val options = compose.onAllNodes(SemanticsMatcher("choice options") {
            it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("choice-option-") == true
        }).fetchSemanticsNodes().map { it.config[SemanticsProperties.TestTag] }.toTypedArray()
        assertTrue("Expected choices in $viewportTag", options.isNotEmpty())
        assertPhoneLayout(viewportTag, *options)
        return options
    }

    private fun finishLesson(char: String, medians: List<List<Offset>>, rejectBadInput: Boolean) {
        tag("lesson-step-1").assertExists()
        tag("story-dot-1").assertExists()
        tag("story-dot-2").assertExists()
        tag("story-dot-3").assertExists()
        // Child mode hides captions and the motion switch: nothing on this page has to be read.
        compose.onAllNodesWithText("减少动态效果").assertCountEquals(0)
        tag("kid-learn-char").assertExists()
        assertPhoneLayout("lesson-step-1", "story-dot-3", "kid-learn-char", "kid-learn-speak")
        visibleTag("kid-learn-speak").assertIsDisplayed()
        tag("lesson-next").assertIsEnabled().performClick()
        tag("lesson-step-2").assertExists()
        if (rejectBadInput) {
            assertPhoneChoices("lesson-step-2")
            // A wrong tap only marks the tile and explains it; nothing is deducted and the
            // child may retry, so the lesson cannot advance yet.
            val wrong = compose.onAllNodes(
                hasContentDescription("选择汉字", substring = true) and
                    (hasContentDescription("选择汉字 $char").not())
            ).fetchSemanticsNodes().firstOrNull()
                ?: error("First listening question needs a distractor to verify retry")
            val wrongChar = wrong.config[SemanticsProperties.ContentDescription].single()
                .removePrefix("选择汉字 ").trim()
            visibleTag("choice-option-$wrongChar").performClick()
            tag("kid-question-hint").assertExists()
            // The tried tile stays marked and cannot be tapped again.
            tag("choice-option-$wrongChar").assertIsNotEnabled()
            tag("lesson-next").assertIsNotEnabled()
            assertTrue(store().progress.known.isEmpty())
        }
        answerChoice(char, "lesson-step-2")
        tag("lesson-next").assertIsEnabled().performClick()
        tag("lesson-step-3").assertExists()
        tag("lesson-next").assertIsNotEnabled()
        answerChoice(char, "lesson-step-3")
        tag("lesson-next").assertIsEnabled().performClick()
        tag("lesson-step-4").assertExists()
        val collect = tag("lesson-next")
        collect.assertIsNotEnabled()
        waitStroke("tracing", 0, round = 1)
        assertPhoneLayout("lesson-step-4", "stroke-canvas", "stroke-progress", "stroke-status",
            "stroke-demo", "stroke-replay", "stroke-audio")
        visibleTag("stroke-canvas").assert(SemanticsMatcher.expectValue(StrokeTotalKey, medians.size))
        if (rejectBadInput) {
            tag("stroke-canvas").performTouchInput { click(center) }
            waitStroke("tracing", 0, round = 1)
            traceMedian(medians.first().reversed())
            waitStroke("tracing", 0, round = 1)
            tag("stroke-status").assertTextContains("再试试：一根手指，沿箭头写。", substring = true)
            collect.assertIsNotEnabled()
            assertFalse(char in store().progress.traced)
            assertFalse(char in store().progress.known)
        }
        medians.forEachIndexed { index, median ->
            traceMedian(median)
            val nextRound = index == medians.lastIndex
            waitStroke("tracing", if (nextRound) 0 else index + 1, round = if (nextRound) 2 else 1)
            collect.assertIsNotEnabled()
        }
        tag("stroke-canvas").assert(SemanticsMatcher.expectValue(StrokeTotalKey, medians.size))
        assertFalse("The first round must not record tracing completion", char in store().progress.traced)
        assertFalse("The first round must not finish the lesson", char in store().progress.known)
        medians.forEachIndexed { index, median ->
            traceMedian(median)
            waitStroke(if (index == medians.lastIndex) "complete" else "tracing", index + 1, round = 2)
            if (index != medians.lastIndex) collect.assertIsNotEnabled()
        }
        assertTrue(char in store().progress.traced)
        assertFalse("Tracing alone must not finish the lesson", char in store().progress.known)
        collect.assertIsEnabled().performClick()
        tag("reward-card-$char").assertExists()
        tag("reward-celebration").assertExists()
        tag("reward-new-friend").assertContentDescriptionEquals("认识了新朋友")
    }

    private fun answerChoice(char: String, viewportTag: String) {
        val options = assertPhoneChoices(viewportTag)
        visibleTag("choice-option-$char").performClick()
        tag("kid-question-solved").assertExists()
        assertPhoneLayout(viewportTag, *options)
    }

    /** Answers whichever of the given characters is offered, and returns it. */
    private fun answerAnyOf(candidates: List<String>): String {
        val offered = candidates.firstOrNull { char ->
            compose.onAllNodesWithTag("choice-option-$char").fetchSemanticsNodes().isNotEmpty()
        } ?: error("None of $candidates is offered as an option")
        answerChoice(offered, "review-question")
        return offered
    }

    private fun waitStroke(phase: String, completed: Int, round: Int) {
        compose.waitUntil(15_000) {
            val node = tag("stroke-canvas").fetchSemanticsNode()
            node.config[StrokePhaseKey] == phase && node.config[StrokeCompletedKey] == completed &&
                node.config[StrokeRoundKey] == round
        }
        tag("stroke-canvas")
            .assert(SemanticsMatcher.expectValue(StrokePhaseKey, phase))
            .assert(SemanticsMatcher.expectValue(StrokeCompletedKey, completed))
            .assert(SemanticsMatcher.expectValue(StrokeRoundKey, round))
    }

    /** Exact inverse of StrokePractice.kt pointerInput: no completion semantics actions. */
    private fun traceMedian(median: List<Offset>) {
        visibleTag("stroke-canvas").performTouchInput {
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
}
