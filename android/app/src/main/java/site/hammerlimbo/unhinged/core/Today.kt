package site.hammerlimbo.unhinged.core

import java.time.LocalDate
import java.time.ZoneId

/** What the Today screen has to show. */
sealed interface TodayView {
    data class Plan(val suggestion: Suggestion, val tomorrow: Boolean) : TodayView
    data class Done(val sessions: List<Session>) : TodayView
    data class Empty(val hasHistory: Boolean) : TodayView
}

private fun latestFor(suggestions: List<Suggestion>, day: LocalDate): Suggestion? =
    suggestions.filter { it.forDay == dayKey(day) }.maxByOrNull { it.at }

/**
 * Today's suggested session until something is logged today; after that, tomorrow's once it has been
 * written; otherwise what was done today, or an empty state.
 */
fun todayView(suggestions: List<Suggestion>, sessions: List<Session>, today: LocalDate, zone: ZoneId): TodayView {
    // Only training counts as done: a rest day or a day of things off the rails has no lifts and no activities.
    val loggedToday = sessions.filter { (it.stations.isNotEmpty() || it.classes.isNotEmpty()) && it.day(zone) == today }
    val forToday = latestFor(suggestions, today)
    val forTomorrow = latestFor(suggestions, today.plusDays(1))
    return when {
        forToday != null && loggedToday.isEmpty() -> TodayView.Plan(forToday, tomorrow = false)
        forTomorrow != null -> TodayView.Plan(forTomorrow, tomorrow = true)
        loggedToday.isNotEmpty() -> TodayView.Done(loggedToday)
        else -> TodayView.Empty(hasHistory = sessions.isNotEmpty())
    }
}

/** A planned lift laid on the confirm sheet, ready to be checked and saved as done. */
fun PlannedLift.toStation() = Station(source = "", name = name, group = group, sets = sets, reps = reps, seconds = seconds, kg = kg)
