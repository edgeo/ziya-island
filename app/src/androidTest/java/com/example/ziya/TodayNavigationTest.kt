package com.example.ziya

import android.app.UiAutomation
import android.provider.Settings
import android.view.Surface
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TodayNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var previousAmbientMotion = true
    @Before fun disableAmbientMotion() {
        previousAmbientMotion = KidMotion.ambientEnabled
        KidMotion.ambientEnabled = false
    }
    @After fun restoreAmbientMotion() { KidMotion.ambientEnabled = previousAmbientMotion }
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun loadStore() = GameStore(context, ContentRepository(context).load())

    private fun waitForHome() {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("kid-home")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() &&
                compose.onAllNodesWithTag("kid-home-review")
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    @Test
    fun homeAndReview_switchScreensAndKeepProgress() {
        val store = loadStore()
        val before = store.progress
        val canReview = store.entries.any { it.char in before.known && it.char in before.traced }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForHome()
            compose.onNodeWithTag("kid-home-card").assertIsDisplayed()
            val viewport = compose.onNodeWithTag("kid-home").fetchSemanticsNode().boundsInRoot
            listOf("kid-home-memory", "kid-home-review", "kid-home-start").forEach { tag ->
                val node = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode()
                val bounds = Rect(node.positionInRoot, node.size.toSize())
                assertTrue(
                    "$tag bounds $bounds exceed kid-home viewport $viewport",
                    bounds.left >= viewport.left && bounds.top >= viewport.top &&
                        bounds.right <= viewport.right && bounds.bottom <= viewport.bottom
                )
            }
            compose.onNodeWithTag("kid-home-start").assertIsEnabled()

            if (store.journey().next != null) {
                compose.onNodeWithTag("kid-home-char").assertIsDisplayed()
                compose.onNodeWithTag("kid-home-speak").assertIsDisplayed().performClick()
            }

            if (canReview) {
                compose.onNodeWithTag("kid-home-review").assertIsEnabled().performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithTag("kid-review")
                        .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
                }
                compose.onNodeWithTag("kid-review-home").performClick()
                waitForHome()
            } else {
                compose.onNodeWithTag("kid-home-review").assertIsNotEnabled()
            }
        }
        assertEquals(before, loadStore().progress)
    }

    @Test
    fun memoryGame_rotationKeepsRevealedCardAndProgress() {
        val store = loadStore()
        val before = store.progress
        val learned = store.entries.filter { it.char in before.known && it.char in before.traced }
        val firstChar = learned.firstOrNull()?.char

        fun assertLitCard() {
            compose.onNodeWithTag("review-card-$firstChar").assertContentDescriptionEquals("$firstChar 已点亮，再听一次")
            compose.onNodeWithTag("review-heard-count").assertTextEquals("听听字朋友，点亮小星星 1/${learned.size}")
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForHome()
            if (firstChar == null) {
                compose.onNodeWithTag("kid-home-memory").assertIsDisplayed().performClick()
            } else {
                compose.onNodeWithTag("kid-home-review").performClick()
                compose.onNodeWithTag("review-card-$firstChar").performClick()
                assertLitCard()
                compose.onNodeWithTag("kid-review-memory").performClick()
            }
            val card = compose.onNodeWithTag("memory-card-0")
            card.assertIsDisplayed().performClick()
            card.assert(hasContentDescription("，已翻开", substring = true))
            val revealed = card.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()

            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val autoRotate = Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            val orientation = context.resources.configuration.orientation
            var rotation = Surface.ROTATION_0
            scenario.onActivity { rotation = it.windowManager.defaultDisplay.rotation }
            try {
                assertTrue(automation.setRotation((rotation + 1) % 4))
                compose.waitUntil(10_000) {
                    context.resources.configuration.orientation != orientation &&
                        compose.onAllNodesWithTag("memory-card-0")
                            .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
                }
                compose.onNodeWithTag("memory-card-0").assertIsDisplayed().assertContentDescriptionEquals(revealed)
                compose.onNodeWithTag("memory-close").assertIsDisplayed().performClick()
                compose.onNodeWithTag("memory-game").assertDoesNotExist()
                if (firstChar != null) {
                    assertLitCard()
                    compose.onNodeWithTag("kid-review-home").assertIsDisplayed().performClick()
                }
                waitForHome()
            } finally {
                automation.setRotation(rotation)
                if (autoRotate == 1) automation.setRotation(UiAutomation.ROTATION_UNFREEZE)
            }
        }
        assertEquals(before, loadStore().progress)
    }

    @Test
    fun parentPages_scrollSettingsAndReturnHomeWithoutChangingProgress() {
        val before = loadStore().progress
        ActivityScenario.launch(MainActivity::class.java).use {
            waitForHome()
            compose.onNodeWithTag("kid-settings").performClick()
            compose.onNodeWithText("家长设置").assertIsDisplayed()
            compose.onNodeWithText("从 GitHub 下载完成后", substring = true).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("本机内容版本：", substring = true).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("家长页面").assertIsDisplayed().performClick()
            compose.onNodeWithTag("destination-explore").assertIsDisplayed().assertIsSelected()
            for (tab in listOf("practice", "cards", "garden", "explore")) {
                compose.onNodeWithTag("destination-$tab").assertIsDisplayed().performClick().assertIsSelected()
            }
            compose.onNodeWithContentDescription("设置").assertIsDisplayed().performClick()
            compose.onNodeWithText("关闭").assertIsDisplayed().performClick()
            compose.onNodeWithText("回首页").assertIsDisplayed().performClick()
            waitForHome()
        }

        assertEquals(before, loadStore().progress)
    }
}
