package site.hammerlimbo.unhinged.core

// The app's one line about a day that went off the rails ("Three beers, ten push-ups. The beers are winning."). A
// model writes it from facts made here in code, never from the words as typed; when no model can answer, a line
// written here is used. It jokes about the ratio, never about the person or their body, and says nothing at all
// about anything touchy. The same as web/src/lib/quip.ts, word for word and with the same seed, so a session gets
// the same line written in code on both platforms.

private fun lower(s: String) = s.lowercase()
private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

// The web's /ss$/i and the rest: (?i) here is ASCII-only, as JavaScript's /i is, and \z is its $ (the very end).
private val ES_END = Regex("(?i)(?:ss|sh|ch|x|z)\\z")
private val Y_END = Regex("(?i)[^aeiou]y\\z")
private val S_END = Regex("(?i)s\\z")
/** A first word, then " of" and the rest: JavaScript's \S+ and its dot (anything but a line break). */
private val OF_REST = Regex("(?i)([^$JS_SPACE]+)( of [^\\n\\r\\u2028\\u2029]+)")

/** The usual English plural of a word; a word already ending in a single s is taken as plural already ("beers"). */
private fun pluralWord(w: String) = when {
    ES_END.containsMatchIn(w) -> "${w}es"
    Y_END.containsMatchIn(w) -> "${w.dropLast(1)}ies"
    S_END.containsMatchIn(w) -> w
    else -> "${w}s"
}

/** A name made plural: "glass of wine" becomes "glasses of wine". */
private fun plural(s: String) = OF_REST.matchEntire(s)?.let { pluralWord(it.groupValues[1]) + it.groupValues[2] } ?: pluralWord(s)

/** An activity said as the doing of it: "20 minutes of running", not "of run". */
private val DOING = mapOf(
    "run" to "running", "swim" to "swimming", "walk" to "walking", "ride" to "riding", "row" to "rowing", "hike" to "hiking", "jog" to "jogging",
    "cycle" to "cycling", "spin" to "spinning", "climb" to "climbing", "skate" to "skating", "ski" to "skiing", "dance" to "dancing", "box" to "boxing", "stretch" to "stretching",
)

/** A number to one decimal place, written as the web writes it: 3.3, 12, never 12.0. */
private fun one(n: Double): String = java.math.BigDecimal.valueOf(Math.floor(n * 10 + 0.5) / 10).stripTrailingZeros().toPlainString()

/** Words that mean the day was not a joke: illness, injury, grief, medicine, diets, the body's weight. */
private val TOUCHY = Regex(
    """\b(?:hospitals?|funerals?|sick|ill|illness|flu|fever|covid|migraines?|headaches?|diet\w*|weight|weigh|pain\w*|injur\w*|medicine|medication|meds|\w*therap\w*|physio|rehab|doctors?|surgery|chemo|cancer|died|death|dead|passed away|grief|grieving|memorial|depress\w*|anxiety|calories?|pregnan\w*|miscarriage|icu|a&e|clinic|hospice|ambulance|vet|stitches|fractur\w*|ibuprofen|paracetamol|antibiotics?|insulin)\b""",
    RegexOption.IGNORE_CASE,
)

/** Whether the line should not be written at all. */
fun touchy(text: String): Boolean = TOUCHY.containsMatchIn(text)

private fun railText(r: OffRail) = if (r.count != null) "${r.name} ×${r.count}" else r.name

private fun trainedText(stations: List<Station>, classes: List<ClassBlock>): String {
    val parts = stations.map { s ->
        when {
            s.sets == 0 -> s.name
            s.reps != null -> "${s.name} ${s.sets * s.reps} reps"
            s.seconds != null -> "${s.name} ${s.sets * s.seconds} s"
            else -> "${s.name} ${s.sets} sets"
        }
    } + classes.map { c -> if (c.minutes == 0) c.name else "${c.name} ${c.minutes} min" }
    return if (parts.isNotEmpty()) parts.joinToString(", ") else "nothing"
}

private fun repsOf(stations: List<Station>) = stations.sumOf { if (it.reps != null) it.sets * it.reps else 0 }

/** What the model is told: each thing, what was trained, and one ratio worked out here. */
fun quipFacts(stations: List<Station>, classes: List<ClassBlock>, rails: List<OffRail>): String {
    val reps = repsOf(stations)
    val counted = rails.filter { it.count != null }
    val ratio = if (counted.size == 1 && reps > 0) " That is ${one(reps.toDouble() / counted[0].count!!)} reps per ${lower(counted[0].name)}." else ""
    return "Off the rails: ${rails.joinToString(", ", transform = ::railText)}. Trained: ${trainedText(stations, classes)}.$ratio"
}

