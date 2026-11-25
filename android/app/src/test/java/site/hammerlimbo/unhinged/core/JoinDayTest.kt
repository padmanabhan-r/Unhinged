package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** The same cases as web/src/lib/joinDay.test.ts. */
class JoinDayTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun lift(name: String, sets: Int, reps: Int) = Station(name, name, Group.PUSH, sets, reps, null, null)
    private fun at(h: Int, day: Int = 25) = LocalDateTime.of(2026, 11, day, h, 0).atZone(zone).toInstant().toString()
    private fun session(id: String, h: Int, at: String = at(h)) =
        Session(id, at, id, Line.STRENGTH, listOf(lift("Bench press", 4, 8)), readBy = ReadBy.CLOUD)

    @Test
    fun `a second save on the same day joins that day's session, its lifts and words added, its id and time kept`() {
        val first = session("bench 4x8", 9)
        val more = session("dips 3x12", 13).copy(stations = listOf(lift("Dips", 3, 12)))
        val (s, joined) = joinDay(listOf(first), more, zone)
        assertTrue(joined)
        assertEquals("bench 4x8", s.id)
        assertEquals(first.at, s.at)
        assertEquals("bench 4x8, dips 3x12", s.words)
        assertEquals(Line.STRENGTH, s.line)
        assertEquals(listOf("Bench press", "Dips"), s.stations.map { it.name })
    }

    @Test
    fun `it adds an activity and what went off the rails too, and takes the line of the whole day`() {
        val first = session("bench", 9).copy(offRails = listOf(OffRail("Beer", 1)))
        val more = session("run", 18).copy(
            line = Line.CARDIO, stations = emptyList(),
            classes = listOf(ClassBlock("run", "Run", 90, Line.CARDIO)), offRails = listOf(OffRail("Pizza", null)),
        )
        val (s) = joinDay(listOf(first), more, zone)
        assertEquals(listOf("Run"), s.classes.map { it.name })
        assertEquals(listOf(OffRail("Beer", 1), OffRail("Pizza", null)), s.offRails)
        assertEquals(Line.CARDIO, s.line)
    }

    @Test
    fun `the new line about the day is kept if there is one, otherwise the old`() {
        val first = session("bench", 9).copy(quip = "Old line.")
        val plain = session("dips", 13).copy(stations = listOf(lift("Dips", 3, 12)))
        assertEquals("Old line.", joinDay(listOf(first), plain, zone).session.quip)
        assertEquals("New line.", joinDay(listOf(first), plain.copy(quip = "New line."), zone).session.quip)
    }

    @Test
    fun `another day, a rest day and the sample data are left alone`() {
        val more = session("dips", 13).copy(stations = listOf(lift("Dips", 3, 12)))
        assertFalse(joinDay(listOf(session("yesterday", 9, at(9, 24))), more, zone).joined)
        assertFalse(joinDay(listOf(session("rest", 9).copy(rest = true, stations = emptyList())), more, zone).joined)
        assertFalse(joinDay(listOf(session("sample", 9).copy(sample = true)), more, zone).joined)
        assertEquals(Joined(more, false), joinDay(emptyList(), more, zone))
    }

    @Test
    fun `days saved twice before this are folded into one, the first kept and the later ones removed`() {
        val a = session("a", 9)
        val b = session("b", 13).copy(stations = listOf(lift("Dips", 3, 12)))
        val c = session("c", 18).copy(stations = listOf(lift("Rows", 3, 10)))
        val other = session("other", 9, at(9, 24))
        val rest = session("rest", 7).copy(rest = true, stations = emptyList())
        val f = foldDays(listOf(c, other, a, rest, b), zone)
        assertEquals(listOf("b", "c"), f.remove)
        assertEquals(1, f.put.size)
        assertEquals("a", f.put[0].id)
        assertEquals(listOf("Bench press", "Dips", "Rows"), f.put[0].stations.map { it.name })
        assertEquals("a, b, c", f.put[0].words)
    }

    @Test
    fun `nothing to fold when each day has one session`() {
        assertEquals(Folded(emptyList(), emptyList()), foldDays(listOf(session("a", 9), session("y", 9, at(9, 24))), zone))
    }
}
