package site.hammerlimbo.unhinged.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.localStorage
import java.time.LocalDate
import java.time.ZoneId

/** The pages behind Home's numbers: a dial opens its line, a lift opens from its line, a day opens History. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class DepthUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("Asia/Kolkata")
    // A Friday: this week has strength and cardio, and nothing on Sport yet.
    private val today = LocalDate.of(2026, 11, 20)

    private fun sample(): AppState {
        val state = AppState(localStorage(MemoryTextStore()), welcomed = false).also { it.enter(true, today, zone) }
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.waitForIdle()
        return state
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(800)
        compose.waitForIdle()
    }

    @Test
    fun aDialOpensItsLineAndBackReturnsHome() {
        val state = sample()
        compose.onNodeWithContentDescription("Open Strength", substring = true).performClick()
        settle()
        assertEquals(Detail.OfLine(Line.STRENGTH), state.detail)
        compose.onNodeWithText("BY PART OF THE BODY").assertExists()
        compose.onNodeWithText("THIS WEEK").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        settle()
        assertNull(state.detail)
        compose.onNodeWithText("BY PART OF THE BODY").assertDoesNotExist()
    }

    @Test
    fun theSystemBackLeavesALiftForItsLineThenTheLineForHome() {
        val state = sample()
        compose.runOnUiThread { state.openLine(Line.STRENGTH) }
        settle()
        compose.onNodeWithText("Bench press").performScrollTo().performClick()
        settle()
        assertEquals(Detail.OfLift("Bench press", Line.STRENGTH), state.detail)
        compose.onNodeWithText("EVERY TIME, TOP SET").assertExists()
        compose.onNodeWithText("EST. 1RM").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertEquals(Detail.OfLine(Line.STRENGTH), state.detail)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertNull(state.detail)
    }

    @Test
    fun aLineWithNothingYetThisWeekOpensOnLastWeek() {
        val state = sample()
        compose.runOnUiThread { state.openLine(Line.SPORT) }
        settle()
        compose.onNodeWithText("LAST WEEK").assertExists()
        compose.onNodeWithText("Badminton").assertExists()
        compose.onNodeWithContentDescription("The week after").performClick()
        settle()
        compose.onNodeWithText("THIS WEEK").assertExists()
        compose.onNodeWithText("Nothing on Sport this week", substring = true).assertExists()
    }

    @Test
    fun aDayOnTheWeekStripOpensHistoryAtThatDay() {
        val state = sample()
        // Tuesday 17 Nov: the first day this week with something on it.
        compose.onAllNodesWithContentDescription("Open in History", substring = true)[0].performClick()
        settle()
        assertEquals(Tab.HISTORY, state.tab)
        assertNull(state.historyDay)
        compose.onNodeWithText("Tue 17 Nov").assertIsDisplayed()
    }

    @Test
    fun aLiftThatBeatsEverythingBeforeShowsNewBestOnTheSheet() {
        val state = sample()
        compose.runOnUiThread {
            state.go(Tab.LOG)
            state.log.words = "bench 5x5 @65, zercher carry 3x20 @40"
        }
        settle()
        compose.onNodeWithText("NEW BEST").assertExists()
        // Once on the sheet; the carry has never been logged, so it has nothing to beat.
        assertEquals(1, compose.onAllNodes(androidx.compose.ui.test.hasText("NEW BEST")).fetchSemanticsNodes().size)
        compose.runOnUiThread { state.log.words = "bench 3x5 @50" }
        settle()
        compose.onNodeWithText("NEW BEST").assertDoesNotExist()
        assertTrue(state.storage.sessions.items.value.isNotEmpty())
    }
}
