package site.hammerlimbo.unhinged.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.sampleSessions
import site.hammerlimbo.unhinged.sync.Backup
import site.hammerlimbo.unhinged.sync.FakeCloud
import site.hammerlimbo.unhinged.sync.FakeGoogle
import site.hammerlimbo.unhinged.sync.SAM
import site.hammerlimbo.unhinged.sync.SyncState
import java.time.LocalDate
import java.time.ZoneId

/** Settings' ACCOUNT block: signing in, who is signed in, signing out, and deleting the account with a confirm step. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class AccountTest {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)

    private fun seeded(): Storage = localStorage(MemoryTextStore()).also { s -> sampleSessions(today, zone).forEach { s.sessions.put(it.copy(sample = false)) } }

    private fun settings(cloud: FakeCloud = FakeCloud(), google: FakeGoogle = FakeGoogle()): AppState {
        val storage = seeded()
        val backup = Backup(storage, MemoryTextStore(), cloud, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), google = google)
        backup.start()
        val state = AppState(storage, welcomed = true, backup = backup).also { it.aiOpen = true }
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.waitForIdle()
        return state
    }

    private fun tap(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
    }

    @Test
    fun signedOutItOffersGoogleAndTheLogIsOnThisDevice() {
        settings()
        compose.onNodeWithText("ACCOUNT").assertExists()
        compose.onNodeWithText("Sign in to keep your log on your phone and on the web.").assertExists()
        compose.onNodeWithText("CONTINUE WITH GOOGLE").assertExists()
        compose.onNodeWithText("On this device").assertExists()
        // The old anonymous copy's controls are gone.
        compose.onNodeWithText("KEEP A CLOUD COPY").assertDoesNotExist()
        compose.onNodeWithText("CLOUD COPY").assertDoesNotExist()
    }

    @Test
    fun signingInShowsWhoAndHowTheSyncIsGoing() {
        val state = settings()
        tap("CONTINUE WITH GOOGLE")
        assertEquals(SAM, state.backup?.account)
        compose.onNodeWithText("Sam Rivera").assertExists()
        compose.onNodeWithText("sam@example.com").assertExists()
        compose.onNodeWithText("Synced just now · ${sampleSessions(today, zone).size} sessions").assertExists()
        compose.onNodeWithText("On this device and in your account").assertExists()
        compose.onNodeWithText("SIGN OUT").assertExists()
        compose.onNodeWithText("DELETE MY ACCOUNT").assertExists()
    }

    @Test
    fun signingOutKeepsTheLog() {
        val state = settings(FakeCloud(signedIn = SAM))
        tap("SIGN OUT")
        assertNull(state.backup?.account)
        assertEquals(sampleSessions(today, zone).size, state.storage.sessions.items.value.size)
        compose.onNodeWithText("CONTINUE WITH GOOGLE").assertExists()
    }

    @Test
    fun deletingTheAccountAsksFirstAndKeepsTheLog() {
        val cloud = FakeCloud(signedIn = SAM)
        val state = settings(cloud)
        tap("DELETE MY ACCOUNT")
        compose.onNodeWithText("Delete your account?").assertExists()
        compose.onNodeWithText("This deletes your account and everything kept in it. The log on this device stays.").assertExists()
        tap("CANCEL")
        compose.onNodeWithText("Delete your account?").assertDoesNotExist()
        assertEquals(SAM, state.backup?.account)

        tap("DELETE MY ACCOUNT")
        tap("DELETE ACCOUNT")
        assertTrue(cloud.deleted)
        assertNull(state.backup?.account)
        assertEquals(sampleSessions(today, zone).size, state.storage.sessions.items.value.size)
        compose.onNodeWithText("Delete your account?").assertDoesNotExist()
        compose.onNodeWithText("CONTINUE WITH GOOGLE").assertExists()
    }

    @Test
    fun theSyncLineSaysHowLongAgoInWords() {
        val now = 10 * 60 * 60_000L
        assertEquals("Synced just now · 1 session", syncLine(SyncState.SYNCED, now - 20_000, 1, now))
        assertEquals("Synced 5 min ago · 23 sessions", syncLine(SyncState.SYNCED, now - 5 * 60_000, 23, now))
        assertEquals("Syncing · 23 sessions", syncLine(SyncState.SYNCING, null, 23, now))
        assertEquals("Waiting for a connection · 23 sessions", syncLine(SyncState.WAITING, now, 23, now))
        assertEquals("Could not sync. It will try again.", syncLine(SyncState.ERROR, now, 23, now))
    }
}
