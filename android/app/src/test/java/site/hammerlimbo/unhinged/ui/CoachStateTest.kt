package site.hammerlimbo.unhinged.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.hammerlimbo.unhinged.core.CoachTurn
import site.hammerlimbo.unhinged.core.DailyShareUsed
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.PlanDay
import site.hammerlimbo.unhinged.core.PlannedLift
import site.hammerlimbo.unhinged.core.Speaker
import site.hammerlimbo.unhinged.core.loadCoach
import site.hammerlimbo.unhinged.core.loadShared
import java.time.Instant

/** The coach's conversation as the screen drives it, with the model stood in for. No live model is called. */
class CoachStateTest {
    private val now = Instant.parse("2026-11-25T03:30:00Z")
    private val legs = Plan("p1", "2026-11-20T00:00:00Z", "PPL", "pdf", listOf(PlanDay("Saturday Legs", listOf(PlannedLift("Leg press", null, 3, 15)))))
    private val harder = Json.parseToJsonElement(
        """{"reply":"Four sets of twelve.","plan":{"title":"PPL","days":[{"name":"Saturday Legs","lifts":[{"name":"Leg press","sets":4,"reps":12,"seconds":null}]}]}}""",
    )

    private suspend fun CoachState.ask(text: String, answer: suspend (List<CoachTurn>, String) -> JsonElement?, online: Boolean = true) =
        send(text, online, legs, context = { "the context" }, ask = answer, now = { now }, newId = { "p2" })

    @Test
    fun anAnswerWithAChangedPlanBecomesACardAndTheConversationIsKept() = runTest {
        val store = MemoryTextStore()
        val coach = CoachState(store).apply { words = "I want my legs day to be harder" }
        var told: Pair<List<CoachTurn>, String>? = null
        coach.ask(coach.words, { turns, context -> told = turns to context; harder })
        val (sent, context) = told!!
        assertEquals(listOf("I want my legs day to be harder"), sent.map { it.text })
        assertEquals("the context", context)
        assertEquals(listOf(Speaker.USER, Speaker.COACH), coach.turns.map { it.role })
        assertEquals("Four sets of twelve.", coach.turns[1].text)
        assertEquals(listOf("Saturday Legs: Leg press 3 × 15 → 4 × 12"), coach.turns[1].proposal?.changes)
        assertEquals("", coach.words)
        assertFalse(coach.thinking)
        assertNull(coach.problem)
        assertEquals(coach.turns, loadCoach(store))
    }

    @Test
    fun applyingUsesThePlanAndTheModelIsToldItWasApplied() = runTest {
        val coach = CoachState(MemoryTextStore())
        coach.ask("Harder legs", { _, _ -> harder })
        var used: Plan? = null
        coach.apply(1) { used = it }
        assertEquals("p2", used?.id)
        assertTrue(coach.turns[1].applied)
        var told: List<CoachTurn> = emptyList()
        coach.ask("Thanks", { turns, _ -> told = turns; Json.parseToJsonElement("""{"reply":"Enjoy it.","plan":null}""") })
        assertEquals("Four sets of twelve.\n(Proposed: Saturday Legs: Leg press 3 × 15 → 4 × 12; applied)", told[1].text)
        assertEquals(listOf("Harder legs", "Four sets of twelve.", "Thanks", "Enjoy it."), coach.turns.map { it.text })
    }

    @Test
    fun offlineNothingIsSentAndTheWordsStay() = runTest {
        val coach = CoachState(MemoryTextStore()).apply { words = "Should I rest today?" }
        var asked = false
        coach.ask(coach.words, { _, _ -> asked = true; harder }, online = false)
        assertFalse(asked)
        assertEquals(emptyList<CoachTurn>(), coach.turns)
        assertEquals("Should I rest today?", coach.words)
        assertEquals("The coach needs a connection. Your log and plan still work offline.", coach.problem)
    }

    @Test
    fun eachFailureIsSaidAsOnTheWebAndTheQuestionStays() = runTest {
        val cases = listOf(
            DailyShareUsed() to "The free cloud allowance is used up for now. It resets daily.",
            Exception("App Check token is invalid (401)") to "The cloud turned this request down just now. Try again later.",
            java.io.IOException("network: the cloud took too long") to "Could not reach the coach just now. Try again in a moment.",
        )
        for ((error, said) in cases) {
            val coach = CoachState(MemoryTextStore())
            coach.ask("Why these exercises on these days?", { _, _ -> throw error })
            assertEquals(said, coach.problem)
            assertEquals(listOf("Why these exercises on these days?"), coach.turns.map { it.text })
            assertFalse(coach.thinking)
        }
        val coach = CoachState(MemoryTextStore())
        coach.ask("Hello", { _, _ -> Json.parseToJsonElement("""{"plan":null}""") })
        assertEquals("That did not come back in a usable shape. Ask again in a moment.", coach.turns[1].text)
    }

    @Test
    fun nothingIsSentForBlankWordsOrWhileThinking() = runTest {
        val coach = CoachState(MemoryTextStore())
        var asks = 0
        coach.ask("   ", { _, _ -> asks++; harder })
        assertEquals(0, asks)
        val answer = CompletableDeferred<JsonElement?>()
        val first = launch { coach.ask("One", { _, _ -> asks++; answer.await() }) }
        testScheduler.runCurrent()
        assertTrue(coach.thinking)
        coach.ask("Two", { _, _ -> asks++; harder })
        answer.complete(harder)
        first.join()
        assertEquals(1, asks)
        assertEquals(listOf("One", "Four sets of twelve."), coach.turns.map { it.text })
    }

    // The web keeps the turns as they were when the question was sent, so a card applied while the coach is thinking
    // shows "Apply to my plan" again when the answer lands, and "Start over" while thinking is undone. Not here.
    @Test
    fun aCardAppliedWhileTheCoachIsThinkingStaysApplied() = runTest {
        val coach = CoachState(MemoryTextStore())
        coach.ask("Harder legs", { _, _ -> harder })
        val answer = CompletableDeferred<JsonElement?>()
        val asking = launch { coach.ask("And my core?", { _, _ -> answer.await() }) }
        testScheduler.runCurrent()
        coach.apply(1) {}
        answer.complete(Json.parseToJsonElement("""{"reply":"Add planks.","plan":null}"""))
        asking.join()
        assertTrue(coach.turns[1].applied)
        assertEquals(4, coach.turns.size)
    }

    @Test
    fun startingOverWhileTheCoachIsThinkingDropsTheAnswer() = runTest {
        val store = MemoryTextStore()
        val coach = CoachState(store)
        val answer = CompletableDeferred<JsonElement?>()
        val asking = launch { coach.ask("Harder legs", { _, _ -> answer.await() }) }
        testScheduler.runCurrent()
        coach.startOver()
        answer.complete(harder)
        asking.join()
        assertEquals(emptyList<CoachTurn>(), coach.turns)
        assertEquals(emptyList<CoachTurn>(), loadCoach(store))
        assertFalse(coach.thinking)
    }

    @Test
    fun aLimitIsSharedAndUnsharedAndRemembered() {
        val store = MemoryTextStore()
        val coach = CoachState(store)
        coach.share("left|knee")
        assertEquals(listOf("left|knee"), coach.shared)
        assertEquals(listOf("left|knee"), CoachState(store).shared)
        coach.share("left|knee")
        assertEquals(emptyList<String>(), loadShared(store))
    }
}
