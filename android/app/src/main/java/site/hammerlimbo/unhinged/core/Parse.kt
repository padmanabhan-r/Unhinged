package site.hammerlimbo.unhinged.core

import kotlin.math.roundToInt

// The rule-based reader. A port of web/src/lib/parse.ts, held to the same shared test set
// (shared/shorthand-cases.json) so both platforms read a line the same way.

private val I = RegexOption.IGNORE_CASE
private val SETS_REPS = Regex("(\\d{1,2})\\s*(?:x|×|\\*|by|sets? of)\\s*(\\d{1,3})", I)

/** Sets of a timed hold: "plank 3x60s", "3 x 45 sec", "3x1 min". */
private val SETS_HOLD = Regex("(\\d{1,2})\\s*(?:x|×|\\*|by|sets? of)\\s*(\\d{1,3}(?:\\.\\d+)?)\\s*(s|secs?|seconds?|min|mins?|minutes?)\\b", I)
private val WEIGHT = Regex(
    "(?:@\\s*|\\bat\\s+|\\bwith\\s+|\\+\\s*)(\\d{1,3}(?:\\.\\d+)?)s?\\s*(kg|kgs|kilos|lb|lbs|pounds)?\\b|(\\d{1,3}(?:\\.\\d+)?)\\s*(kg|kgs|kilos|lb|lbs|pounds)\\b",
    I,
)

/** A bare number left after the sets and reps is the weight: "bench 60 4x8". */
private val BARE = Regex("(?:^|\\s)(\\d{1,3}(?:\\.\\d+)?)(?:\\s|$)")
private val DURATION = Regex("(\\d+(?:\\.\\d+)?)\\s*(hours?|hrs?|h|minutes?|mins?|m)\\b", I)

/** Seconds said straight after the minutes: "5 minutes 37 seconds", "5m 37s". */
private val AND_SECONDS = Regex("^\\s*(?:and\\s+)?(\\d{1,2})\\s*(?:s|secs?|seconds?)\\b", I)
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
    /** Something that is not training ("3 beers"). Only the model reads these; the rules do not. */
    data class Other(val item: OffRail) : Read
}

/** The most recent weight logged for a lift, or null. */
typealias LastWeight = (liftName: String) -> Double?

private fun readLift(source: String, lastWeight: LastWeight): Station? {
    val hold = SETS_HOLD.find(source)
    val sr = hold ?: SETS_REPS.find(source) ?: return null
    val sets = sr.groupValues[1].toInt()
    // "60x8" is a weight and reps, not sixty sets: leave it for the model.
    if (sets < 1 || sets > 20) return null
    // A hold in seconds, or in minutes; anything over half an hour is not a set.
    val seconds = hold?.let { Math.round(it.groupValues[2].toDouble() * (if (it.groupValues[3].startsWith("m", ignoreCase = true)) 60 else 1)).toInt() }
    if (seconds != null && (seconds < 1 || seconds > 1800)) return null
    var rest = source.replaceRange(sr.range, " ")
    val w = WEIGHT.find(rest)
    if (w != null) rest = rest.replaceRange(w.range, " ")
    val bare = if (w == null) BARE.find(rest) else null
    if (bare != null) rest = rest.replaceRange(bare.range, " ")
    val label = rest.replace(NOT_LETTERS, " ").replace(SPACES, " ").trim()
    if (label.isEmpty()) return null
    val info = findLift(label).info
    val guess = mutableListOf<Guess>()
    var kg: Double? = when {
        w != null -> {
            // A number with no unit is in the unit in use; "kg", "lb" or "pounds" with it wins.
            toKg(w.groupValues[1].ifEmpty { w.groupValues[3] }.toDouble(), unitOfWord(w.groupValues[2].ifEmpty { w.groupValues[4] }))
        }
        bare != null -> toKg(bare.groupValues[1].toDouble())
        else -> null
    }
    if (kg == null) {
        kg = lastWeight(info.name)
        if (kg != null) guess += Guess.KG
    }
    return Station(source = source, name = info.name, group = info.group, sets = sets, reps = if (seconds == null) sr.groupValues[2].toInt() else null, seconds = seconds, kg = kg, guess = guess)
}