private fun railWords(r: OffRail) = if (r.count != null && r.count > 1) "${r.count} ${plural(lower(r.name))}" else lower(r.name)
private fun list(xs: List<String>) = if (xs.size > 1) "${xs.dropLast(1).joinToString(", ")} and ${xs.last()}" else xs.firstOrNull() ?: ""

private fun trainedWords(stations: List<Station>, classes: List<ClassBlock>): String? {
    val reps = repsOf(stations)
    val secs = stations.sumOf { if (it.reps == null) it.sets * (it.seconds ?: 0) else 0 }
    val mins = classes.sumOf { it.minutes }
    val parts = listOf(
        if (reps != 0) "$reps reps" else "",
        if (secs != 0) "$secs seconds of holding still" else "",
        if (mins != 0) (if (classes.size == 1) "$mins minutes of ${lower(classes[0].name).let { DOING[it] ?: it }}" else "$mins minutes moving") else "",
    ).filter { it.isNotEmpty() }
    if (parts.isNotEmpty()) return list(parts)
    // Training done with no amount said: named, so it still counts against the rest.
    val named = stations.map { plural(lower(it.name)) } + classes.map { lower(it.name) }
    return if (named.isNotEmpty()) "some ${list(named)}" else null
}

/** The web's seed: the first UTF-16 unit of each code point, folded into 32 bits. */
private fun seedOf(seed: String): Long {
    var h = 7L
    var i = 0
    while (i < seed.length) {
        h = (h * 31 + seed[i].code) and 0xFFFFFFFFL
        i += Character.charCount(seed.codePointAt(i))
    }
    return h
}

/** A line written in code, for when no model can answer: the same line for the same session. */
fun fallbackQuip(stations: List<Station>, classes: List<ClassBlock>, rails: List<OffRail>, seed: String): String {
    val items = list(rails.map(::railWords))
    val first = rails.firstOrNull()
    val many = first?.count != null && first.count > 1
    val thing = if (first != null) (if (many) plural(lower(first.name)) else lower(first.name)) else "rest"
    val trained = trainedWords(stations, classes)
    val lines = if (trained != null) {
        listOf(
            "${cap(items)}, $trained. The $thing ${if (many) "are" else "is"} winning.",
            "${cap(trained)} and $items. Balance, of a kind.",
            "${cap(items)} against $trained. Bold strategy.",
        )
    } else {
        listOf("${cap(items)} logged. No training to report. The rails are officially off.", "${cap(items)}. A rest day with extra steps.")
    }
    return lines[(seedOf(seed) % lines.size).toInt()]
}

private val NUMBER = Regex("""\d+(?:\.\d+)?""")
private fun numbers(s: String) = NUMBER.findAll(s).map { it.value }.toList()

// What JavaScript's \s matches, which Java's \s does not all match, so a line is tidied the same on both platforms.
internal const val JS_SPACE = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"
private val EDGES = Regex("\\A[$JS_SPACE\"'“”‘’`*]+|[$JS_SPACE\"'“”‘’`*]+\\z")
private val SPACES = Regex("[$JS_SPACE]+")
private val SENTENCE_END = Regex("(?<=[.!?])[$JS_SPACE]+")

/** The code points Unicode calls Extended_Pictographic (emoji and their kin), as JavaScript's \p{Extended_Pictographic}. */
private val PICTOGRAPHIC = intArrayOf(
    0xA9, 0xA9, 0xAE, 0xAE, 0x203C, 0x203C, 0x2049, 0x2049, 0x2122, 0x2122, 0x2139, 0x2139, 0x2194, 0x2199, 0x21A9, 0x21AA,
    0x231A, 0x231B, 0x2328, 0x2328, 0x2388, 0x2388, 0x23CF, 0x23CF, 0x23E9, 0x23F3, 0x23F8, 0x23FA, 0x24C2, 0x24C2, 0x25AA, 0x25AB,
    0x25B6, 0x25B6, 0x25C0, 0x25C0, 0x25FB, 0x25FE, 0x2600, 0x2605, 0x2607, 0x2612, 0x2614, 0x2685, 0x2690, 0x2705, 0x2708, 0x2712,
    0x2714, 0x2714, 0x2716, 0x2716, 0x271D, 0x271D, 0x2721, 0x2721, 0x2728, 0x2728, 0x2733, 0x2734, 0x2744, 0x2744, 0x2747, 0x2747,
    0x274C, 0x274C, 0x274E, 0x274E, 0x2753, 0x2755, 0x2757, 0x2757, 0x2763, 0x2767, 0x2795, 0x2797, 0x27A1, 0x27A1, 0x27B0, 0x27B0,
    0x27BF, 0x27BF, 0x2934, 0x2935, 0x2B05, 0x2B07, 0x2B1B, 0x2B1C, 0x2B50, 0x2B50, 0x2B55, 0x2B55, 0x3030, 0x3030, 0x303D, 0x303D,
    0x3297, 0x3297, 0x3299, 0x3299, 0x1F000, 0x1F0FF, 0x1F10D, 0x1F10F, 0x1F12F, 0x1F12F, 0x1F16C, 0x1F171, 0x1F17E, 0x1F17F,
    0x1F18E, 0x1F18E, 0x1F191, 0x1F19A, 0x1F1AD, 0x1F1E5, 0x1F201, 0x1F20F, 0x1F21A, 0x1F21A, 0x1F22F, 0x1F22F, 0x1F232, 0x1F23A,
    0x1F23C, 0x1F23F, 0x1F249, 0x1F3FA, 0x1F400, 0x1F53D, 0x1F546, 0x1F64F, 0x1F680, 0x1F6FF, 0x1F774, 0x1F77F, 0x1F7D5, 0x1F7FF,
    0x1F80C, 0x1F80F, 0x1F848, 0x1F84F, 0x1F85A, 0x1F85F, 0x1F888, 0x1F88F, 0x1F8AE, 0x1F8FF, 0x1F90C, 0x1F93A, 0x1F93C, 0x1F945,
    0x1F947, 0x1FAFF, 0x1FC00, 0x1FFFD,
)

