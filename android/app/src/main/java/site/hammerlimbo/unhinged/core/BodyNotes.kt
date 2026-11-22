package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Duration
import java.time.Instant
import kotlin.math.roundToLong

// Notes about the body: weight, a sore knee, how a session felt. They are typed in the same line as the workout,
// split off before anything is read (Notes.kt), and handled here. They never leave the phone: plain code reads
// them first, the on-device model reads them when there is one, and nothing in here is ever put in a cloud
// prompt or synced. The app logs and remembers what was said. It never diagnoses and never advises.
// Kept in step with web/src/lib/bodyNotes.ts.

/** The parts of the body the app recognises in a note. */
val AREAS = listOf("lower back", "knee", "shoulder", "back", "neck", "elbow", "wrist", "hip", "ankle", "hamstring", "calf", "quad", "chest", "groin", "foot")

private fun word(pattern: String) = Regex("\\b(?:$pattern)\\b", RegexOption.IGNORE_CASE)

private val AREA_WORDS: List<Pair<Regex, String>> = listOf(
    word("lower back") to "lower back",
    word("knees?") to "knee",
    word("shoulders?") to "shoulder",
    word("back") to "back",
    word("neck") to "neck",
    word("elbows?") to "elbow",
    word("wrists?") to "wrist",
    word("hips?") to "hip",
    word("ankles?") to "ankle",
    word("hamstrings?|hammy|hammies") to "hamstring",
    word("calf|calves") to "calf",
    word("quads?") to "quad",
    word("chest") to "chest",
    word("groin") to "groin",
    word("foot|feet") to "foot",
)

private val CLAUSE = Regex("[,;.\\n]+|\\s+(?:and|but)\\s+", RegexOption.IGNORE_CASE)
private val LOWER_BACK = word("lower back")
private val LEFT = word("left")
private val RIGHT = word("right")

private fun clauses(text: String): List<String> = text.split(CLAUSE).map { it.trim() }.filter { it.isNotEmpty() }

private fun sideOf(clause: String): String? = when {
    LEFT.containsMatchIn(clause) -> "left"
    RIGHT.containsMatchIn(clause) -> "right"
    else -> null
}

/** Each part of the body named in a note, with the words said about it. Plain code, no model. */
fun nigglesIn(text: String): List<Niggle> {
    val out = mutableListOf<Niggle>()
    for (clause in clauses(text)) {
        for ((re, area) in AREA_WORDS) {
            if (!re.containsMatchIn(clause)) continue
            // "lower back" is one place, not the lower back and the back.
            if (area == "back" && LOWER_BACK.containsMatchIn(clause)) continue
            val side = sideOf(clause)
            if (out.none { it.area == area && it.side == side }) out += Niggle(area, clause, side)
        }
    }
    return out
}

private const val LB = 0.45359237
private val WEIGHT = Regex("\\b(?:weigh(?:ed|ing|s|t)?|body ?weight(?: is| was)?|bw)\\s*(?:in\\s+)?(?:at\\s+)?(\\d{2,3}(?:\\.\\d+)?)\\s*(kgs?|kilos?|lbs?|pounds)?", RegexOption.IGNORE_CASE)
private val POUNDS = Regex("^(?:lb|pound)", RegexOption.IGNORE_CASE)

/** Body weight when the note states it ("weighed 72.4", "bodyweight is 160 lb"), in kg, else null. */
fun weightIn(text: String): Double? {
    val m = WEIGHT.find(text) ?: return null
    val n = m.groupValues[1].toDoubleOrNull() ?: return null
    val kg = if (POUNDS.containsMatchIn(m.groupValues[2])) (n * LB * 10).roundToLong() / 10.0 else n
    return kg.takeIf { it in 25.0..300.0 }
}

private val FEEL = word("felt|feel|feeling|feels|tired|exhausted|knackered|slept")

/** How the session felt, in the person's own words, when a clause says so and names no part of the body. */
fun feelIn(text: String): String? =
    clauses(text).firstOrNull { c -> FEEL.containsMatchIn(c) && AREA_WORDS.none { it.first.containsMatchIn(c) } && weightIn(c) == null }

