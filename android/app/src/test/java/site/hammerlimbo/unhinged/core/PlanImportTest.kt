package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** The same cases as web/src/lib/planImport.test.ts. */
class PlanImportTest {
    private val now = Instant.parse("2026-11-22T06:30:00Z")
    private val answer = Json.parseToJsonElement(
        """{"title":"  Push Pull Legs ","days":[
          {"name":"Push","lifts":[{"name":"bench","sets":4,"reps":8,"seconds":null},{"name":"ohp","sets":3,"reps":10,"seconds":null},{"name":"bench press","sets":2,"reps":12,"seconds":null}]},
          {"name":"Pull","lifts":[{"name":"Pull ups","sets":4,"reps":8,"seconds":null},{"name":"Zercher carry","sets":3,"reps":null,"seconds":30}]},
          {"name":"Rest","lifts":[]},
          {"name":"","lifts":[{"name":"squat","sets":5,"reps":5,"seconds":null},{"name":"plank","sets":3,"reps":null,"seconds":60},{"name":"nonsense","sets":99,"reps":5,"seconds":null}]}
        ]}""",
    )
    private val plan = toPlan(answer, "photo", now, "p1")!!

    @Test fun `uses the app's own lift names where it knows them, and keeps others as written`() {
        assertEquals("Push Pull Legs", plan.title)
        assertEquals(listOf("Push", "Pull", "Day 3"), plan.days.map { it.name })
        assertEquals(listOf(PlannedLift("Bench press", Group.PUSH, 4, 8), PlannedLift("Overhead press", Group.PUSH, 3, 10)), plan.days[0].lifts)
        assertEquals(PlannedLift("Zercher carry", null, 3, null, 30), plan.days[1].lifts[1])
    }

    @Test fun `drops a day with nothing in it and a lift that is not sensible, and takes no weights`() {
        assertEquals(3, plan.days.size)
        assertEquals(listOf("Squat", "Plank"), plan.days[2].lifts.map { it.name })
        assertTrue(plan.days.flatMap { it.lifts }.all { it.kg == null })
    }

    @Test fun `is nothing when the answer holds no plan`() {
        assertNull(toPlan(Json.parseToJsonElement("""{"title":"A cat","days":[]}"""), "photo", now, "x"))
        assertNull(toPlan(Json.parseToJsonElement("""{"title":"x","days":[{"name":"A","lifts":[{"name":"","sets":3,"reps":8,"seconds":null}]}]}"""), "pdf", now, "x"))
        assertNull(toPlan(Json.parseToJsonElement("\"no\""), "photo", now, "x"))
        assertNull(toPlan(null, "photo", now, "x"))
    }

    @Test fun `reads as one line a day, and the newest plan is the one in use`() {
        assertEquals(listOf("Push: Bench press 4x8, Overhead press 3x10", "Pull: Pull-ups 4x8, Zercher carry 3x30s", "Day 3: Squat 5x5, Plank 3x60s"), planLines(plan))
        assertEquals("p1", currentPlan(listOf(plan.copy(id = "old", at = "2026-10-01T00:00:00Z"), plan))?.id)
        assertNull(currentPlan(emptyList()))
    }

    @Test fun `a photo or a PDF of a sensible size can be picked`() {
        assertEquals(Picked.As("photo"), kindOf("image/jpeg", "plan.jpg", 9_000_000))
        assertEquals(Picked.As("pdf"), kindOf("application/pdf", "plan.pdf", 1_000_000))
        assertEquals(Picked.As("pdf"), kindOf(null, "Plan.PDF", 1_000_000))
        assertTrue(kindOf("application/pdf", "big.pdf", 9_000_000) is Picked.No)
        assertTrue(kindOf("text/plain", "plan.txt", 10) is Picked.No)
    }

    @Test fun `the planner is given the plan to follow, and says nothing of one when there is none`() {
        val session = Session(
            id = "s", at = "2026-11-21T12:30:00Z", words = "bench 4x8 @60", line = Line.STRENGTH,
            stations = listOf(Station(source = "bench 4x8 @60", name = "Bench press", group = Group.PUSH, sets = 4, reps = 8, kg = 60.0)),
        )
        val d = digest(listOf(session), LocalDate.of(2026, 11, 22), ZoneOffset.UTC)
        val prompt = planPrompt(d, plan = plan)
        assertTrue(prompt.contains("Push: Bench press 4x8, Overhead press 3x10"))
        assertTrue(prompt.contains("Day 3: Squat 5x5, Plank 3x60s"))
        assertFalse(planPrompt(d).contains("Their plan", ignoreCase = true))
    }

    @Test fun `a saved plan survives a restart`() {
        val store = MemoryTextStore()
        localStorage(store).plans.put(plan)
        assertEquals(listOf("Push Pull Legs"), localStorage(store).plans.items.value.map { it.title })
    }

