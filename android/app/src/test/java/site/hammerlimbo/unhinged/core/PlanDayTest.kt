package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Test

// A plan day picked by the person becomes the session for a day, exactly as the plan writes it, with no model.
// The same cases as web/src/lib/planImport.test.ts.
class PlanDayTest {
    private val plan = Plan(
        id = "p", at = "2026-11-22T12:00:00Z", title = "PPL", from = "pdf",
        days = listOf(
            PlanDay("Push", listOf(PlannedLift("Bench press", Group.PUSH, sets = 4, reps = 8))),
            PlanDay("Pull", listOf(PlannedLift("Pull-up", Group.PULL, sets = 4, reps = 8), PlannedLift("Plank", Group.CORE, sets = 3, seconds = 60))),
            PlanDay("Legs", listOf(PlannedLift("Back squat", Group.LEGS, sets = 5, reps = 5))),
        ),
    )

    private fun did(day: Int, names: List<String>, kg: Double? = 60.0, sample: Boolean = false) = Session(
        id = "s$day", at = "2026-11-${day}T12:30:00Z", words = names.joinToString(), line = Line.STRENGTH,
        stations = names.map { Station(source = it, name = it, group = null, sets = 4, reps = 8, kg = kg) },
        sample = sample,
    )

    private val now = java.time.Instant.parse("2026-11-22T12:00:00Z")

    @Test fun `keeps the day's lifts, sets and reps, takes weights from the person's own log, and says which day it is`() {
        val s = fromPlanDay(plan, 0, listOf(did(20, listOf("Bench press"), 62.5)), "2026-11-23", now, "x")
        assertEquals("x", s.id)
        assertEquals("2026-11-23", s.forDay)
        assertEquals(ServedBy.YOU, s.servedBy)
        assertEquals(Line.STRENGTH, s.line)
        assertEquals(listOf(PlannedLift("Bench press", Group.PUSH, sets = 4, reps = 8, kg = 62.5)), s.lifts)
        assertEquals("Day 1 of your plan: Push.", s.why)
    }

    @Test fun `leaves a weight empty when it has never been logged`() {
        val s = fromPlanDay(plan, 1, emptyList(), "2026-11-23", now, "x")
        assertEquals(listOf(null, null), s.lifts.map { it.kg })
        assertEquals(60, s.lifts[1].seconds)
        assertEquals("Day 2 of your plan: Pull.", s.why)
    }

    @Test fun `is the day after the one last done, in the plan's order, round to the first`() {
        assertEquals(1, upNextDay(plan, listOf(did(20, listOf("Bench press")))))
        assertEquals(2, upNextDay(plan, listOf(did(20, listOf("Bench press")), did(21, listOf("Pull-up")))))
        assertEquals(0, upNextDay(plan, listOf(did(21, listOf("Back squat")))))
    }

    @Test fun `is the first day with nothing logged that follows the plan, and counts the person's own log over the sample`() {
        assertEquals(0, upNextDay(plan, emptyList()))
        assertEquals(0, upNextDay(plan, listOf(did(20, listOf("Run")))))
        assertEquals(1, upNextDay(plan, listOf(did(20, listOf("Bench press")), did(22, listOf("Back squat"), sample = true))))
    }

    @Test fun `knows the day a session was set from, until the person changes its lifts`() {
        val s = fromPlanDay(plan, 1, emptyList(), "2026-11-23", now, "x")
        assertEquals(1, setFromDay(plan, s))
        assertEquals(-1, setFromDay(plan, s.copy(lifts = s.lifts.take(1))))
        assertEquals(-1, setFromDay(plan, s.copy(servedBy = ServedBy.CLOUD)))
    }

    @Test fun `looks past a day with no lifts, like a rest day or a run`() {
        val run = did(22, emptyList()).copy(classes = listOf(ClassBlock(source = "run", name = "Run", minutes = 30, line = Line.CARDIO)), line = Line.CARDIO)
        assertEquals(2, upNextDay(plan, listOf(did(21, listOf("Pull-up")), run)))
    }
}
