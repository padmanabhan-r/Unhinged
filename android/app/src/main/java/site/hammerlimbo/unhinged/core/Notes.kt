package site.hammerlimbo.unhinged.core

// Body notes ride along in the same line as the workout: "bench 4x8 @60 felt heavy, shoulder twingy".
// They are health-adjacent, so they are split off here, kept on the device, and never sent to the cloud.
// Kept in step with web/src/lib/notes.ts.

// Whole words only, so "weighted pull ups" or "pulldown" are not taken for a note. A few stems take any ending.
private val MARKERS = listOf(
    "felt", "feel", "feels", "feeling", "sore", "soreness", "pain", "pains", "painful", "hurt", "hurts", "hurting",
    "ache", "aches", "aching", "achy", "tight", "tightness", "twing\\w*", "twinge\\w*", "niggle\\w*", "tweak\\w*",
    "injur\\w*", "pulled", "strain", "strained", "sprain", "sprained", "tired", "exhausted", "knackered", "dizzy", "sick",
    "ill", "weigh", "weighed", "weighing", "bodyweight is", "slept",
)

private val MARKER = Regex("\\b(?:${MARKERS.joinToString("|")})\\b", RegexOption.IGNORE_CASE)

/** Words that lead into a note and go with it: body parts, sides, and small linking words. */
private val LEAD = Regex(
    "^(?:knee|knees|shoulder|shoulders|back|neck|elbow|elbows|wrist|wrists|hip|hips|ankle|ankles|hamstring|hamstrings|calf|calves|quad|quads|chest|groin|foot|feet|lower|upper|left|right|my|the|a|an|bit|little|slightly|very|really|quite|was|is|were|are|got|getting|and|but|so|still|kind|of)$",
    RegexOption.IGNORE_CASE,
)

/** [workout] is read as a workout; [note] is what was said about the body, kept on the device. */
data class Split(val workout: String, val note: String)

/**
 * Splits one comma-separated part of the user's words into the workout and any note about the body.
 * "bench 4x8 @60 felt heavy" gives "bench 4x8 @60" and "felt heavy"; "shoulder twingy" is all note.
 * A body part on its own is not a note: "chest day" and "back and biceps" are workouts.
 */
fun splitNote(part: String): Split {
    val text = part.trim()
    val m = MARKER.find(text)
    if (m != null) {
        // Words just before the marker belong to the note: "back was sore", "my left knee a bit tight".
        val words = text.substring(0, m.range.first).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        while (words.isNotEmpty() && LEAD.matches(words.last())) words.removeAt(words.lastIndex)
        val workout = words.joinToString(" ")
        return Split(workout, text.substring(workout.length).trim())
    }
    // Only a body part and small words, with nothing done: "left knee", "my lower back".
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isNotEmpty() && words.all { LEAD.matches(it) } && words.any { BODY.matches(it) }) return Split("", text)
    return Split(text, "")
}

private val BODY = Regex(
    "^(?:knee|knees|shoulder|shoulders|back|neck|elbow|elbows|wrist|wrists|hip|hips|ankle|ankles|hamstring|hamstrings|calf|calves|quad|quads|chest|groin|foot|feet)$",
    RegexOption.IGNORE_CASE,
)

/** Removes every body note from a line before it may be sent to the cloud. */
fun scrubForCloud(text: String): String =
    text.split(Regex("[,;\\n]+")).map { splitNote(it).workout }.filter { it.isNotEmpty() }.joinToString(", ")
