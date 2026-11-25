package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The same cases as web/src/lib/coach.test.ts, and what the Android screen keeps on the phone. */
class CoachTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 25)
    private val now = today.atTime(9, 0).atZone(zone).toInstant()
    private fun lift(name: String, sets: Int, reps: Int) = PlannedLift(name, null, sets, reps, null, null)
    private fun plan(vararg days: Pair<String, List<Triple<String, Int, Int>>>) = Plan(
        id = "p1", at = "2026-11-20T00:00:00.000Z", title = "PPL", from = "pdf",
        days = days.map { (name, lifts) -> PlanDay(name, lifts.map { (n, s, r) -> lift(n, s, r) }) },
    )
    private val legs = plan("Saturday Legs" to listOf(Triple("Goblet squat", 3, 15), Triple("Romanian deadlift", 3, 12), Triple("Leg curl", 3, 12)))
    private fun json(s: String) = Json.parseToJsonElement(s)

    // What changed in the plan, worked out in code.

    @Test fun `names a swap, a change in sets or reps, an addition and a removal`() {
        val after = plan("Saturday Legs" to listOf(Triple("Leg press", 3, 15), Triple("Romanian deadlift", 4, 10)))
        assertEquals(
            listOf(
                "Saturday Legs: Goblet squat → Leg press 3 × 15",
                "Saturday Legs: Leg curl removed",
                "Saturday Legs: Romanian deadlift 3 × 12 → 4 × 10",
            ),
            planDiff(legs, after),
        )
    }

    @Test fun `does not count a name the model only tidied as a change`() {
        val before = plan("Saturday Legs" to listOf(Triple("Superset: Skull crusher", 3, 12)))
        val after = plan("Saturday Legs" to listOf(Triple("Skull crusher", 3, 12)))
        assertEquals(emptyList<String>(), planDiff(before, after))
    }

    @Test fun `is nothing when nothing changed, and a new plan when there was none`() {
        assertEquals(emptyList<String>(), planDiff(legs, legs))
        assertEquals(listOf("A new plan, PPL: 1 day"), planDiff(null, legs))
    }

    // The coach's answer.

    @Test fun `keeps the words, and turns a revised plan into a proposal with its changes`() {
        val r = toCoachReply(
            json("""{"reply":"Leg press loads your quads without your spine.","plan":{"title":"PPL","days":[{"name":"Saturday Legs","lifts":[{"name":"leg press","sets":3,"reps":15,"seconds":null},{"name":"Romanian deadlift","sets":3,"reps":12,"seconds":null},{"name":"Leg curl","sets":3,"reps":12,"seconds":null}]}]}}"""),
            legs, now, "p2",
        )!!
        assertEquals("Leg press loads your quads without your spine.", r.text)
        assertEquals(listOf("Saturday Legs: Goblet squat → Leg press 3 × 15"), r.proposal?.changes)
        assertEquals("p2", r.proposal?.plan?.id)
        assertEquals("coach", r.proposal?.plan?.from)
    }

    @Test fun `has no proposal when the plan did not change or none was sent`() {
        assertNull(toCoachReply(json("""{"reply":"Yes, keep the curls.","plan":null}"""), legs, now, "x")?.proposal)
        val same = toCoachReply(
            json("""{"reply":"Same plan.","plan":{"title":"PPL","days":[{"name":"Saturday Legs","lifts":[{"name":"Goblet squat","sets":3,"reps":15,"seconds":null},{"name":"Romanian deadlift","sets":3,"reps":12,"seconds":null},{"name":"Leg curl","sets":3,"reps":12,"seconds":null}]}]}}"""),
            legs, now, "x",
        )
        assertNotNull(same)
        assertNull(same?.proposal)
        assertNull(toCoachReply(json("""{"plan":null}"""), legs, now, "x"))
    }

    // What the coach is told.

    private val note = BodyNote(
        id = "n1", at = "2026-11-24T08:00:00.000Z", words = "lower back twingy after deadlifts, sciatica again", weightKg = null, feel = null, readBy = ReadBy.RULES,
        niggles = listOf(Niggle("lower back", "twingy after deadlifts, sciatica again"), Niggle("knee", "clicky", "left")),
    )
    private val limits = limitsFrom(activeNiggles(listOf(note), now))

    @Test fun `offers limits made from the part of the body and the side only`() {
        assertEquals(listOf("Lower back: go easy", "Left knee: go easy"), limits.map { it.text })
    }

    @Test fun `includes the plan, the counts and only the limits shared, never the words of a note`() {
        fun on(daysAgo: Long, words: String): Session {
            val r = readLine(words)
            val st = r.filterIsInstance<Read.Lift>().map { it.station }
            val cl = r.filterIsInstance<Read.Class>().map { it.block }
            return Session(words, today.minusDays(daysAgo).atTime(18, 0).atZone(zone).toInstant().toString(), words, sessionLine(st, cl), st, cl)
        }
        val c = coachContext(legs, digest(listOf(on(1, "squat 5x5 @80")), today, zone), listOf(limits[0]), today)
        assertTrue(c.contains("Saturday Legs: Goblet squat 3x15"))
        assertTrue(c.contains("Lower back: go easy"))
        assertFalse(c.contains("Left knee"))
        assertFalse(Regex("twingy|sciatica|clicky").containsMatchIn(c))
        assertTrue(c.contains("Wednesday 25 November"))
        assertTrue(Regex("never diagnose", RegexOption.IGNORE_CASE).containsMatchIn(c))
        assertTrue(c.contains("no sets or load to lifts that work that part of the body"))
    }

    // Android only: what the model is given of each turn, and what is kept on the phone.

    @Test fun `a card proposed earlier is described to the model by what it changed, and whether it was applied`() {
        val proposal = Proposal(legs, listOf("Saturday Legs: Goblet squat → Leg press 3 × 15", "Saturday Legs: Leg curl removed"))
        assertEquals("Harder legs?", toldAs(CoachTurn(Speaker.USER, "Harder legs?")))
        assertEquals(
            "Try this.\n(Proposed: Saturday Legs: Goblet squat → Leg press 3 × 15; Saturday Legs: Leg curl removed)",
            toldAs(CoachTurn(Speaker.COACH, "Try this.", proposal)),
        )
        assertEquals(
            "Try this.\n(Proposed: Saturday Legs: Goblet squat → Leg press 3 × 15; Saturday Legs: Leg curl removed; applied)",
            toldAs(CoachTurn(Speaker.COACH, "Try this.", proposal, applied = true)),
        )
    }

    @Test fun `the conversation and the limits shared survive a restart`() {
        val store = MemoryTextStore()
        val turns = listOf(
            CoachTurn(Speaker.USER, "I want my legs day to be harder"),
            CoachTurn(Speaker.COACH, "Leg press, four sets.", Proposal(legs, listOf("Saturday Legs: Leg press 3 × 15 → 4 × 12")), applied = true),
        )
        keepCoach(store, turns)
        keepShared(store, listOf("|lower back"))
        assertEquals(turns, loadCoach(store))
        assertEquals(listOf("|lower back"), loadShared(store))
        assertEquals(emptyList<CoachTurn>(), loadCoach(MemoryTextStore(mapOf(COACH_KEY to "not json"))))
        assertEquals(emptyList<String>(), loadShared(MemoryTextStore()))
    }
}
