package site.hammerlimbo.unhinged.core

// Body notes ride along in the same line as the workout: "bench 4x8 @60 felt heavy, shoulder twingy".
// They are health-adjacent, so they are split off here, kept on the device, and never sent to the cloud.
// Kept in step with web/src/lib/notes.ts.

private val MARKERS = listOf(
    "felt", "feel", "feeling", "feels", "sore", "pain", "painful", "hurt", "hurts", "hurting", "ache", "aching", "achy",
    "tight", "twing", "twinge", "niggle", "niggly", "tweak", "tweaked", "injur", "pulled", "strain", "strained", "sprain",
    "tired", "exhausted", "knackered", "dizzy", "sick", "ill", "weigh", "weighed", "bodyweight is", "slept",
)

private val MARKER = Regex("\\b(?:${MARKERS.joinToString("|")})", RegexOption.IGNORE_CASE)

private val BODY = Regex(
    "\\b(?:knee|knees|shoulder|shoulders|back|lower back|neck|elbow|elbows|wrist|wrists|hip|hips|ankle|ankles|hamstring|hamstrings|calf|calves|quad|quads|chest|groin|foot|feet)\\b",
    RegexOption.IGNORE_CASE,
)

/** Words that lead into a note and go with it: body parts, sides, and small linking words. */
private val LEAD = Regex(
    "^(?:knee|knees|shoulder|shoulders|back|neck|elbow|elbows|wrist|wrists|hip|hips|ankle|ankles|hamstring|hamstrings|calf|calves|quad|quads|chest|groin|foot|feet|lower|upper|left|right|my|the|a|an|bit|little|slightly|very|really|quite|was|is|were|are|got|getting|and|but|so|still|kind|of)$",
    RegexOption.IGNORE_CASE,
)

private val LIFT_WORD = Regex("\\b(?:press|raise|curl|row|squat|extension|fly|flies|deadlift)\\b", RegexOption.IGNORE_CASE)
private val DIGIT = Regex("\\d")

/** [workout] is read as a workout; [note] is what was said about the body, kept on the device. */
data class Split(val workout: String, val note: String)

/**
 * Splits one comma-separated part of the user's words into the workout and any note about the body.
 * "bench 4x8 @60 felt heavy" gives "bench 4x8 @60" and "felt heavy"; "shoulder twingy" is all note.
 */
fun splitNote(part: String): Split {
    val text = part.trim()
    val m = MARKER.find(text)
    if (m != null) {
        // Words just before the marker belong to the note: "back was sore", "my left knee a bit tight".
        val words = text.substring(0, m.range.first).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        while (words.isNotEmpty() && LEAD.matches(words.last())) words.removeAt(words.lastIndex)
        val workout = words.joinToString(" ")
        val note = text.substring(workout.length).trim()
        // What is left with no number in it and a body part is still a note, not a lift.
        if (!DIGIT.containsMatchIn(workout) && BODY.containsMatchIn(workout)) return Split("", text)
        return Split(workout, note)
    }
    // A body part with no numbers in it is a note, not a lift: "left knee", "shoulder twingy".
    if (BODY.containsMatchIn(text) && !DIGIT.containsMatchIn(text) && !LIFT_WORD.containsMatchIn(text)) return Split("", text)
    return Split(text, "")
}

/** Removes every body note from a line before it may be sent to the cloud. */
fun scrubForCloud(text: String): String =
    text.split(Regex("[,;\\n]+")).map { splitNote(it).workout }.filter { it.isNotEmpty() }.joinToString(", ")
