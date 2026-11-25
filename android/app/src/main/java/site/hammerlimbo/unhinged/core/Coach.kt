package site.hammerlimbo.unhinged.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// The coach: a conversation about the plan, in the cloud (Firebase AI Logic holds a conversation only there). Each
// answer is words, and, when the person asks for a change or agrees to one, the whole revised plan. Code checks that
// plan like an imported one and works out what changed, so the card the person applies says exactly what applying
// does. The coach sees the plan, the counts of the last four weeks, and only the limits the person shares: a part of
// the body and a side, made here in code from notes kept on the phone, never the words of a note.
// Kept in step with web/src/lib/coach.ts. The schema every answer follows is COACH_SCHEMA in ai/ReadingModel.kt.

/** Who said a turn. */
@Serializable
enum class Speaker {
    @SerialName("user") USER,
    @SerialName("coach") COACH,
}

/** A revised plan the coach proposed, with what changed, worked out in code: "Saturday Legs: Goblet squat → Leg press 3 × 15". */
@Serializable
data class Proposal(val plan: Plan, val changes: List<String>)

/** One turn of the conversation, as shown. */
@Serializable
data class CoachTurn(
    val role: Speaker,
    val text: String,
    /** A revised plan the coach proposed, applied or not. */
    val proposal: Proposal? = null,
    val applied: Boolean = false,
)

/** A limit the coach may know: a part of the body and a side, nothing more. */
data class Limit(val id: String, val text: String)

/** The coach's answer as shown: its words, and a proposal when it sent a plan that differs from the one in use. */
data class CoachReply(val text: String, val proposal: Proposal?)

/** Limits made from the notes kept on the phone: the part of the body and the side, never the words. */
fun limitsFrom(niggles: List<ActiveNiggle>): List<Limit> {
    val out = mutableListOf<Limit>()
    for (n in niggles) {
        val id = "${n.side ?: ""}|${n.area.lowercase()}"
        if (out.any { it.id == id }) continue
        out += Limit(id, ((if (n.side != null) "${n.side} " else "") + n.area).replaceFirstChar { it.uppercase() } + ": go easy")
    }
    return out
}

private val SUPERSET = Regex("^superset:\\s*")
private val SPACES = Regex("\\s+")

/** A lift or day name compared loosely: case, spacing and a "Superset:" in front do not make it a different lift. */
private fun key(s: String) = s.trim().lowercase().replace(SUPERSET, "").replace(SPACES, " ")

/** "3 × 15", "3 × 30s", "3 sets", "Amount not known": the same as fmtWork on the web and in ui/Theme.kt. */
private fun work(l: PlannedLift) = when {
    l.sets == 0 -> "Amount not known"
    l.seconds != null -> "${l.sets} × ${l.seconds}s"
    l.reps == null -> "${l.sets} ${if (l.sets == 1) "set" else "sets"}"
    else -> "${l.sets} × ${l.reps}"
}

/** What changed from one plan to the next, in plain words, day by day. */
fun planDiff(before: Plan?, after: Plan): List<String> {
    if (before == null) return listOf("A new plan, ${after.title}: ${after.days.size} ${if (after.days.size == 1) "day" else "days"}")
    val out = mutableListOf<String>()
    for (day in after.days) {
        val old = before.days.firstOrNull { key(it.name) == key(day.name) }
        if (old == null) {
            out += "${day.name}: a new day, ${day.lifts.size} ${if (day.lifts.size == 1) "lift" else "lifts"}"
            continue
        }
        val gone = old.lifts.filter { l -> day.lifts.none { key(it.name) == key(l.name) } }
        val added = day.lifts.filter { l -> old.lifts.none { key(it.name) == key(l.name) } }
        for (i in 0 until maxOf(gone.size, added.size)) {
            val g = gone.getOrNull(i)
            val a = added.getOrNull(i)
            out += when {
                g != null && a != null -> "${day.name}: ${g.name} → ${a.name} ${work(a)}"
                g != null -> "${day.name}: ${g.name} removed"
                else -> "${day.name}: ${a!!.name} ${work(a)} added"
            }
        }
        for (l in day.lifts) {
            val o = old.lifts.firstOrNull { key(it.name) == key(l.name) }
            if (o != null && (o.sets != l.sets || o.reps != l.reps || o.seconds != l.seconds)) out += "${day.name}: ${l.name} ${work(o)} → ${work(l)}"
        }
    }
    for (d in before.days) if (after.days.none { key(it.name) == key(d.name) }) out += "${d.name}: day removed"
    return out
}

