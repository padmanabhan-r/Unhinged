package site.hammerlimbo.unhinged.ui

import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The opening takes the system's screen away as soon as it is drawn, and goes once the name is in and it has lifted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OpeningTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun handsOverAtOnceThenLiftsAwayOnceTheNameIsIn() {
        var shown = 0
        var done = 0
        compose.mainClock.autoAdvance = false
        compose.setContent { Opening(null, onShown = { shown++ }, onDone = { done++ }) }
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(1, shown)

        compose.mainClock.advanceTimeBy(OpeningTimes.END - 100)
        assertEquals(0, done)

        compose.mainClock.advanceTimeBy(200)
        assertEquals(1, done)
        assertEquals(1, shown)
    }

    @Test
    fun theNameIsInWellBeforeItLifts() {
        assertEquals(410L, OpeningTimes.LETTERS)
        assertEquals(1200L, OpeningTimes.HOLD)
        assertEquals(1850L, OpeningTimes.END)
    }
}
