package site.hammerlimbo.unhinged.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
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

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Session(
    val id: String,
    /** ISO timestamp of the day it was done: when it was saved, or that day when an earlier day was named. */
    val at: String,
    /** The user's words about the workout, as typed. Anything said about the body is kept apart, in a BodyNote. */
    val words: String,
    val line: Line,
    val stations: List<Station> = emptyList(),
    val classes: List<ClassBlock> = emptyList(),
    val readBy: ReadBy = ReadBy.RULES,
    /** True for the labelled sample data offered on first launch. */
    val sample: Boolean = false,
    /** ISO time of the last change made on a device; a sync keeps the later of two changes. Null on older records. */
    val changedAt: String? = null,
    /**
     * A rest day the person logged: no lifts and no activities, kept so History shows it and it is not taken for a
     * gap. Written only when true, as the web writes it, so every other record keeps the shape (and fingerprint) it had.
     */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val rest: Boolean = false,
    /** Things done that are not training ("3 beers"): shown, never counted. Written only when there are some, as the web writes it. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val offRails: List<OffRail> = emptyList(),
    /** The app's one line about the day, written when it was saved. Written only when there is one. */
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val quip: String? = null,
)

/** Something done that is not training ("3 beers", "pizza"): kept on the session, never counted as training. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class OffRail(
    val name: String,
    /**
     * How many, when a number was said or could be counted; null otherwise. Always written, null included: the web
     * reads `count !== null`, so a count left out would show as "× undefined" there.
     */
    @EncodeDefault(EncodeDefault.Mode.ALWAYS)
    val count: Int? = null,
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

/** A training plan imported from a photo or a PDF. [from] is "photo" or "pdf". */
@Serializable
data class Plan(
    val id: String,
    val at: String,
    val title: String,
    val from: String,
    val days: List<PlanDay>,
    /** ISO time of the last change made on a device. */
    val changedAt: String? = null,
)

@Serializable
data class PlanDay(val name: String, val lifts: List<PlannedLift>)

/** Who wrote a suggested session: a model on the device, one in the cloud, the sample, or the person. */
@Serializable
enum class ServedBy {
    @SerialName("on-device") ON_DEVICE,
    @SerialName("cloud") CLOUD,
    @SerialName("sample") SAMPLE,
    /** Typed on the Log screen, or a suggested session the person changed there. */
    @SerialName("you") YOU,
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
    /** Changes made on this phone after it was written: a lift swapped or left out because of a note about the body. */
    val adjusted: List<Adjusted> = emptyList(),
    /** ISO time of the last change made on a device. */
    val changedAt: String? = null,
)

/** One change to a suggested session: [from] swapped for [to], or left out when [to] is null. */
@Serializable
data class Adjusted(val from: String, val to: String? = null)

@Serializable
data class PlannedActivity(val name: String, val minutes: Int, val line: Line)

/** Something about one part of the body, in the person's own words. Logged and remembered, never judged. */
@Serializable
data class Niggle(val area: String, val note: String, /** "left" or "right", when said. */ val side: String? = null)

/**
 * Body weight, niggles and how it felt. Health-adjacent, so it is kept in private storage only:
 * never synced, never placed in a cloud prompt.
 */
@Serializable
data class BodyNote(
    val id: String,
    val at: String,
    /** The person's own words, kept as typed. */
    val words: String,
    val weightKg: Double? = null,
    val niggles: List<Niggle> = emptyList(),
    val feel: String? = null,
    /** Who picked the parts out of the words: plain code, or the on-device model. Never the cloud. */
    val readBy: ReadBy = ReadBy.MANUAL,
    /** The session it was typed with, if any. */
    val sessionId: String? = null,
    /** Set when the person says it no longer bothers them; lifts are no longer marked from it. */
    val easedAt: String? = null,
)

/** A flag on something a model wrote: a reading or a suggested session. */
@Serializable
data class Report(
    val id: String,
    val at: String,
    /** "reading", "suggestion" or "plan". */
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
