package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** The same cases as web/src/lib/days.test.ts. */
class DaysTest {
    // Wednesday 25 November 2026, morning.
    private val now = LocalDateTime.of(2026, 11, 25, 9, 0)
    private val today = now.toLocalDate()
    private fun nov(d: Int) = LocalDate.of(2026, 11, d)

    @Test fun `a day said in words is the most recent one, never a day still to come`() {
        assertEquals(nov(24), resolveDay("yesterday", today))
        assertEquals(nov(23), resolveDay("day before yesterday", today))
        assertEquals(nov(21), resolveDay("Saturday", today))
        assertEquals(nov(22), resolveDay("sun", today))
        assertEquals(nov(20), resolveDay("friday", today))
        assertEquals(nov(25), resolveDay("today", today))
        assertEquals(nov(25), resolveDay("wednesday", today))
        assertEquals(nov(18), resolveDay("last wednesday", today))
        assertNull(resolveDay("bench", today))
    }

    @Test fun `finds rest days, and days named with nothing yet said about them`() {
        val s = splitDays("I took a break on Tuesday and Monday, but I worked out on Saturday and Sunday", today)
        assertTrue(s.named)
        assertEquals(listOf("2026-11-23", "2026-11-24"), s.rests)
        assertEquals(emptyList<DayPart>(), s.parts)
        assertEquals(listOf("2026-11-21", "2026-11-22"), s.empty)
    }

    @Test fun `gives each day its own words, oldest first`() {
        val s = splitDays("rested monday and tuesday, saturday bench 4x8 @60, sunday 5k in 28 min", today)
        assertEquals(listOf("2026-11-23", "2026-11-24"), s.rests)
        assertEquals(listOf(DayPart("2026-11-21", "bench 4x8 @60"), DayPart("2026-11-22", "5k in 28 min")), s.parts)
    }

    @Test fun `keeps the words after a day with that day until another is named`() {
        val s = splitDays("sat: bench 4x8 @60, laterals 3x15; sun squat 5x5 @80", today)
        assertEquals(listOf(DayPart("2026-11-21", "bench 4x8 @60, laterals 3x15"), DayPart("2026-11-22", "squat 5x5 @80")), s.parts)
    }

    @Test fun `reads a single earlier day`() {
        assertEquals(listOf(DayPart("2026-11-24", "squats 5x5 @80 and a 20 min run")), splitDays("yesterday squats 5x5 @80 and a 20 min run", today).parts)
        assertEquals(listOf(DayPart("2026-11-21", "a 5k")), splitDays("did a 5k on saturday", today).parts)
    }

    @Test fun `leaves a line with no day in it as today`() {
        val s = splitDays("bench 4x8 @60, badminton 1 hr", today)
        assertFalse(s.named)
        assertEquals(listOf(DayPart("2026-11-25", "bench 4x8 @60, badminton 1 hr")), s.parts)
        assertEquals(emptyList<String>(), s.rests)
    }

    // The splitter only ever names days up to a week back, so that is the range that must read back.
    @Test fun `a day put back into words reads back as the same day`() {
        for (day in listOf("2026-11-25", "2026-11-24", "2026-11-21", "2026-11-19", "2026-11-18")) {
            assertEquals(day, splitDays("${phraseFor(day, today)} bench 4x8 @60", today).parts[0].day)
        }
        assertEquals("yesterday", phraseFor("2026-11-24", today))
        assertEquals("Saturday", phraseFor("2026-11-21", today))
        assertEquals("last Wednesday", phraseFor("2026-11-18", today))
        assertEquals(7L, daysAgo("2026-11-18", today))
        assertEquals(0L, daysAgo("2026-11-25", today))
    }

    /* Beyond the web's cases. */

    @Test fun `a decimal weight is not split at its point`() {
        assertEquals(listOf(DayPart("2026-11-24", "bench 4x8 @62.5")), splitDays("yesterday bench 4x8 @62.5", today).parts)
        assertEquals(listOf(DayPart("2026-11-21", "bench 4x8 @62.5"), DayPart("2026-11-22", "squat 5x5 @80")), splitDays("saturday bench 4x8 @62.5. sunday squat 5x5 @80", today).parts)
    }

    @Test fun `this morning and this evening are today`() {
        assertEquals(nov(25), resolveDay("this morning", today))
        assertEquals(nov(25), resolveDay("this evening", today))
        val s = splitDays("rested yesterday, this morning bench 4x8 @60", today)
        assertEquals(listOf("2026-11-24"), s.rests)
        assertEquals(listOf(DayPart("2026-11-25", "bench 4x8 @60")), s.parts)
    }

    @Test
    fun aLineAboutOneDayIsReadAsTyped() {
        val today = LocalDate.of(2026, 11, 25)
        val line = "today was a pull up, kettlebells deadlift and kb shoulder press session. then glute bridges, bird dog, planks. 20x1 pullups, 20kg kbs , 8x4 and 12kg kb alternating shoulder press 4 x 8"
        assertEquals(line, readingText(splitDays(line, today), line))
        assertEquals("yesterday bench 4x8 @60", readingText(splitDays("yesterday bench 4x8 @60", today), "yesterday bench 4x8 @60"))
        assertEquals("bench 4x8 @60", readingText(null, "bench 4x8 @60"))
    }

    @Test
    fun aLineAboutSeveralDaysIsReadADayAtATime() {
        val today = LocalDate.of(2026, 11, 25)
        val line = "rested Monday and Tuesday, Saturday bench 4x8 @60, Sunday 5k run in 28 min"
        assertEquals("bench 4x8 @60", readingText(splitDays(line, today), line))
    }
}