/** A note as plain code reads it. Saved at once; the on-device model may fill in more afterwards. */
fun noteFromRules(words: String, at: Instant, id: String, sessionId: String? = null): BodyNote {
    val text = words.trim()
    return BodyNote(id = id, at = at.toString(), words = text, weightKg = weightIn(text), niggles = nigglesIn(text), feel = feelIn(text), readBy = ReadBy.RULES, sessionId = sessionId)
}

/** The instruction for the on-device model. It copies out what was written; it is told not to judge or advise. */
fun notePrompt(note: String): String = listOf(
    "Someone wrote this note about their own body after training. Copy out what it says into JSON. Add nothing, explain nothing, give no advice.",
    "niggles: one item for each part of the body they mention a problem with. area is the closest of: ${AREAS.joinToString(", ")}. side is \"left\", \"right\" or null. note is their own words about it.",
    "feel: their own words on how the session felt overall, or null if they did not say.",
    "Answer with JSON only, in this shape: {\"niggles\":[{\"area\":\"\",\"side\":null,\"note\":\"\"}],\"feel\":null}",
    "Note: $note",
).joinToString("\n")

private val WORD = Regex("[a-z0-9']+")
private fun wordsOf(s: String): List<String> = WORD.findAll(s.lowercase()).map { it.value }.toList()

/** True when every word of [said] is in the note: the model may only hand back the person's own words. */
private fun ownWords(said: String, note: String): Boolean {
    val have = wordsOf(note).toSet()
    val w = wordsOf(said)
    return w.isNotEmpty() && w.all { it in have }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }

/**
 * Adds what the on-device model read to a note. Its answer is checked first: an area must be one the app
 * knows, and its words must be the person's own, so nothing the model made up (a cause, a diagnosis, advice)
 * can be stored. Returns the note unchanged when the answer is not in shape.
 */
fun withModelReading(note: BodyNote, json: JsonElement?): BodyNote {
    val j = json as? JsonObject ?: return note
    val niggles = note.niggles.toMutableList()
    for (raw in (j["niggles"] as? JsonArray).orEmpty()) {
        val o = raw as? JsonObject ?: continue
        val area = AREAS.firstOrNull { it == o.text("area") } ?: continue
        val side = o.text("side")?.takeIf { it == "left" || it == "right" }
        if (niggles.any { it.area == area && (it.side == side || side == null || it.side == null) }) continue
        val said = o.text("note")?.takeIf { it.length <= 160 && ownWords(it, note.words) }?.trim() ?: note.words
        niggles += Niggle(area, said, side)
    }
    val feel = note.feel ?: j.text("feel")?.takeIf { f -> f.length <= 120 && ownWords(f, note.words) && niggles.none { it.note == f } }?.trim()
    return note.copy(niggles = niggles, feel = feel, readBy = ReadBy.ON_DEVICE)
}

/** How long a note about a part of the body keeps marking lifts. */
const val NIGGLE_DAYS = 7L

/** A remembered niggle: the note it came from and when it was written. */
data class ActiveNiggle(val area: String, val side: String?, val note: String, val noteId: String, val at: String)

/** What is being remembered right now: the newest note for each part of the body from the last week, unless it has eased. */
fun activeNiggles(notes: List<BodyNote>, now: Instant): List<ActiveNiggle> {
    val since = now.minus(Duration.ofDays(NIGGLE_DAYS))
    val out = mutableListOf<ActiveNiggle>()
    for (n in notes.sortedByDescending { it.at }) {
        val t = runCatching { Instant.parse(n.at) }.getOrNull() ?: continue
        if (n.easedAt != null || t < since || t > now.plus(Duration.ofDays(1))) continue
        for (g in n.niggles) if (out.none { it.area == g.area && it.side == g.side }) out += ActiveNiggle(g.area, g.side, g.note, n.id, n.at)
    }
    return out
}

