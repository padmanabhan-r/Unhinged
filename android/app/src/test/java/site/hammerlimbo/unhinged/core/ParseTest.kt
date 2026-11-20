package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParseTest {
    @Test
    fun readsSetsRepsAndWeightForKnownLifts() {
        val s = readShorthand("bench 4x8 @60, ohp 3x10 @30")
        assertEquals(listOf("Bench press", "Overhead press"), s.map { it.name })
        assertEquals(Station("bench 4x8 @60", "Bench press", Line.PUSH, 4, 8, null, 60.0), s[0])
    }

    @Test
    fun fillsAMissingWeightFromLastTimeAndFlagsIt() {
        val s = readShorthand("laterals 3x15") { if (it == "Lateral raise") 8.0 else null }.single()
        assertEquals(8.0, s.kg)
        assertEquals(listOf(Guess.KG), s.guess)
        assertNull(readShorthand("laterals 3x15").single().kg)
    }

    @Test
    fun acceptsKgSuffixTimesSignAndDecimals() {
        val s = readShorthand("squat 5×5 82.5kg").single()
        assertEquals(Triple(5, 5, 82.5), Triple(s.sets, s.reps, s.kg))
        assertEquals(Line.LEGS, s.line)
    }

    @Test
    fun keepsAnUnknownLiftAndFlagsIt() {
        val s = readShorthand("zercher carry 3x20 @40").single()
        assertEquals("Zercher carry", s.name)
        assertEquals(listOf(Guess.LIFT), s.guess)
    }

    @Test
    fun ignoresFragmentsWithNoSetsAndRepsYet() {
        assertEquals(1, readShorthand("bench 4x8 @60, oh").size)
        assertTrue(readShorthand("").isEmpty())
    }

    @Test
    fun readsClassesWithHoursAndDistance() {
        fun classes(t: String) = readLine(t).filterIsInstance<Read.Class>().map { it.block }
        assertEquals(ClassBlock("pilates 50 min", "Pilates", 50, Line.CORE), classes("pilates 50 min").single())
        assertEquals(60, classes("yoga 1 hr").single().minutes)
        assertEquals(90, classes("yoga 1.5 hours").single().minutes)
        assertEquals("Run" to 28, classes("ran 5k in 28 min").single().let { it.name to it.minutes })
        assertEquals("Aerial hoop", classes("aerial hoop 60 min").single().name)
        assertTrue(readLine("rest 2 min").isEmpty())
        assertTrue(readLine("felt great today").isEmpty())
    }

    @Test
    fun keepsLiftsAndClassesInTheOrderWritten() {
        val names = readLine("spin class 45min then crunches 3x20, bench 4x8 @60").map {
            when (it) { is Read.Lift -> it.station.name; is Read.Class -> it.block.name }
        }
        assertEquals(listOf("Spin", "Crunches", "Bench press"), names)
    }

    @Test
    fun picksTheLineWithTheMostSetsOrTheLongestClass() {
        assertEquals(Line.PUSH, sessionLine(readShorthand("bench 4x8 @60, curls 2x10 @12")))
        assertEquals(Line.LEGS, sessionLine(readShorthand("squat 5x5 @80, plank 1x60")))
        val classes = readLine("yoga 30 min, ran 5k in 40 min").filterIsInstance<Read.Class>().map { it.block }
        assertEquals(Line.LEGS, sessionLine(emptyList(), classes))
    }
}
