package site.hammerlimbo.unhinged.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.math.roundToInt

// How the person is doing, counted in code from saved sessions: the facts behind the line at the top of Home,
// and what looks off. A model may phrase the line, but only from these facts. The same rules as
// web/src/lib/progress.ts; the thresholds are in docs/specs/2026-11-23-home-plan-settings.md.

/** Active days, sets and all minutes on all lines over a stretch of days. */
data class Tally(val activeDays: Int, val sets: Int, val minutes: Int)

/** A usual week: the mean over the full weeks before this one. */
data class Usual(val sets: Double, val minutes: Double)

enum class AttentionKind { MUCH, REST, LOPSIDED, ONE_LINE, NEGLECTED }

/** Something that looks off. An observation, never advice. */
data class Attention(val kind: AttentionKind, val line: Line, val text: String)

data class Progress(
    /** Nothing has been logged at all. */
    val empty: Boolean,
    /** 1 on Monday to 7 on Sunday: how far into the week "so far this week" is. */
    val dayOfWeek: Int,
    /** This calendar week, Monday to now. */
    val week: Tally,
    /** The calendar week before. */
    val lastWeek: Tally,
    /** Null with fewer than two full weeks before this one to go on. */
    val usual: Usual?,
    /** In the order the rules are checked, at most four. */
    val attention: List<Attention>,
)

private const val SHOWN = 4

private fun tally(w: Week) = Tally(w.activeDays, w.sets, w.minutes.values.sum())

/** "80 min", or "2 h" for whole hours from 90 minutes up. The same as fmtMinutes on screen. */
fun minutesText(m: Int): String = if (m < 90 || m % 60 != 0) "$m min" else "${m / 60} h"

private fun Session.active() = stations.isNotEmpty() || classes.isNotEmpty()

/** The lines a session was active on. */
private fun Session.lines(): Set<Line> = buildSet {
    if (stations.isNotEmpty()) add(Line.STRENGTH)
    classes.forEach { add(it.line) }
}

fun progress(sessions: List<Session>, today: LocalDate, zone: ZoneId): Progress {
    val (thisStart, thisEnd) = weekRange(today, 0)
    val thisWeek = weekTotals(sessions, thisStart, thisEnd, zone)
    val (lastStart, lastEnd) = weekRange(today, -1)
    val week = tally(thisWeek)
    val lastWeek = tally(weekTotals(sessions, lastStart, lastEnd, zone))

    // The full weeks before this one, at most four, from the week of the first session on.
    val first = sessions.minOfOrNull { it.day(zone) }
    val usual = if (first == null) null else {
        val firstWeek = weekStart(first)
        val weeks = (1..4).map { weekRange(today, -it) }.filter { (start, _) -> start >= firstWeek }
        if (weeks.size < 2) null else {
            val totals = weeks.map { (s, e) -> weekTotals(sessions, s, e, zone) }
            Usual(totals.sumOf { it.sets }.toDouble() / weeks.size, totals.sumOf { it.minutes.values.sum() }.toDouble() / weeks.size)
        }
    }

    // Which lines were active on each local day.
    val linesByDay = HashMap<LocalDate, MutableSet<Line>>()
    for (s in sessions) if (s.active()) linesByDay.getOrPut(s.day(zone)) { mutableSetOf() } += s.lines()
    fun lastDays(n: Int) = (0 until n).map { today.minusDays(it.toLong()) }

    val out = mutableListOf<Attention>()

    // 1 and 2: far more than a usual week.
    if (usual != null && usual.sets >= 10 && week.sets > 1.5 * usual.sets) {
        out += Attention(AttentionKind.MUCH, Line.STRENGTH, "${week.sets} sets so far this week, against about ${usual.sets.roundToInt()} in a usual week")
    }
    if (usual != null && usual.minutes >= 60 && week.minutes > 1.5 * usual.minutes) {
        val line = Line.entries.maxBy { thisWeek.minutes.getValue(it) }
        val about = (usual.minutes / 5).roundToInt() * 5
        out += Attention(AttentionKind.MUCH, line, "${minutesText(week.minutes)} so far this week, against about ${minutesText(about)} in a usual week")
    }

    // 3: something on each of the last seven days.
    val seven = lastDays(7)
    if (seven.all { linesByDay[it]?.isNotEmpty() == true }) {
        val line = Line.entries.maxBy { l -> seven.count { linesByDay[it]?.contains(l) == true } }
        out += Attention(AttentionKind.REST, line, "Something logged on each of the last 7 days, with no rest day")
    }

    // 4: far more push than pull, or the other way round.
    val push = thisWeek.groups.getValue(Group.PUSH)
    val pull = thisWeek.groups.getValue(Group.PULL)
    val hi = maxOf(push, pull)
    val lo = minOf(push, pull)
    if (hi >= 8 && hi >= 2 * lo) out += Attention(AttentionKind.LOPSIDED, Line.STRENGTH, "Push $push sets, pull $pull this week: lopsided")

    // 5: two weeks on a single line.
    val fourteen = lastDays(14)
    val activeIn14 = fourteen.mapNotNull { linesByDay[it]?.takeIf { l -> l.isNotEmpty() } }
    val linesIn14 = activeIn14.flatten().toSet()
    if (activeIn14.size >= 4 && linesIn14.size == 1) {
        val line = linesIn14.single()
        out += Attention(AttentionKind.ONE_LINE, line, "Only ${line.label} in the last two weeks")
    }

    // 6: a part of the body left behind, while strength is being trained.
    val since = daysSince(sessions, today, zone)
    val strengthSince = since.lines[Line.STRENGTH]
    if (strengthSince != null && strengthSince <= 7) {
        val strengthDays14 = fourteen.count { linesByDay[it]?.contains(Line.STRENGTH) == true }
        for (g in Group.entries) {
            val last = MUSCLES.getValue(g).mapNotNull { since.muscles[it] }.minOrNull()
            when {
                last != null && last > 7 -> out += Attention(AttentionKind.NEGLECTED, Line.STRENGTH, "${g.label}: last trained $last days ago")
                last == null && strengthDays14 >= 3 -> out += Attention(AttentionKind.NEGLECTED, Line.STRENGTH, "${g.label}: none logged yet")
            }
        }
    }

    return Progress(sessions.isEmpty(), today.dayOfWeek.value, week, lastWeek, usual, out.take(SHOWN))
}

