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
        // No core work logged: core is left out, not offered as "rested longest".
        assertFalse(p.contains("core:"))
    }

    @Test
    fun dropsALiftNeverLoggedUnlessThePlanHasIt() {
        val answer = parseModelText("""{"line":"strength","why":"x","lifts":[{"name":"plank","sets":3,"seconds":45},{"name":"rows","sets":4,"reps":10}],"activities":[]}""")
        assertEquals(listOf("Barbell row"), toSuggestion(answer, history, today.plusDays(1), ServedBy.CLOUD, Instant.now())!!.lifts.map { it.name })
        val plan = Plan("p", "2026-11-20T10:00:00Z", "Mine", "typed", listOf(PlanDay("Day 1", listOf(PlannedLift("Plank", Group.CORE, 3, null, 45, null)))))
        assertEquals(listOf("Plank", "Barbell row"), toSuggestion(answer, history, today.plusDays(1), ServedBy.CLOUD, Instant.now(), plan)!!.lifts.map { it.name })
        assertNull(toSuggestion(parseModelText("""{"line":"strength","why":"x","lifts":[{"name":"plank","sets":3,"seconds":45}],"activities":[]}"""), history, today.plusDays(1), ServedBy.CLOUD, Instant.now()))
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
    fun keepsAnActivityThePersonDoesAndDropsWhatDoesNotFit() {
        val s = toSuggestion(parseModelText("""{"line":"sport","why":"x","lifts":[{"name":"Squat","sets":40,"reps":5}],"activities":[{"name":"badminton","minutes":60},{"name":"pilates","minutes":9000}]}"""), history, today.plusDays(1), ServedBy.CLOUD, Instant.now())!!
        assertTrue(s.lifts.isEmpty())
        assertEquals(listOf(PlannedActivity("Badminton", 60, Line.SPORT)), s.activities)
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

    // Seen on the live site: after one kettlebell-and-run session the planner offered "Football, 60 min", and then
    // "Team sport match" under a Cardio heading. It suggests only what the person does, and code checks it.
    @Test
    fun thePromptListsOnlyTheLinesInUse() {
        val p = planPrompt(digest(history, today, zone))
        val lines = p.lines().first { it.startsWith("Lines: ") }
        assertTrue(lines.contains("strength:"))
        assertTrue(lines.contains("sport:"))
        assertFalse(lines.contains("cardio"))
        assertTrue(p.contains("Suggest only lifts and activities from the lists above"))
    }

    @Test
    fun dropsAnActivityThePersonHasNeverLogged() {
        assertNull(toSuggestion(parseModelText("""{"line":"cardio","why":"Something new.","lifts":[],"activities":[{"name":"Team sport match","minutes":60},{"name":"football","minutes":60}]}"""), history, today.plusDays(1), ServedBy.CLOUD, Instant.now()))
    }

    @Test
    fun takesTheLineFromWhatIsSuggested() {
        val s = toSuggestion(parseModelText("""{"line":"cardio","why":"x","lifts":[],"activities":[{"name":"badminton","minutes":60}]}"""), history, today.plusDays(1), ServedBy.CLOUD, Instant.now())!!
        assertEquals(Line.SPORT, s.line)
    }

    @Test
    fun fallbackPicksTheLineRestedLongestWithTheirOwnActivity() {
        val s = fallbackSuggestion(history, today.plusDays(1), Instant.parse("2026-11-20T13:30:00Z"))!!
        assertEquals("2026-11-21", s.forDay)
        assertEquals(ServedBy.ON_DEVICE, s.servedBy)
        assertEquals(Line.MOBILITY, s.line)
        assertTrue(s.lifts.isEmpty())
        assertEquals(listOf(PlannedActivity("Pilates", 50, Line.MOBILITY)), s.activities)
        assertFalse(Regex("today|yesterday|tomorrow", RegexOption.IGNORE_CASE).containsMatchIn(s.why))
    }

    @Test
    fun fallbackRepeatsTheirLastStrengthSessionWithTheirWeights() {
        val s = fallbackSuggestion(listOf(on(1, "badminton 1 hr"), on(5, "bench 4x8 @60, ohp 3x10 @30")), today.plusDays(1), Instant.now())!!
        assertEquals(Line.STRENGTH, s.line)
        assertEquals(listOf(PlannedLift("Bench press", Group.PUSH, 4, 8, null, 60.0), PlannedLift("Overhead press", Group.PUSH, 3, 10, null, 30.0)), s.lifts)
    }

    @Test
    fun fallbackLeavesOutALiftOrActivityWhoseAmountWasNotSaid() {
        val last = on(5, "bench 4x8 @60").let { it.copy(stations = it.stations + Station("glute bridges", "Glute bridge", Group.LEGS, 0, null, null, null)) }
        assertEquals(listOf("Bench press"), fallbackSuggestion(listOf(on(1, "badminton 1 hr"), last), today.plusDays(1), Instant.now())!!.lifts.map { it.name })
        // Sets said with no reps or time: left out too.
        val planks = on(5, "bench 4x8 @60").let { it.copy(stations = it.stations + Station("3 sets of planks", "Plank", Group.CORE, 3, null, null, null)) }
        assertEquals(listOf("Bench press"), fallbackSuggestion(listOf(on(1, "badminton 1 hr"), planks), today.plusDays(1), Instant.now())!!.lifts.map { it.name })
        // A run with no time said is not suggested as a run of no minutes.
        val run = Session("r", today.minusDays(2).atTime(18, 0).atZone(zone).toInstant().toString(), "a 5k run", Line.CARDIO, classes = listOf(ClassBlock("a 5k run", "Run", 0, Line.CARDIO)))
        assertEquals(emptyList<PlannedActivity>(), fallbackSuggestion(listOf(run), today.plusDays(1), Instant.now())!!.activities)
    }

    @Test
    fun fallbackIsNothingWithNothingLogged() {
        assertNull(fallbackSuggestion(emptyList(), today.plusDays(1), Instant.now()))
    }

    @Test
    fun fallbackSaysPlainlyWhenOnlyOneLineIsInUse() {
        assertEquals("From your own log: your last Cardio session again.", fallbackSuggestion(listOf(on(1, "25 min run")), today.plusDays(1), Instant.now())!!.why)
    }

    private fun at(h: Int, m: Int = 0) = java.time.LocalDateTime.of(2026, 11, 28, h, m).atZone(java.time.ZoneId.of("Asia/Kolkata")).toInstant().toString()
    private fun walk(id: String, at: String, changedAt: String? = null) = Session(id, at, "walk 15 min", Line.CARDIO, changedAt = changedAt)
    private fun planned(at: String, by: ServedBy) = Suggestion(id = "sg", forDay = "2026-11-29", at = at, servedBy = by, line = Line.CARDIO, lifts = emptyList(), why = "")
    private val evening = LocalDateTime.of(2026, 11, 28, 19, 30)

    @Test
    fun `writes again when a session was saved after the plan the app wrote`() {
        assertTrue(shouldPlan(listOf(planned(at(18, 49), ServedBy.CLOUD)), listOf(walk("a", at(19, 3))), evening))
        assertFalse(shouldPlan(listOf(planned(at(18, 49), ServedBy.CLOUD)), listOf(walk("a", at(9))), evening))
        assertTrue(shouldPlan(listOf(planned(at(18, 49), ServedBy.ON_DEVICE)), listOf(walk("a", at(9), changedAt = at(19, 10))), evening))
    }

    @Test
    fun `never replaces a session the person set`() {
        assertFalse(shouldPlan(listOf(planned(at(18, 49), ServedBy.YOU)), listOf(walk("a", at(19, 3))), evening))
    }
}
