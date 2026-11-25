package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as web/src/lib/lifts.test.ts. */
class LiftsTest {
    @Test
    fun knowsGluteBridgesAndBirdDogsSoTheyAreNotRenamedToSomethingNear() {
        assertEquals("Glute bridge" to Group.LEGS, findLift("glute bridges").info.let { it.name to it.group })
        assertEquals("Bird dog" to Group.CORE, findLift("bird dog").info.let { it.name to it.group })
        assertEquals("Bird dog", findLift("birddog").info.name)
        assertEquals(Muscle.GLUTES, findLift("glute bridge").info.muscle)
        assertTrue(isBodyweight("Glute bridge"))
        assertTrue(isBodyweight("Bird dog"))
        assertTrue("Glute bridge" in LIFT_NAMES && "Bird dog" in LIFT_NAMES)
    }
}