private fun pictographic(cp: Int): Boolean {
    for (i in PICTOGRAPHIC.indices step 2) {
        if (cp < PICTOGRAPHIC[i]) return false
        if (cp <= PICTOGRAPHIC[i + 1]) return true
    }
    return false
}

private fun withoutPictographs(s: String): String = buildString { s.codePoints().forEach { if (!pictographic(it)) appendCodePoint(it) } }

/**
 * The model's line, tidied: no quotes or emoji, two sentences at most. Null when too long, empty or touchy, or when it
 * brings in a number the facts do not have (a small model sometimes invents "50 kg" or "10 hours of naps").
 */
fun tidyQuip(text: String, facts: String? = null): String? {
    val t = withoutPictographs(text).replace(EDGES, "").replace(SPACES, " ").trim(' ')
    val kept = t.split(SENTENCE_END).take(2).joinToString(" ").trim(' ')
    if (kept.isEmpty() || kept.length > 160 || touchy(kept)) return null
    if (facts != null) {
        // A number from the facts, or a ratio from them rounded or cut to a whole number ("13.3 reps per beer" said as 13).
        val known = numbers(facts).toMutableSet()
        for (n in numbers(facts)) {
            val x = n.toDouble()
            if (x != Math.floor(x)) { known += Math.round(x).toString(); known += Math.floor(x).toLong().toString() }
        }
        if (numbers(kept).any { it !in known }) return null
    }
    return kept
}

/** The prompt for the line: the rules, then the facts. */
fun quipPrompt(facts: String): String =
    "You are Unhinged, a workout tracker with a dry, deadpan sense of humour. React to this day in one or two short sentences, 15 words at most, in plain words, using the numbers given. " +
        "Be funny about the ratio of training to the rest, never about the person, their body or their weight. No health numbers, no advice, no emojis. " +
        "For example, for \"Off the rails: Pizza ×2. Trained: Running 30 min.\" you might say: Thirty minutes of running, two pizzas. The pizzas won on points.\n" +
        facts

/**
 * The line shown the moment a day is saved: the one written in code, until a model's arrives. Null when nothing went
 * off the rails, or when the words or any thing are touchy, or a note about the body was saved with it (a sore knee):
 * then there is no line at all.
 */
fun firstQuip(stations: List<Station>, classes: List<ClassBlock>, rails: List<OffRail>, words: String, seed: String, bodyNote: Boolean = false): String? {
    if (rails.isEmpty() || bodyNote || touchy(words) || rails.any { touchy(it.name) }) return null
    return fallbackQuip(stations, classes, rails, seed)
}

/**
 * A model's line that arrives after the session was saved: it lands on the session as it is now, so a change made
 * meanwhile is kept. Null when the session is gone or its line is no longer the one written in code at the save.
 */
fun lateQuip(current: Session?, codeLine: String, text: String): Session? =
    if (current == null || current.quip != codeLine) null else current.copy(quip = text)

/**
 * The line of a session that was changed: the line it had while the same things are off the rails and the day is not
 * touchy; otherwise the line written in code afresh, or none.
 */
fun revisedQuip(was: Session, stations: List<Station>, classes: List<ClassBlock>, rails: List<OffRail>, words: String, bodyNote: Boolean): String? {
    if (was.offRails == rails && !was.quip.isNullOrEmpty() && !bodyNote && !touchy(words)) return was.quip
    return firstQuip(stations, classes, rails, words, was.id, bodyNote)
}
