package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BudgetTest {
    @Test
    fun countsDownThroughTheDayAndStartsAgainTheNext() {
        val b = CloudBudget(MemoryTextStore())
        val day = LocalDate.of(2026, 11, 21)
        assertEquals(CLOUD_CALLS_PER_DAY, b.callsLeft(day))
        repeat(CLOUD_CALLS_PER_DAY + 3) { b.spend(day) }
        assertEquals(0, b.callsLeft(day))
        assertEquals(CLOUD_CALLS_PER_DAY, b.callsLeft(day.plusDays(1)))
    }

    @Test
    fun reusesAReadingForTheSameLineHoweverItIsSpaced() {
        val b = CloudBudget(MemoryTextStore())
        b.remember("Three by ten  overhead press", JsonPrimitive(1), onDevice = false)
        assertEquals(JsonPrimitive(1), b.cached("three by ten overhead press ")?.json)
        assertNull(b.cached("three by ten bench"))
    }

    @Test
    fun keepsOnlyTheNewestReadings() {
        val b = CloudBudget(MemoryTextStore())
        for (i in 0..CACHE_SIZE) b.remember("line $i", JsonPrimitive(i), onDevice = true)
        assertNull(b.cached("line 0"))
        assertEquals(JsonPrimitive(CACHE_SIZE), b.cached("line $CACHE_SIZE")?.json)
    }

    @Test
    fun aSpentShareReadsAsAQuotaProblem() {
        assertTrue(cloudProblemOf(DailyShareUsed()) == CloudProblem.QUOTA)
    }
}
