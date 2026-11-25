package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WeekTodaySampleTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)

    private fun at(day: Int, hour: Int = 10) = LocalDate.of(2026, 11, day).atTime(hour, 0).atZone(zone).toInstant().toString()
    private fun session(id: String, at: String, kg: Double = 60.0) =
        Session(id, at, "", Line.STRENGTH, listOf(Station("", "Bench press", Group.PUSH, 4, 8, null, kg)))
    private fun suggestion(id: String, forDay: String, at: String = at(19, 21)) =
        Suggestion(id, forDay, at, ServedBy.CLOUD, Line.STRENGTH, listOf(PlannedLift("Barbell row", Group.PULL, 4, 10, null, 50.0)), "Back has had six days off.")

    @Test
    fun groupsSessionsByLocalDayNewestFirst() {
        val groups = byDay(listOf(session("a", at(18)), session("c", at(20, 18)), session("b", at(20, 7))), zone)
        assertEquals(listOf("2026-11-20" to listOf("c", "b"), "2026-11-18" to listOf("a")), groups.map { dayKey(it.day) to it.sessions.map { s -> s.id } })
    }

    @Test
    fun namesTodayAndYesterdayAndDatesTheRest() {
        assertEquals("Today", dayLabel(today, today))
        assertEquals("Yesterday", dayLabel(today.minusDays(1), today))
        assertEquals("Wed 18 Nov", dayLabel(LocalDate.of(2026, 11, 18), today))
    }

    @Test
    fun lastWeightFollowsTheSessionsThatRemain() {
        val all = listOf(session("a", at(18), 60.0), session("b", at(19), 65.0))
        assertEquals(65.0, lastWeightFrom(all)("Bench press"))
        assertEquals(60.0, lastWeightFrom(all.filter { it.id != "b" })("Bench press"))
        assertEquals(65.0, lastWeightFrom(all.reversed())("Bench press"))
    }

    @Test
    fun todayShowsTodaysSessionThenTomorrowsThenWhatWasDone() {
        val forToday = suggestion("a", "2026-11-20")
        val forTomorrow = suggestion("b", "2026-11-21")
        assertEquals(TodayView.Plan(forToday, tomorrow = false), todayView(listOf(forToday), listOf(session("s", at(18))), today, zone))
        assertEquals(TodayView.Plan(forTomorrow, tomorrow = true), todayView(listOf(forToday, forTomorrow), listOf(session("s", at(20))), today, zone))
        assertTrue(todayView(listOf(forToday), listOf(session("s", at(20))), today, zone) is TodayView.Done)
        assertEquals(TodayView.Empty(hasHistory = true), todayView(listOf(suggestion("old", "2026-11-19")), listOf(session("s", at(18))), today, zone))
        assertEquals(TodayView.Empty(hasHistory = false), todayView(emptyList(), emptyList(), today, zone))
    }

    @Test
    fun todayDoesNotTakeARestDayLoggedTodayForAWorkoutDone() {
        val rest = session("r", at(20)).copy(rest = true, stations = emptyList(), classes = emptyList())
        val forToday = suggestion("a", "2026-11-20")
        assertEquals(TodayView.Plan(forToday, tomorrow = false), todayView(listOf(forToday), listOf(rest), today, zone))
    }

    /** As web/src/lib/today.test.ts. It also keeps a day of beers saved on the web from counting as done here. */
    @Test
    fun todayDoesNotTakeADayWithOnlyThingsOffTheRailsForAWorkoutDone() {
        val beers = session("b", at(20)).copy(stations = emptyList(), classes = emptyList(), line = Line.MOBILITY, offRails = listOf(OffRail("Beer", 3)))
        val forToday = suggestion("a", "2026-11-20")
        assertEquals(TodayView.Plan(forToday, tomorrow = false), todayView(listOf(forToday), listOf(beers), today, zone))
    }

    /** The same cases as web/src/lib/sample.test.ts. */
    private val noon = java.time.LocalTime.NOON
    private val sample = sampleSessions(today, zone, noon)
    private fun instant(s: Session) = java.time.Instant.parse(s.at)
    private val now = today.atTime(noon).atZone(zone).toInstant()

    @Test
    fun sampleDataIsAllMarkedAsSample() {
        assertTrue(sample.all { it.sample })
        assertEquals(ServedBy.SAMPLE, sampleSuggestion(today, zone, noon).servedBy)
    }

    @Test
    fun sampleDataIsEightWeeksInThePastEndingWithARunThisMorning() {
        assertTrue(sample.all { instant(it) < now })
        assertEquals(listOf("ran 5k in 27 min"), sample.filter { it.day(zone) == today }.map { it.words })
        assertEquals("07:10", sample.single { it.day(zone) == today }.let { instant(it).atZone(zone).toLocalTime().toString() })
        val oldest = sample.minOf { instant(it) }
        assertTrue(java.time.Duration.between(oldest, now).toDays() > 50)
        assertTrue(sample.size >= 30)
        assertEquals(setOf(Line.STRENGTH, Line.CARDIO, Line.SPORT, Line.MOBILITY), sample.map { it.line }.toSet())
    }

    @Test
    fun keepsTheRunBeforeNowWhenSampleDataIsTakenBeforeSeven() {
        val early = java.time.LocalTime.of(6, 0)
        val at = today.atTime(early).atZone(zone).toInstant()
        assertTrue(sampleSessions(today, zone, early).all { instant(it) < at })
    }

    @Test
    fun sampleDataHasAUsualWeekAndNewBestsInTheLastFortnight() {
        assertTrue(usual(sample, today, zone) != null)
        val recent = sample.filter { java.time.Duration.between(instant(it), now).toDays() < 14 }
        val bests = recent.flatMap { newBests(it, sample) }.toSet()
        assertTrue(bests.toString(), bests.containsAll(listOf("Bench press", "Squat")))
    }

    @Test
    fun sampleDataReadsEveryLineFullyWithNoGuessesLeftOpen() {
        for (s in sample) {
            assertTrue(s.words, s.stations.size + s.classes.size > 0)
            assertTrue(s.words, s.stations.all { it.guess.isEmpty() })
        }
    }

    @Test
    fun sampleDataGivesPlanASessionForTomorrowAndHasUniqueIds() {
        assertEquals(TodayView.Plan(sampleSuggestion(today, zone, noon), tomorrow = true), todayView(listOf(sampleSuggestion(today, zone, noon)), sample, today, zone))
        assertEquals(sample.size, sample.map { it.id }.toSet().size)
        assertNotEquals(0, sample.size)
    }
}
