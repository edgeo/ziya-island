package com.example.ziya

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TodayNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun fourDestinations_switchScreensAndKeepProgress() {
        val before = GameStore(context).progress
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitForIdle()
            compose.onNodeWithTag("today-task-card").assertExists()
            compose.onNodeWithTag("destination-today").assertIsSelected()

            compose.onNodeWithTag("destination-explore").performClick()
            compose.onNodeWithTag("explore-map").assertExists()
            compose.onNodeWithTag("destination-explore").assertIsSelected()

            compose.onNodeWithTag("destination-cards").performClick()
            compose.onNodeWithTag("destination-cards").assertIsSelected()
            compose.onNodeWithText("我的汉字朋友").assertExists()

            compose.onNodeWithTag("destination-garden").performClick()
            compose.onNodeWithTag("destination-garden").assertIsSelected()
            compose.onNodeWithText("小芽的成长花园").assertExists()

            compose.onNodeWithTag("destination-today").performClick()
            compose.onNodeWithTag("today-task-card").assertExists()
        }
        assertEquals(before, GameStore(context).progress)
    }
}
