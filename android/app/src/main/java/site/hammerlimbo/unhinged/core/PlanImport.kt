package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant

// Plan import: a photo or a PDF of a training plan, read by the cloud model through Firebase AI Logic (the
// on-device model cannot take a PDF through it, and a page of small type needs the larger model). What it
// reads is checked here, shown to the person, and only stored once they say so. The picture or file itself is
// not kept. Kept in step with web/src/lib/planImport.ts.

/** The longest side a photo is shrunk to before it is sent. Enough to read a printed plan. */
const val MAX_SIDE = 1600

/** The largest PDF that is sent. */
const val MAX_PDF_BYTES = 4 * 1024 * 1024

private val SPACE = Regex("\\s+")
private fun JsonObject.words(key: String, max: Int): String =
    (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.replace(SPACE, " ")?.trim()?.take(max).orEmpty()
private val NUMBER_OR_RANGE = Regex("""^\s*(\d+)(?:\s*(?:-|–|—|to)\s*(\d+))?""", RegexOption.IGNORE_CASE)

/**
 * A whole number in a range. The model sometimes writes one as text ("15"), and a plan's range as text ("6–10",
 * "8 to 12"); a range counts as its top, which is what the model picks when made to give a single number.
 */
private fun JsonObject.whole(key: String, lo: Int, hi: Int): Int? {
    val p = (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonPrimitive }.getOrNull() } ?: return null
    val n = if (p.isString) NUMBER_OR_RANGE.find(p.content)?.let { m -> (m.groups[2] ?: m.groups[1])?.value?.toIntOrNull() } else p.intOrNull
    return n?.takeIf { it in lo..hi }
}

/**
 * Turns the model's answer into a plan, or null when there is no plan in it. Lift names are matched to the
 * app's own where they are known; sets and reps must be sensible; a day with nothing readable in it is dropped.
 * No weights are taken from the page: the app fills those from the person's own history when a day is used.
 */
fun toPlan(json: JsonElement?, from: String, now: Instant, id: String): Plan? {
    val p = json as? JsonObject ?: return null
    val days = mutableListOf<PlanDay>()
    for (raw in (p["days"] as? JsonArray).orEmpty().take(14)) {
        val d = raw as? JsonObject ?: continue
        val lifts = mutableListOf<PlannedLift>()
        for (rawLift in (d["lifts"] as? JsonArray).orEmpty().take(12)) {
            val l = rawLift as? JsonObject ?: continue
            val said = l.words("name", 64)
            val sets = l.whole("sets", 1, 10)
            val seconds = l.whole("seconds", 5, 600)
            val reps = if (seconds == null) l.whole("reps", 1, 50) else null
            if (said.isEmpty() || sets == null || (reps == null && seconds == null)) continue
            val found = findLift(said)
            val name = if (found.known) found.info.name else said
            if (lifts.any { it.name == name }) continue
            lifts += PlannedLift(name, if (found.known) found.info.group else null, sets, reps, seconds, null)
        }
        if (lifts.isNotEmpty()) days += PlanDay(d.words("name", 64).ifEmpty { "Day ${days.size + 1}" }, lifts)
    }
    if (days.isEmpty()) return null
    return Plan(id = id, at = now.toString(), title = p.words("title", 80).ifEmpty { "Imported plan" }, from = from, days = days)
}

/** The plan as one line per day, for the planner and for a report: "Push: Bench press 4x8, Dips 3x10". */
fun planLines(plan: Plan): List<String> =
    plan.days.map { d -> "${d.name}: " + d.lifts.joinToString(", ") { "${it.name} ${it.sets}x${it.seconds?.let { s -> "${s}s" } ?: it.reps}" } }

/**
 * Which day of the plan a session follows: the day sharing the most lifts with it, by the app's own lift names, or
 * -1 when none does. Used to open that day when the plan is shown.
 */
fun nextPlanDay(plan: Plan, lifts: List<PlannedLift>): Int {
    fun key(name: String) = findLift(name).info.name.lowercase()
    val want = lifts.mapTo(HashSet()) { key(it.name) }
    var best = -1
    var most = 0
    plan.days.forEachIndexed { i, d ->
        val shared = d.lifts.count { key(it.name) in want }
        if (shared > most) {
            most = shared
            best = i
        }
    }
    return best
}

/**
 * The plan day to do next: the one after the day the last training session followed, in the plan's order and round
 * to the first again; the first day when nothing logged follows the plan. The person's own log counts over the sample.
 * The same as web/src/lib/planImport.ts.
 */
fun upNextDay(plan: Plan, sessions: List<Session>): Int {
    val own = sessions.filter { !it.sample }
    val log = own.ifEmpty { sessions }.filter { it.stations.isNotEmpty() }.sortedByDescending { it.at }
    for (s in log) {
        val day = nextPlanDay(plan, s.stations.map { PlannedLift(it.name, it.group, it.sets, it.reps, it.seconds, it.kg) })
        if (day >= 0) return (day + 1) % plan.days.size
    }
    return 0
}

/**
 * A plan day set by the person as the session for a day: the day's lifts, sets and reps exactly as the plan writes
 * them, with weights from their own log, since a plan's weights are not kept. Plain code, no model, so it works offline.
 */
fun fromPlanDay(plan: Plan, index: Int, sessions: List<Session>, forDay: String, now: Instant, id: String): Suggestion {
    val day = plan.days[index]
    val last = lastWeightFrom(sessions)
    return Suggestion(
        id = id,
        forDay = forDay,
        at = now.toString(),
        servedBy = ServedBy.YOU,
        line = Line.STRENGTH,
        lifts = day.lifts.map { it.copy(kg = last(it.name)) },
        why = "Day ${index + 1} of your plan: ${day.name}.",
    )
}

/** The plan day a session was set from, by the person, with the day's lifts unchanged; -1 when it was not. */
fun setFromDay(plan: Plan, s: Suggestion): Int {
    if (s.servedBy != ServedBy.YOU || s.activities.isNotEmpty()) return -1
    val names = s.lifts.map { it.name }
    return plan.days.indexOfFirst { d -> d.lifts.map { it.name } == names }
}

/** The plan in use: the newest one stored. */
fun currentPlan(plans: List<Plan>): Plan? = plans.maxByOrNull { it.at }

/** What a picked file is imported as ("photo" or "pdf"), or why it cannot be. */
sealed interface Picked {
    data class As(val from: String) : Picked
    data class No(val why: String) : Picked
}

/**
 * What the wait says while a plan is read, by the seconds gone: how long it usually takes (a PDF took about 9 s when
 * measured), then that it is still going, then that the cloud is slow. The same as readingNote in
 * web/src/lib/planImport.ts.
 */
fun readingNote(seconds: Int, pdf: Boolean): String = when {
    seconds < 12 -> if (pdf) "A PDF takes about ten seconds." else "A photo takes a few seconds."
    seconds < 30 -> "Still reading. A long plan takes a little longer."
    else -> "The cloud is slow right now. Hold on, or try again in a moment."
}

fun kindOf(mime: String?, name: String?, size: Long): Picked {
    val pdf = mime == "application/pdf" || name?.endsWith(".pdf", ignoreCase = true) == true
    return when {
        pdf && size > MAX_PDF_BYTES -> Picked.No("That PDF is too large. Try one under 4 MB, or a photo of the page.")
        pdf -> Picked.As("pdf")
        mime?.startsWith("image/") == true -> Picked.As("photo")
        else -> Picked.No("Pick a photo or a PDF.")
    }
}
