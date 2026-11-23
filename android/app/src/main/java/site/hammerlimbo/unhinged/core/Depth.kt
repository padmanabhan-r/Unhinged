package site.hammerlimbo.unhinged.core

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

// The numbers behind the line pages, the lift pages and "your usual". All counted here; no model is involved.
// A port of web/src/lib/depth.ts.

/** What a usual week holds: the average of up to four complete weeks before this one. */
data class UsualWeek(
    /** How many complete weeks it is the average of (two to four). */
    val weeks: Int,
    /** Sets for Strength, minutes for the other three, per week. */
    val line: Map<Line, Double>,
    /** Active days on each line, per week. */
    val days: Map<Line, Double>,
    /** Sets per part of the body, per week. */
    val groups: Map<Group, Double>,
    /** The lowest and highest week of the ones averaged, per line, for the band behind a chart. */
    val range: Map<Line, Pair<Int, Int>>,
)

/** The amount a dial or a chart counts on a line: sets on Strength, minutes on the others. */
fun Week.amount(line: Line): Int = if (line == Line.STRENGTH) sets else minutes.getValue(line)

/**
 * The usual week, from the complete weeks before the one holding [today] (up to four, and none before the first
 * session). Null until there are two such weeks: one week is not a usual.
 */
fun usual(sessions: List<Session>, today: LocalDate, zone: ZoneId): UsualWeek? {
    val first = sessions.minByOrNull { it.at } ?: return null
    val firstWeek = weekStart(first.day(zone))
    val weeks = (1..4).mapNotNull { k ->
        val (start, end) = weekRange(today, -k)
        if (start >= firstWeek) weekTotals(sessions, start, end, zone) else null
    }
    if (weeks.size < 2) return null
    fun avg(f: (Week) -> Int) = weeks.sumOf(f).toDouble() / weeks.size
    return UsualWeek(
        weeks = weeks.size,
        line = Line.entries.associateWith { l -> avg { it.amount(l) } },
        days = Line.entries.associateWith { l -> avg { it.days.getValue(l) } },
        groups = Group.entries.associateWith { g -> avg { it.groups.getValue(g) } },
        range = Line.entries.associateWith { l -> weeks.minOf { it.amount(l) } to weeks.maxOf { it.amount(l) } },
    )
}

/** Above, below or about the usual: more than 10% either way counts. Shown as a glyph, never as green or red. */
enum class Against(val glyph: String, val word: String) { ABOVE("▲", "above"), BELOW("▼", "below"), ABOUT("–", "about") }

fun against(value: Double, usual: Double): Against = when {
    usual == 0.0 -> if (value > 0) Against.ABOVE else Against.ABOUT
    value > usual * 1.1 -> Against.ABOVE
    value < usual * 0.9 -> Against.BELOW
    else -> Against.ABOUT
}

/** A usual amount as shown: whole numbers, minutes to the nearest five. */
fun roundUsual(value: Double, line: Line): Int =
    if (line == Line.STRENGTH) Math.round(value).toInt() else (Math.round(value / 5) * 5).toInt()

/** One week on a line page's chart. */
data class WeekBar(val start: LocalDate, val value: Int, val days: Int)

/** The last [count] weeks on a line, oldest first, ending with the week [offset] from the one holding [today]. */
fun weeksOn(sessions: List<Session>, today: LocalDate, zone: ZoneId, line: Line, count: Int = 8, offset: Int = 0): List<WeekBar> =
    (count - 1 downTo 0).map { k ->
        val (start, end) = weekRange(today, offset - k)
        val w = weekTotals(sessions, start, end, zone)
        WeekBar(start, w.amount(line), w.days.getValue(line))
    }

/** Estimated one-rep max (Epley), only from sets of ten reps or fewer, to the nearest 0.5 kg. */
fun oneRepMax(kg: Double?, reps: Int?): Double? {
    if (kg == null || kg <= 0 || reps == null || reps < 1 || reps > 10) return null
    return Math.round(kg * (1 + reps / 30.0) * 2) / 2.0
}

/** One time a lift was logged. */
data class LiftEntry(
    val at: String,
    val station: Station,
    /** The top set's estimated one-rep max, when it can be estimated. */
    val e1rm: Double?,
    /** Since the time before: "+2.5 KG", "−1 SET", "SAME", or null for the first. */
    val change: String?,
)

private fun same(a: String, b: String) = a.equals(b, ignoreCase = true)

/** Heavier, or as heavy with more reps. */
private fun Station.outranks(o: Station) = (kg ?: 0.0) > (o.kg ?: 0.0) || ((kg ?: 0.0) == (o.kg ?: 0.0) && (reps ?: 0) > (o.reps ?: 0))

