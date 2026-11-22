package site.hammerlimbo.unhinged.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import site.hammerlimbo.unhinged.sync.Backup
import site.hammerlimbo.unhinged.sync.Cloud
import site.hammerlimbo.unhinged.sync.CopyState

/** The same cases as web/src/lib/backup.test.ts, and the copying itself against a stand-in for Firestore. */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupTest {
    private fun session(id: String, words: String = "bench 4x8 @60", sample: Boolean = false) = Session(
        id = id, at = "2026-11-22T10:00:00Z", words = words, line = Line.STRENGTH,
        stations = listOf(Station(source = "bench 4x8 @60", name = "Bench press", group = Group.PUSH, sets = 4, reps = 8, kg = 60.0)),
        sample = sample,
    )

    private class FakeCloud : Cloud {
        val docs = mutableMapOf<String, MutableMap<String, CloudRecord>>()
        val reports = mutableListOf<CloudRecord>()
        var erased = false
        var fail = false
        override suspend fun push(kind: String, put: List<CloudRecord>, remove: List<String>) {
            if (fail) error("no cloud")
            val col = docs.getOrPut(kind) { mutableMapOf() }
            put.forEach { col[it.id] = it }
            remove.forEach(col::remove)
        }
        override suspend fun sendReport(report: CloudRecord) { reports += report }
        override suspend fun settled() = Unit
        override suspend fun erase() {
            if (fail) error("no cloud")
            docs.clear(); reports.clear(); erased = true
        }
    }

    @Test fun `the cloud copy is off until it is turned on`() {
        val store = MemoryTextStore()
        assertFalse(backupOn(store))
        setBackupOn(store, true)
        assertTrue(backupOn(store))
        setBackupOn(store, false)
        assertFalse(backupOn(store))
    }

    @Test fun `what is copied never holds anything about the body`() {
        val old = Session(
            id = "s1", at = "2026-11-22T10:00:00Z", line = Line.STRENGTH,
            words = "squat 5x5 @80 left knee felt twingy, weighed 72.4, badminton 1 hr shoulder sore",
            stations = listOf(Station(source = "squat 5x5 @80 left knee felt twingy", name = "Squat", group = Group.LEGS, sets = 5, reps = 5, kg = 80.0)),
            classes = listOf(ClassBlock(source = "badminton 1 hr shoulder sore", name = "Badminton", minutes = 60, line = Line.SPORT)),
        )
        val copy = old.cloudRecord().json.toString()
        assertFalse(Regex("knee|twingy|weighed|72\\.4|shoulder|sore", RegexOption.IGNORE_CASE).containsMatchIn(copy))
        assertEquals("squat 5x5 @80, badminton 1 hr", sessionForCloud(old).words)
        assertEquals("squat 5x5 @80", sessionForCloud(old).stations[0].source)
        assertEquals("badminton 1 hr", sessionForCloud(old).classes[0].source)
        val report = Report("r1", "", "reading", "wrong", "deadlift 5x5 @120 lower back was sore", "Deadlift 5 × 5", "cloud")
        assertTrue(report.cloudRecord().json.toString().contains("\"input\":\"deadlift 5x5 @120\""))
    }

    @Test fun `sends everything the first time, then only what is new, changed or gone`() {
        val a = session("a").cloudRecord()
        val b = session("b").cloudRecord()
        var sent = emptyMap<String, String>()
        val first = changes(sent, listOf(a, b))
        assertEquals(listOf("a", "b"), first.put.map { it.id })
        assertEquals(emptyList<String>(), first.remove)
        sent = afterSending(sent, first)
        assertTrue(changes(sent, listOf(a, b)).isEmpty)

        val b2 = session("b", "bench 4x8 @62.5").cloudRecord()
        val c = session("c").cloudRecord()
        val second = changes(sent, listOf(b2, c))
        assertEquals(listOf("b", "c"), second.put.map { it.id })
        assertEquals(listOf("a"), second.remove)
        sent = afterSending(sent, second)
        assertEquals(setOf("b", "c"), sent.keys)
        assertTrue(changes(sent, listOf(b2, c)).isEmpty)
    }

    @Test fun `nothing is copied until the person turns it on, then the copy follows the log`() = runTest(UnconfinedTestDispatcher()) {
        val storage = localStorage(MemoryTextStore())
        val store = MemoryTextStore()
        val cloud = FakeCloud()
        val backup = Backup(storage, store, cloud, backgroundScope)
        storage.sessions.put(session("a"))
        storage.sessions.put(session("sample", sample = true))
        backup.start()
        assertEquals(CopyState.OFF, backup.state)
        assertTrue(cloud.docs.isEmpty())

        backup.turnOn()
        assertEquals(setOf("a"), cloud.docs.getValue("sessions").keys)
        assertEquals(CopyState.COPIED, backup.state)
        assertEquals(1, backup.sessions)

        storage.sessions.put(session("b"))
        assertEquals(setOf("a", "b"), cloud.docs.getValue("sessions").keys)
        storage.sessions.remove("a")
        assertEquals(setOf("b"), cloud.docs.getValue("sessions").keys)
        // What has been copied is remembered, so a restart does not send it all again.
        assertEquals(setOf("b"), loadSent(store).getValue("sessions").keys)
    }

    @Test fun `erasing removes the copy and turns it off, and leaves the log on the phone`() = runTest(UnconfinedTestDispatcher()) {
        val storage = localStorage(MemoryTextStore())
        val store = MemoryTextStore()
        val cloud = FakeCloud()
        val backup = Backup(storage, store, cloud, backgroundScope)
        storage.sessions.put(session("a"))
        backup.turnOn()
        backup.eraseAndTurnOff()
        assertTrue(cloud.erased)
        assertEquals(CopyState.OFF, backup.state)
        assertFalse(backupOn(store))
        assertEquals(listOf("a"), storage.sessions.items.value.map { it.id })
        // With the copy off, a new session stays on the phone.
        storage.sessions.put(session("b"))
        assertTrue(cloud.docs.isEmpty())
    }

    @Test fun `a report is sent even with the copy off, and with no cloud nothing happens`() = runTest(UnconfinedTestDispatcher()) {
        val storage = localStorage(MemoryTextStore())
        val cloud = FakeCloud()
        val report = Report("r1", "2026-11-22T10:00:00Z", "reading", "wrong", "bench four by eight", "Bench press 4 × 8", "cloud")
        Backup(storage, MemoryTextStore(), cloud, backgroundScope).report(report)
        assertEquals(listOf("r1"), cloud.reports.map { it.id })
        val none = Backup(storage, MemoryTextStore(), null, backgroundScope)
        none.report(report)
        none.turnOn()
        assertEquals(CopyState.UNAVAILABLE, none.state)
    }
}
