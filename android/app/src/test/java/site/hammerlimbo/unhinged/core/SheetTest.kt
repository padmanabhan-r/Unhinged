package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetTest {
    private fun read(text: String, last: Map<String, Double> = emptyMap()) = readShorthand(text) { last[it] }.first()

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
    fun renamesToAKnownLiftAndMovesItToThatLine() {
        val s = applyEdit(read("zercher carry 3x20 @40"), Edit(name = "squats"))
        assertEquals("Squat", s.name)
        assertEquals(Line.LEGS, s.line)
        assertTrue(s.guess.isEmpty())
    }

    @Test
    fun keepsAnUnknownNameFlaggedUntilALineIsChosen() {
        assertEquals(listOf(Guess.LIFT), applyEdit(read("bench 4x8 @60"), Edit(name = "sled push")).guess)
        val picked = applyEdit(read("bench 4x8 @60"), Edit(name = "sled push", line = Line.LEGS))
        assertEquals(Line.LEGS, picked.line)
        assertTrue(picked.guess.isEmpty())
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
    fun asksAboutAGuessedWeightAMissingWeightAndAnUnknownLift() {
        assertEquals(Question.KG_GUESS, openQuestion(read("laterals 3x15", mapOf("Lateral raise" to 8.0)), null))
        assertEquals(Question.KG_MISSING, openQuestion(read("squat 5x5"), null))
        assertEquals(Question.LIFT, openQuestion(read("zercher carry 3x20 @40"), null))
        assertNull(openQuestion(read("pull ups 4x8"), null))
    }

    @Test
    fun isSettledOnceTheUserAnswers() {
        val s = read("squat 5x5")
        assertNull(openQuestion(applyEdit(s, Edit(kgChecked = true)), Edit(kgChecked = true)))
        assertNull(openQuestion(applyEdit(s, Edit(kgSet = true, kg = 80.0)), Edit(kgSet = true, kg = 80.0)))
        val lift = read("zercher carry 3x20 @40")
        assertNull(openQuestion(applyEdit(lift, Edit(line = Line.CORE)), Edit(line = Line.CORE)))
    }

    @Test
    fun tellsAChangeFromAConfirmation() {
        assertFalse(changedByHand(Edit(kgChecked = true)))
        assertTrue(changedByHand(Edit(sets = 5)))
        assertTrue(changedByHand(Edit(kgSet = true, kg = null)))
        assertFalse(changedByHand(null))
    }

    @Test
    fun editsAClass() {
        val block = ClassBlock("pilates 50 min", "Pilates", 50, Line.CORE)
        assertEquals(block.copy(minutes = 60), applyClassEdit(block, ClassEdit(minutes = 60)))
        assertEquals(Line.LEGS, applyClassEdit(block, ClassEdit(name = "spin")).line)
        assertEquals(Line.PUSH, applyClassEdit(block, ClassEdit(name = "spin", line = Line.PUSH)).line)
        assertTrue(classChangedByHand(ClassEdit(minutes = 60)))
        assertFalse(classChangedByHand(null))
    }
}
