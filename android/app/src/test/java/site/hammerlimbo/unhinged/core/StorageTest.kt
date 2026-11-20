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
        Session(id, "2026-11-20T10:00:00.000Z", words, Line.PUSH, readShorthand("bench 4x8 @60"))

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
        assertTrue(dir.list()!!.contentEquals(arrayOf("sessions.v1.json")))
    }

    @Test
    fun survivesUnreadableStoredData() {
        assertTrue(localStorage(MemoryTextStore(mapOf("sessions.v1" to "not json"))).sessions.items.value.isEmpty())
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
        val web = """[{"id":"x","at":"2026-11-20T04:30:00.000Z","words":"bench 4x8 @60, pilates 50 min","line":"push",
            "stations":[{"source":"bench 4x8 @60","name":"Bench press","line":"push","sets":4,"reps":8,"seconds":null,"kg":60,"guess":["kg"]}],
            "classes":[{"source":"pilates 50 min","name":"Pilates","minutes":50,"line":"core"}],"readBy":"on-device"}]"""
        val s = decodeSessions(web).single()
        assertEquals(Station("bench 4x8 @60", "Bench press", Line.PUSH, 4, 8, null, 60.0, listOf(Guess.KG)), s.stations.single())
        assertEquals(ClassBlock("pilates 50 min", "Pilates", 50, Line.CORE), s.classes.single())
        assertEquals(ReadBy.ON_DEVICE, s.readBy)
    }
}
