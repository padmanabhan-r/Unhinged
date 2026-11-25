package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetTest {
    private fun read(text: String, last: Map<String, Double> = emptyMap()) = readShorthand(text, { last[it] }).first()

    @Test
    fun aLiftWhoseAmountWasNotSaidIsNotAskedAboutAWeight() {
        assertNull(openQuestion(Station("kb swings", "Kettlebell swing", Group.LEGS, 0, null, null, null), null))
    }

    @Test
    fun returnsTheReadingUntouchedWhenNothingChanged() {
        val s = read("bench 4x8 @60")
        assertSame(s, applyEdit(s, null))
    }

    @Test
    fun changesSetsRepsAndWeight() {
        val s = applyEdit(read("bench 4x8 @60"), Edit(sets = 5, workSet = true, reps = 6, kgSet = true, kg = 62.5))
        assertEquals(Triple(5, 6, 62.5), Triple(s.sets, s.reps, s.kg))
    }

    @Test
    fun renamesToAKnownLiftAndTakesOnItsPartOfTheBody() {
        val s = applyEdit(read("zercher carry 3x20 @40"), Edit(name = "squats"))
        assertEquals("Squat", s.name)
        assertEquals(Group.LEGS, s.group)
    }

    @Test
    fun keepsALiftItDoesNotKnowUnderTheNameTyped() {
        val s = applyEdit(read("bench 4x8 @60"), Edit(name = "sled push"))
        assertEquals("Sled push", s.name)
        assertNull(s.group)
        assertTrue(s.guess.isEmpty())
    }

    @Test
    fun clearsAGuessedWeightWhenConfirmedOrReplaced() {
        val s = read("laterals 3x15", mapOf("Lateral raise" to 8.0))
        assertEquals(listOf(Guess.KG), s.guess)
        assertTrue(applyEdit(s, Edit(kgChecked = true)).guess.isEmpty())
        assertEquals(10.0, applyEdit(s, Edit(kgSet = true, kg = 10.0)).kg)
    }

    @Test
    fun turnsAStationIntoATimedHoldAndBack() {
        val hold = applyEdit(read("plank 3x45"), Edit(workSet = true, seconds = 45))
        assertNull(hold.reps)
        assertEquals(45, hold.seconds)
        val back = applyEdit(read("plank 3x45"), Edit(workSet = true, reps = 12))
        assertEquals(12, back.reps)
        assertNull(back.seconds)
    }

    @Test
    fun asksAboutAGuessedWeightAndAMissingWeightAndNothingElse() {
        assertEquals(Question.KG_GUESS, openQuestion(read("laterals 3x15", mapOf("Lateral raise" to 8.0)), null))
        assertEquals(Question.KG_MISSING, openQuestion(read("squat 5x5"), null))
        assertNull(openQuestion(read("zercher carry 3x20 @40"), null))
        assertNull(openQuestion(read("pull ups 4x8"), null))
    }

    @Test
    fun isSettledOnceTheUserAnswers() {
        val s = read("squat 5x5")
        assertNull(openQuestion(applyEdit(s, Edit(kgChecked = true)), Edit(kgChecked = true)))
        assertNull(openQuestion(applyEdit(s, Edit(kgSet = true, kg = 80.0)), Edit(kgSet = true, kg = 80.0)))
    }

    @Test
    fun tellsAChangeFromAConfirmation() {
        assertFalse(changedByHand(Edit(kgChecked = true)))
        assertTrue(changedByHand(Edit(sets = 5)))
        assertTrue(changedByHand(Edit(kgSet = true, kg = null)))
        assertFalse(changedByHand(null))
    }

    @Test
    fun editsAnActivity() {
        val block = ClassBlock("pilates 50 min", "Pilates", 50, Line.MOBILITY)
        assertEquals(block.copy(minutes = 60), applyClassEdit(block, ClassEdit(minutes = 60)))
        assertEquals(Line.SPORT, applyClassEdit(block, ClassEdit(name = "badminton")).line)
        assertEquals(Line.CARDIO, applyClassEdit(block, ClassEdit(name = "badminton", line = Line.CARDIO)).line)
        assertTrue(classChangedByHand(ClassEdit(minutes = 60)))
        assertFalse(classChangedByHand(null))
    }

    @Test
    fun isUnsureOfANameItDoesNotKnowUntilALineIsPickedOrWasPickedBefore() {
        val block = ClassBlock("pilates 50 min", "Pilates", 50, Line.MOBILITY)
        assertEquals(block.copy(name = "Aerial hoop", line = Line.CARDIO, unsure = true), applyClassEdit(block, ClassEdit(name = "aerial hoop")))
        assertEquals(block.copy(name = "Aerial hoop", line = Line.MOBILITY), applyClassEdit(block, ClassEdit(name = "aerial hoop", line = Line.MOBILITY)))
        assertEquals(block.copy(name = "Aerial hoop", line = Line.SPORT), applyClassEdit(block, ClassEdit(name = "aerial hoop"), mapOf("aerial hoop" to Line.SPORT)))
    }
}
