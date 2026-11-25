package site.hammerlimbo.unhinged.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

// Days said in words. A line can cover several days ("rested Monday and Tuesday, Saturday bench 4x8 @60, Sunday 5k
// in 28 min"): it is split here, in code, into each day's words and the days that were rest, so each day is read and
// saved on its own. A weekday always means the most recent one, never a day still to come. The same as
// web/src/lib/days.ts, with two differences: a decimal point ("@62.5") does not end a clause, and "this morning" and
// "this evening" are read as today.

private val WEEKDAY = mapOf(
    "sun" to 7, "sunday" to 7, "mon" to 1, "monday" to 1, "tue" to 2, "tues" to 2, "tuesday" to 2,
    "wed" to 3, "weds" to 3, "wednesday" to 3, "thu" to 4, "thur" to 4, "thurs" to 4, "thursday" to 4,
    "fri" to 5, "friday" to 5, "sat" to 6, "saturday" to 6,
)
private val WEEKDAY_WORDS = WEEKDAY.keys.sortedByDescending { it.length }.joinToString("|")

/** Words for today itself. */
private val TODAY_WORDS = setOf("today", "tonight", "this morning", "this evening")

/** A day named in words, with an optional "last", "this" or "on" in front of it. */
private val DAY = Regex(
    "\\b(?:(?:on|last|this)\\s+)?(day before yesterday|yesterday|today|tonight|this morning|this evening|$WEEKDAY_WORDS)\\b",
    RegexOption.IGNORE_CASE,
)

/** A rest day: a break, a day off, nothing done. Only when the words around it hold no number. */
private val REST = Regex(
    "\\b(?:rest(?:ed|ing)?|took (?:a|the) (?:break|day off)|a break|day off|off day|no (?:workout|training|gym)|skipped|did ?n[o']t (?:train|work ?out|go))\\b",
    RegexOption.IGNORE_CASE,
)

/** Words that only say a workout happened, with nothing to count in them. */
private val FILLER = Regex(
    "\\b(?:i|we|did|worked out|work out|trained|training|went to the gym|went|gym|but|and|then|also|on|at|the)\\b",
    RegexOption.IGNORE_CASE,
)

/** Where one clause ends: a comma, a semicolon, a full stop (not the point in "62.5"), "then" or "but". */
private val CLAUSE = Regex("[,;]|(?<!\\d)\\.|\\.(?!\\d)|\\bthen\\b|\\bbut\\b", RegexOption.IGNORE_CASE)

private val PREFIXED = Regex("^(?:(on|last|this)\\s+)?(.+)$")
private val SPACES = Regex("\\s+")
private val EDGES = Regex("^[\\s:,;\\-–—]+|[\\s:,;\\-–—]+$")
private val LEADING_JOIN = Regex("^(?:and|then|but|also)\\s+", RegexOption.IGNORE_CASE)
private val LEADING_DID = Regex("^(?:(?:i|we)\\s+)?(?:did|trained|worked out)\\s+", RegexOption.IGNORE_CASE)
private val NOT_CONTENT = Regex("[^a-z0-9@]", RegexOption.IGNORE_CASE)
private val DIGIT = Regex("\\d")

data class DayPart(
    /** The day, as YYYY-MM-DD. */
    val day: String,
    /** That day's words, to be read like any line. */
    val text: String,
)

data class DaySplit(
    /** Whether the line named any day at all. */
    val named: Boolean,
    /** Each day's words, oldest day first. */
    val parts: List<DayPart>,
    /** Days said to be rest, oldest first. */
    val rests: List<String>,
    /** Days named with nothing to count said about them. */
    val empty: List<String>,
)

/** The date a day word means: the most recent such day, today included; "last" skips today. Null if it is not a day. */
fun resolveDay(phrase: String, today: LocalDate): LocalDate? {
    val p = phrase.trim().lowercase().replace(SPACES, " ")
    if (p in TODAY_WORDS) return today
    val m = PREFIXED.find(p) ?: return null
    val before = m.groupValues[1]
    val word = m.groupValues[2]
    if (word in TODAY_WORDS) return today
    if (word == "yesterday") return today.minusDays(1)
    if (word == "day before yesterday") return today.minusDays(2)
    val wd = WEEKDAY[word] ?: return null
    var ago = (today.dayOfWeek.value - wd + 7) % 7
    if (before == "last" && ago == 0) ago = 7
    return today.minusDays(ago.toLong())
}

