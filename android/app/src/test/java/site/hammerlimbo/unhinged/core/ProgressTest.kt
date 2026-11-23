package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The facts at the top of Home and what needs attention: every rule just under and just over its threshold. */
class ProgressTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    // Friday 20 Nov 2026. This week runs Mon 16 to Sun 22; last week Mon 9 to Sun 15.
    private val today = LocalDate.of(2026, 11, 20)
    private var n = 0

    private fun at(day: LocalDate, hour: Int = 10) = day.atTime(hour, 0).atZone(zone).toInstant().toString()
    private fun nov(day: Int) = LocalDate.of(2026, 11, day)

    /** A lift as the app reads it, with its part of the body and muscle. */
    private fun lift(text: String) = readShorthand(text).single()
    private fun cls(name: String, minutes: Int, line: Line) = ClassBlock("", name, minutes, line)

    private fun session(day: LocalDate, stations: List<Station> = emptyList(), classes: List<ClassBlock> = emptyList()) =
        Session("${n++}", at(day), "", sessionLine(stations, classes), stations, classes)

    /** [sets] sets of bench press on [day], built directly so any number of sets can be counted. */
    private fun bench(day: LocalDate, sets: Int) = session(day, listOf(Station("", "Bench press", Group.PUSH, sets, 8, null, 60.0)))
    private fun run(day: LocalDate, minutes: Int) = session(day, classes = listOf(cls("Run", minutes, Line.CARDIO)))

    private fun kinds(p: Progress) = p.attention.map { it.kind }

    @Test
    fun nothingLoggedIsEmptyWithNoLine() {
        val p = progress(emptyList(), today, zone)
        assertTrue(p.empty)
        assertTrue(p.attention.isEmpty())
        assertNull(p.usual)
        assertNull(progressLine(p))
    }

    @Test
    fun thisWeekAndLastWeekAreCountedApart() {
        val p = progress(listOf(bench(nov(16), 4), run(nov(17), 30), bench(nov(10), 3)), today, zone)
        assertEquals(Tally(2, 4, 30), p.week)
        assertEquals(Tally(1, 3, 0), p.lastWeek)
    }

    @Test
    fun aUsualWeekNeedsTwoFullWeeksSinceTheFirstSession() {
        // Only last week before this one: not enough to say what is usual.
        assertNull(progress(listOf(bench(nov(10), 4), bench(nov(17), 4)), today, zone).usual)
        // Two weeks: the mean of the two.
        val p = progress(listOf(bench(nov(3), 6), run(nov(4), 40), bench(nov(10), 10), run(nov(11), 20)), today, zone)
        assertEquals(Usual(8.0, 30.0), p.usual)
        // Weeks before the first session are not counted as empty weeks.
        val q = progress(listOf(bench(nov(3), 6), bench(nov(10), 10)), today, zone)
        assertEquals(8.0, q.usual!!.sets, 0.0)
        // At most four weeks back.
        val r = progress(listOf(bench(LocalDate.of(2026, 10, 12), 40), bench(LocalDate.of(2026, 10, 20), 4), bench(LocalDate.of(2026, 10, 27), 4), bench(nov(3), 4), bench(nov(10), 4)), today, zone)
        assertEquals(4.0, r.usual!!.sets, 0.0)
    }

    @Test
    fun farMoreSetsThanUsualIsFlaggedJustOverOneAndAHalfTimes() {
        val usual = listOf(bench(nov(3), 10), bench(nov(10), 10))
        // 15 is exactly one and a half times 10: not flagged.
        assertFalse(AttentionKind.MUCH in kinds(progress(usual + bench(nov(16), 15), today, zone)))
        val p = progress(usual + bench(nov(16), 16), today, zone)
        val much = p.attention.first { it.kind == AttentionKind.MUCH }
        assertEquals("16 sets so far this week, against about 10 in a usual week", much.text)
        assertEquals(Line.STRENGTH, much.line)
        // A usual week under 10 sets is too small to compare with.
        assertFalse(AttentionKind.MUCH in kinds(progress(listOf(bench(nov(3), 9), bench(nov(10), 9), bench(nov(16), 30)), today, zone)))
    }

    @Test
    fun farMoreMinutesThanUsualIsFlaggedOnTheBusiestLine() {
        val usual = listOf(run(nov(3), 60), run(nov(10), 60))
        assertFalse(AttentionKind.MUCH in kinds(progress(usual + run(nov(16), 90), today, zone)))
        val p = progress(usual + run(nov(16), 91), today, zone)
        val much = p.attention.first { it.kind == AttentionKind.MUCH }
        assertEquals("91 min so far this week, against about 60 min in a usual week", much.text)
        assertEquals(Line.CARDIO, much.line)
        // A usual week under an hour is too small to compare with; the usual is rounded to 5 minutes.
        assertFalse(AttentionKind.MUCH in kinds(progress(listOf(run(nov(3), 59), run(nov(10), 59), run(nov(16), 200)), today, zone)))
        val q = progress(listOf(run(nov(3), 62), run(nov(10), 62), run(nov(16), 120)), today, zone)
        assertEquals("2 h so far this week, against about 60 min in a usual week", q.attention.first { it.kind == AttentionKind.MUCH }.text)
    }

    @Test
    fun sevenDaysInARowWithNoRestIsFlagged() {
        val six = (15..20).map { run(nov(it), 20) }
        assertFalse(AttentionKind.REST in kinds(progress(six, today, zone)))
        val p = progress(six + bench(nov(14), 3), today, zone)
        val rest = p.attention.first { it.kind == AttentionKind.REST }
        assertEquals("Something logged on each of the last 7 days, with no rest day", rest.text)
        assertEquals(Line.CARDIO, rest.line)
        // A gap on one of the seven days: not flagged.
        assertFalse(AttentionKind.REST in kinds(progress((14..19).map { run(nov(it), 20) }, today, zone)))
    }

    @Test
    fun farMorePushThanPullIsLopsided() {
        fun week(push: Int, pull: Int) = progress(
            listOfNotNull(
                if (push > 0) session(nov(16), listOf(lift("bench ${push}x8 @60"))) else null,
                if (pull > 0) session(nov(17), listOf(lift("rows ${pull}x10 @50"))) else null,
            ),
            today, zone,
        )
        val p = week(8, 4)
        assertEquals("Push 8 sets, pull 4 this week: lopsided", p.attention.first { it.kind == AttentionKind.LOPSIDED }.text)
        assertFalse(AttentionKind.LOPSIDED in kinds(week(8, 5)))
        assertFalse(AttentionKind.LOPSIDED in kinds(week(7, 0)))
        assertEquals("Push 2 sets, pull 9 this week: lopsided", week(2, 9).attention.first { it.kind == AttentionKind.LOPSIDED }.text)
    }

    @Test
    fun twoWeeksOnOneLineIsFlagged() {
        val four = listOf(7, 10, 14, 18).map { run(nov(it), 30) }
        val p = progress(four, today, zone)
        val one = p.attention.first { it.kind == AttentionKind.ONE_LINE }
        assertEquals("Only Cardio in the last two weeks", one.text)
        assertEquals(Line.CARDIO, one.line)
        assertFalse(AttentionKind.ONE_LINE in kinds(progress(four.drop(1), today, zone)))
        assertFalse(AttentionKind.ONE_LINE in kinds(progress(four + bench(nov(19), 3), today, zone)))
        // Day 6 is fifteen days back, outside the two weeks.
        assertFalse(AttentionKind.ONE_LINE in kinds(progress(listOf(6, 10, 14, 18).map { run(nov(it), 30) }, today, zone)))
    }

    @Test
    fun aPartOfTheBodyLeftBehindIsFlaggedWhileStrengthIsTrained() {
        val legs9 = session(nov(11), listOf(lift("squat 5x5 @80")))
        val legs7 = session(nov(13), listOf(lift("squat 5x5 @80")))
        val p = progress(listOf(legs9, bench(nov(20), 3)), today, zone)
        assertTrue(p.attention.any { it.text == "Legs: last trained 9 days ago" })
        assertFalse(progress(listOf(legs7, bench(nov(20), 3)), today, zone).attention.any { it.text.startsWith("Legs:") })
        // No strength in the last 7 days: nothing about parts of the body.
        assertFalse(AttentionKind.NEGLECTED in kinds(progress(listOf(legs9, session(nov(12), listOf(lift("bench 3x8 @60")))), today, zone)))
    }

    @Test
    fun aPartNeverTrainedIsFlaggedAfterThreeStrengthDays() {
        val two = listOf(bench(nov(16), 3), session(nov(18), listOf(lift("squat 5x5 @80"))))
        assertFalse(progress(two, today, zone).attention.any { it.text == "Core: none logged yet" })
        val p = progress(two + session(nov(19), listOf(lift("rows 3x10 @50"))), today, zone)
        assertTrue(p.attention.any { it.text == "Core: none logged yet" })
    }

    @Test
    fun attentionKeepsTheRuleOrderAndAtMostFour() {
        // Lopsided, one line, and three parts never trained: five candidates, four shown, in order.
        val p = progress(listOf(16, 17, 18, 19).map { bench(nov(it), 3) }, today, zone)
        assertEquals(listOf(AttentionKind.LOPSIDED, AttentionKind.ONE_LINE, AttentionKind.NEGLECTED, AttentionKind.NEGLECTED), kinds(p))
        assertEquals("Pull: none logged yet", p.attention[2].text)
    }

    @Test
    fun theLineWrittenByCode() {
        assertEquals("Nothing logged yet this week. Last week: 2 active days.", progressLine(progress(listOf(run(nov(10), 20), run(nov(11), 20)), today, zone)))
        assertEquals("Nothing logged yet this week. Last week: 1 active day.", progressLine(progress(listOf(run(nov(10), 20)), today, zone)))
        assertEquals("Nothing logged yet this week.", progressLine(progress(listOf(run(nov(2), 20)), today, zone)))
        assertEquals(
            "2 active days so far this week, against 1 last week. Nothing looks off.",
            progressLine(progress(listOf(run(nov(10), 20), run(nov(16), 20), session(nov(17), classes = listOf(cls("Yoga", 30, Line.MOBILITY)))), today, zone)),
        )
        assertEquals("1 active day so far this week. Push 9 sets, pull 0 this week: lopsided.", progressLine(progress(listOf(bench(nov(16), 9)), today, zone)))
    }

    @Test
    fun theFactsForTheModelAreCountsOnly() {
        // The same words as the web app, for the same one session.
        assertEquals(
            listOf(
                "- Worth a look: Push 8 sets, pull 0 this week: lopsided",
                "- Today is day 5 of 7 of the week (the week starts on Monday)",
                "- Active days so far this week: 1 (last week: 0)",
                "- Sets lifted so far this week: 8 (last week: 0)",
                "- Minutes of timed activity so far this week: 0 (last week: 0)",
            ),
            progressFacts(progress(listOf(session(nov(17), listOf(lift("bench 8x5")))), today, zone)).lines(),
        )
        val p = progress(listOf(bench(nov(3), 6), bench(nov(10), 10), run(nov(17), 20)), today, zone)
        val facts = progressFacts(p)
        assertEquals(
            listOf(
                "- Nothing looks off",
                "- Today is day 5 of 7 of the week (the week starts on Monday)",
                "- Active days so far this week: 1 (last week: 1)",
                "- Sets lifted so far this week: 0 (last week: 10)",
                "- Minutes of timed activity so far this week: 20 (last week: 0)",
                "- A usual week: about 8 sets and 0 minutes",
            ),
            facts.lines(),
        )
        assertEquals(1, progress(listOf(bench(nov(10), 3)), nov(16), zone).dayOfWeek)
        assertEquals(7, progress(listOf(bench(nov(10), 3)), nov(22), zone).dayOfWeek)
        assertTrue(SUMMARY_RULES.endsWith("When a fact starts with Worth a look, your first sentence must say what it is."))
        assertTrue(summaryPrompt(facts).startsWith(SUMMARY_RULES))
        assertEquals(summaryKey(facts), summaryKey(progressFacts(p)))
        assertFalse(summaryKey(facts) == summaryKey(facts + "\nmore"))
    }

    @Test
    fun aModelsSummaryIsCleanedOrRefused() {
        assertEquals("Steady week, keep it going.", cleanSummary("  \"Steady week, keep it going.\"\n"))
        assertNull(cleanSummary("   "))
        assertNull(cleanSummary(null))
        assertNull(cleanSummary("x".repeat(301)))
        assertNotNull(cleanSummary("x".repeat(300)))
    }

    @Test
    fun aDraftedSessionIsKeptAsTheSuggestionForItsDay() {
        val now = Instant.parse("2026-11-20T12:00:00Z")
        val day = nov(21)
        val stations = listOf(lift("bench 4x8 @60"), Station("", "", sets = 1))
        val classes = listOf(cls("Badminton", 60, Line.SPORT))
        val from = Suggestion("s1", "2026-11-21", "2026-11-20T10:00:00Z", ServedBy.CLOUD, Line.STRENGTH, emptyList(), "Rested longest.")
        val d = draftSuggestion(stations, classes, day, from, now, id = "d1")!!
        assertEquals("d1", d.id)
        assertEquals("2026-11-21", d.forDay)
        assertEquals(now.toString(), d.at)
        assertEquals(ServedBy.YOU, d.servedBy)
        assertEquals(Line.STRENGTH, d.line)
        assertEquals(listOf(PlannedLift("Bench press", Group.PUSH, 4, 8, null, 60.0)), d.lifts)
        assertEquals(listOf(PlannedActivity("Badminton", 60, Line.SPORT)), d.activities)
        assertEquals("Edited by you.", d.why)
        assertTrue(d.adjusted.isEmpty())

        val typed = draftSuggestion(emptyList(), classes, day, null, now)!!
        assertEquals(Line.SPORT, typed.line)
        assertEquals("Set by you.", typed.why)
        assertNull(draftSuggestion(emptyList(), emptyList(), day, null, now))
    }

    @Test
    fun aSessionSetByThePersonReadsAndWritesAsYou() {
        val s = Suggestion("s", "2026-11-21", "2026-11-20T10:00:00Z", ServedBy.YOU, Line.STRENGTH, emptyList(), "Set by you.")
        val json = kotlinx.serialization.json.Json.encodeToString(Suggestion.serializer(), s)
        assertTrue(json, json.contains("\"servedBy\":\"you\""))
        assertEquals(s, kotlinx.serialization.json.Json.decodeFromString(Suggestion.serializer(), json))
    }
}
