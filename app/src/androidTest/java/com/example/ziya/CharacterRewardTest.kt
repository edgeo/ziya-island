package com.example.ziya

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compare only the hero, on the same device/run: no golden, wall-clock delay or font baseline. */
@RunWith(AndroidJUnit4::class)
class CharacterRewardTest {
    @get:Rule val compose = createComposeRule()
    // Ambient loops never reach Compose idleness; the hero must still settle to a stable pose.
    @Before fun disableAmbientMotion() { KidMotion.ambientEnabled = false }
    private val entry = Entry("日", "rì", listOf("日出", "日子"), "太阳。", "nature")
    private var continues = 0
    private var homes = 0

    private fun launch(newFriend: Boolean = true, reduced: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme {
                // A bounded small-screen viewport forces the real PlayPage scroll path.
                Box(Modifier.size(360.dp, 600.dp)) {
                    CharacterReward(entry, newFriend, { continues++ }, { homes++ }, reduceMotion = reduced)
                }
            }
        }
        compose.waitForIdle()
    }

    private fun hero(): ImageBitmap = compose.onNodeWithTag("reward-celebration")
        .assertIsDisplayed().captureToImage()

    private fun changedPixels(a: ImageBitmap, b: ImageBitmap): Int {
        assertEquals(a.width, b.width)
        assertEquals(a.height, b.height)
        val left = a.toPixelMap()
        val right = b.toPixelMap()
        var changed = 0
        for (y in 0 until a.height) for (x in 0 until a.width) {
            if (left[x, y] != right[x, y]) changed++
        }
        return changed
    }

    private fun immediateButtons() {
        val time = compose.mainClock.currentTime
        // Invoke the accessibility click directly: animated scroll-to itself needs frames.
        // These actions must already exist and be enabled while the hero clock is paused.
        compose.onNodeWithTag("reward-continue")
            .assertExists().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithTag("reward-home")
            .assertExists().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.runOnIdle {
            assertEquals(1, continues)
            assertEquals(1, homes)
        }
        assertEquals("Buttons must not wait for the celebration", time, compose.mainClock.currentTime)
    }

    private fun buttonsRemainReachableOnSmallScreen() {
        // Scrolling has its own animation; unpause only after the hero assertions.
        compose.mainClock.autoAdvance = true
        compose.onNodeWithTag("reward-continue").performScrollTo()
            .assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithTag("reward-home").performScrollTo()
            .assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(2, continues)
            assertEquals(2, homes)
        }
    }

    @Test fun newFriend_hasLeafAndImmediateActions_heroChangesThenSettles() {
        launch()
        compose.onNodeWithTag("reward-new-friend")
            .assertContentDescriptionEquals("认识了新朋友")
        compose.onNodeWithTag("reward-card-日").assertContentDescriptionEquals("字卡 日，读音 rì")
        compose.onNodeWithText("+1").assertExists()
        immediateButtons()
        val start = hero()
        compose.mainClock.advanceTimeBy(176)
        val moving = hero()
        assertTrue("Hero must visibly animate", changedPixels(start, moving) > 100)
        compose.mainClock.advanceTimeBy(1100)
        val settled = hero()
        assertTrue("Hero must reach a distinct final pose", changedPixels(moving, settled) > 100)
        compose.mainClock.advanceTimeBy(2000)
        assertEquals("One-shot hero must stay settled", 0, changedPixels(settled, hero()))
        buttonsRemainReachableOnSmallScreen()
    }

    @Test fun reducedMotion_isStaticAndReplayHasNoNewFriendAward() {
        launch(newFriend = false, reduced = true)
        compose.onNodeWithTag("reward-new-friend").assertDoesNotExist()
        compose.onNodeWithContentDescription("认识了新朋友").assertDoesNotExist()
        compose.onNodeWithText("+1").assertDoesNotExist()
        compose.onNodeWithText("重温").assertExists()
        immediateButtons()
        val start = hero()
        compose.mainClock.advanceTimeBy(176)
        assertEquals("Reduced motion must start static", 0, changedPixels(start, hero()))
        compose.mainClock.advanceTimeBy(3000)
        assertEquals("Reduced motion must remain static", 0, changedPixels(start, hero()))
        buttonsRemainReachableOnSmallScreen()
    }
}
