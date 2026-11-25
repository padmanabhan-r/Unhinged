package site.hammerlimbo.unhinged.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.hammerlimbo.unhinged.core.BodyNote
import site.hammerlimbo.unhinged.core.Group
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.PlannedLift
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Station
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.backupOn
import site.hammerlimbo.unhinged.core.cloudRecord
import site.hammerlimbo.unhinged.core.loadSent
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.privateStorage
import site.hammerlimbo.unhinged.core.setBackupOn
import java.time.Instant

/** Signing in, and keeping this phone and the account in step both ways, against stand-ins for Firebase and Google. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountSyncTest {
    private val stamp = Instant.parse("2026-11-23T09:00:00Z")

    private fun session(id: String, words: String = "bench 4x8 @60", changedAt: String? = null, sample: Boolean = false) = Session(
        id = id, at = "2026-11-22T10:00:00Z", words = words, line = Line.STRENGTH,
        stations = listOf(Station(source = words, name = "Bench press", group = Group.PUSH, sets = 4, reps = 8, kg = 60.0)),
        sample = sample, changedAt = changedAt,
    )

    private class Phone(val storage: Storage, val store: MemoryTextStore, val backup: Backup, val cloud: FakeCloud, val google: FakeGoogle)

    private fun TestScope.phone(cloud: FakeCloud = FakeCloud(), google: FakeGoogle = FakeGoogle(), online: Boolean = true): Phone {
        val storage = localStorage(MemoryTextStore()) { stamp }
        val store = MemoryTextStore()
        return Phone(storage, store, Backup(storage, store, cloud, backgroundScope, { online }, google, clock = { 1000L }), cloud, google)
    }

    private fun ids(storage: Storage) = storage.sessions.items.value.map { it.id }.toSet()
    private fun cloudIds(cloud: FakeCloud, kind: String = "sessions") = cloud.docs[kind].orEmpty().keys

    @Test fun `signing in keeps the union of this phone's log and the account's`() = runTest(UnconfinedTestDispatcher()) {
        val cloud = FakeCloud()
        cloud.elsewhere("sessions", listOf(session("web", "yoga 30 min").cloudRecord(), session("both").cloudRecord()))
        val p = phone(cloud)
        p.storage.sessions.put(session("phone"))
        p.storage.sessions.apply(listOf(session("both")), emptyList())
        var ended = false
        p.backup.signInWith({ "token" }) { ended = true }
        assertTrue(ended)
        assertEquals(SAM, p.backup.account)
        assertEquals(listOf("token"), cloud.tokens)
        assertEquals(setOf("phone", "both", "web"), ids(p.storage))
        assertEquals(setOf("phone", "both", "web"), cloudIds(cloud))
        assertEquals(SyncState.SYNCED, p.backup.sync)
        assertEquals(1000L, p.backup.syncedAt)
        assertEquals(3, p.backup.sessions)
        assertEquals(setOf("phone", "both", "web"), loadSent(p.store).getValue("sessions").keys)
    }

    @Test fun `a change here reaches the account a moment later, stamped with when it was made`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.backup.signInWith({ "token" })
        p.storage.sessions.put(session("new"))
        assertFalse("new" in cloudIds(p.cloud))
        advanceTimeBy(1100)
        runCurrent()
        assertTrue("new" in cloudIds(p.cloud))
        assertTrue(p.cloud.docs.getValue("sessions").getValue("new").json.toString().contains(stamp.toString()))
    }

    @Test fun `a change from another device comes here as it was, and is not sent back`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.backup.signInWith({ "token" })
        val before = p.cloud.pushes.size
        p.cloud.elsewhere("sessions", listOf(session("web", "badminton 1 hr", changedAt = "2026-11-22T18:00:00Z").cloudRecord()))
        advanceTimeBy(1100)
        runCurrent()
        val arrived = p.storage.sessions.items.value.single { it.id == "web" }
        assertEquals("2026-11-22T18:00:00Z", arrived.changedAt)
        assertEquals(before, p.cloud.pushes.size)
    }

    @Test fun `a record deleted on one side is deleted on the other`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.storage.sessions.put(session("a"))
        p.storage.sessions.put(session("b"))
        p.backup.signInWith({ "token" })
        assertEquals(setOf("a", "b"), cloudIds(p.cloud))
        p.cloud.elsewhere("sessions", remove = listOf("a"))
        assertEquals(setOf("b"), ids(p.storage))
        p.storage.sessions.remove("b")
        advanceTimeBy(1100)
        runCurrent()
        assertEquals(emptySet<String>(), cloudIds(p.cloud))
    }

    @Test fun `changed on both, the later change is kept on both`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.storage.sessions.put(session("a"))
        p.backup.signInWith({ "token" })
        p.backup.signOut()
        // Changed here while signed out (stamped 23 Nov 09:00), and on the web later the same day.
        p.storage.sessions.put(session("a", "bench 4x8 @62.5"))
        p.cloud.elsewhere("sessions", listOf(session("a", "bench 5x5 @65", changedAt = "2026-11-23T10:00:00Z").cloudRecord()))
        p.backup.signInWith({ "token" })
        assertEquals("bench 5x5 @65", p.storage.sessions.items.value.single().words)
    }

    @Test fun `suggested sessions and plans sync too, sample data and notes about the body never do`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        val private = privateStorage(MemoryTextStore())
        private.bodyNotes.put(BodyNote(id = "n1", at = "2026-11-22T10:00:00Z", words = "left knee felt twingy", sessionId = "a"))
        p.storage.sessions.put(session("a"))
        p.storage.sessions.put(session("sample-1", sample = true))
        p.storage.suggestions.put(Suggestion("s1", "2026-11-24", "2026-11-23T08:00:00Z", ServedBy.YOU, Line.STRENGTH, listOf(PlannedLift("Squat", Group.LEGS, 5, 5)), "Set by you."))
        p.storage.suggestions.put(Suggestion("sample-suggestion", "2026-11-24", "2026-11-23T08:00:00Z", ServedBy.SAMPLE, Line.STRENGTH, emptyList(), "Sample."))
        p.storage.plans.put(Plan("p1", "2026-11-20T10:00:00Z", "Upper / Lower", "photo", emptyList()))
        p.backup.signInWith({ "token" })
        assertEquals(setOf("sessions", "suggestions", "plans"), p.cloud.docs.keys)
        assertEquals(setOf("a"), cloudIds(p.cloud))
        assertEquals(setOf("s1"), cloudIds(p.cloud, "suggestions"))
        assertEquals(setOf("p1"), cloudIds(p.cloud, "plans"))
        val everything = p.cloud.docs.values.flatMap { it.values }.joinToString { it.json.toString() }
        assertFalse(everything.contains("knee"))
        assertFalse(everything.contains("twingy"))
    }

    @Test fun `closing Google's sheet does nothing, and a failure says so`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.backup.signInWith({ null })
        assertNull(p.backup.account)
        assertNull(p.backup.error)
        assertFalse(p.backup.signingIn)
        p.cloud.signInFails = true
        p.backup.signInWith({ "token" })
        assertNull(p.backup.account)
        assertEquals("Could not sign in. Check the connection and try again.", p.backup.error)
    }

    @Test fun `signing out stops syncing, keeps the log on the phone and forgets the base`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.storage.sessions.put(session("a"))
        p.backup.signInWith({ "token" })
        p.backup.signOut()
        assertNull(p.backup.account)
        assertNull(p.cloud.signedIn)
        assertEquals(1, p.google.forgot)
        assertEquals(0, p.cloud.watching)
        assertEquals(emptyMap<String, Map<String, String>>(), loadSent(p.store))
        assertEquals(setOf("a"), ids(p.storage))
        p.storage.sessions.put(session("b"))
        advanceTimeBy(1100)
        runCurrent()
        assertEquals(setOf("a"), cloudIds(p.cloud))
    }

    @Test fun `deleting the account asks Google again when Firebase wants it, empties the account and keeps the log`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.storage.sessions.put(session("a"))
        p.backup.signInWith({ "token" })
        p.cloud.fresh = false
        var done = false
        p.backup.deleteWith({ "again" }) { done = true }
        assertTrue(done)
        assertTrue(p.cloud.deleted)
        assertEquals(listOf("token", "again"), p.cloud.tokens)
        assertTrue(p.cloud.docs.values.all { it.isEmpty() })
        assertNull(p.backup.account)
        assertEquals(setOf("a"), ids(p.storage))
        assertEquals(0, p.cloud.watching)
    }

    @Test fun `closing the sheet while deleting deletes nothing, and syncing carries on`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.storage.sessions.put(session("a"))
        p.backup.signInWith({ "token" })
        p.cloud.fresh = false
        p.backup.deleteWith({ null })
        assertFalse(p.cloud.deleted)
        assertEquals(SAM, p.backup.account)
        assertEquals(setOf("a"), cloudIds(p.cloud))
        assertTrue(p.cloud.watching > 0)
    }

    @Test fun `a copy of the account the server has not confirmed is never read as deletions`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        p.storage.sessions.put(session("a"))
        p.backup.signInWith({ "token" })
        // The app starts again later, signed in, with the phone's copy of the account not yet filled.
        val cloud = FakeCloud(signedIn = SAM).also { it.confirmed = false }
        val again = Backup(p.storage, p.store, cloud, backgroundScope, { true }, FakeGoogle(), clock = { 2000L })
        again.start()
        assertEquals(SAM, again.account)
        assertEquals(setOf("a"), ids(p.storage))
        assertEquals(SyncState.SYNCING, again.sync)
        // The server answers with the account's records: still there, so nothing changes here.
        cloud.elsewhere("sessions", listOf(p.cloud.docs.getValue("sessions").getValue("a")))
        cloud.confirm()
        assertEquals(setOf("a"), ids(p.storage))
        assertEquals(SyncState.SYNCED, again.sync)
    }

    @Test fun `an account emptied on another device signs this phone out and keeps its log`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        listOf("a", "b", "c").forEach { p.storage.sessions.put(session(it)) }
        p.backup.signInWith({ "token" })
        assertEquals(setOf("a", "b", "c"), cloudIds(p.cloud))
        // Deleted on the web: every record goes from the account at once.
        p.cloud.elsewhere("sessions", remove = listOf("a", "b", "c"))
        assertEquals(setOf("a", "b", "c"), ids(p.storage))
        assertNull(p.backup.account)
        assertNull(p.cloud.signedIn)
        assertEquals(0, p.cloud.watching)
        assertEquals("Your account was deleted or emptied on another device. Your log is still here.", p.backup.error)
        assertEquals(emptyMap<String, Map<String, String>>(), loadSent(p.store))
    }

    @Test fun `fewer than three records gone is an ordinary deletion`() = runTest(UnconfinedTestDispatcher()) {
        assertTrue(wiped(0, 3))
        assertFalse(wiped(0, 2))
        assertFalse(wiped(1, 30))
        val p = phone()
        listOf("a", "b").forEach { p.storage.sessions.put(session(it)) }
        p.backup.signInWith({ "token" })
        p.cloud.elsewhere("sessions", remove = listOf("a", "b"))
        assertEquals(emptySet<String>(), ids(p.storage))
        assertEquals(SAM, p.backup.account)
    }

    @Test fun `offline, it says it is waiting`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone(FakeCloud().also { it.reachable = false }, online = false)
        p.storage.sessions.put(session("a"))
        p.backup.signInWith({ "token" })
        assertEquals(SyncState.WAITING, p.backup.sync)
    }

    @Test fun `the old anonymous copy carries on for someone not signed in, and ends on signing in`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        setBackupOn(p.store, true)
        p.storage.sessions.put(session("a"))
        p.backup.start()
        assertEquals(CopyState.COPIED, p.backup.state)
        assertNull(p.backup.account)
        p.backup.signInWith({ "token" })
        assertFalse(backupOn(p.store))
        assertEquals(SAM, p.backup.account)
        assertEquals(setOf("a"), cloudIds(p.cloud))
    }

    @Test fun `reports go one way, signed in or not`() = runTest(UnconfinedTestDispatcher()) {
        val p = phone()
        val report = Report("r1", "2026-11-22T10:00:00Z", "reading", "wrong", "bench four by eight", "Bench press 4 × 8", "cloud")
        p.backup.report(report)
        p.backup.signInWith({ "token" })
        assertEquals(listOf("r1"), p.cloud.reports.map { it.id })
        assertFalse("reports" in p.cloud.docs.keys)
        assertNotNull(p.backup.account)
    }

    @Test fun `a rest day keeps its flag through Firestore's fields and both ways through the sync`() = runTest(UnconfinedTestDispatcher()) {
        val rest = Session(id = "rest-mon", at = "2026-11-23T06:30:00Z", words = "Rest day", line = Line.MOBILITY, readBy = site.hammerlimbo.unhinged.core.ReadBy.MANUAL, rest = true)
        // As Firestore stores it, plain fields, and read back the way the sync reads them.
        val fields = rest.cloudRecord().json.mapValues { plain(it.value) }
        assertEquals(true, fields["rest"])
        val lenient = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        assertEquals(rest, lenient.decodeFromJsonElement(Session.serializer(), kotlinx.serialization.json.JsonObject(fields.mapValues { json(it.value) })))
        // Any other session carries no rest field, the same shape as the web's, and one kept before it existed still loads.
        assertFalse("rest" in session("a").cloudRecord().json)
        assertFalse(lenient.decodeFromString(Session.serializer(), """{"id":"old","at":"2026-11-20T10:00:00Z","words":"bench 4x8 @60","line":"strength"}""").rest)

        // A rest day made on the web reaches this phone; one made here reaches the account.
        val cloud = FakeCloud()
        val web = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"id":"rest-web","at":"2026-11-24T06:30:00.000Z","words":"Rest day","line":"mobility","stations":[],"classes":[],"readBy":"manual","rest":true,"changedAt":"2026-11-25T03:00:00.000Z"}""",
        ) as kotlinx.serialization.json.JsonObject
        cloud.elsewhere("sessions", listOf(site.hammerlimbo.unhinged.core.CloudRecord("rest-web", web)))
        val p = phone(cloud)
        p.storage.sessions.put(rest)
        p.backup.signInWith({ "token" })
        assertTrue(p.storage.sessions.items.value.first { it.id == "rest-web" }.rest)
        assertEquals(kotlinx.serialization.json.JsonPrimitive(true), cloud.docs.getValue("sessions").getValue("rest-mon").json["rest"])
    }

    @Test fun `what went off the rails and the app's line keep through Firestore's fields and both ways through the sync`() = runTest(UnconfinedTestDispatcher()) {
        val beers = session("beers").copy(
            offRails = listOf(site.hammerlimbo.unhinged.core.OffRail("Beer", 3), site.hammerlimbo.unhinged.core.OffRail("Pizza", null)),
            quip = "3 beers and pizza, 32 reps. The beers are winning.",
        )
        // As Firestore stores it, plain fields, and read back the way the sync reads them.
        val fields = beers.cloudRecord().json.mapValues { plain(it.value) }
        assertEquals(listOf(mapOf("name" to "Beer", "count" to 3L), mapOf("name" to "Pizza", "count" to null)), fields["offRails"])
        assertEquals(beers.quip, fields["quip"])
        // A count that was not said is written as null, never left out: the web reads "count !== null".
        val pizza = (beers.cloudRecord().json.getValue("offRails") as kotlinx.serialization.json.JsonArray)[1] as kotlinx.serialization.json.JsonObject
        assertEquals(kotlinx.serialization.json.JsonNull, pizza["count"])
        val lenient = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        assertEquals(beers, lenient.decodeFromJsonElement(Session.serializer(), kotlinx.serialization.json.JsonObject(fields.mapValues { json(it.value) })))
        // Any other session carries neither field, the same shape (and fingerprint) as before, and one kept before they existed still loads.
        assertFalse("offRails" in session("a").cloudRecord().json)
        assertFalse("quip" in session("a").cloudRecord().json)
        val old = lenient.decodeFromString(Session.serializer(), """{"id":"old","at":"2026-11-20T10:00:00Z","words":"bench 4x8 @60","line":"strength"}""")
        assertEquals(emptyList<site.hammerlimbo.unhinged.core.OffRail>() to null, old.offRails to old.quip)
        // Firestore's rule allows a session 16 fields; this one is well under.
        assertTrue(fields.size <= 16)

        // A day made on the web reaches this phone; one made here reaches the account.
        val cloud = FakeCloud()
        val web = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"id":"beers-web","at":"2026-11-24T16:30:00.000Z","words":"a beer, another, another one","line":"mobility","stations":[],"classes":[],"readBy":"on-device","offRails":[{"name":"Beer","count":3}],"quip":"3 beers logged. No training to report. The rails are officially off.","changedAt":"2026-11-25T03:00:00.000Z"}""",
        ) as kotlinx.serialization.json.JsonObject
        cloud.elsewhere("sessions", listOf(site.hammerlimbo.unhinged.core.CloudRecord("beers-web", web)))
        val p = phone(cloud)
        p.storage.sessions.put(beers)
        p.backup.signInWith({ "token" })
        val arrived = p.storage.sessions.items.value.first { it.id == "beers-web" }
        assertEquals(listOf(site.hammerlimbo.unhinged.core.OffRail("Beer", 3)) to "3 beers logged. No training to report. The rails are officially off.", arrived.offRails to arrived.quip)
        val sent = cloud.docs.getValue("sessions").getValue("beers").json
        assertEquals(beers.cloudRecord().json["offRails"], sent["offRails"])
        assertEquals(kotlinx.serialization.json.JsonPrimitive(beers.quip), sent["quip"])
    }
}
