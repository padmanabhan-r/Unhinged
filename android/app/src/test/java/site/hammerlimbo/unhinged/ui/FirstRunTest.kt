package site.hammerlimbo.unhinged.ui

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import site.hammerlimbo.unhinged.core.Group
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.PlannedLift
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.sampleSessions
import site.hammerlimbo.unhinged.sync.Backup
import site.hammerlimbo.unhinged.sync.FakeCloud
import site.hammerlimbo.unhinged.sync.FakeGoogle
import site.hammerlimbo.unhinged.sync.SAM
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.LocalDate
import java.time.ZoneId

/** The first run: the tour, and Home with nothing logged. Driven through the screens, as a person would. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class FirstRunTest {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)

    private fun empty(): Storage = localStorage(MemoryTextStore())

    private fun seeded(): Storage = empty().also { s -> sampleSessions(today, zone).forEach { s.sessions.put(it.copy(sample = false)) } }

    private fun open(state: AppState): AppState {
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.waitForIdle()
        return state
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
    }

    @Test
    fun theTourShowsOnFirstOpenAndNotOnceWelcomed() {
        open(AppState(empty(), welcomed = false))
        compose.onNodeWithText("Messy workouts in.\nClean logs out.").assertExists()
        compose.onNodeWithText("SKIP").assertExists()
    }

    @Test
    fun theTourIsNotShownToSomeoneWelcomed() {
        open(AppState(empty(), welcomed = true))
        compose.onNodeWithText("Messy workouts in.\nClean logs out.").assertDoesNotExist()
        compose.onNodeWithText("No plan? Start with what you did").assertExists()
    }

    @Test
    fun skipMarksThePersonWelcomedAndOpensTheEmptyHome() {
        var stored = false
        val state = open(AppState(empty(), welcomed = false, onWelcomed = { stored = true }))
        tap("SKIP")
        assertTrue(state.welcomed)
        assertTrue(stored)
        assertEquals(Tab.HOME, state.tab)
        compose.onNodeWithText("No plan? Start with what you did").assertExists()
        // The cards are the way in: no dock button while nothing is logged.
        compose.onNodeWithText("LOG A WORKOUT").assertDoesNotExist()
    }

    @Test
    fun nextAndBackMoveBetweenPagesAndASwipeDoesToo() {
        open(AppState(empty(), welcomed = false))
        compose.onNodeWithText("BACK").assertDoesNotExist()
        tap("NEXT")
        compose.onNodeWithText("Four lines. All of it counts.").assertExists()
        tap("BACK")
        compose.onNodeWithText("Messy workouts in.\nClean logs out.").assertExists()
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText("Four lines. All of it counts.").assertExists()
    }

    @Test
    fun theLastPageLogsTheFirstWorkoutWithTheFieldFocused() {
        var stored = false
        val state = open(AppState(empty(), welcomed = false, onWelcomed = { stored = true }))
        repeat(3) { tap("NEXT") }
        compose.onNodeWithText("Tomorrow, sorted").assertExists()
        tap("LOG MY FIRST WORKOUT")
        assertTrue(state.welcomed)
        assertTrue(stored)
        assertEquals(Tab.LOG, state.tab)
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }

    /** A phone with Firebase and Google's sheet stood in for, so signing in can be offered. */
    private fun withAccount(storage: Storage, cloud: FakeCloud = FakeCloud(), google: FakeGoogle = FakeGoogle(), welcomed: Boolean = false, tab: Tab = Tab.HOME): AppState {
        val backup = Backup(storage, MemoryTextStore(), cloud, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), google = google)
        backup.start()
        return AppState(storage, welcomed = welcomed, tab = tab, backup = backup)
    }

    @Test
    fun withSigningInOfferedTheFourthPageHasOnlyNextAndTheFifthOffersGoogle() {
        open(withAccount(empty()))
        repeat(3) { tap("NEXT") }
        compose.onNodeWithText("Tomorrow, sorted").assertExists()
        compose.onNodeWithText("TRY IT WITH SAMPLE DATA").assertDoesNotExist()
        compose.onNodeWithText("LOG MY FIRST WORKOUT").assertDoesNotExist()
        tap("NEXT")
        compose.onNodeWithText("Your log on every device").assertExists()
        compose.onNodeWithText("CONTINUE WITH GOOGLE").assertExists()
        compose.onNodeWithText("NOT NOW").assertExists()
    }

    @Test
    fun continueWithGoogleSignsInAndEndsTheTourOnHome() {
        val cloud = FakeCloud()
        val state = open(withAccount(empty(), cloud))
        repeat(4) { tap("NEXT") }
        tap("CONTINUE WITH GOOGLE")
        assertEquals(SAM, state.backup?.account)
        assertTrue(state.welcomed)
        assertEquals(Tab.HOME, state.tab)
        compose.onNodeWithText("Your log on every device").assertDoesNotExist()
    }

    @Test
    fun closingGooglesSheetLeavesTheTourWhereItWas() {
        val state = open(withAccount(empty(), google = FakeGoogle(token = null)))
        repeat(4) { tap("NEXT") }
        tap("CONTINUE WITH GOOGLE")
        assertEquals(null, state.backup?.account)
        assertFalse(state.welcomed)
        compose.onNodeWithText("Your log on every device").assertExists()
        compose.onNodeWithText("Could not sign in. Check the connection and try again.").assertDoesNotExist()
    }

    @Test
    fun aFailedSignInSaysSoUnderTheButton() {
        val state = open(withAccount(empty(), FakeCloud().also { it.signInFails = true }))
        repeat(4) { tap("NEXT") }
        tap("CONTINUE WITH GOOGLE")
        assertFalse(state.welcomed)
        compose.onNodeWithText("Could not sign in. Check the connection and try again.").assertExists()
    }

    @Test
    fun notNowEndsTheTourOnHome() {
        val state = open(withAccount(empty()))
        repeat(4) { tap("NEXT") }
        tap("NOT NOW")
        assertTrue(state.welcomed)
        assertEquals(Tab.HOME, state.tab)
        assertEquals(null, state.backup?.account)
    }

    @Test
    fun theTourOpensAgainFromSettingsAndSkipReturnsWithNothingCleared() {
        val state = open(AppState(seeded(), welcomed = true, tab = Tab.HISTORY).also { it.aiOpen = true })
        val before = state.storage.sessions.items.value
        compose.onNodeWithText("SHOW THE TOUR AGAIN").performScrollTo()
        tap("SHOW THE TOUR AGAIN")
        assertTrue(state.tourOpen)
        compose.onNodeWithText("Messy workouts in.\nClean logs out.").assertExists()
        tap("SKIP")
        assertFalse(state.tourOpen)
        assertTrue(state.welcomed)
        assertEquals(Tab.HISTORY, state.tab)
        assertTrue(state.aiOpen)
        assertEquals(before, state.storage.sessions.items.value)
        compose.onNodeWithText("Messy workouts in.\nClean logs out.").assertDoesNotExist()
    }

    @Test
    fun openedAgainWhileSignedInTheTourEndsOnTheFourthPageWithDone() {
        val state = open(withAccount(seeded(), FakeCloud(signedIn = SAM), welcomed = true, tab = Tab.HISTORY).also { it.aiOpen = true; it.showTour() })
        repeat(3) { tap("NEXT") }
        compose.onNodeWithText("Your log on every device").assertDoesNotExist()
        tap("DONE")
        assertFalse(state.tourOpen)
        assertEquals(Tab.HISTORY, state.tab)
        assertTrue(state.aiOpen)
    }

    @Test
    fun anExampleOnTheEmptyHomeOpensLogWithThoseWordsReadAtOnce() {
        val state = open(AppState(empty(), welcomed = true))
        compose.onNodeWithText("badminton 1 hr").performScrollTo()
        tap("badminton 1 hr")
        assertEquals(Tab.LOG, state.tab)
        assertEquals("badminton 1 hr", state.log.words)
        assertTrue(state.log.finished)
        // On the route straight away, read by the rules.
        compose.onNodeWithText("Badminton").assertExists()
    }

    @Test
    fun theEmptyHomeCardsOpenLogReadyToTypeAndPlan() {
        val state = open(AppState(empty(), welcomed = true))
        tap("Log a workout")
        assertEquals(Tab.LOG, state.tab)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        state.go(Tab.HOME)
        compose.waitForIdle()
        tap("Plan a session")
        assertEquals(Tab.PLAN, state.tab)
    }

    @Test
    fun theEmptyHomeOffersTheSampleWeek() {
        val state = open(AppState(empty(), welcomed = true))
        compose.onNodeWithText("OR SEE IT WITH SAMPLE DATA").performScrollTo()
        tap("OR SEE IT WITH SAMPLE DATA")
        assertTrue(state.storage.sessions.items.value.isNotEmpty())
        compose.onNodeWithText("LOG A WORKOUT").assertExists()
    }

    @Test
    fun theEmptyHomeShowsTheNextSessionOnlyWhenOneIsPlanned() {
        open(AppState(empty(), welcomed = true))
        compose.onNodeWithText("NEXT SESSION").assertDoesNotExist()
    }

    @Test
    fun aSessionTypedBeforeAnythingIsLoggedShowsOnTheEmptyHome() {
        val storage = empty()
        storage.suggestions.put(
            Suggestion(
                "mine", today.plusDays(1).toString(), "2026-11-20T10:00:00Z", ServedBy.YOU, Line.STRENGTH,
                listOf(PlannedLift("Squat", Group.LEGS, 5, 5, null, 80.0)), "Set by you.",
            ),
        )
        open(AppState(storage, welcomed = true))
        compose.onNodeWithText("NEXT SESSION").performScrollTo()
        compose.onNodeWithText("Squat").assertExists()
    }
}