/** Days from [day] (YYYY-MM-DD) back to [today]; 0 for today. */
fun daysAgo(day: String, today: LocalDate): Long = ChronoUnit.DAYS.between(LocalDate.parse(day), today)

/**
 * A day put back into words that [splitDays] reads as the same day: "today", "yesterday", a weekday within the
 * last week, "last" and a weekday the week before.
 */
fun phraseFor(day: String, today: LocalDate): String {
    val ago = daysAgo(day, today)
    val name = LocalDate.parse(day).dayOfWeek.getDisplayName(TextStyle.FULL, Locale.UK)
    return when {
        ago <= 0 -> "today"
        ago == 1L -> "yesterday"
        ago < 7 -> name
        else -> "last $name"
    }
}

/**
 * The moment a session on [day] is kept at: [now] for today; for an earlier day, that day at this time of day, or at
 * [hour] o'clock when one is given (a rest day is kept at noon).
 */
fun atOn(day: String, today: LocalDate, zone: ZoneId, now: Instant, hour: Int? = null): String {
    if (day == dayKey(today) && hour == null) return now.toString()
    val t = now.atZone(zone).toLocalTime()
    val time = if (hour != null) LocalTime.of(hour, 0) else LocalTime.of(t.hour, t.minute)
    return LocalDate.parse(day).atTime(time).atZone(zone).toInstant().toString()
}

private fun tidy(s: String): String = s.replace(SPACES, " ").replace(EDGES, "").replace(LEADING_JOIN, "").trim()

/** Splits a line into each day's words and the rest days. A line that names no day is all today. */
fun splitDays(text: String, today: LocalDate): DaySplit {
    val clauses = text.split(CLAUSE).map { it.trim() }.filter { it.isNotEmpty() }
    val parts = mutableListOf<DayPart>()
    val rests = mutableSetOf<String>()
    val empty = mutableSetOf<String>()
    var current = dayKey(today)
    var named = false
    for (clause in clauses) {
        val days = mutableListOf<String>()
        for (m in DAY.findAll(clause)) {
            val d = resolveDay(m.value, today) ?: continue
            if (dayKey(d) !in days) days += dayKey(d)
        }
        if (days.isNotEmpty()) named = true
        val words = tidy(clause.replace(DAY, " "))
        val hasNumber = DIGIT.containsMatchIn(words)
        if (REST.containsMatchIn(clause) && !hasNumber) {
            rests += days.ifEmpty { listOf(current) }
            if (days.isNotEmpty()) current = days.last()
            continue
        }
        val targets = days.ifEmpty { listOf(current) }
        if (days.isNotEmpty()) current = days.last()
        val content = words.replace(FILLER, " ").replace(NOT_CONTENT, "").isNotEmpty()
        if (!content) {
            if (days.isNotEmpty()) empty += targets
            continue
        }
        val said = tidy(words.replace(LEADING_DID, ""))
        for (d in targets) {
            val last = parts.lastOrNull()
            if (last != null && last.day == d) parts[parts.lastIndex] = last.copy(text = "${last.text}, $said")
            else parts += DayPart(d, said)
        }
    }
    // A day that got words after all is not empty; nor is a rest day.
    empty -= parts.map { it.day }.toSet()
    empty -= rests
    // Parts for the same day said apart are joined; then oldest first.
    val joined = LinkedHashMap<String, String>()
    for (p in parts) joined[p.day] = joined[p.day]?.let { "$it, ${p.text}" } ?: p.text
    return DaySplit(
        named = named,
        parts = joined.map { (day, words) -> DayPart(day, words) }.sortedBy { it.day },
        rests = rests.sorted(),
        empty = empty.sorted(),
    )
}

/**
 * The words the readers get. A line about one day only is read exactly as typed: rewriting it (the day dropped, its
 * full stops made commas) left the model listing each lift twice and running out of room. A line that covers several
 * days, or names rest days, is read one day at a time: the first day's words. The same as readingText in
 * web/src/lib/days.ts.
 */
fun readingText(split: DaySplit?, words: String): String {
    if (split == null || !split.named) return words
    val oneDay = split.parts.size == 1 && split.rests.isEmpty() && split.empty.isEmpty()
    return if (oneDay) words else split.parts.firstOrNull()?.text.orEmpty()
}