/** A stretch of time with no sets: a name and how long. "pilates 50 min", "ran 5k in 28 min", "badminton 1 hr". */
private fun readClass(source: String, learned: Learned): ClassBlock? {
    val d = DURATION.find(source) ?: return null
    val hours = d.groupValues[2].startsWith("h", ignoreCase = true)
    val secs = if (hours) null else AND_SECONDS.find(source.substring(d.range.last + 1))
    val minutes = (d.groupValues[1].toDouble() * (if (hours) 60 else 1) + (secs?.groupValues?.get(1)?.toDouble() ?: 0.0) / 60).roundToInt()
    if (minutes < 1 || minutes > 600) return null
    val end = d.range.last + 1 + (secs?.range?.last?.plus(1) ?: 0)
    val label = source.replaceRange(d.range.first, end, " ")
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
fun readLine(text: String, lastWeight: LastWeight = { null }, learned: Learned = emptyMap()): List<Read> =
    readParts(text, lastWeight, learned).flatMap { it.read }

private val NUMBER_WORD = Regex(
    "\\d|\\b(?:one|two|three|four|five|six|seven|eight|nine|ten|twelve|fifteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred)\\b",
    I,
)

/**
 * One part of the user's words and what the rules made of it. [unread] is true when the rules could not
 * read the workout here, or read a lift they do not know: a part for the model to try.
 */
data class Part(val source: String, val workout: String, val note: String, val read: List<Read>, val unread: Boolean)

/** Words that say nothing about which lift: a part made only of these and numbers goes with the part before it. */
private val NO_LIFT = Regex("^(?:sets?|reps?|x|of|for|at|on|the|last|first|one|only|then|and|kg|kgs|lb|lbs|with|each|more|drop|set|was|were|did|top|plus)$", I)
private val NUMBERISH = Regex("[\\d.@x×*+,]+", I)

/** "65x6", "5, 4", "last set only 6": a part that names no lift continues the one before it. */
private fun continues(piece: String): Boolean {
    val words = piece.replace(NUMBERISH, " ").split(SPACES).filter { it.isNotEmpty() }
    return DIGITS.containsMatchIn(piece) && words.all { NO_LIFT.matches(it) }
}

private val DIGITS = Regex("\\d")

/** The parts of a line: split on commas, with a part that names no lift joined to the one before it. */
private fun pieces(text: String): List<String> {
    val out = mutableListOf<String>()
    for (raw in text.split(SEPARATORS)) {
        val piece = raw.trim()
        if (piece.isEmpty()) continue
        if (out.isNotEmpty() && continues(piece)) out[out.lastIndex] = out.last() + ", " + piece else out += piece
    }
    return out
}

private val PAIR = Regex("^(\\d{2,3}(?:\\.\\d+)?)\\s*(?:x|×|\\*)\\s*(\\d{1,2})$", I)
private val FIRST_PAIR = Regex("^(.*?)\\s+(\\d{2,3}(?:\\.\\d+)?)\\s*(?:x|×|\\*)\\s*(\\d{1,2})$", I)
private val FOR_REPS = Regex("^(.*?)\\s+(\\d{2,3}(?:\\.\\d+)?)\\s*(kg|kgs|lb|lbs)?\\s+for\\s+(\\d{1,2})$", I)
private val LAST_SET = Regex("^last (?:set|one)(?: only| was)?\\s+(\\d{1,2})(?:\\s*reps?)?$", I)
private val ONE_OR_TWO_DIGITS = Regex("^\\d{1,2}$")

/** Identical sets in a row become one station. */
private fun merge(stations: List<Station>): List<Station> {
    val out = mutableListOf<Station>()
    for (st in stations) {
        val prev = out.lastOrNull()
        if (prev != null && prev.name == st.name && prev.reps == st.reps && prev.seconds == st.seconds && prev.kg == st.kg) out[out.lastIndex] = prev.copy(sets = prev.sets + st.sets)
        else out += st
    }
    return out
}

/**
 * A lift with a different weight or reps on each set, written over several comma-separated pieces:
 * "bench 60x8, 65x6, 70x4" (weight x reps), "squat 100 for 5, 5, 4" (one weight, reps per set),
 * "ohp 3x8 @40, last set only 6". Returns null when the pieces do not fit one of these.
 */
private fun readPerSet(source: String): List<Station>? {
    val bits = source.split(',').map { it.trim() }
    val head = bits[0]
    fun lift(label: String) = findLift(label.replace(NOT_LETTERS, " ").replace(SPACES, " ").trim())
    fun station(name: String, group: Group?, reps: Int, kg: Double?, sets: Int = 1) = Station(source, name, group, sets, reps, null, kg)

    FIRST_PAIR.find(head)?.let { first ->
        if (first.groupValues[2].toDouble() <= 20) return@let
        val (info, known) = lift(first.groupValues[1])
        if (!known) return null
        val sets = mutableListOf(station(info.name, info.group, first.groupValues[3].toInt(), toKg(first.groupValues[2].toDouble())))
        for (b in bits.drop(1)) {
            val m = PAIR.find(b) ?: return null
            sets += station(info.name, info.group, m.groupValues[2].toInt(), toKg(m.groupValues[1].toDouble()))
        }
        return merge(sets)
    }
    FOR_REPS.find(head)?.let { m ->
        val (info, known) = lift(m.groupValues[1])
        if (!known) return null
        val kg = toKg(m.groupValues[2].toDouble(), unitOfWord(m.groupValues[3]))
        val sets = mutableListOf(station(info.name, info.group, m.groupValues[4].toInt(), kg))
        for (b in bits.drop(1)) {
            if (!ONE_OR_TWO_DIGITS.matches(b)) return null
            sets += station(info.name, info.group, b.toInt(), kg)
        }
        return merge(sets)
    }
    if (bits.size == 2) {
        val last = LAST_SET.find(bits[1])
        val base = readLift(head) { null }
        if (last != null && base != null && base.sets >= 2 && base.group != null) {
            return listOf(base.copy(source = source, sets = base.sets - 1), base.copy(source = source, sets = 1, reps = last.groupValues[1].toInt()))
        }
    }
    return null
}

/** Splits a line into its parts and reads each with the rules. */
fun readParts(text: String, lastWeight: LastWeight = { null }, learned: Learned = emptyMap()): List<Part> {
    val out = mutableListOf<Part>()
    for (source in pieces(text)) {
        val joined = source.contains(',')
        val (workout, note) = splitNote(source)
        val read = mutableListOf<Read>()
        if (workout.isNotEmpty() && joined) readPerSet(workout)?.let { sets -> read += sets.map { Read.Lift(it) } }
        if (workout.isNotEmpty() && !joined) {
            val station = readLift(workout, lastWeight)
            if (station != null) read += Read.Lift(station.copy(source = source))
            else readClass(workout, learned)?.let { read += Read.Class(it.copy(source = source)) }
        }
        val unknownLift = read.any { it is Read.Lift && it.station.group == null }
        val readable = NUMBER_WORD.containsMatchIn(workout)
        out += Part(source, workout, note, read, readable && (read.isEmpty() || unknownLift))
    }
    return out
}

/** Only the lifts from [readLine]. */
fun readShorthand(text: String, lastWeight: LastWeight = { null }): List<Station> =
    readLine(text, lastWeight).filterIsInstance<Read.Lift>().map { it.station }

/**
 * Every line a session touches, in the order they appear: Strength when it has lifts, then the line of each
 * activity. A lift is always drawn on the Strength line and an activity on its own, whatever else is in the session.
 */
fun linesOf(stations: List<Station>, classes: List<ClassBlock> = emptyList()): List<Line> =
    (if (stations.isEmpty()) emptyList() else listOf(Line.STRENGTH)) + classes.map { it.line }.distinct().filter { it != Line.STRENGTH || stations.isEmpty() }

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
