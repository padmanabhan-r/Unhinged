package site.hammerlimbo.unhinged.ui

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.sampleSessions
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Log screen with the keyboard up, which is how it is used. The keyboard is stood in for by the space
 * Android reports for it; the image is written to app/build/shots/log-keyboard.png with that space left empty.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class KeyboardShots {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)
    private val density = 2.625f
    private val keyboardPx = (320 * density).toInt()

    private fun open(words: String): AppState {
        val storage = localStorage(MemoryTextStore()).also { s -> sampleSessions(today, zone).forEach { s.sessions.put(it.copy(sample = false)) } }
        val state = AppState(storage, welcomed = true, tab = Tab.LOG).also { it.log.words = words }
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.activityRule.scenario.onActivity { a ->
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboardPx))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(a.findViewById<ViewGroup>(android.R.id.content), insets)
        }
        compose.mainClock.advanceTimeBy(2000)
        return state
    }

    @Test
    fun theSaveButtonSitsOnTheKeyboardAndTheNewestStationIsInView() {
        open("bench 4x8 @60, laterals 3x15, badminton 1 hr")
        compose.onRoot().captureRoboImage("build/shots/log-keyboard.png")

        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val keyboardTop = screen.bottom - keyboardPx
        val save = compose.onNodeWithText("SAVE SESSION", substring = true).fetchSemanticsNode().boundsInRoot
        // The dock keeps 10dp under the button; nothing else may stand between it and the keyboard.
        val gap = keyboardTop - save.bottom
        assertTrue("the save button is ${gap / density}dp above the keyboard", gap >= 0 && gap <= 12 * density)
        // The last thing typed is the last station, and it is on screen above the dock.
        compose.onNodeWithText("Badminton").assertIsDisplayed()
    }
}
