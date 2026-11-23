package site.hammerlimbo.unhinged.core

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

// Every number on the dials and the Insights screen is counted here, in code. No model is involved.
// A port of web/src/lib/insights.ts.

/** Monday to the next Monday. [offset] 0 is this week, -1 the week before. */
fun weekRange(today: LocalDate, offset: Int = 0): Pair<LocalDate, LocalDate> {
    val start = weekStart(today).plusWeeks(offset.toLong())
    return start to start.plusWeeks(1)
}

/** One activity done in a week: how many times, and for how long in total. */
data class ActivityRow(val name: String, val count: Int, val minutes: Int)

data class Week(
    /** Sets per muscle. */
    val muscles: Map<Muscle, Int>,
    /** Sets per part of the body. */
    val groups: Map<Group, Int>,
    /** Sets from lifts the table does not know. */
    val otherSets: Int,
    /** All sets lifted. */
    val sets: Int,
    /** Minutes logged as time on each line: runs, games, classes. */
    val minutes: Map<Line, Int>,
    /** How many different days each line was active. */
    val days: Map<Line, Int>,
    /** How many different days had anything logged. */
    val activeDays: Int,
    /** What was done as time on each line, longest first. */
    val activities: Map<Line, List<ActivityRow>>,
    val sessions: Int,
)

/** Everything logged from [start] up to but not including [end], by line, by part of the body and by muscle. */
fun weekTotals(sessions: List<Session>, start: LocalDate, end: LocalDate, zone: ZoneId): Week {
    val muscles = Muscle.entries.associateWith { 0 }.toMutableMap()
    val groups = Group.entries.associateWith { 0 }.toMutableMap()
    val minutes = Line.entries.associateWith { 0 }.toMutableMap()
    val days = Line.entries.associateWith { mutableSetOf<LocalDate>() }
    val allDays = mutableSetOf<LocalDate>()
    val rows = Line.entries.associateWith { LinkedHashMap<String, ActivityRow>() }
    var otherSets = 0
    var sets = 0
    var count = 0
    for (s in sessions) {
        val d = s.day(zone)
        if (d < start || d >= end) continue
        count++
        if (s.stations.isNotEmpty() || s.classes.isNotEmpty()) allDays += d
        for (st in s.stations) {
            sets += st.sets
            days.getValue(Line.STRENGTH) += d
            if (st.group != null) groups[st.group] = groups.getValue(st.group) + st.sets else otherSets += st.sets
            muscleOf(st.name)?.let { muscles[it] = muscles.getValue(it) + st.sets }
        }
        for (c in s.classes) {
            minutes[c.line] = minutes.getValue(c.line) + c.minutes
            days.getValue(c.line) += d
            val row = rows.getValue(c.line)[c.name] ?: ActivityRow(c.name, 0, 0)
            rows.getValue(c.line)[c.name] = row.copy(count = row.count + 1, minutes = row.minutes + c.minutes)
        }
    }
    return Week(
        muscles, groups, otherSets, sets, minutes,
        days = days.mapValues { it.value.size },
        activeDays = allDays.size,
        activities = rows.mapValues { (_, r) -> r.values.sortedWith(compareByDescending<ActivityRow> { it.minutes }.thenBy { it.name }) },
        sessions = count,
    )
}

/** What one dial shows. */
data class Dial(
    /** Sets for Strength, minutes for the other three. Strength shows minutes when it was only logged as time. */
    val value: Int,
    val inMinutes: Boolean,
    /** How many of the week's seven days this line was active. */
    val days: Int,
) {
    /** The ring: [days] out of seven. */
    val filled: Float get() = days / 7f
    val unit: String get() = if (inMinutes) "min" else if (value == 1) "set" else "sets"
}

/**
 * One dial per line. The number is what was done on it this week; the ring fills by how many of the
 * seven days it was active. That is a real fraction of the week, not progress toward a target.
 */
fun lineDials(week: Week): Map<Line, Dial> = Line.entries.associateWith { line ->
    val timed = line != Line.STRENGTH || (week.sets == 0 && week.minutes.getValue(Line.STRENGTH) > 0)
    Dial(if (timed) week.minutes.getValue(line) else week.sets, timed, week.days.getValue(line))
}

/** The dials for the week containing [today], or an earlier one with a negative [offset]. */
fun lineDials(sessions: List<Session>, today: LocalDate, zone: ZoneId, offset: Int = 0): Map<Line, Dial> {
    val (start, end) = weekRange(today, offset)
    return lineDials(weekTotals(sessions, start, end, zone))
}

data class Since(
    /** Whole calendar days since each muscle was last trained: 0 is today, null is never. */
    val muscles: Map<Muscle, Int?>,
    /** The same for each line, counting anything logged on it. */
    val lines: Map<Line, Int?>,
)

fun daysSince(sessions: List<Session>, today: LocalDate, zone: ZoneId): Since {
    val muscles = Muscle.entries.associateWith<Muscle, Int?> { null }.toMutableMap()
    val lines = Line.entries.associateWith<Line, Int?> { null }.toMutableMap()
    fun sooner(cur: Int?, days: Int) = if (cur == null || days < cur) days else cur
    for (s in sessions) {
        val days = ChronoUnit.DAYS.between(s.day(zone), today).toInt()
        if (days < 0) continue
        for (st in s.stations) {
            lines[Line.STRENGTH] = sooner(lines[Line.STRENGTH], days)
            muscleOf(st.name)?.let { muscles[it] = sooner(muscles[it], days) }
        }
        for (c in s.classes) lines[c.line] = sooner(lines[c.line], days)
    }
    return Since(muscles, lines)
}

enum class BestBy { KG, REPS, SECONDS }

data class Best(
    val name: String,
    val group: Group?,
    /** What makes it the best: the heaviest weight, or for an unweighted lift the most reps or the longest hold. */
    val by: BestBy,
    val kg: Double?,
    val reps: Int?,
    val seconds: Int?,
    /** When it was set, as an ISO timestamp. */
    val at: String,
)

/** Whether effort [a] beats effort [b] of the same lift. */
fun beats(a: Best, b: Best): Boolean {
    // A weighted effort always outranks an unweighted one of the same lift.
    if (a.by == BestBy.KG || b.by == BestBy.KG) {
        val ak = if (a.by == BestBy.KG) a.kg!! else -1.0
        val bk = if (b.by == BestBy.KG) b.kg!! else -1.0
        if (ak != bk) return ak > bk
        return (a.reps ?: 0) > (b.reps ?: 0)
    }
    if (a.by != b.by) return false
    return if (a.by == BestBy.SECONDS) (a.seconds ?: 0) > (b.seconds ?: 0) else (a.reps ?: 0) > (b.reps ?: 0)
}

/**
 * The best logged effort for each lift: the heaviest weight (more reps breaks a tie), or for a lift never
 * logged with weight, the most reps or the longest hold. Newest first.
 */
fun bestLifts(sessions: List<Session>): List<Best> {
    val best = LinkedHashMap<String, Best>()
    for (s in sessions.sortedBy { it.at }) {
        for (st in s.stations) {
            val by = when {
                st.kg != null && st.kg > 0 -> BestBy.KG
                st.seconds != null -> BestBy.SECONDS
                else -> BestBy.REPS
            }
            val next = Best(st.name, st.group, by, st.kg, st.reps, st.seconds, s.at)
            val cur = best[st.name]
            if (cur == null || beats(next, cur)) best[st.name] = next
        }
    }
    return best.values.sortedWith(compareByDescending<Best> { it.at }.thenBy { it.name })
}