private val LOWER = setOf("knee", "hip", "ankle", "hamstring", "calf", "quad", "groin", "foot")
private val OVERHEAD_PULLS = setOf("Pull-ups", "Lat pulldown", "Face pull")
private val LOADS_THE_BACK = setOf("Squat", "Front squat", "Romanian deadlift", "Deadlift", "Hip thrust", "Barbell row")

/** Whether a lift loads a part of the body. Used only to mark a lift so the person can decide; it is not advice. */
fun loads(area: String, name: String, group: Group?): Boolean {
    val muscle = muscleOf(name)
    return when {
        area in LOWER -> group == Group.LEGS
        area == "shoulder" -> group == Group.PUSH || name in OVERHEAD_PULLS
        area == "elbow" || area == "wrist" -> group == Group.PUSH || group == Group.PULL
        area == "lower back" || area == "back" -> muscle == Muscle.BACK || group == Group.CORE || name in LOADS_THE_BACK
        area == "neck" -> muscle == Muscle.SHOULDERS || muscle == Muscle.BACK
        area == "chest" -> muscle == Muscle.CHEST || name == "Dips"
        else -> false
    }
}

/** Whether a run, a game or a class is marked for a part of the body. */
fun loadsActivity(area: String, line: Line): Boolean = when {
    area in LOWER || area == "lower back" || area == "back" || area == "neck" -> line == Line.CARDIO || line == Line.SPORT
    area == "shoulder" || area == "elbow" || area == "wrist" -> line == Line.SPORT
    else -> false
}

/** For each lift and activity of a suggested session, the remembered note that touches it, or null. */
data class Marks(val lifts: List<ActiveNiggle?>, val activities: List<ActiveNiggle?>)

fun marksFor(s: Suggestion, niggles: List<ActiveNiggle>): Marks = Marks(
    lifts = s.lifts.map { l -> niggles.firstOrNull { loads(it.area, l.name, l.group) } },
    activities = s.activities.map { a -> niggles.firstOrNull { loadsActivity(it.area, a.line) } },
)

/**
 * Something to do in place of a marked lift: a lift from the person's own last four weeks that no remembered
 * note touches and that is not already in the session. From the same part of the body when there is one, and
 * the one that has rested longest. Null when their history has nothing that fits; the lift can still be left out.
 */
fun swapFor(lift: PlannedLift, s: Suggestion, sessions: List<Session>, niggles: List<ActiveNiggle>, now: Instant): PlannedLift? {
    val since = now.minus(Duration.ofDays(28))
    val seen = LinkedHashMap<String, Station>()
    for (session in sessions.sortedByDescending { it.at }) {
        val t = runCatching { Instant.parse(session.at) }.getOrNull() ?: continue
        if (t < since) continue
        for (st in session.stations) seen.putIfAbsent(st.name, st)
    }
    // `seen` runs from the most recent lift to the one done longest ago; the swap is taken from the far end.
    val free = seen.values.reversed().filter { c -> s.lifts.none { it.name == c.name } && niggles.none { loads(it.area, c.name, c.group) } }
    val pick = free.firstOrNull { it.group == lift.group } ?: free.firstOrNull() ?: return null
    val timed = pick.seconds != null
    return PlannedLift(pick.name, pick.group, lift.sets, if (timed) null else (pick.reps ?: lift.reps ?: 10), if (timed) pick.seconds else null, lastWeightFrom(sessions)(pick.name))
}

/** The suggestion with one lift swapped for another, or left out when [to] is null. Done on the phone. */
fun adjust(s: Suggestion, index: Int, to: PlannedLift?): Suggestion {
    val from = s.lifts.getOrNull(index) ?: return s
    val lifts = if (to != null) s.lifts.mapIndexed { i, l -> if (i == index) to else l } else s.lifts.filterIndexed { i, _ -> i != index }
    return s.copy(lifts = lifts, adjusted = s.adjusted + Adjusted(from.name, to?.name))
}

/** "left knee", "lower back". */
fun niggleName(area: String, side: String?): String = if (side != null) "$side $area" else area