/** The coach's answer as shown, or null when it has no words to show. A plan in it is checked like an imported one. */
fun toCoachReply(json: JsonElement?, current: Plan?, now: Instant, id: String): CoachReply? {
    val r = json as? JsonObject ?: return null
    val reply = (r["reply"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
    if (reply.isNullOrEmpty()) return null
    val plan = (r["plan"]?.takeIf { it !is JsonNull } as? JsonObject)?.let { toPlan(it, "coach", now, id) }
    val changes = plan?.let { planDiff(current, it) }.orEmpty()
    return CoachReply(reply, if (plan != null && changes.isNotEmpty()) Proposal(plan, changes) else null)
}

/** The words of a turn as the model is given them: a card it proposed is described by what it changed. */
fun toldAs(t: CoachTurn): String =
    if (t.proposal != null) "${t.text}\n(Proposed: ${t.proposal.changes.joinToString("; ")}${if (t.applied) "; applied" else ""})" else t.text

private fun ago(n: Int?) = if (n == null) "never" else "$n days ago"

/** The four weeks the coach is told about: counts only, as the planner gets them. */
private fun weeks(d: Digest): List<String> {
    val lines = Line.entries.filter { d.lines.getValue(it).since != null }
    return listOf(
        "Active ${d.activeDays} of the last 28 days; last session ${ago(d.daysSinceAny)}.",
        "Lines in use: " + lines.joinToString("; ") { "${it.name.lowercase()}: ${d.lines.getValue(it).days} days in 4 weeks, last ${ago(d.lines.getValue(it).since)}" }.ifEmpty { "none yet" },
        "Strength by part of the body: " + Group.entries.joinToString("; ") { "${it.name.lowercase()}: ${d.groups.getValue(it).sets7} sets this week, last ${ago(d.groups.getValue(it).since)}" },
        "Lifts done: " + d.lifts.take(20).joinToString("; ") { "${it.name} ${it.lastReps ?: ""} reps, ${it.since} days ago" }.ifEmpty { "none" },
        "Activities done: " + d.activities.joinToString("; ") { "${it.name} (${it.line.name.lowercase()}) ${it.times} times" }.ifEmpty { "none" },
    )
}

/** What the coach is, how it talks, and what it never does. The same words as COACH_INSTRUCTIONS on the web. */
const val COACH_INSTRUCTIONS =
    "You are the coach inside Unhinged, a workout tracker for people who train however the day allows: lifting, runs, sport and classes, with no fixed programme. " +
        "Talk like a knowledgeable training partner: short, plain and specific. Answer the question first, in two to four sentences, and give the reason. " +
        "When the person asks to change their plan, or says yes to a change you suggested, put the whole revised plan in \"plan\", copying every day and lift that the change is not about exactly as written, names included; otherwise \"plan\" is null. Never change the plan unasked. Sets and reps only, never weights. " +
        "You never diagnose, never name a medical condition and never give medical advice. If asked about pain, an injury or a condition, say that a physio or a doctor is the one to ask, and offer to plan around a limit instead."

private val DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

/** Everything the coach is told before the conversation: the instructions, the day, the plan, the weeks and the limits. */
fun coachContext(plan: Plan?, digest: Digest, limits: List<Limit>, today: LocalDate, instructions: String = COACH_INSTRUCTIONS): String = (
    listOf(
        instructions,
        "Today is ${today.format(DAY)}.",
        if (plan != null) "Their plan, \"${plan.title}\" (one line a day): ${planLines(plan).joinToString(" | ")}" else "No plan saved yet: offer to make one when it helps.",
    ) + weeks(digest) + listOf(
        if (limits.isNotEmpty()) "Limits they shared, to plan around without asking about them: ${limits.joinToString("; ") { it.text }}. A limit means: add no sets or load to lifts that work that part of the body; when asked for more, add it elsewhere or suggest a swap that spares it"
        else "No limits shared.",
    )
).joinToString("\n")

// The conversation and the ids of the limits shared, kept on this phone and nowhere else.

const val COACH_KEY = "coach.v1"
const val COACH_SHARED_KEY = "coach.shared.v1"

private val JSON = Json { ignoreUnknownKeys = true }
private val TURNS = ListSerializer(CoachTurn.serializer())
private val IDS = ListSerializer(String.serializer())

fun loadCoach(store: TextStore): List<CoachTurn> = runCatching { store.read(COACH_KEY)?.let { JSON.decodeFromString(TURNS, it) } }.getOrNull().orEmpty()

/** A write that fails only means the conversation is not kept. */
fun keepCoach(store: TextStore, turns: List<CoachTurn>) {
    runCatching { store.write(COACH_KEY, JSON.encodeToString(TURNS, turns)) }
}

fun loadShared(store: TextStore): List<String> = runCatching { store.read(COACH_SHARED_KEY)?.let { JSON.decodeFromString(IDS, it) } }.getOrNull().orEmpty()

fun keepShared(store: TextStore, ids: List<String>) {
    runCatching { store.write(COACH_SHARED_KEY, JSON.encodeToString(IDS, ids)) }
}
