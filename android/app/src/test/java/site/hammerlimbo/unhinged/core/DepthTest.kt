package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The same cases as web/src/lib/depth.test.ts. Thursday 26 Nov 2026; weeks start on Monday. */
class DepthTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 26)
    private var n = 0

    private fun logged(daysAgo: Int, words: String): Session {
        val read = readLine(words)
        val stations = read.filterIsInstance<Read.Lift>().map { it.station }
        val classes = read.filterIsInstance<Read.Class>().map { it.block }
        val at = today.minusDays(daysAgo.toLong()).atTime(18, 0).atZone(zone).toInstant().toString()
        return Session("s${n++}", at, words, sessionLine(stations, classes), stations, classes, ReadBy.RULES)
    }

    @Test
    fun usualIsNullUntilTwoCompleteWeeksBeforeThisOneHoldSomething() {
        assertNull(usual(emptyList(), today, zone))
        assertNull(usual(listOf(logged(1, "bench 4x8 @60")), today, zone))
        assertNull(usual(listOf(logged(8, "bench 4x8 @60"), logged(1, "bench 4x8 @60")), today, zone))
    }

    @Test
    fun usualAveragesTheCompleteWeeksBeforeThisOnePerLineAndPerPartOfTheBody() {
        val s = listOf(logged(16, "bench 4x8 @60, rows 4x10 @45"), logged(9, "bench 2x8 @60, ran 5k in 30 min"), logged(1, "squat 5x5 @80"))
        val u = usual(s, today, zone)!!
        assertEquals(2, u.weeks)
        assertEquals(5.0, u.line.getValue(Line.STRENGTH), 0.0) // (8 + 2) / 2
        assertEquals(15.0, u.line.getValue(Line.CARDIO), 0.0)
        assertEquals(3.0, u.groups.getValue(Group.PUSH), 0.0)
        assertEquals(2.0, u.groups.getValue(Group.PULL), 0.0)
        assertEquals(2 to 8, u.range.getValue(Line.STRENGTH))
    }

    @Test
    fun againstCountsMoreThanTenPerCentEitherWay() {
        assertEquals(Against.ABOVE, against(12.0, 10.0))
        assertEquals(Against.BELOW, against(8.0, 10.0))
        assertEquals(Against.ABOUT, against(10.5, 10.0))
        assertEquals(Against.ABOUT, against(0.0, 0.0))
        assertEquals(Against.ABOVE, against(3.0, 0.0))
    }

    @Test
    fun roundsMinutesToFivesAndSetsToWholeNumbers() {
        assertEquals(12, roundUsual(12.4, Line.STRENGTH))
        assertEquals(45, roundUsual(47.0, Line.CARDIO))
    }

    @Test
    fun weeksOnGivesEightWeeksOldestFirstThisWeekLast() {
        val w = weeksOn(listOf(logged(1, "bench 4x8 @60"), logged(9, "ran 5k in 30 min")), today, zone, Line.STRENGTH)
        assertEquals(8, w.size)
        assertEquals(4, w[7].value)
        assertEquals(30, weeksOn(listOf(logged(9, "ran 5k in 30 min")), today, zone, Line.CARDIO)[6].value)
    }

    private val lifts by lazy {
        listOf(logged(20, "bench 4x8 @55"), logged(13, "bench 4x8 @57.5"), logged(6, "bench 5x8 @57.5"), logged(1, "bench 5x5 @62.5, rows 4x10 @50"))
    }

    @Test
    fun estimatesAOneRepMaxOnlyFromSetsOfTenRepsOrFewer() {
        assertEquals(76.0, oneRepMax(60.0, 8)!!, 0.0)
        assertNull(oneRepMax(60.0, 12))
        assertNull(oneRepMax(null, 5))
    }

    @Test
    fun listsEveryTimeALiftWasLoggedWithTheChangeSinceTheTimeBefore() {
        val h = liftHistory(lifts, "Bench press")
        assertEquals(listOf(null, "+2.5 KG", "+1 SET", "+5 KG"), h.map { it.change })
        assertEquals(73.0, h[3].e1rm!!, 0.0)
    }

    @Test
    fun picksTheThreeBestSetsHeaviestFirst() {
        assertEquals(listOf(62.5, 57.5, 57.5), bestSets(liftHistory(lifts, "Bench press")).map { it.station.kg })
    }

    @Test
    fun listsLiftsOnTheLineMostRecentlyLoggedFirst() {
        val rows = liftsOn(lifts, today, zone)
        assertEquals(listOf("Barbell row", "Bench press"), rows.map { it.name })
        assertEquals(4, rows[1].times)
        assertEquals(62.5, rows[1].top.kg!!, 0.0)
    }

    @Test
    fun findsNewBestsAgainstEverythingBeforeNeverOnAFirstTime() {
        assertEquals(listOf("Bench press"), newBests(lifts[3], lifts))
        assertEquals(listOf("Bench press"), newBests(lifts[1], lifts))
        assertEquals(emptyList<String>(), newBests(lifts[0], lifts))
        assertEquals(emptyList<String>(), newBests(logged(0, "bench 3x5 @50"), lifts))
    }

    @Test
    fun bestsBySessionAgreesWithNewBestsForEverySession() {
        val sample = sampleSessions(LocalDate.of(2026, 11, 20), zone, java.time.LocalTime.NOON)
        val all = bestsBySession(sample)
        for (s in sample) assertEquals(s.words, newBests(s, sample).map { it.lowercase() }.toSet(), all.getValue(s.id))
        assertEquals(setOf("bench press", "overhead press"), all.getValue(sample.single { it.words.startsWith("bench 5x5 @62.5") }.id))
    }
}