private fun days(n: Int) = if (n == 1) "1 active day" else "$n active days"

/** The line at the top of Home, written by code. Also what stands in when no model can phrase it. Null when nothing is logged. */
fun progressLine(p: Progress): String? {
    if (p.empty) return null
    if (p.week.activeDays == 0) {
        return "Nothing logged yet this week." + if (p.lastWeek.activeDays > 0) " Last week: ${days(p.lastWeek.activeDays)}." else ""
    }
    val against = if (p.lastWeek.activeDays > 0) ", against ${p.lastWeek.activeDays} last week" else ""
    val then = p.attention.firstOrNull()?.let { " ${it.text}." } ?: " Nothing looks off."
    return "${days(p.week.activeDays)} so far this week$against.$then"
}

/**
 * The facts a model is given to phrase the line, one per line, each starting "- ", in the same words as the web
 * app. Counts only: no body note is ever in here, because this may go to the cloud.
 */
fun progressFacts(p: Progress): String = buildList {
    // What looks off comes first: small on-device models give most weight to the first lines they read.
    if (p.attention.isEmpty()) add("Nothing looks off") else p.attention.forEach { add("Worth a look: ${it.text}") }
    add("Today is day ${p.dayOfWeek} of 7 of the week (the week starts on Monday)")
    add("Active days so far this week: ${p.week.activeDays} (last week: ${p.lastWeek.activeDays})")
    add("Sets lifted so far this week: ${p.week.sets} (last week: ${p.lastWeek.sets})")
    add("Minutes of timed activity so far this week: ${p.week.minutes} (last week: ${p.lastWeek.minutes})")
    p.usual?.let { add("A usual week: about ${it.sets.roundToInt()} sets and ${it.minutes.roundToInt()} minutes") }
}.joinToString("\n") { "- $it" }

const val SUMMARY_RULES =
    "You write the one-line summary at the top of a workout log. In one or two short sentences, under 35 words, " +
        "say how this person's training is going, using only the facts below. Plain, warm and direct, like a training " +
        "partner. Do not add numbers or facts that are not listed. No medical advice, no diagnosis, no mention of pain " +
        "or injury. No greeting, no emoji, no quotation marks. Early in the week, low numbers so far are normal: do not " +
        "call them a drop. When a fact starts with Worth a look, your first sentence must say what it is."

/** The whole prompt for the summary. */
fun summaryPrompt(facts: String): String = "$SUMMARY_RULES\n\nFacts:\n$facts"

/** A model's summary as it can be shown, or null when it does not fit (empty, or over 300 characters). */
fun cleanSummary(text: String?): String? {
    val t = text.orEmpty().trim().trim('"', '\'', '“', '”', '‘', '’', '`', ' ', '\n').trim()
    return t.takeIf { it.length in 1..300 }
}

/** The key a summary is kept under: it changes whenever the facts or the rules do. */
fun summaryKey(facts: String): String = (SUMMARY_RULES + facts).hashCode().toString(16)

/** A summary a model wrote, kept so it is not asked for again until the facts change. */
@kotlinx.serialization.Serializable
data class KeptSummary(val key: String, val text: String, /** "on-device" or "cloud". */ val served: String, val at: String)

/* ---------------------------------------------------------------- drafting tomorrow's session */

/**
 * A session the person wrote or changed on the Log screen, kept as the session suggested for [day]. Lifts come
 * from the stations, activities from the classes. [from] is the session it started from, if any.
 */
fun draftSuggestion(
    stations: List<Station>,
    classes: List<ClassBlock>,
    day: LocalDate,
    from: Suggestion?,
    now: Instant = Instant.now(),
    id: String = UUID.randomUUID().toString(),
): Suggestion? {
    val lifts = stations.filter { it.name.isNotEmpty() }
    val activities = classes.filter { it.name.isNotEmpty() }
    if (lifts.isEmpty() && activities.isEmpty()) return null
    return Suggestion(
        id = id,
        forDay = dayKey(day),
        at = now.toString(),
        servedBy = ServedBy.YOU,
        line = if (lifts.isNotEmpty()) Line.STRENGTH else activities.first().line,
        lifts = lifts.map { PlannedLift(it.name, it.group, it.sets, it.reps, it.seconds, it.kg) },
        why = if (from != null) "Edited by you." else "Set by you.",
        activities = activities.map { PlannedActivity(it.name, it.minutes, it.line) },
    )
}

/** The days between [day] and [today]: 0 today, 1 tomorrow. */
fun daysAhead(day: LocalDate, today: LocalDate): Long = ChronoUnit.DAYS.between(today, day)
