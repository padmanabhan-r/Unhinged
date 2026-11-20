package site.hammerlimbo.unhinged.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The same records, with the same field names, as the web app (web/src/lib/model.ts),
// so a session saved on one platform reads on the other.

@Serializable
enum class Line {
    @SerialName("push") PUSH,
    @SerialName("pull") PULL,
    @SerialName("legs") LEGS,
    @SerialName("core") CORE;

    val label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }
}

/** Who produced a reading: the rules, a model on the device, a model in the cloud, or the user by hand. */
@Serializable
enum class ReadBy {
    @SerialName("rules") RULES,
    @SerialName("on-device") ON_DEVICE,
    @SerialName("cloud") CLOUD,
    @SerialName("manual") MANUAL,
}

/** What was not typed and had to be assumed. */
@Serializable
enum class Guess {
    @SerialName("kg") KG,
    @SerialName("lift") LIFT,
}

/** One lift in a session. A station on the route. */
@Serializable
data class Station(
    /** The fragment of the user's words this station was read from. */
    val source: String,
    val name: String,
    val line: Line,
    val sets: Int,
    /** Reps per set, or null for a timed hold. */
    val reps: Int? = null,
    /** Seconds per set for a timed hold such as a plank, otherwise null. */
    val seconds: Int? = null,
    /** Weight in kg, or null when none was typed and none is known. */
    val kg: Double? = null,
    val guess: List<Guess> = emptyList(),
)

/** A class or other timed block with no sets: Pilates, kettlebells, a run. */
@Serializable
data class ClassBlock(
    val source: String,
    val name: String,
    val minutes: Int,
    /** The line it rides on in the week's network. */
    val line: Line = Line.CORE,
)

@Serializable
data class Session(
    val id: String,
    /** ISO timestamp of when it was saved. */
    val at: String,
    /** The user's words, verbatim. */
    val words: String,
    val line: Line,
    val stations: List<Station> = emptyList(),
    val classes: List<ClassBlock> = emptyList(),
    val readBy: ReadBy = ReadBy.RULES,
    /** True for the labelled sample data offered on first launch. */
    val sample: Boolean = false,
)

/** A lift as a plan or a suggestion states it, before it has been done. */
@Serializable
data class PlannedLift(
    val name: String,
    val line: Line,
    val sets: Int,
    val reps: Int? = null,
    val seconds: Int? = null,
    val kg: Double? = null,
)

@Serializable
enum class ServedBy {
    @SerialName("on-device") ON_DEVICE,
    @SerialName("cloud") CLOUD,
    @SerialName("sample") SAMPLE,
}

/** Tomorrow's suggested session: prepared while online, kept for use offline. */
@Serializable
data class Suggestion(
    val id: String,
    /** The local day it is for, as YYYY-MM-DD. */
    val forDay: String,
    /** ISO timestamp of when it was prepared. */
    val at: String,
    val servedBy: ServedBy,
    val line: Line,
    val lifts: List<PlannedLift>,
    /** One line on why this session, in plain words. */
    val why: String,
)

@Serializable
data class Niggle(val area: String, val note: String)

/**
 * Body weight, niggles and how it felt. Health-adjacent, so it is kept in private storage only:
 * never synced, never placed in a cloud prompt.
 */
@Serializable
data class BodyNote(
    val id: String,
    val at: String,
    val words: String,
    val weightKg: Double? = null,
    val niggles: List<Niggle> = emptyList(),
    val feel: String? = null,
    val readBy: ReadBy = ReadBy.MANUAL,
)
