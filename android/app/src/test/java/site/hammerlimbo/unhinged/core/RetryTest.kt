package site.hammerlimbo.unhinged.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The same cases as web/src/lib/retry.test.ts. */
class RetryTest {
    // The cloud model sometimes refuses a request because it is busy, and the same request works seconds later.
    private val busy = Exception("[500] INTERNAL This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later.")

    @Test fun `a busy cloud is told apart from a refusal that waiting a moment will not fix`() {
        assertTrue(isBusy(busy))
        assertTrue(isBusy(Exception("[503] UNAVAILABLE The model is overloaded.")))
        assertFalse(isBusy(Exception("[429] RESOURCE_EXHAUSTED You exceeded your current quota. Please try again later.")))
        assertFalse(isBusy(Exception("[401] Firebase App Check token is invalid.")))
        assertFalse(isBusy(java.io.IOException("network: the cloud took too long")))
        assertFalse(isBusy(DailyShareUsed()))
    }

    @Test fun `a busy cloud is asked once more after a pause, and the second answer is used`() = runBlocking {
        var calls = 0
        val answer = onceMoreIfBusy(waitMs = 0) {
            calls++
            if (calls == 1) throw busy
            "plan"
        }
        assertEquals("plan", answer)
        assertEquals(2, calls)
    }

    @Test fun `a busy cloud is asked only once more, and any other failure is not repeated`() = runBlocking {
        var calls = 0
        try {
            onceMoreIfBusy(waitMs = 0) { calls++; throw busy }
            fail("expected the second refusal")
        } catch (e: Exception) {
            assertSame(busy, e)
        }
        assertEquals(2, calls)
        calls = 0
        val quota = Exception("[429] quota")
        try {
            onceMoreIfBusy(waitMs = 0) { calls++; throw quota }
            fail("expected the refusal")
        } catch (e: Exception) {
            assertSame(quota, e)
        }
        assertEquals(1, calls)
    }
}
