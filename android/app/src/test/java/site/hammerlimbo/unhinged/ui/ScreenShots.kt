package site.hammerlimbo.unhinged.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import site.hammerlimbo.unhinged.core.Edit
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.sampleSessions
import site.hammerlimbo.unhinged.core.sampleSuggestion
import java.time.LocalDate
import java.time.ZoneId

/**
 * Renders each screen to a PNG on the JVM, with no phone attached, so the look can be checked and
 * compared with the web app. Images are written to app/build/shots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class ScreenShots {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)

    private fun seeded(): Storage = localStorage(MemoryTextStore()).also { s ->
        sampleSessions(today, zone).forEach { s.sessions.put(it.copy(sample = false)) }
    }

    private fun shoot(name: String, state: AppState) {
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.mainClock.advanceTimeBy(2000)
        compose.onRoot().captureRoboImage("build/shots/$name.png")
    }

    @Test
    fun welcome() = shoot("welcome", AppState(localStorage(MemoryTextStore()), welcomed = false))

    @Test
    fun logTyped() = shoot("log", AppState(seeded(), welcomed = true).also {
        it.log.words = "badminton 1 hr, curls 3x12 @12, aerial hoop 40 min"
    })

    @Test
    fun logEmpty() = shoot("log-empty", AppState(seeded(), welcomed = true))

    @Test
    fun logEditor() = shoot("log-editor", AppState(seeded(), welcomed = true).also {
        it.log.words = "bench 4x8 @60, zercher carry 3x20 @40"
        it.log.editing = "bench 4x8 @60#0" to Field.SETS
    })

    @Test
    fun history() = shoot("history", AppState(seeded(), welcomed = true, tab = Tab.HISTORY))

    @Test
    fun insights() = shoot("insights", AppState(seeded(), welcomed = true, tab = Tab.INSIGHTS))

    @Test
    fun todaySample() = shoot("today", AppState(localStorage(MemoryTextStore()), welcomed = false).also { it.enter(true, today, zone) })

    @Suppress("unused")
    private val keep = Edit()
}
