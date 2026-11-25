package site.hammerlimbo.unhinged.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.JsonElement
import site.hammerlimbo.unhinged.core.CloudProblem
import site.hammerlimbo.unhinged.core.CoachTurn
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.Speaker
import site.hammerlimbo.unhinged.core.TextStore
import site.hammerlimbo.unhinged.core.cloudProblemOf
import site.hammerlimbo.unhinged.core.keepCoach
import site.hammerlimbo.unhinged.core.keepShared
import site.hammerlimbo.unhinged.core.loadCoach
import site.hammerlimbo.unhinged.core.loadShared
import site.hammerlimbo.unhinged.core.toCoachReply
import site.hammerlimbo.unhinged.core.toldAs
import java.time.Instant
import java.util.UUID

/**
 * The conversation with the coach, held with the rest of the app's state so it survives rotation, and kept on this
 * phone so it survives a restart: what was said, and which limits the person shares. What is said goes to the
 * cloud; notes about the body never do, only the limits shared, which name a part of the body and nothing else.
 * Worded as web/src/screens/Coach.tsx.
 */
class CoachState(private val store: TextStore) {
    var turns by mutableStateOf(loadCoach(store))
        private set

    /** The ids of the limits the person shares with the coach. */
    var shared by mutableStateOf(loadShared(store))
        private set

    /** What is being typed in "Ask your coach". */
    var words by mutableStateOf("")
    var thinking by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    // Counts each "Start over", so an answer to a conversation that was cleared while the coach thought is dropped.
    private var conversation = 0

    private fun keep(next: List<CoachTurn>) {
        turns = next
        keepCoach(store, next)
    }

    fun startOver() {
        conversation++
        keep(emptyList())
    }

    /** Shares a limit with the coach, or stops sharing it. */
    fun share(id: String) {
        shared = if (id in shared) shared - id else shared + id
        keepShared(store, shared)
    }

    /** Uses the plan the coach proposed in turn [index], and marks the card applied. */
    fun apply(index: Int, use: (Plan) -> Unit) {
        val proposal = turns.getOrNull(index)?.proposal ?: return
        use(proposal.plan)
        keep(turns.mapIndexed { i, t -> if (i == index) t.copy(applied = true) else t })
    }

    /**
     * Asks the coach. [context] is made when the question is sent: the instructions, the day, [plan], the counts and
     * the limits shared. [ask] is the model; its answer is checked here, and a plan in it compared with [plan].
     */
    suspend fun send(
        text: String,
        online: Boolean,
        plan: Plan?,
        context: () -> String,
        ask: suspend (turns: List<CoachTurn>, context: String) -> JsonElement?,
        now: () -> Instant = Instant::now,
        newId: () -> String = { UUID.randomUUID().toString() },
    ) {
        val said = text.trim()
        if (said.isEmpty() || thinking) return
        if (!online) {
            problem = "The coach needs a connection. Your log and plan still work offline."
            return
        }
        val asked = turns + CoachTurn(Speaker.USER, said)
        keep(asked)
        words = ""
        problem = null
        thinking = true
        val asking = conversation
        try {
            // The model is given the words of each turn; a card it proposed is described by what it changed.
            val json = ask(asked.map { it.copy(text = toldAs(it)) }, context())
            val reply = toCoachReply(json, plan, now(), newId())
            // Added to the turns as they are now, so a card applied while the coach was thinking stays applied.
            if (asking == conversation) {
                keep(turns + (if (reply != null) CoachTurn(Speaker.COACH, reply.text, reply.proposal) else CoachTurn(Speaker.COACH, "That did not come back in a usable shape. Ask again in a moment.")))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (asking == conversation) problem = when (cloudProblemOf(e)) {
                CloudProblem.QUOTA -> "The free cloud allowance is used up for now. It resets daily."
                CloudProblem.APP_CHECK -> "The cloud turned this request down just now. Try again later."
                else -> "Could not reach the coach just now. Try again in a moment."
            }
        } finally {
            thinking = false
        }
    }
}
