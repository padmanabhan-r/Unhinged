package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

// The model reads the whole line as it was typed or said, in any wording, and answers in one fixed shape:
// what the person meant (logging a workout, a note, a question) and each lift, activity or thing that is not
// training in it. Its answer is
// checked and tidied here in code; nothing it says is used until it fits this shape. Kept in step with
// web/src/lib/modelReader.ts.

/** What the person meant by the line, as the model judged it. */
enum class Intent(val key: String) { LOG("log"), NOTE("note"), QUESTION("question"), UNCLEAR("unclear") }

/** The model's judgement of what the line is for, or null when it did not say. */
fun intentOf(json: JsonElement?): Intent? =
    (json as? JsonObject)?.str("intent")?.let { k -> Intent.entries.firstOrNull { it.key == k.trim().lowercase() } }

/**
 * Said in code, not in Remote Config, because the app depends on it: the four intents, and how a session with
 * no counts is written. The instructions before it can still be changed from Remote Config.
 */
const val READING_RULES = "Say what the entry is for in \"intent\": \"log\" when it says what they did, \"note\" when it is only about how they or their body feel, \"question\" when it asks something, \"unclear\" otherwise. " +
    "A session given only by muscle or type and time (\"chest day for an hour\", \"legs 45 min\") is one activity with its minutes. " +
    "For an activity give its line: \"strength\", \"cardio\", \"sport\" or \"mobility\"; for a lift give line null. " +
    "Anything they did that is not exercise, such as a drink or food, is kind \"other\": one item for each separate thing written, its name in a word or two, and \"count\" when a number is said or can be counted (\"a beer, another, another one\" is 3), else null. Only what is written: never add an item. Exercise is never \"other\": push-ups, a run or a class is a lift or an activity. How they or their body feel is still not an item. " +
    "Give \"count\" null for every lift and activity. " +
    "An exercise named with no numbers anywhere in the entry, even one with no numbers (\"glute bridges, bird dog\"), is still an item, with its sets, reps, seconds and minutes null. " +
    "\"4x8\" is 4 sets of 8 reps, in the order written. A number before the x is a weight only when it has a unit or is too large to be sets (\"60x8\" is 60 kg for 8 reps); for a bodyweight lift (pull-ups, chin-ups, push-ups, dips) it is never a weight: \"20x1 pullups\" is 20 sets of 1."

/**
 * The prompt sent with a line: the instructions (the same words as the web app; they can be changed from
 * Remote Config), the intents, the app's own lift names, the shape of the answer, and the entry.
 */
fun readingPrompt(text: String, instructions: String = DEFAULT_SETTINGS.readingInstructions): String = listOf(
    instructions,
    READING_RULES,
    "Lift names to use when they fit: ${LIFT_NAMES.joinToString(", ")}.",
    // The phone's model may write about 256 tokens. With every key on every item a line of six things ran past that
    // and was cut off (25 Nov, S25), so each item carries only the keys of its kind, and none that is null.
    "Answer with JSON only, in this shape: {\"intent\":\"log\",\"items\":[]}. Each item has only the keys of its kind, and a key whose value is null is left out: " +
        "a lift {\"kind\":\"lift\",\"name\":\"\",\"sets\":0,\"reps\":0,\"seconds\":0,\"weight\":0,\"unit\":\"kg\"}, " +
        "an activity {\"kind\":\"activity\",\"name\":\"\",\"minutes\":0,\"line\":\"cardio\"}, " +
        "anything else {\"kind\":\"other\",\"name\":\"\",\"count\":0}.",
    "Entry: $text",
).joinToString("\n")

/**
 * Whether to ask the cloud after the phone answered: only when the phone's answer did not parse, which is how an
 * answer cut off at the phone's output limit arrives, and only when the cloud may be asked today.
 */
fun askCloudAfter(onDevice: Boolean, json: JsonElement?, mode: Mode, cloudCallsLeft: Int): Boolean =
    onDevice && json == null && mode != Mode.ONLY_ON_DEVICE && cloudCallsLeft > 0

