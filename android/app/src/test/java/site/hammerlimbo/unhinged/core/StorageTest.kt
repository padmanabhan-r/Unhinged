package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun session(id: String, words: String = "bench 4x8 @60") =
        Session(id, "2026-11-20T10:00:00.000Z", words, Line.STRENGTH, readShorthand("bench 4x8 @60"))

    @Test
    fun savesASessionAndLoadsItAgainFromTheSamePlace() {
        val store = MemoryTextStore()
        localStorage(store).sessions.put(session("a"))
        assertEquals(listOf(session("a")), localStorage(store).sessions.items.value)
    }

    @Test
    fun replacesBySameIdAndRemovesById() {
        val sessions = localStorage(MemoryTextStore()).sessions
        sessions.put(session("a"))
        sessions.put(session("b"))
        sessions.put(session("a", "edited"))
        assertEquals(listOf("a" to "edited", "b" to "bench 4x8 @60"), sessions.items.value.map { it.id to it.words })
        sessions.remove("a")
        sessions.remove("missing")
        assertEquals(listOf("b"), sessions.items.value.map { it.id })
    }

    @Test
    fun survivesAnAppRestartOnDisk() {
        val dir = tmp.newFolder("records")
        localStorage(FileTextStore(dir)).sessions.put(session("a"))
        assertEquals(listOf(session("a")), localStorage(FileTextStore(dir)).sessions.items.value)
        assertTrue(dir.list()!!.contentEquals(arrayOf("sessions.v2.json")))
    }

    @Test
    fun survivesUnreadableStoredData() {
        assertTrue(localStorage(MemoryTextStore(mapOf("sessions.v2" to "not json"))).sessions.items.value.isEmpty())
    }

    @Test
    fun keepsBodyNotesUnderTheirOwnKeyApartFromEverythingThatMaySync() {
        val store = MemoryTextStore()
        privateStorage(store).bodyNotes.put(BodyNote("n", "2026-11-20T10:00:00.000Z", "left knee sore", niggles = listOf(Niggle("left knee", "sore"))))
        assertEquals(setOf("private.bodynotes.v1"), store.data.keys)
        assertTrue(localStorage(store).sessions.items.value.isEmpty())
    }

    @Test
    fun readsASessionExactlyAsTheWebAppStoresIt() {
        val web = """[{"id":"x","at":"2026-11-20T04:30:00.000Z","words":"bench 4x8 @60, badminton 1 hr, aerial hoop 30 min","line":"sport",
            "stations":[{"source":"bench 4x8 @60","name":"Bench press","group":"push","sets":4,"reps":8,"seconds":null,"kg":60,"guess":["kg"]}],
            "classes":[{"source":"badminton 1 hr","name":"Badminton","minutes":60,"line":"sport"},
                       {"source":"aerial hoop 30 min","name":"Aerial hoop","minutes":30,"line":"cardio","unsure":true}],"readBy":"on-device"}]"""
        val s = decodeSessions(web).single()
        assertEquals(Line.SPORT, s.line)
        assertEquals(Station("bench 4x8 @60", "Bench press", Group.PUSH, 4, 8, null, 60.0, listOf(Guess.KG)), s.stations.single())
        assertEquals(ClassBlock("badminton 1 hr", "Badminton", 60, Line.SPORT), s.classes[0])
        assertEquals(ClassBlock("aerial hoop 30 min", "Aerial hoop", 30, Line.CARDIO, unsure = true), s.classes[1])
        assertEquals(ReadBy.ON_DEVICE, s.readBy)
    }

    @Test
    fun remembersTheLineChosenForAnUnknownActivityAcrossRestarts() {
        val store = MemoryTextStore()
        val learned = learn(store, loadLearned(store), "Aerial  Hoop", Line.MOBILITY)
        assertEquals(mapOf("aerial hoop" to Line.MOBILITY), learned)
        assertEquals(learned, loadLearned(store))
        assertEquals(emptyMap<String, Line>(), loadLearned(MemoryTextStore(mapOf("learned.v1" to "not json"))))
    }
}
