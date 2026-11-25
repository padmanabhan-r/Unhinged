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
        assertEquals(Station("bench 4x8 @60", "Bench press", Group.PUSH, 4, 8, null, 60.0), s[0])
    }

    @Test
    fun fillsAMissingWeightFromLastTimeAndFlagsIt() {
        val s = readShorthand("laterals 3x15", { if (it == "Lateral raise") 8.0 else null }).single()
        assertEquals(8.0, s.kg)
        assertEquals(listOf(Guess.KG), s.guess)
        assertNull(readShorthand("laterals 3x15").single().kg)
    }

    @Test
    fun acceptsKgSuffixTimesSignAndDecimals() {
        val s = readShorthand("squat 5×5 82.5kg").single()
        assertEquals(Triple(5, 5, 82.5), Triple(s.sets, s.reps, s.kg))
        assertEquals(Group.LEGS, s.group)
    }

    @Test
    fun keepsALiftItDoesNotKnowUnderTheNameTyped() {
        val s = readShorthand("zercher carry 3x20 @40").single()
        assertEquals("Zercher carry", s.name)
        assertNull(s.group)
        assertTrue(s.guess.isEmpty())
    }

    @Test
    fun ignoresFragmentsWithNoSetsAndRepsYet() {
        assertEquals(1, readShorthand("bench 4x8 @60, oh").size)
        assertTrue(readShorthand("").isEmpty())
    }

    @Test
    fun readsClassesWithHoursAndDistance() {
        fun classes(t: String) = readLine(t).filterIsInstance<Read.Class>().map { it.block }
        assertEquals(ClassBlock("pilates 50 min", "Pilates", 50, Line.MOBILITY), classes("pilates 50 min").single())
        assertEquals(60, classes("yoga 1 hr").single().minutes)
        assertEquals(90, classes("yoga 1.5 hours").single().minutes)
        assertEquals("Run" to 28, classes("ran 5k in 28 min").single().let { it.name to it.minutes })
        assertEquals(ClassBlock("aerial hoop 60 min", "Aerial hoop", 60, Line.CARDIO, unsure = true), classes("aerial hoop 60 min").single())
        assertEquals(Line.CARDIO, classes("ran 5k in 28 min").single().line)
        assertTrue(readLine("rest 2 min").isEmpty())
        assertTrue(readLine("felt great today").isEmpty())
    }

    @Test
    fun keepsLiftsAndClassesInTheOrderWritten() {
        val names = readLine("spin class 45min then crunches 3x20, bench 4x8 @60").map {
            when (it) { is Read.Lift -> it.station.name; is Read.Class -> it.block.name; is Read.Other -> it.item.name }
        }
        assertEquals(listOf("Spin", "Crunches", "Bench press"), names)
    }

    @Test
    fun readsSportAndLiftingLoggedAsTime() {
        fun classes(t: String) = readLine(t).filterIsInstance<Read.Class>().map { it.block }
        assertEquals(Triple("Badminton", 60, Line.SPORT), classes("badminton 1 hr").single().let { Triple(it.name, it.minutes, it.line) })
        assertEquals(Triple("Football", 90, Line.SPORT), classes("played football for 90 min").single().let { Triple(it.name, it.minutes, it.line) })
        assertEquals(Triple("Weights", 60, Line.STRENGTH), classes("gym 1 hr").single().let { Triple(it.name, it.minutes, it.line) })
    }

    @Test
    fun remembersTheLineTheUserChoseForAnUnknownActivity() {
        val block = (readLine("aerial hoop 60 min", learned = mapOf("aerial hoop" to Line.MOBILITY)).single() as Read.Class).block
        assertEquals(ClassBlock("aerial hoop 60 min", "Aerial hoop", 60, Line.MOBILITY), block)
    }

    @Test
    fun picksTheLineASessionRidesOn() {
        fun lifts(t: String) = readLine(t).filterIsInstance<Read.Lift>().map { it.station }
        fun blocks(t: String) = readLine(t).filterIsInstance<Read.Class>().map { it.block }
        assertEquals(Line.STRENGTH, sessionLine(lifts("bench 4x8 @60, squat 5x5 @80"), blocks("ran 15 min")))
        assertEquals(Line.SPORT, sessionLine(lifts("curls 3x12 @12"), blocks("football 90 min")))
        assertEquals(Line.CARDIO, sessionLine(emptyList(), blocks("yoga 30 min, ran 5k in 40 min")))
        assertEquals(Line.SPORT, sessionLine(emptyList(), blocks("badminton 1 hr")))
    }
}