    // Rep counts the model wrote as text: a real answer to a Push/Pull/Legs PDF (shared/plan-import-ranges.json).
    private fun one(reps: String, sets: String = "3") = toPlan(
        Json.parseToJsonElement("""{"title":"t","days":[{"name":"A","lifts":[{"name":"squat","sets":$sets,"reps":$reps,"seconds":null}]}]}"""),
        "pdf", now, "x",
    )?.days?.get(0)?.lifts?.get(0)

    @Test fun `keeps every lift of a real answer whose reps came back as ranges, taking the top of each`() {
        val file = listOf("../../shared", "../shared", "shared").map { File(it, "plan-import-ranges.json") }.first { it.exists() }
        val plan = toPlan(Json.parseToJsonElement(file.readText()).jsonObject["answer"], "pdf", now, "r1")!!
        assertEquals(listOf(8, 8, 8), plan.days.map { it.lifts.size })
        assertEquals(PlannedLift("Flat barbell bench press", null, 3, 8), plan.days[0].lifts[0].copy(group = null))
        assertEquals(listOf(10, 10, 12, 15, 15, 10, 12, 15), plan.days[1].lifts.map { it.reps })
        assertEquals("Superset: Lying dumbbell triceps extension (skull crusher)", plan.days[2].lifts[7].name)
    }

    @Test fun `reads a number or a range however it is written`() {
        assertEquals(15, one("\"15\"")?.reps)
        assertEquals(10, one("\"6–10\"")?.reps)
        assertEquals(12, one("\"8 to 12\"")?.reps)
        assertEquals(10, one("\"8 - 10 per leg\"")?.reps)
        assertEquals(4, one("10", "\"3-4\"")?.sets)
    }

    @Test fun `still drops what is not a sensible number`() {
        assertNull(one("\"lots\""))
        assertNull(one("\"3-99\""))
        assertNull(one("\"\""))
    }

    // The plan is shown a day at a time; the day tomorrow's session follows is the one shown open.
    private val ranged by lazy {
        val file = listOf("../../shared", "../shared", "shared").map { File(it, "plan-import-ranges.json") }.first { it.exists() }
        toPlan(Json.parseToJsonElement(file.readText()).jsonObject["answer"], "pdf", now, "r1")!!
    }
    private fun lifts(vararg names: String) = names.map { PlannedLift(it, null, 3, 10, null, null) }

    @Test fun `the plan day tomorrow follows is the day sharing the most lifts with tomorrow's session`() {
        assertEquals(1, nextPlanDay(ranged, lifts("Face pull", "EZ-bar curl", "Hammer curl")))
        assertEquals(2, nextPlanDay(ranged, lifts("Leg press", "Leg extension")))
    }

    @Test fun `the plan day tomorrow follows is none when nothing matches or there is no session`() {
        assertEquals(-1, nextPlanDay(ranged, lifts("Run")))
        assertEquals(-1, nextPlanDay(ranged, emptyList()))
    }

    // What the wait says while a plan is read.
    @Test fun `says how long it usually takes, then that it is still going, then that the cloud is slow`() {
        assertTrue(readingNote(0, pdf = true).contains("about ten seconds"))
        assertTrue(readingNote(4, pdf = false).contains("a few seconds"))
        assertTrue(readingNote(15, pdf = true).contains("Still reading"))
        assertTrue(readingNote(40, pdf = false).contains("slow right now"))
    }

    @Test fun `the wait says the same words as the web, at the same seconds`() {
        assertEquals("A PDF takes about ten seconds.", readingNote(11, pdf = true))
        assertEquals("A photo takes a few seconds.", readingNote(11, pdf = false))
        assertEquals("Still reading. A long plan takes a little longer.", readingNote(12, pdf = false))
        assertEquals("Still reading. A long plan takes a little longer.", readingNote(29, pdf = true))
        assertEquals("The cloud is slow right now. Hold on, or try again in a moment.", readingNote(30, pdf = true))
    }

    // The shape a plan is read into.
    @Test fun `lets reps and seconds be written as text, so a range is kept rather than left empty`() {
        val lift = site.hammerlimbo.unhinged.ai.IMPORT_SCHEMA.properties!!.getValue("days").items!!.properties!!.getValue("lifts").items!!.properties!!
        for (key in listOf("reps", "seconds")) {
            val kinds = lift.getValue(key).anyOf.orEmpty()
            assertEquals(key, listOf("INTEGER", "STRING"), kinds.map { it.type })
            // Either may be null: a lift held for time has no reps, and one done for reps no seconds.
            assertTrue(key, kinds.all { it.nullable == true })
        }
        assertEquals("INTEGER", lift.getValue("sets").type)
    }

    @Test fun `reads a range written as text as its top number`() {
        val p = toPlan(
            Json.parseToJsonElement("""{"title":"PPL","days":[{"name":"Push","lifts":[{"name":"Bench press","sets":3,"reps":"8-10","seconds":null},{"name":"Plank","sets":3,"reps":null,"seconds":"30-45"}]}]}"""),
            "pdf", now, "p",
        )!!
        assertEquals(listOf(3 to 10, 3 to null), p.days[0].lifts.map { it.sets to it.reps })
        assertEquals(45, p.days[0].lifts[1].seconds)
    }
}
