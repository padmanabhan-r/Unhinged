package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class TomorrowTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)
    private var n = 0

    private fun on(daysAgo: Long, words: String): Session {
        val read = readLine(words)
        val st = read.filterIsInstance<Read.Lift>().map { it.station }
        val cl = read.filterIsInstance<Read.Class>().map { it.block }
        return Session("${n++}", today.minusDays(daysAgo).atTime(18, 0).atZone(zone).toInstant().toString(), words, sessionLine(st, cl), st, cl)
    }

    private val history = listOf(
        on(1, "squat 5x5 @80, rdl 3x10 @70"), on(2, "badminton 1 hr"), on(3, "bench 4x8 @60, ohp 3x10 @30"),
        on(6, "pull ups 4x8, rows 4x10 @50"), on(9, "pilates 50 min"), on(40, "deadlift 3x5 @120"),
    )

    @Test
    fun countsTheLastFourWeeks() {
        val d = digest(history, today, zone)
        assertEquals(5, d.activeDays)
        assertEquals(1, d.daysSinceAny)
        assertFalse(d.lifts.any { it.name == "Deadlift" })
        assertEquals(LineCount(1, 2, 60, 0), d.lines[Line.SPORT])
        assertEquals(GroupCount(8, 8, 6), d.groups[Group.PULL])
        assertEquals(LiftSeen("Barbell row", Group.PULL, 50.0, 10, 6), d.lifts.first { it.name == "Barbell row" })
    }

    @Test
    fun sendsCountsOnlyAndNothingAboutTheBody() {
        val p = planPrompt(digest(history + on(0, "bench 4x8 @60 felt heavy, shoulder twingy"), today, zone))
        assertFalse(Regex("twingy|heavy|felt|2026").containsMatchIn(p))
        assertTrue(p.contains("pull: 8 sets this week"))
    }

    @Test
    fun takesWeightsFromHistoryNotFromTheModel() {
        val s = toSuggestion(
            parseModelText("""{"line":"strength","why":"Back has rested six days.","lifts":[{"name":"rows","sets":4,"reps":10,"seconds":null,"kg":999},{"name":"pull ups","sets":3,"reps":8,"seconds":null}],"activities":[]}"""),
            history, today.plusDays(1), ServedBy.CLOUD, Instant.parse("2026-11-20T13:30:00Z"),
        )!!
        assertEquals("2026-11-21", s.forDay)
        assertEquals(listOf(PlannedLift("Barbell row", Group.PULL, 4, 10, null, 50.0), PlannedLift("Pull-ups", Group.PULL, 3, 8, null, null)), s.lifts)
    }

    @Test
    fun keepsAnActivityAndDropsWhatDoesNotFit() {
        val s = toSuggestion(parseModelText("""{"line":"cardio","why":"x","lifts":[{"name":"Squat","sets":40,"reps":5}],"activities":[{"name":"run","minutes":30},{"name":"yoga","minutes":9000}]}"""), history, today.plusDays(1), ServedBy.CLOUD, Instant.now())!!
        assertTrue(s.lifts.isEmpty())
        assertEquals(listOf(PlannedActivity("Run", 30, Line.CARDIO)), s.activities)
        assertNull(toSuggestion(parseModelText("""{"lifts":[],"activities":[]}"""), history, today, ServedBy.CLOUD, Instant.now()))
        assertNull(toSuggestion(parseModelText("nonsense"), history, today, ServedBy.CLOUD, Instant.now()))
    }

    @Test
    fun plansOnceFromFivePm() {
        assertTrue(shouldPlan(emptyList(), history, LocalDateTime.of(2026, 11, 20, 19, 0)))
        assertFalse(shouldPlan(emptyList(), history, LocalDateTime.of(2026, 11, 20, 9, 0)))
        assertFalse(shouldPlan(emptyList(), emptyList(), LocalDateTime.of(2026, 11, 20, 19, 0)))
        val done = Suggestion("s", "2026-11-21", "2026-11-20T13:30:00Z", ServedBy.CLOUD, Line.STRENGTH, emptyList(), "x")
        assertFalse(shouldPlan(listOf(done), history, LocalDateTime.of(2026, 11, 20, 19, 0)))
    }

    @Test
    fun thePlannerIsToldItsReasonNamesNoDay() {
        val p = planPrompt(digest(emptyList(), today, zone))
        assertTrue(p.contains("The session is for tomorrow"))
        assertTrue(p.contains("without the words today, yesterday or tomorrow"))
    }
}
