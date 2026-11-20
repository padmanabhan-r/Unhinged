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
        Session(id, at, "", Line.PUSH, listOf(Station("", "Bench press", Line.PUSH, 4, 8, null, kg)))
    private fun suggestion(id: String, forDay: String, at: String = at(19, 21)) =
        Suggestion(id, forDay, at, ServedBy.CLOUD, Line.PULL, listOf(PlannedLift("Barbell row", Line.PULL, 4, 10, null, 50.0)), "Back has had six days off.")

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
    fun lastWeightAndWeekStripFollowTheSessionsThatRemain() {
        val all = listOf(session("a", at(18), 60.0), session("b", at(19), 65.0))
        assertEquals(65.0, lastWeightFrom(all)("Bench press"))
        assertEquals(60.0, lastWeightFrom(all.filter { it.id != "b" })("Bench press"))
        assertEquals(65.0, lastWeightFrom(all.reversed())("Bench press"))
        assertEquals(listOf(2, 3), weekStops(all, today, zone).getValue(Line.PUSH))
        assertEquals(listOf(2), weekStops(all.filter { it.id != "b" }, today, zone).getValue(Line.PUSH))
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
    fun sampleDataIsMarkedPastFullyReadAndGivesTodayASession() {
        val sessions = sampleSessions(today, zone)
        assertEquals(8, sessions.size)
        assertTrue(sessions.all { it.sample })
        for (s in sessions) {
            assertNotEquals(today, s.day(zone))
            assertTrue(s.words, s.stations.size + s.classes.size > 0)
            assertTrue(s.words, s.stations.all { it.guess.isEmpty() })
        }
        assertEquals(sessions.size, sessions.map { it.id }.toSet().size)
        assertTrue(todayView(listOf(sampleSuggestion(today, zone)), sessions, today, zone) is TodayView.Plan)
    }
}