/** Every time a lift was logged, oldest first (one entry per session: the heaviest station of that lift). */
fun liftHistory(sessions: List<Session>, name: String): List<LiftEntry> {
    val out = mutableListOf<LiftEntry>()
    for (s in sessions.sortedBy { it.at }) {
        val sts = s.stations.filter { same(it.name, name) }
        if (sts.isEmpty()) continue
        val top = sts.reduce { a, b -> if (b.outranks(a)) b else a }
        val prev = out.lastOrNull()?.station
        out += LiftEntry(s.at, top, oneRepMax(top.kg, top.reps), prev?.let { changeSince(it, top) })
    }
    return out
}

private fun changeSince(a: Station, b: Station): String {
    fun fmt(n: Double) = if (n == Math.floor(n)) n.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, n)
    val ak = a.kg ?: 0.0
    val bk = b.kg ?: 0.0
    if (ak != bk) return "${if (bk > ak) "+" else "−"}${fmt(abs(bk - ak))} KG"
    if (a.sets != b.sets) {
        val d = abs(b.sets - a.sets)
        return "${if (b.sets > a.sets) "+" else "−"}$d ${if (d == 1) "SET" else "SETS"}"
    }
    val ar = a.reps ?: 0
    val br = b.reps ?: 0
    if (ar != br) return "${if (br > ar) "+" else "−"}${abs(br - ar)} REPS"
    return "SAME"
}

/** A lift on the Strength page: how often it was logged in the weeks shown, and its top set. */
data class LiftRowData(val name: String, val group: Group?, val times: Int, val top: Station, val last: String)

/** Every lift logged on Strength in the last [weeks] weeks, most recently logged first. */
fun liftsOn(sessions: List<Session>, today: LocalDate, zone: ZoneId, weeks: Int = 8): List<LiftRowData> {
    val since = weekRange(today, -(weeks - 1)).first
    val rows = LinkedHashMap<String, LiftRowData>()
    for (s in sessions.sortedBy { it.at }) {
        if (s.day(zone) < since) continue
        val seen = mutableSetOf<String>()
        for (st in s.stations) {
            val key = st.name.lowercase()
            var row = rows[key] ?: LiftRowData(st.name, st.group, 0, st, s.at)
            if (key !in seen) row = row.copy(times = row.times + 1)
            seen += key
            if (st.outranks(row.top)) row = row.copy(top = st)
            rows[key] = row.copy(last = s.at)
        }
    }
    return rows.values.sortedWith(compareByDescending<LiftRowData> { it.last }.thenBy { it.name })
}

/** The three best sets of a lift, best first: heaviest, then most reps. */
fun bestSets(history: List<LiftEntry>): List<LiftEntry> = history.sortedWith(
    compareByDescending<LiftEntry> { it.station.kg ?: 0.0 }
        .thenByDescending { it.station.reps ?: 0 }
        .thenByDescending { it.station.seconds ?: 0 }
        .thenBy { it.at },
).take(3)

/**
 * The lifts in [session] that beat everything logged before it. A first time is not a new best: there was
 * nothing to beat.
 */
fun newBests(session: Session, before: List<Session>): List<String> {
    val earlier = before.filter { it.id != session.id && it.at < session.at }
    val was = bestLifts(earlier).associateBy { it.name.lowercase() }
    val out = LinkedHashSet<String>()
    for (st in session.stations) {
        val prev = was[st.name.lowercase()] ?: continue
        val by = when {
            st.kg != null && st.kg > 0 -> BestBy.KG
            st.seconds != null -> BestBy.SECONDS
            else -> BestBy.REPS
        }
        if (beats(Best(st.name, st.group, by, st.kg, st.reps, st.seconds, session.at), prev)) out += st.name
    }
    return out.toList()
}

/**
 * For every session, the lifts in it that beat everything logged before it: [newBests] for each, counted in one
 * pass through time, for a list as long as History.
 */
fun bestsBySession(sessions: List<Session>): Map<String, Set<String>> {
    val best = HashMap<String, Best>()
    val out = HashMap<String, Set<String>>()
    // Sessions saved at the same moment do not count against each other, as in newBests.
    for ((_, same) in sessions.sortedBy { it.at }.groupBy { it.at }) {
        val found = same.associate { s ->
            s.id to s.stations.mapNotNull { st ->
                val prev = best[st.name.lowercase()] ?: return@mapNotNull null
                val by = when {
                    st.kg != null && st.kg > 0 -> BestBy.KG
                    st.seconds != null -> BestBy.SECONDS
                    else -> BestBy.REPS
                }
                if (beats(Best(st.name, st.group, by, st.kg, st.reps, st.seconds, s.at), prev)) st.name.lowercase() else null
            }.toSet()
        }
        out += found
        for (s in same) for (st in s.stations) {
            val by = when {
                st.kg != null && st.kg > 0 -> BestBy.KG
                st.seconds != null -> BestBy.SECONDS
                else -> BestBy.REPS
            }
            val next = Best(st.name, st.group, by, st.kg, st.reps, st.seconds, s.at)
            val key = st.name.lowercase()
            val cur = best[key]
            if (cur == null || beats(next, cur)) best[key] = next
        }
    }
    return out
}
