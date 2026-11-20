package site.hammerlimbo.unhinged.core

import kotlin.math.roundToInt

// The rule-based reader. A port of web/src/lib/parse.ts, held to the same shared test set
// (shared/shorthand-cases.json) so both platforms read a line the same way.

private val I = RegexOption.IGNORE_CASE
private val SETS_REPS = Regex("(\\d{1,2})\\s*(?:x|×|\\*|by)\\s*(\\d{1,3})", I)
private val WEIGHT = Regex(
    "(?:@\\s*|\\bat\\s+)(\\d{1,3}(?:\\.\\d+)?)\\s*(?:kg|kgs|kilos)?|(\\d{1,3}(?:\\.\\d+)?)\\s*(?:kg|kgs|kilos)\\b",
    I,
)
private val DURATION = Regex("(\\d+(?:\\.\\d+)?)\\s*(hours?|hrs?|h|minutes?|mins?|m)\\b", I)
private val DISTANCE = Regex("\\d+(?:\\.\\d+)?\\s*(?:km|k|mi|miles?)\\b", I)
private val FILLER = Regex("\\b(?:class|session|workout|of|for|in|a|an|did|went|to|the|today|this|morning|evening)\\b", I)
private val NOT_LETTERS = Regex("[^a-zA-Z\\- ]+")
private val SPACES = Regex("\\s+")
private val SEPARATORS = Regex("[,;\\n]+|\\bthen\\b", I)
private val REST = Regex("^(rest|rested|break)$", I)

/** One thing read from the user's words, in the order they wrote it. */
sealed interface Read {
    data class Lift(val station: Station) : Read
    data class Class(val block: ClassBlock) : Read
}

/** The most recent weight logged for a lift, or null. */
typealias LastWeight = (liftName: String) -> Double?

private fun readLift(source: String, lastWeight: LastWeight): Station? {
    val sr = SETS_REPS.find(source) ?: return null
    val rest = source.replaceRange(sr.range, " ")
    val w = WEIGHT.find(rest)
    val label = (if (w != null) rest.replaceRange(w.range, " ") else rest).replace(NOT_LETTERS, " ").trim()
    if (label.isEmpty()) return null
    val info = findLift(label).info
    val guess = mutableListOf<Guess>()
    var kg: Double? = w?.let { (it.groupValues[1].ifEmpty { it.groupValues[2] }).toDouble() }
    if (kg == null) {
        kg = lastWeight(info.name)
        if (kg != null) guess += Guess.KG
    }
    return Station(
        source = source, name = info.name, group = info.group,
        sets = sr.groupValues[1].toInt(), reps = sr.groupValues[2].toInt(), seconds = null, kg = kg, guess = guess,
    )
}

/** A stretch of time with no sets: a name and how long. "pilates 50 min", "ran 5k in 28 min", "badminton 1 hr". */
private fun readClass(source: String, learned: Learned): ClassBlock? {
    val d = DURATION.find(source) ?: return null
    val hours = d.groupValues[2].startsWith("h", ignoreCase = true)
    val minutes = (d.groupValues[1].toDouble() * (if (hours) 60 else 1)).roundToInt()
    if (minutes < 1 || minutes > 600) return null
    val label = source.replaceRange(d.range, " ")
        .replace(DISTANCE, " ")
        .replace(FILLER, " ")
        .replace(NOT_LETTERS, " ")
        .replace(SPACES, " ")
        .trim()
    if (label.isEmpty() || REST.matches(label)) return null
    val (info, known) = findClass(label, learned)
    return ClassBlock(source = source, name = info.name, minutes = minutes, line = info.line, unsure = !known)
}

/**
 * Reads clean gym shorthand without a model: "bench 4x8 @60, ohp 3x10 @30, pilates 50 min".
 * This is the instant path and the fallback when no model is available. Anything it has to
 * assume is listed in a station's `guess` so the interface can flag it.
 */
fun readLine(text: String, lastWeight: LastWeight = { null }, learned: Learned = emptyMap()): List<Read> {
    val out = mutableListOf<Read>()
    for (part in text.split(SEPARATORS)) {
        val source = part.trim()
        if (source.isEmpty()) continue
        val station = readLift(source, lastWeight)
        if (station != null) {
            out += Read.Lift(station)
            continue
        }
        readClass(source, learned)?.let { out += Read.Class(it) }
    }
    return out
}

/** Only the lifts from [readLine]. */
fun readShorthand(text: String, lastWeight: LastWeight = { null }): List<Station> =
    readLine(text, lastWeight).filterIsInstance<Read.Lift>().map { it.station }

/**
 * The line a session rides on. A session with lifts is a Strength session, unless the time spent on
 * another line clearly outweighs them (more than three minutes for every set). With no lifts it is the
 * line with the most minutes.
 */
fun sessionLine(stations: List<Station>, classes: List<ClassBlock> = emptyList()): Line {
    val minutes = LinkedHashMap<Line, Int>()
    for (c in classes) minutes[c.line] = (minutes[c.line] ?: 0) + c.minutes
    var best = Line.STRENGTH
    var most = -1
    for ((line, m) in minutes) if (m > most) { best = line; most = m }
    val sets = stations.sumOf { it.sets }
    if (sets > 0 && (best == Line.STRENGTH || most <= sets * 3)) return Line.STRENGTH
    return best
}