/** Timed holds: the same cases as the end of web/src/lib/parse.test.ts. */
class HoldsTest {
    @Test
    fun readsSetsOfSecondsOrMinutesAsAHoldNotReps() {
        for ((words, seconds) in listOf("plank 3x60s" to 60, "plank 3 x 45 sec" to 45, "plank 3x1 min" to 60, "side plank 2x30 seconds" to 30)) {
            val r = readLine(words)
            assertEquals(words, 1, r.size)
            val st = (r.single() as Read.Lift).station
            assertEquals(words, if (words.startsWith("side")) 2 else 3, st.sets)
            assertNull(words, st.reps)
            assertEquals(words, seconds, st.seconds)
            assertTrue(words, !Regex("sec|min", RegexOption.IGNORE_CASE).containsMatchIn(st.name))
        }
    }

    @Test
    fun stillReadsPlainSetsAndReps() {
        val st = (readLine("plank 3x60").single() as Read.Lift).station
        assertEquals(60, st.reps)
        assertNull(st.seconds)
    }

    @Test
    fun aHoldOfOverHalfAnHourIsNotASet() {
        assertTrue(readLine("plank 3x40 min").none { it is Read.Lift })
    }

    @Test
    fun twoHoldsOfDifferentLengthsStayApart() {
        val r = readLine("plank 3x30s, plank 2x60s").map { (it as Read.Lift).station }
        assertEquals(listOf(30 to 3, 60 to 2), r.map { it.seconds to it.sets })
    }
}

/** The line each thing is drawn on: the same case as the web's. */
class LinesTest {
    @org.junit.Test fun `a lift is on Strength and an activity on its own line, whatever else is in the session`() {
        val r = readLine("bench 4x8 @60, badminton 1 hr, pilates 50 min", { null })
        val stations = r.filterIsInstance<Read.Lift>().map { it.station }
        val classes = r.filterIsInstance<Read.Class>().map { it.block }
        org.junit.Assert.assertEquals(listOf(Line.STRENGTH, Line.SPORT, Line.MOBILITY), linesOf(stations, classes))
        // The session as a whole is filed under one line; that never recolours a station.
        org.junit.Assert.assertEquals(Line.SPORT, sessionLine(stations, classes))
        org.junit.Assert.assertEquals(listOf(Line.SPORT, Line.MOBILITY), linesOf(emptyList(), classes))
        org.junit.Assert.assertEquals(listOf(Line.STRENGTH), linesOf(stations))
    }

    // Seen in a fresh-browser test: the words around an activity made it "new to the app" ("On bike", "Easy jog").
    @Test
    fun readsAnActivityWithWordsAroundIt() {
        fun classes(t: String) = readLine(t).filterIsInstance<Read.Class>().map { it.block }
        assertEquals(listOf("Cycling" to 20), classes("20 min on the bike").map { it.name to it.minutes })
        assertEquals(listOf("Run" to 25), classes("then an easy 25 minute jog").map { it.name to it.minutes })
        assertEquals(listOf("Yoga" to 45), classes("45 mins of vinyasa flow").map { it.name to it.minutes })
        assertEquals(Line.MOBILITY, classes("45 mins of vinyasa flow").single().line)
    }
}
