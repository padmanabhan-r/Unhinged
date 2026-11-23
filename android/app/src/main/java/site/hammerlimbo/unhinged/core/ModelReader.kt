package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.roundToInt

// The model reads the whole line as it was typed or said, in any wording, and answers in one fixed shape:
// what the person meant (logging a workout, a note, a question) and each lift or activity in it. Its answer is
// checked and tidied here in code; nothing it says is used until it fits this shape. Kept in step with
// web/src/lib/modelReader.ts.

/** What the person meant by the line, as the model judged it. */
enum class Intent(val key: String) { LOG("log"), NOTE("note"), QUESTION("question"), UNCLEAR("unclear") }

/** Activities the model found with no time given ("a 5k run"): not logged, but asked about by name. */
fun untimed(json: JsonElement?): List<String> =
    ((json as? JsonObject)?.get("items") as? JsonArray).orEmpty().mapNotNull { raw ->
        val o = raw as? JsonObject ?: return@mapNotNull null
        val name = o.str("name")?.trim().orEmpty()
        if (o.str("kind") == "activity" && name.isNotEmpty() && (o.int("minutes") ?: 0) <= 0) name else null
    }

/** The model's judgement of what the line is for, or null when it did not say. */
fun intentOf(json: JsonElement?): Intent? =
    (json as? JsonObject)?.str("intent")?.let { k -> Intent.entries.firstOrNull { it.key == k.trim().lowercase() } }

/**
 * Said in code, not in Remote Config, because the app depends on it: the four intents, and how a session with
 * no counts is written. The instructions before it can still be changed from Remote Config.
 */
const val READING_RULES = "Say what the entry is for in \"intent\": \"log\" when it says what they did, \"note\" when it is only about how they or their body feel, \"question\" when it asks something, \"unclear\" otherwise. " +
    "A session given only by muscle or type and time (\"chest day for an hour\", \"legs 45 min\") is one activity with its minutes. " +
    "For an activity give its line: \"strength\", \"cardio\", \"sport\" or \"mobility\"; for a lift give line null."

/**
 * The prompt sent with a line: the instructions (the same words as the web app; they can be changed from
 * Remote Config), the intents, the app's own lift names, the shape of the answer, and the entry.
 */
fun readingPrompt(text: String, instructions: String = DEFAULT_SETTINGS.readingInstructions): String = listOf(
    instructions,
    READING_RULES,
    "Lift names to use when they fit: ${LIFT_NAMES.joinToString(", ")}.",
    "Answer with JSON only, in this shape: {\"intent\":\"log\",\"items\":[{\"kind\":\"lift\",\"name\":\"\",\"sets\":0,\"reps\":0,\"seconds\":null,\"weight\":0,\"unit\":\"kg\",\"minutes\":null,\"line\":null}]}",
    "Entry: $text",
).joinToString("\n")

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
 * matched against the app's own tables; pounds become kilograms; identical sets in a row are merged.
 */
fun fromModel(json: JsonElement?, source: String, learned: Learned = emptyMap(), lastWeight: LastWeight = { null }): List<Read>? {
    val items = ((json as? JsonObject)?.get("items") as? JsonArray) ?: return null
    val out = mutableListOf<Read>()
    for (raw in items) {
        val o = raw as? JsonObject ?: continue
        val name = o.str("name")?.trim().orEmpty()
        if (name.isEmpty()) continue
        if (o.str("kind") == "activity") {
            val minutes = o.int("minutes") ?: continue
            if (minutes !in 1..600) continue
            val (info, known) = findClass(name, learned)
            // An activity the app does not know rides on the line the model gave it, so nothing is asked.
            val said = o.str("line")?.let { l -> Line.entries.firstOrNull { it.name.equals(l.trim(), ignoreCase = true) } }
            out += Read.Class(
                if (known || said == null) ClassBlock(source, info.name, minutes, info.line, unsure = !known)
                else ClassBlock(source, info.name, minutes, said),
            )
            continue
        }
        val sets = o.int("sets") ?: 1
        if (sets !in 1..20) continue
        val seconds = o.int("seconds")
        val repsRaw = o.int("reps")
        val timed = seconds != null && seconds > 0 && (repsRaw == null || repsRaw == 0)
        val reps = if (timed) null else repsRaw
        if (!timed && (reps == null || reps !in 1..200)) continue
        val weight = o.dbl("weight")
        val unit = o.str("unit")
        // A number is a weight whatever unit came with it: the model sometimes says "none" for "at 80".
        var kg: Double? = null
        if (weight != null && weight > 0) {
            kg = if (unit == "lb") Math.round(weight * LB * 2) / 2.0 else weight
            if (kg > 500) continue
        }
        val info = findLift(name).info
        // No weight said, and not said to be bodyweight: last time's weight, marked as a guess to confirm.
        val guess = if (kg == null && unit != "none" && !timed) lastWeight(info.name) else null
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
    return out.ifEmpty { null }
}
