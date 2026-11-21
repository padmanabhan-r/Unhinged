package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelReaderTest {
    private fun lift(name: String, sets: Int?, reps: Int?, weight: Double?, unit: String? = if (weight == null) null else "kg", seconds: Int? = null) =
        """{"kind":"lift","name":"$name","sets":$sets,"reps":$reps,"seconds":$seconds,"weight":$weight,"unit":${unit?.let { "\"$it\"" }},"minutes":null}"""

    private fun read(vararg items: String, source: String = "x") = fromModel(parseModelText("""{"items":[${items.joinToString(",")}]}"""), source)

    @Test
    fun turnsALiftIntoAStationUnderTheAppsOwnName() {
        val r = read(lift("bench", 4, 8, 60.0), source = "four sets of eight on bench at sixty")!!.single() as Read.Lift
        assertEquals(Station("four sets of eight on bench at sixty", "Bench press", Group.PUSH, 4, 8, null, 60.0), r.station)
    }

    @Test
    fun convertsPoundsAndKeepsBodyweightAndHolds() {
        assertEquals(61.0, (read(lift("Bench press", 4, 8, 135.0, "lb"))!!.single() as Read.Lift).station.kg)
        val r = read(lift("push ups", 3, 20, null, "none"), lift("plank", 3, null, null, null, 45))!!.map { (it as Read.Lift).station }
        assertEquals(listOf(Triple("Push-ups", 20, null), Triple("Plank", null, 45)), r.map { Triple(it.name, it.reps, it.seconds) })
    }

    @Test
    fun mergesIdenticalSetsInARow() {
        val r = read(lift("Squat", 1, 5, 100.0), lift("Squat", 1, 5, 100.0), lift("Squat", 1, 4, 100.0))!!.map { (it as Read.Lift).station }
        assertEquals(listOf(2 to 5, 1 to 4), r.map { it.sets to it.reps })
    }

    @Test
    fun readsAnActivityOntoItsLine() {
        val r = read("""{"kind":"activity","name":"badminton","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":60}""")!!.single() as Read.Class
        assertEquals(ClassBlock("x", "Badminton", 60, Line.SPORT), r.block)
    }

    @Test
    fun dropsWhatDoesNotFit() {
        assertNull(read(lift("Bench press", 4, 0, 60.0), lift("Squat", 99, 5, 80.0)))
        assertNull(read(lift("Deadlift", 3, 5, 900.0)))
        assertNull(fromModel(parseModelText("not json"), "x"))
        assertNull(fromModel(parseModelText("{}"), "x"))
        assertTrue(fromModel(parseModelText("```json\n{\"items\":[${lift("dips", 3, 10, 10.0)}]}\n```"), "x")!!.isNotEmpty())
    }

    @Test
    fun neverSendsABodyNote() {
        assertEquals("bench 4x8 @60", scrubForCloud("bench 4x8 @60 felt heavy, shoulder twingy"))
        assertEquals("deadlift 3x5 @120", modelInput("deadlift 3x5 @120 back was sore after"))
        assertTrue(readingPrompt("dedlift 3x5 @110").endsWith("Entry: dedlift 3x5 @110"))
    }

    @Test
    fun marksThePartsTheRulesCannotRead() {
        val parts = readParts("four sets of eight on bench at sixty, ohp 3x10 @30 felt heavy, bench 60x8, 65x6, 70x4")
        assertEquals(listOf(true, false, false), parts.map { it.unread })
        assertEquals("felt heavy", parts[1].note)
        assertEquals(3, parts[2].read.size)
    }
}
