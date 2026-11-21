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

// The model reads the parts of a line the rules could not: other word orders, typos, spoken numbers,
// a different weight on each set, pounds. Its answer is checked and tidied here in code; nothing it says
// is used until it fits this shape. Kept in step with web/src/lib/modelReader.ts.

/** The instruction sent with each part. The same words as the web app. */
fun readingPrompt(text: String): String = listOf(
    "Read this gym log entry into JSON. Use only what is written; never invent a number.",
    "A lift: kind \"lift\", its usual name, sets, reps (or seconds for a timed hold), weight and unit (\"kg\", \"lb\", or \"none\" for bodyweight; null when no weight is given).",
    "When sets differ, write one item per distinct set, each with sets 1, in order. \"60x8\" means 60 kg for 8 reps.",
    "A run, a game or a class: kind \"activity\", its name and minutes.",
    "Numbers may be words (\"four sets of eight at sixty\"). \"20s\" means 20 kg dumbbells.",
    "Lift names to use when they fit: ${LIFT_NAMES.joinToString(", ")}.",
    "Answer with JSON only, in this shape: {\"items\":[{\"kind\":\"lift\",\"name\":\"\",\"sets\":0,\"reps\":0,\"seconds\":null,\"weight\":0,\"unit\":\"kg\",\"minutes\":null}]}",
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
fun fromModel(json: JsonElement?, source: String, learned: Learned = emptyMap()): List<Read>? {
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
            out += Read.Class(ClassBlock(source, info.name, minutes, info.line, unsure = !known))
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
        var kg: Double? = null
        if (weight != null && weight > 0 && unit != "none") {
            kg = if (unit == "lb") Math.round(weight * LB * 2) / 2.0 else weight
            if (kg > 500) continue
        }
        val info = findLift(name).info
        val station = Station(source, info.name, info.group, sets, reps, if (timed) seconds else null, kg)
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
