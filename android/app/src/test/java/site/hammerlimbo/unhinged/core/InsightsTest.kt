package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class InsightsTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    // Friday 20 Nov 2026. The week runs Mon 16 to Sun 22.
    private val today = LocalDate.of(2026, 11, 20)
    private var n = 0

    private fun on(day: Int, hour: Int = 10) = LocalDate.of(2026, 11, day).atTime(hour, 0).atZone(zone).toInstant().toString()

    /** A session as the app would save it from these words. */
    private fun session(at: String, words: String, stations: List<Station>? = null): Session {
        val read = readLine(words)
        val lifts = stations ?: read.filterIsInstance<Read.Lift>().map { it.station }
        val blocks = read.filterIsInstance<Read.Class>().map { it.block }
        return Session("${n++}", at, words, sessionLine(lifts, blocks), lifts, blocks)
    }

    private fun hold(name: String, sets: Int, seconds: Int) = Station("", name, Group.CORE, sets, null, seconds, null)

    // A mixed, unplanned week: two lifting days, a game, a run, a class, and one day with two things.
    private val mixed = listOf(
        session(on(16), "bench 4x8 @60, ohp 3x10 @30, laterals 3x15 @8"),
        session(on(17, 19), "badminton 1 hr"),
        session(on(18), "squat 5x5 @80, rdl 3x10 @70, zercher carry 2x20 @40"),
        session(on(19, 7), "ran 5k in 28 min"),
        session(on(19, 18), "pilates 50 min"),
        session(on(20, 7), "bench 3x8 @62.5, pull ups 4x8, then a 20 min run"),
        session(on(12), "bench 5x5 @65, badminton 45 min"),
        session(on(22, 23), "curls 3x12 @12"),
    )

    @Test
    fun everyMuscleIsInTheSamePartOfTheBodyAsItsLifts() {
        for (text in listOf("bench 1x1", "ohp 1x1", "dips 1x1", "rows 1x1", "curls 1x1", "squat 1x1", "rdl 1x1", "hip thrust 1x1", "calves 1x1", "plank 1x1")) {
            val s = readShorthand(text).single()
            assertTrue(s.name, muscleOf(s.name) in MUSCLES.getValue(s.group!!))
        }
        assertNull(muscleOf("Zercher carry"))
    }

    @Test
    fun weekRunsMondayToMonday() {
        assertEquals(LocalDate.of(2026, 11, 16) to LocalDate.of(2026, 11, 23), weekRange(today))
        assertEquals(LocalDate.of(2026, 11, 9), weekRange(today, -1).first)
    }

    @Test
    fun addsUpEverythingLoggedInTheWeek() {
        val (start, end) = weekRange(today)
        val w = weekTotals(mixed, start, end, zone)
        assertEquals(7, w.muscles[Muscle.CHEST])
        assertEquals(6, w.muscles[Muscle.SHOULDERS])
        assertEquals(4, w.muscles[Muscle.BACK])
        assertEquals(3, w.muscles[Muscle.BICEPS])
        assertEquals(mapOf(Group.PUSH to 13, Group.PULL to 7, Group.LEGS to 8, Group.CORE to 0), w.groups)
        assertEquals(2, w.otherSets)
        assertEquals(30, w.sets)
        // A run and a game are counted, not only lifting.
        assertEquals(mapOf(Line.STRENGTH to 0, Line.CARDIO to 48, Line.SPORT to 60, Line.MOBILITY to 50), w.minutes)
        assertEquals(listOf(ActivityRow("Run", 2, 48)), w.activities[Line.CARDIO])
        assertEquals(listOf(ActivityRow("Badminton", 1, 60)), w.activities[Line.SPORT])
        // The days each line was active, and a day with two things counted once.
        assertEquals(mapOf(Line.STRENGTH to 4, Line.CARDIO to 2, Line.SPORT to 1, Line.MOBILITY to 1), w.days)
        assertEquals(6, w.activeDays)
        assertEquals(7, w.sessions)
        val (lastStart, lastEnd) = weekRange(today, -1)
        val last = weekTotals(mixed, lastStart, lastEnd, zone)
        assertEquals(Triple(5, 45, 1), Triple(last.sets, last.minutes[Line.SPORT], last.activeDays))
    }

    @Test
    fun dialsShowSetsForStrengthAndMinutesForTheRest() {
        val d = lineDials(mixed, today, zone)
        assertEquals(Dial(30, inMinutes = false, days = 4), d[Line.STRENGTH])
        assertEquals(Dial(48, inMinutes = true, days = 2), d[Line.CARDIO])
        assertEquals(Dial(60, inMinutes = true, days = 1), d[Line.SPORT])
        assertEquals(Dial(50, inMinutes = true, days = 1), d[Line.MOBILITY])
        assertEquals(4 / 7f, d.getValue(Line.STRENGTH).filled)
        assertEquals("sets" to "min", d.getValue(Line.STRENGTH).unit to d.getValue(Line.SPORT).unit)
    }

    @Test
    fun aWeekWithNoLiftingStillFillsItsDials() {
        val d = lineDials(listOf(session(on(17), "badminton 1 hr"), session(on(18), "yoga 45 min"), session(on(19), "football 90 min")), today, zone)
        assertEquals(Dial(0, inMinutes = false, days = 0), d[Line.STRENGTH])
        assertEquals(Dial(150, inMinutes = true, days = 2), d[Line.SPORT])
        assertEquals(Dial(45, inMinutes = true, days = 1), d[Line.MOBILITY])
    }

    @Test
    fun strengthShowsMinutesWhenItWasOnlyLoggedAsTime() {
        val d = lineDials(listOf(session(on(17), "gym 1 hr"), session(on(18), "kettlebell class 45 mins")), today, zone)
        assertEquals(Dial(105, inMinutes = true, days = 2), d[Line.STRENGTH])
    }

    @Test
    fun countsCalendarDaysSinceEachMuscleAndEachLine() {
        val d = daysSince(
            listOf(session(on(20, 7), "bench 3x8 @62.5"), session(on(19, 23), "squat 5x5 @80, then a 20 min run"), session(on(10), "curls 3x12 @12, squat 3x5 @70, badminton 1 hr")),
            today, zone,
        )
        assertEquals(0, d.muscles[Muscle.CHEST])
        assertEquals(1, d.muscles[Muscle.QUADS])
        assertEquals(10, d.muscles[Muscle.BICEPS])
        assertNull(d.muscles[Muscle.CALVES])
        assertEquals(mapOf(Line.STRENGTH to 0, Line.CARDIO to 1, Line.SPORT to 10, Line.MOBILITY to null), d.lines)
    }

    @Test
    fun keepsTheHeaviestWeightAndBreaksTiesWithReps() {
        val b = bestLifts(listOf(session(on(12), "bench 5x5 @65"), session(on(16), "bench 4x8 @60"), session(on(18), "squat 5x5 @80")))
        assertEquals(listOf("Squat", "Bench press"), b.map { it.name })
        assertEquals(65.0, b[1].kg)
        val tie = bestLifts(listOf(session(on(12), "bench 4x8 @60"), session(on(16), "bench 3x10 @60"), session(on(18), "bench 3x6 @60"))).single()
        assertEquals(10, tie.reps)
        assertEquals(on(16), tie.at)
    }

    @Test
    fun usesRepsOrHoldForUnweightedLiftsAndRanksWeightAboveThem() {
        val b = bestLifts(
            listOf(
                session(on(12), "pull ups 3x8"), session(on(16), "pull ups 4x6"),
                session(on(17), "", listOf(hold("Plank", 3, 45))), session(on(18), "", listOf(hold("Plank", 2, 60))),
                session(on(13), "dips 3x15"), session(on(19), "dips 3x8 @10"),
            ),
        )
        assertEquals(BestBy.REPS to 8, b.first { it.name == "Pull-ups" }.let { it.by to it.reps })
        assertEquals(BestBy.SECONDS to 60, b.first { it.name == "Plank" }.let { it.by to it.seconds })
        assertEquals(BestBy.KG to 10.0, b.first { it.name == "Dips" }.let { it.by to it.kg })
    }
    @Test
    fun aRestDayIsNotAnActiveDay() {
        val rest = Session("rest", on(17, 12), "Rest day", Line.MOBILITY, readBy = ReadBy.MANUAL, rest = true)
        val bench = session(on(18), "bench 4x8 @60")
        val week = weekTotals(listOf(rest, bench), LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23), zone)
        assertEquals(1, week.activeDays)
        assertEquals(0, week.days.getValue(Line.MOBILITY))
        assertEquals(0, lineDials(week).getValue(Line.MOBILITY).days)
        assertEquals(1, digest(listOf(rest, bench), today, zone).activeDays)
        assertEquals(null, daysSince(listOf(rest), today, zone).lines[Line.MOBILITY])
        // Seven days in a row with a rest day among them is not "no rest day".
        val week7 = (14..20).map { d -> if (d == 17) rest else session(on(d), "bench 4x8 @60") }
        assertTrue(progress(week7, today, zone).attention.none { it.kind == AttentionKind.REST })
    }

    @Test
    fun aDayOfOnlyThingsOffTheRailsIsNotTrainingAndIsNeverInTheDigest() {
        val beers = Session("beers", on(17, 21), "3 beers", Line.MOBILITY, readBy = ReadBy.CLOUD, offRails = listOf(OffRail("Beer", 3)), quip = "3 beers logged. No training to report. The rails are officially off.")
        val bench = session(on(18), "bench 4x8 @60").copy(offRails = listOf(OffRail("Pizza", null)))
        val week = weekTotals(listOf(beers, bench), LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 23), zone)
        assertEquals(1, week.activeDays)
        assertEquals(0, lineDials(week).getValue(Line.MOBILITY).days)
        assertEquals(1, digest(listOf(beers, bench), today, zone).activeDays)
        assertEquals(null, daysSince(listOf(beers), today, zone).lines[Line.MOBILITY])
        // What the planner and the coach are told has no word of it.
        val told = planPrompt(digest(listOf(beers, bench), today, zone), DEFAULT_SETTINGS.planInstructions, null)
        for (w in listOf("Beer", "beer", "Pizza", "rails")) assertTrue(w, w !in told)
    }
}
