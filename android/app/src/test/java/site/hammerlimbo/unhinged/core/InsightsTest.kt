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

    private fun session(at: String, words: String, stations: List<Station>? = null, classes: List<ClassBlock> = emptyList()) =
        Session("${n++}", at, words, Line.PUSH, stations ?: readShorthand(words), classes)

    private fun hold(name: String, sets: Int, seconds: Int) = Station("", name, Line.CORE, sets, null, seconds, null)

    private val week = listOf(
        session(on(16), "bench 4x8 @60, ohp 3x10 @30, laterals 3x15 @8"),
        session(on(18), "squat 5x5 @80, rdl 3x10 @70, zercher carry 2x20 @40"),
        session(on(20, 7), "bench 3x8 @62.5, pull ups 4x8"),
        session(on(12), "bench 5x5 @65"),
        session(on(22, 23), "curls 3x12 @12"),
    )

    @Test
    fun everyMuscleIsOnTheSameLineAsItsLifts() {
        for (text in listOf("bench 1x1", "ohp 1x1", "dips 1x1", "rows 1x1", "curls 1x1", "squat 1x1", "rdl 1x1", "hip thrust 1x1", "calves 1x1", "plank 1x1")) {
            val s = readShorthand(text).single()
            assertTrue(s.name, muscleOf(s.name) in MUSCLES.getValue(s.line))
        }
        assertNull(muscleOf("Zercher carry"))
    }

    @Test
    fun weekRunsMondayToMonday() {
        assertEquals(LocalDate.of(2026, 11, 16) to LocalDate.of(2026, 11, 23), weekRange(today))
        assertEquals(LocalDate.of(2026, 11, 9), weekRange(today, -1).first)
    }

    @Test
    fun addsUpSetsPerMuscleAndLineForTheWeekOnly() {
        val (start, end) = weekRange(today)
        val w = setsInRange(week, start, end, zone)
        assertEquals(7, w.muscles[Muscle.CHEST])
        assertEquals(6, w.muscles[Muscle.SHOULDERS])
        assertEquals(4, w.muscles[Muscle.BACK])
        assertEquals(3, w.muscles[Muscle.BICEPS])
        assertEquals(5, w.muscles[Muscle.QUADS])
        assertEquals(3, w.muscles[Muscle.HAMSTRINGS])
        assertEquals(mapOf(Line.PUSH to 13, Line.PULL to 7, Line.LEGS to 8, Line.CORE to 2), w.lines)
        assertEquals(2, w.other[Line.CORE])
        assertEquals(30, w.sets)
        assertEquals(4, w.sessions)
        val (lastStart, lastEnd) = weekRange(today, -1)
        assertEquals(5, setsInRange(week, lastStart, lastEnd, zone).sets)
    }

    @Test
    fun fillsEachLinesDialByTheShareOfItsMusclesTrained() {
        val d = lineDials(week, today, zone)
        assertEquals(LineDial(13, 2f / 3f), d[Line.PUSH])
        assertEquals(LineDial(7, 1f), d[Line.PULL])
        assertEquals(LineDial(8, 0.5f), d[Line.LEGS])
        assertEquals(LineDial(2, 0f), d[Line.CORE])
    }

    @Test
    fun countsCalendarDaysSinceEachMuscle() {
        val d = daysSince(
            listOf(session(on(20, 7), "bench 3x8 @62.5"), session(on(19, 23), "squat 5x5 @80"), session(on(10), "curls 3x12 @12, squat 3x5 @70")),
            today, zone,
        )
        assertEquals(0, d[Muscle.CHEST])
        assertEquals(1, d[Muscle.QUADS])
        assertEquals(10, d[Muscle.BICEPS])
        assertNull(d[Muscle.CALVES])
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
    fun totalsClassesForTheWeekByName() {
        fun cls(name: String, minutes: Int) = ClassBlock("", name, minutes, Line.CORE)
        val (start, end) = weekRange(today)
        val t = classesInRange(
            listOf(
                session(on(16), "", emptyList(), listOf(cls("Pilates", 50))),
                session(on(18), "", emptyList(), listOf(cls("Pilates", 50), cls("Run", 28))),
                session(on(10), "", emptyList(), listOf(cls("Yoga", 60))),
            ),
            start, end, zone,
        )
        assertEquals(3 to 128, t.count to t.minutes)
        assertEquals(listOf(Triple("Pilates", 2, 100), Triple("Run", 1, 28)), t.byName.map { Triple(it.name, it.count, it.minutes) })
    }
}
