package com.example.ziya

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Deterministic transport fake: no MediaPlayer, TTS, or physical playback. */
@RunWith(AndroidJUnit4::class)
class CharacterStoryTest {
    @get:Rule val compose = createComposeRule()
    // Ambient loops never reach Compose idleness; this test relies on waitForIdle().
    @Before fun disableAmbientMotion() { KidMotion.ambientEnabled = false }
    private val entry = Entry("测", "cè", listOf("测试"), "测试故事。", "life")
    private val story = StoryContent("meaning", "book", listOf("第一段", "第二段", "第三段"), durationMs = 3000)
    private val requests = mutableListOf<Pair<String, (Boolean) -> Unit>>()
    private var stops = 0
    private val pauseRevision = mutableStateOf(0)

    private fun launch(sound: Boolean = true) {
        compose.setContent {
            MaterialTheme {
                // Match the real screen: a stable full-size scrolling viewport, not
                // a window sized to a card whose height changes with the selected frame.
                Column(Modifier.fillMaxSize().systemBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 16.dp)) {
                    CharacterStory(entry, active = true, onSpeak = {},
                        content = ContentSnapshot(stories = mapOf(entry.char to story)),
                        soundEnabled = sound,
                        pauseRevision = pauseRevision.value,
                        onNarrate = { text, complete ->
                            check(Looper.myLooper() == Looper.getMainLooper())
                            requests.add(text to complete)
                        },
                        onStopSpeech = { stops++ })
                }
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(story.frames[0]).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun frame(index: Int) {
        try {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(story.frames[index]).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: Throwable) {
            android.util.Log.e("CharacterStoryTest", "Expected frame=$index; requests=" +
                compose.runOnIdle { requests.map { it.first } } + "\n" +
                compose.onRoot(useUnmergedTree = true).printToString())
            throw failure
        }
        compose.onNodeWithText(story.frames[index]).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("测的词语联想，第${index + 1}幅，共三幅").assertExists()
        repeat(3) { dot ->
            compose.onNodeWithTag("story-dot-${dot + 1}")
                .assertContentDescriptionEquals("第${dot + 1}幅")
                .assertIsEnabled()
                .assert(if (dot == index) isSelected() else isNotSelected())
        }
        compose.onNodeWithContentDescription("重播").assertIsEnabled()
        compose.onNodeWithContentDescription("减少动态效果").assertExists()
    }

    private fun awaitRequests(count: Int, frame: Int = count - 1) {
        compose.waitUntil(5_000) { compose.runOnIdle { requests.size >= count } }
        compose.runOnIdle {
            assertEquals("Unexpected narration sequence: ${requests.map { it.first }}", count, requests.size)
            assertEquals("Narration request $count must match frame ${frame + 1}",
                story.frames[frame], requests[count - 1].first)
        }
    }

    // CharacterStory deliberately uses uptime for fallback timing, not the Compose frame clock.
    private fun elapse(ms: Long) {
        android.os.SystemClock.sleep(ms)
        compose.waitForIdle()
    }

    @Test
    fun narrationCompletionGatesFrames_pauseInvalidatesStaleCompletion_manualAndReplayWork() {
        launch()
        awaitRequests(1)
        elapse(1300)
        frame(0) // Even after the fallback interval, pending narration must not advance.
        compose.runOnIdle { requests[0].second(true) }
        awaitRequests(2)
        frame(1)
        elapse(1300)
        frame(1)
        compose.onNodeWithContentDescription("暂停").performClick()
        val stopped = compose.runOnIdle { stops }
        assertTrue(stopped > 0)
        compose.runOnIdle { requests[1].second(true) } // Deliberately late canceled transport callback.
        elapse(200)
        frame(1)
        compose.runOnIdle { assertEquals(2, requests.size) }
        compose.onNodeWithTag("story-dot-3").performClick()
        frame(2)
        compose.onNodeWithContentDescription("朗读").performClick()
        awaitRequests(3)
        compose.runOnIdle {
            assertEquals(story.frames[2], requests[2].first)
            requests[2].second(true)
        }
        elapse(200)
        frame(2) // Manual reading never advances or restarts the story.
        compose.onNodeWithContentDescription("重播").performClick()
        awaitRequests(4, frame = 0)
        frame(0)
        compose.runOnIdle {
            assertEquals(story.frames[0], requests[3].first)
            requests[3].second(true)
        }
        awaitRequests(5, frame = 1)
        frame(1)
        compose.runOnIdle { requests[4].second(true) }
        awaitRequests(6, frame = 2)
        frame(2)
        compose.runOnIdle { requests[5].second(true) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithContentDescription("播放").fetchSemanticsNodes().isNotEmpty()
        }
        frame(2)
    }

    @Test
    fun pauseRevisionWhileStillActive_invalidatesCompletion_thenPlayResumes() {
        launch()
        awaitRequests(1)
        val previousStops = compose.runOnIdle { stops }
        // Model a lifecycle pause/resume coalesced before recomposition: active stays true.
        compose.runOnIdle { pauseRevision.value++ }
        compose.onNodeWithContentDescription("播放").assertIsEnabled()
        compose.runOnIdle {
            assertTrue(stops > previousStops)
            requests[0].second(true)
        }
        elapse(1300)
        frame(0)
        compose.runOnIdle { assertEquals(1, requests.size) }
        compose.onNodeWithContentDescription("播放").performClick()
        awaitRequests(2, frame = 0)
        compose.runOnIdle {
            assertEquals(story.frames[0], requests[1].first)
            requests[0].second(true) // Still stale after a new request starts.
        }
        elapse(200)
        frame(0)
        compose.runOnIdle {
            assertEquals(2, requests.size)
            requests[1].second(true)
        }
        awaitRequests(3, frame = 1)
        frame(1)
        compose.onNodeWithContentDescription("暂停").performClick()
    }

    @Test
    fun silentStoryUsesTimerWithoutRequestingNarration() {
        launch(sound = false)
        frame(0)
        compose.onNodeWithContentDescription("朗读").assertIsNotEnabled()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText(story.frames[1]).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("暂停").performClick()
        frame(1)
        compose.runOnIdle { assertTrue(requests.isEmpty()) }
    }
}
