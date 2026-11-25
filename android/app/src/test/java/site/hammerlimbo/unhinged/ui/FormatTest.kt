package site.hammerlimbo.unhinged.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The same cases as web/src/lib/format.test.ts. */
class FormatTest {
    @Test
    fun anAmountThatWasNotSaidSaysSoInsteadOfShowingANumber() {
        assertEquals("Amount not known", fmtWork(0, null, null))
        assertEquals("3 sets", fmtWork(3, null, null))
        assertEquals("1 set", fmtWork(1, null, null))
        assertEquals("4 × 8", fmtWork(4, 8, null))
        assertEquals("3 × 45s", fmtWork(3, null, 45))
        assertEquals("Time not known", fmtClassTime(0))
        assertEquals("45 min", fmtClassTime(45))
        assertEquals("2 h", fmtClassTime(120))
    }

    @Test
    fun leavesATotalOfNoMinutesAs0MinAsInTheWeek() {
        assertEquals("0 min", fmtMinutes(0))
    }
}
