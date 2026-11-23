package site.hammerlimbo.unhinged.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import site.hammerlimbo.unhinged.R
import site.hammerlimbo.unhinged.core.Group
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.PlannedLift
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.readShorthand
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.sampleSessions
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * The Google Play listing images, rendered from the real screens at the sizes Play accepts (no side longer
 * than twice the other). Only runs with STORE_SHOTS=1, so ordinary test runs stay quick:
 * `STORE_SHOTS=1 ./gradlew :app:testDebugUnitTest --tests '*StoreShots*'`. Written to app/build/store/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class StoreShots(private val folder: String) {
    @get:Rule
    val compose = createComposeRule()

    protected val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    protected val today: LocalDate = LocalDate.of(2026, 11, 20)

    @Before
    fun onlyWhenAsked() = assumeTrue(System.getenv("STORE_SHOTS") == "1")

    private fun seeded(): Storage = localStorage(MemoryTextStore()).also { s ->
        sampleSessions(today, zone).forEach { s.sessions.put(it.copy(sample = false)) }
    }

    /**
     * The sample week plus a push-only session today, and tomorrow's session written for it: what Home flags and
     * what Plan offers next.
     */
    private fun pushedWeek(): Storage = seeded().also { s ->
        val words = "bench 10x5 @60, ohp 4x8 @35"
        s.sessions.put(Session("push", today.atTime(9, 30).atZone(zone).toInstant().toString(), words, Line.STRENGTH, readShorthand(words)))
        s.suggestions.put(
            Suggestion(
                id = "next", forDay = today.plusDays(1).toString(), at = today.atTime(18, 0).atZone(zone).toInstant().toString(),
                servedBy = ServedBy.CLOUD, line = Line.STRENGTH,
                lifts = listOf(
                    PlannedLift("Barbell row", Group.PULL, 3, 8, null, 47.5),
                    PlannedLift("Lat pulldown", Group.PULL, 3, 10, null, null),
                    PlannedLift("Face pull", Group.PULL, 3, 15, null, null),
                ),
                why = "Pull exercises have rested longest this week.",
            ),
        )
    }

    private fun shoot(name: String, state: AppState, then: () -> Unit = {}) {
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.mainClock.advanceTimeBy(2000)
        then()
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/store/$folder/$name.png")
    }

    /** The route follows what is typed; scrolled back up, as a person would, the dials show in full. */
    private fun scrolledUp() = compose.onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown() }

    @Test fun a_home() = shoot("1-home", AppState(pushedWeek(), welcomed = true, tab = Tab.HOME))

    @Test fun b_log() = shoot("2-log", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "badminton 1 hr, curls 3x12 @12, aerial hoop 40 min"
    }, ::scrolledUp)

    @Test fun c_plan() = shoot("3-plan", AppState(pushedWeek(), welcomed = true, tab = Tab.PLAN))

    // With no model in a test there is no "Write it for me"; the import is shown as the app shows it with one.
    @Test fun d_change() = shoot("4-change", AppState(pushedWeek(), welcomed = true, tab = Tab.PLAN).also { it.showPlanImport = true }) {
        compose.onNodeWithText("Import a plan", substring = true, ignoreCase = true).performScrollTo()
    }

    @Test fun e_history() = shoot("5-history", AppState(pushedWeek(), welcomed = true, tab = Tab.HISTORY))

    @Test fun f_editor() = shoot("6-editor", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "bench 4x8 @60, zercher carry 3x20 @40"
        it.log.editing = "bench 4x8 @60#0" to Field.SETS
    })

    @Test fun g_welcome() = shoot("7-welcome", AppState(localStorage(MemoryTextStore()), welcomed = false))
}

/** 1080 × 1920 class phone, 9:16. */
@Config(sdk = [35], qualifiers = "w411dp-h731dp-420dpi")
class PhoneStoreShots : StoreShots("phone") {
    /** The 512 px store icon: the launcher icon's background and mark, full bleed (Play rounds the corners). */
    @Test
    fun icon() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(context.getColor(R.color.enamel))
        context.getDrawable(R.drawable.ic_launcher_foreground)!!.apply { setBounds(0, 0, 512, 512); draw(canvas) }
        File("build/store").mkdirs()
        File("build/store/icon-512.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

/** 7-inch tablet, 1224 × 2176 (Play wants exactly 9:16 for tablets). */
@Config(sdk = [35], qualifiers = "w612dp-h1088dp-xhdpi")
class Tablet7StoreShots : StoreShots("tablet7")

/** 10-inch tablet, 1602 × 2848, 9:16. */
@Config(sdk = [35], qualifiers = "w801dp-h1424dp-xhdpi")
class Tablet10StoreShots : StoreShots("tablet10")