/** What is sent to the model for one part: never a body note, since the model may be in the cloud. */
fun modelInput(workout: String): String = scrubForCloud(workout)

private const val LB = 0.45359237
private val JSON = Json { ignoreUnknownKeys = true; isLenient = true }

/** Parses the model's text, which may arrive wrapped in a code fence. */
fun parseModelText(text: String): JsonElement? {
    val t = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    return try {
        JSON.parseToJsonElement(t)
    } catch (_: Exception) {
        null
    }
}

private fun JsonObject.int(key: String): Int? = (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.jsonPrimitive?.let { it.intOrNull ?: it.doubleOrNull?.roundToInt() }
private fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.jsonPrimitive?.doubleOrNull
private fun JsonObject.str(key: String): String? = (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull

/**
 * Turns the model's answer into readings, or null when it does not fit. Lift and activity names are
 * matched against the app's own tables; pounds become kilograms; identical sets in a row are merged. Things that
 * are not training are kept apart, one per name.
 */
fun fromModel(json: JsonElement?, source: String, learned: Learned = emptyMap(), lastWeight: LastWeight = { null }): List<Read>? {
    val items = ((json as? JsonObject)?.get("items") as? JsonArray) ?: return null
    val out = mutableListOf<Read>()
    // Each thing off the rails, by name, with every count said for it.
    val counts = mutableMapOf<String, MutableList<Int?>>()
    for (raw in items) {
        var o = raw as? JsonObject ?: continue
        val name = o.str("name")?.trim().orEmpty()
        if (name.isEmpty()) continue
        // Exercise is never off the rails, whatever a small model says: a lift it filed as something else goes on as a
        // lift to check (its count as the reps), and a known activity as an activity.
        if (o.str("kind") == "other" && isLiftName(name)) {
            o = JsonObject(
                o + mapOf(
                    "kind" to JsonPrimitive("lift"),
                    "sets" to (o["sets"]?.takeUnless { it is JsonNull } ?: JsonPrimitive(1)),
                    "reps" to (o["reps"]?.takeUnless { it is JsonNull } ?: o["count"] ?: JsonNull),
                ),
            )
        } else if (o.str("kind") == "other" && findClass(name, learned).known) {
            o = JsonObject(o + ("kind" to JsonPrimitive("activity")))
        }
        if (o.str("kind") == "other") {
            val item = toOffRail(name, o["count"])
            val key = railKey(item.name)
            val seen = counts[key]
            if (seen != null) seen += item.count
            else {
                counts[key] = mutableListOf(item.count)
                out += Read.Other(item)
            }
            continue
        }
        if (o.str("kind") == "activity") {
            // An activity with no time said ("a 5k run") is logged as done, the time not known: minutes 0.
            val minutes = o.int("minutes") ?: 0
            if (minutes !in 0..600) continue
            val (info, known) = findClass(name, learned)
            // An activity the app does not know rides on the line the model gave it, so nothing is asked.
            val said = o.str("line")?.let { l -> Line.entries.firstOrNull { it.name.equals(l.trim(), ignoreCase = true) } }
            out += Read.Class(
                if (known || said == null) ClassBlock(source, info.name, minutes, info.line, unsure = !known)
                else ClassBlock(source, info.name, minutes, said),
            )
            continue
        }
        val setsSaid = o.int("sets")
        val seconds = o.int("seconds")
        val repsSaid = o.int("reps")
        val timed = seconds != null && seconds > 0 && (repsSaid == null || repsSaid == 0)
        // A lift named with no sets, reps or time ("glute bridges") is logged as done, the amount not known: sets 0.
        val unsaid = setsSaid == null && !timed && repsSaid == null
        val sets = if (unsaid) 0 else setsSaid ?: 1
        if (!unsaid && sets !in 1..20) continue
        // Sets said but no reps ("3 sets of planks") keeps the sets, the reps not known.
        // Reps of 0 is a bad reading, not an unsaid amount, and is refused below.
        val reps = if (timed || unsaid) null else repsSaid
        if (reps != null && reps !in 1..200) continue
        val weight = o.dbl("weight")
        val unit = o.str("unit")
        // A number is a weight whatever unit came with it: the model sometimes says "none" for "at 80".
        var kg: Double? = null
        if (weight != null && weight > 0) {
            kg = if (unit == "lb") Math.round(weight * LB * 2) / 2.0 else weight
            if (kg > 500) continue
        }
        val info = findLift(name).info
        // No weight said, and not said to be bodyweight: last time's weight, marked as a guess to confirm (not for a lift
        // whose reps were not said either).
        val guess = if (kg == null && unit != "none" && reps != null) lastWeight(info.name) else null
        val station = Station(source, info.name, info.group, sets, reps, if (timed) seconds else null, kg ?: guess, guess = if (guess != null) listOf(Guess.KG) else emptyList())
        val prev = out.lastOrNull()
        if (prev is Read.Lift && prev.station.name == station.name && prev.station.reps == station.reps &&
            prev.station.seconds == station.seconds && prev.station.kg == station.kg
        ) {
            out[out.lastIndex] = Read.Lift(prev.station.copy(sets = prev.station.sets + station.sets))
        } else {
            out += Read.Lift(station)
        }
    }
    // The same thing named more than once: a count above 1 is a total the model also gave mention by mention, so the
    // largest is kept ("beer 3, beer 1, beer 1" is 3); otherwise each mention is one more ("beer, beer, beer" is 3).
    for (i in out.indices) {
        val r = out[i] as? Read.Other ?: continue
        val said = counts[railKey(r.item.name)].orEmpty()
        if (said.size < 2) continue
        val each = said.map { it ?: 1 }
        out[i] = Read.Other(r.item.copy(count = if (each.any { it > 1 }) each.max() else each.sum()))
    }
    // A lift or activity mentioned with no numbers and again with them ("a pull up session ... 20x1 pullups") is the
    // same thing once: the mention with no amount is dropped, and so is a second mention with no amount.
    val counted = out.mapNotNull { r ->
        when {
            r is Read.Lift && r.station.sets > 0 -> "l:${r.station.name}"
            r is Read.Class && r.block.minutes > 0 -> "c:${r.block.name}"
            else -> null
        }
    }.toSet()
    val seen = mutableSetOf<String>()
    val kept = out.filter { r ->
        val key = when {
            r is Read.Lift && r.station.sets == 0 -> "l:${r.station.name}"
            r is Read.Class && r.block.minutes == 0 -> "c:${r.block.name}"
            else -> null
        } ?: return@filter true
        key !in counted && seen.add(key)
    }
    return kept.ifEmpty { null }
}

/** A thing and its plural are the same thing: "Beer" and "Beers" share a key ("glass" keeps its double s). */
private fun railKey(name: String): String {
    val k = name.lowercase()
    return if (k.endsWith("ss")) k else k.removeSuffix("s")
}

private val SPACE_RUN = Regex("[$JS_SPACE]+")
private val LAST_WORD = Regex("[$JS_SPACE]+[^$JS_SPACE]*$")

/** A thing that is not training, tidied: a short name with a capital, and a count only when it is a sensible whole number. */
private fun toOffRail(raw: String, count: JsonElement?): OffRail {
    var name = raw.trim().replace(SPACE_RUN, " ")
    if (name.length > 40) name = name.take(41).replace(LAST_WORD, "").take(40)
    val n = (count as? JsonPrimitive)?.takeUnless { it is JsonNull }?.doubleOrNull
    return OffRail(name.replaceFirstChar { it.uppercase() }, n?.takeIf { it % 1.0 == 0.0 && it >= 1 && it <= 100 }?.toInt())
}
