package site.hammerlimbo.unhinged.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import site.hammerlimbo.unhinged.core.Read
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.readLine
import site.hammerlimbo.unhinged.core.sessionLine

/** The same cases as web/src/lib/saved.test.ts. */
class SavedSummaryTest {
    private fun session(words: String): Session {
        val read = readLine(words)
        val st = read.filterIsInstance<Read.Lift>().map { it.station }
        val cl = read.filterIsInstance<Read.Class>().map { it.block }
        return Session("x", "", words, sessionLine(st, cl), st, cl)
    }

    // Seen in a fresh-browser test: "Saved. 1 lift and 1 activity on the Cardio line." put the lift on Cardio too.
    @Test
    fun namesTheOneLineWhenEverythingIsOnIt() {
        assertEquals("2 lifts on the Strength line", savedSummary(session("bench 4x8 @60, ohp 3x10 @30")))
        assertEquals("1 activity on the Mobility line", savedSummary(session("pilates 50 min")))
    }

    @Test
    fun namesEachLineWhenASessionSpansSeveral() {
        assertEquals("1 lift on Strength and 1 activity on Cardio", savedSummary(session("bench 4x8 @60, 25 min run")))
        assertEquals("1 lift on Strength, 1 activity on Cardio and 1 activity on Sport", savedSummary(session("squat 5x5 @80, badminton 1 hr, 20 min run")))
    }
}
