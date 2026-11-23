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
    fun aBodyPartOnItsOwnIsAWorkoutNotANote() {
        assertEquals(Split("chest day", "felt great"), splitNote("chest day felt great"))
        assertEquals(Split("back and biceps 45 min", ""), splitNote("back and biceps 45 min"))
        assertEquals(Split("weighted pull ups 3x8 @10", ""), splitNote("weighted pull ups 3x8 @10"))
        assertEquals(Split("", "left knee"), splitNote("left knee"))
        assertEquals(Split("", "my lower back was sore"), splitNote("my lower back was sore"))
        assertEquals(Split("squats", "hurt my knee"), splitNote("squats hurt my knee"))
        assertEquals(Split("", "shoulder twingy"), splitNote("shoulder twingy"))
    }

    @Test
    fun readsWhatTheLineIsFor() {
        assertEquals(Intent.LOG, intentOf(parseModelText("""{"intent":"log","items":[]}""")))
        assertEquals(Intent.QUESTION, intentOf(parseModelText("""{"intent":"Question","items":[]}""")))
        assertNull(intentOf(parseModelText("""{"items":[]}""")))
        assertTrue(readingPrompt("x").contains("\"intent\""))
    }

    @Test
    fun anActivityTheAppDoesNotKnowRidesTheLineTheModelGave() {
        val r = read("""{"kind":"activity","name":"chest workout","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":60,"line":"strength"}""")!!.single() as Read.Class
        assertEquals(ClassBlock("x", "Chest workout", 60, Line.STRENGTH), r.block)
        // Without a line from the model, the app asks.
        val asked = read("""{"kind":"activity","name":"chest workout","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":60}""")!!.single() as Read.Class
        assertTrue(asked.block.unsure)
    }

    @Test
    fun aLiftWithNoWeightSaidTakesLastTimesAsAGuess() {
        val last: LastWeight = { if (it == "Lateral raise") 8.0 else null }
        val r = fromModel(parseModelText("{\"items\":[${lift("laterals", 3, 15, null)}, ${lift("push ups", 3, 20, null, "none")}]}"), "x", lastWeight = last)!!.map { (it as Read.Lift).station }
        assertEquals(8.0, r[0].kg)
        assertEquals(listOf(Guess.KG), r[0].guess)
        // Said to be bodyweight: no guess.
        assertNull(r[1].kg)
    }

    @Test
    fun aNumberIsAWeightWhateverUnitCameWithItAndAnActivityWithNoTimeIsAskedAbout() {
        assertEquals(80.0, (read(lift("Squat", 5, 5, 80.0, "none"))!!.single() as Read.Lift).station.kg)
        val json = parseModelText("""{"intent":"log","items":[{"kind":"activity","name":"5k run","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":null,"line":"cardio"}]}""")
        assertEquals(listOf("5k run"), untimed(json))
        assertNull(fromModel(json, "x"))
    }

    @Test
    fun marksThePartsTheRulesCannotRead() {
        val parts = readParts("four sets of eight on bench at sixty, ohp 3x10 @30 felt heavy, bench 60x8, 65x6, 70x4")
        assertEquals(listOf(true, false, false), parts.map { it.unread })
        assertEquals("felt heavy", parts[1].note)
        assertEquals(3, parts[2].read.size)
    }
}
