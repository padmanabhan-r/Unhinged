package site.hammerlimbo.unhinged.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** The local calendar day a session was saved on. */
fun Session.day(zone: ZoneId): LocalDate = Instant.parse(at).atZone(zone).toLocalDate()

/** The most recent weight logged for a lift, by when the session was saved, or null. */
fun lastWeightFrom(sessions: List<Session>): LastWeight {
    val newestFirst = sessions.sortedByDescending { it.at }
    return { liftName ->
        newestFirst.firstNotNullOfOrNull { s -> s.stations.firstOrNull { it.name == liftName && it.kg != null }?.kg }
    }
}

/** The Monday of the week containing [day]. */
fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** For each line, which weekdays (0 = Monday) had a session in the week containing [today]. */
fun weekStops(sessions: List<Session>, today: LocalDate, zone: ZoneId): Map<Line, List<Int>> {
    val start = weekStart(today)
    val out = Line.entries.associateWith { mutableListOf<Int>() }
    for (s in sessions) {
        val d = s.day(zone)
        val index = ChronoUnit.DAYS.between(start, d).toInt()
        if (index !in 0..6) continue
        val stops = out.getValue(s.line)
        if (index !in stops) stops += index
    }
    return out
}

/** The local calendar day, as YYYY-MM-DD. */
fun dayKey(day: LocalDate): String = day.toString()

private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

/** "Today", "Yesterday", or the date. */
fun dayLabel(day: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(day, today)) {
    0L -> "Today"
    1L -> "Yesterday"
    else -> day.format(DAY_FORMAT)
}

data class DayGroup(val day: LocalDate, val sessions: List<Session>)

/** Sessions newest first, grouped by the local day they were saved on. */
fun byDay(sessions: List<Session>, zone: ZoneId): List<DayGroup> =
    sessions.sortedByDescending { it.at }
        .groupBy { it.day(zone) }
        .map { (day, list) -> DayGroup(day, list) }
        .sortedByDescending { it.day }
