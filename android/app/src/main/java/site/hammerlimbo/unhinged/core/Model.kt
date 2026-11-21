package site.hammerlimbo.unhinged.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The same records, with the same field names, as the web app (web/src/lib/model.ts),
// so a session saved on one platform reads on the other.

/** The four lines of the network: the four kinds of activity. Everything logged lands on one of them. */
@Serializable
enum class Line(val label: String) {
    @SerialName("strength") STRENGTH("Strength"),
    @SerialName("cardio") CARDIO("Cardio"),
    @SerialName("sport") SPORT("Sport"),
    @SerialName("mobility") MOBILITY("Mobility"),
}

/** Which part of the body a lift works. Detail inside the Strength line. */
@Serializable
enum class Group(val label: String) {
    @SerialName("push") PUSH("Push"),
    @SerialName("pull") PULL("Pull"),
    @SerialName("legs") LEGS("Legs"),
    @SerialName("core") CORE("Core"),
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
}

/** One lift in a session. A station on the route. */
@Serializable
data class Station(
    /** The fragment of the user's words this station was read from. */
    val source: String,
    val name: String,
    /** The part of the body it works, or null for a lift the table does not know. Every lift is on the Strength line. */
    val group: Group? = null,
    val sets: Int,
    /** Reps per set, or null for a timed hold. */
    val reps: Int? = null,
    /** Seconds per set for a timed hold such as a plank, otherwise null. */
    val seconds: Int? = null,
    /** Weight in kg, or null when none was typed and none is known. */
    val kg: Double? = null,
    val guess: List<Guess> = emptyList(),
)

/** Anything logged as a stretch of time with no sets: a run, a game of badminton, a Pilates class. */
@Serializable
data class ClassBlock(
    val source: String,
    val name: String,
    val minutes: Int,
    /** Which of the four lines it rides on. */
    val line: Line = Line.CARDIO,
    /** True while the line is only a default for a name the app does not know, until the user picks one. */
    val unsure: Boolean = false,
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
    val group: Group? = null,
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
    /** A run, a game or a class suggested instead of, or as well as, lifts. */
    val activities: List<PlannedActivity> = emptyList(),
)

@Serializable
data class PlannedActivity(val name: String, val minutes: Int, val line: Line)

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

/** A flag on something a model wrote: a reading or a suggested session. */
@Serializable
data class Report(
    val id: String,
    val at: String,
    /** "reading" or "suggestion". */
    val kind: String,
    /** "wrong" or "inappropriate". */
    val reason: String,
    /** What the model was given, with any body note already removed. */
    val input: String,
    /** What it answered, as shown. */
    val output: String,
    /** "on-device", "cloud" or "sample". */
    val served: String,
)
