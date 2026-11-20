package site.hammerlimbo.unhinged.core

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

// Every number on the Insights screen is counted here, in code. No model is involved.
// A port of web/src/lib/insights.ts.

/** Monday to the next Monday. [offset] 0 is this week, -1 the week before. */
fun weekRange(today: LocalDate, offset: Int = 0): Pair<LocalDate, LocalDate> {
    val start = weekStart(today).plusWeeks(offset.toLong())
    return start to start.plusWeeks(1)
}

data class WeekSets(
    /** Sets per muscle. */
    val muscles: Map<Muscle, Int>,
    /** Sets per line, including lifts whose muscle is not known. */
    val lines: Map<Line, Int>,
    /** Sets on each line from lifts whose muscle is not known. */
    val other: Map<Line, Int>,
    val sets: Int,
    val sessions: Int,
)

/** Sets logged from [start] up to but not including [end], by muscle and by line. */
fun setsInRange(sessions: List<Session>, start: LocalDate, end: LocalDate, zone: ZoneId): WeekSets {
    val muscles = Muscle.entries.associateWith { 0 }.toMutableMap()
    val lines = Line.entries.associateWith { 0 }.toMutableMap()
    val other = Line.entries.associateWith { 0 }.toMutableMap()
    var sets = 0
    var count = 0
    for (s in sessions) {
        val d = s.day(zone)
        if (d < start || d >= end) continue
        count++
        for (st in s.stations) {
            sets += st.sets
            lines[st.line] = lines.getValue(st.line) + st.sets
            val m = muscleOf(st.name)
            if (m != null) muscles[m] = muscles.getValue(m) + st.sets
            else other[st.line] = other.getValue(st.line) + st.sets
        }
    }
    return WeekSets(muscles, lines, other, sets, count)
}

data class LineDial(val sets: Int, val covered: Float)

/**
 * For each line's dial: the sets logged on it, and how much of the line was covered, as the share of its
 * muscles that were trained at least once (Push has three: train two and the ring is two-thirds full).
 */
fun lineDials(week: WeekSets): Map<Line, LineDial> = Line.entries.associateWith { line ->
    val muscles = MUSCLES.getValue(line)
    val trained = muscles.count { week.muscles.getValue(it) > 0 }
    LineDial(week.lines.getValue(line), trained.toFloat() / muscles.size)
}

/** The dials for the week containing [today], or an earlier one with a negative [offset]. */
fun lineDials(sessions: List<Session>, today: LocalDate, zone: ZoneId, offset: Int = 0): Map<Line, LineDial> {
    val (start, end) = weekRange(today, offset)
    return lineDials(setsInRange(sessions, start, end, zone))
}

/** Whole calendar days since each muscle was last trained: 0 is today, null is never. */
fun daysSince(sessions: List<Session>, today: LocalDate, zone: ZoneId): Map<Muscle, Int?> {
    val out = Muscle.entries.associateWith<Muscle, Int?> { null }.toMutableMap()
    for (s in sessions) {
        val days = ChronoUnit.DAYS.between(s.day(zone), today).toInt()
        if (days < 0) continue
        for (st in s.stations) {
            val m = muscleOf(st.name) ?: continue
            val cur = out[m]
            if (cur == null || days < cur) out[m] = days
        }
    }
    return out
}

enum class BestBy { KG, REPS, SECONDS }

data class Best(
    val name: String,
    val line: Line,
    /** What makes it the best: the heaviest weight, or for an unweighted lift the most reps or the longest hold. */
    val by: BestBy,
    val kg: Double?,
    val reps: Int?,
    val seconds: Int?,
    /** When it was set, as an ISO timestamp. */
    val at: String,
)

private fun beats(a: Best, b: Best): Boolean {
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
            val next = Best(st.name, st.line, by, st.kg, st.reps, st.seconds, s.at)
            val cur = best[st.name]
            if (cur == null || beats(next, cur)) best[st.name] = next
        }
    }
    return best.values.sortedWith(compareByDescending<Best> { it.at }.thenBy { it.name })
}

data class ClassRow(val name: String, val line: Line, val count: Int, val minutes: Int)
data class ClassTotals(val count: Int, val minutes: Int, val byName: List<ClassRow>)

/** Classes logged from [start] up to but not including [end]. */
fun classesInRange(sessions: List<Session>, start: LocalDate, end: LocalDate, zone: ZoneId): ClassTotals {
    val rows = LinkedHashMap<String, ClassRow>()
    for (s in sessions) {
        val d = s.day(zone)
        if (d < start || d >= end) continue
        for (c in s.classes) {
            val row = rows[c.name] ?: ClassRow(c.name, c.line, 0, 0)
            rows[c.name] = row.copy(count = row.count + 1, minutes = row.minutes + c.minutes)
        }
    }
    val sorted = rows.values.sortedWith(compareByDescending<ClassRow> { it.minutes }.thenBy { it.name })
    return ClassTotals(sorted.sumOf { it.count }, sorted.sumOf { it.minutes }, sorted)
}
