package site.hammerlimbo.unhinged.core

import java.time.ZoneId

/** A session as it is kept, and whether it joined one already logged that day. */
data class Joined(val session: Session, val joined: Boolean)

/**
 * One log per day: a second save on a day that already has a session joins it. Its lifts, activities and things off
 * the rails are added, its words appended, and the day keeps its first id and time; the line is the whole day's.
 * A rest day and the sample data are left alone. The same as web/src/lib/joinDay.ts.
 */
fun joinDay(sessions: List<Session>, s: Session, zone: ZoneId): Joined {
    val day = s.day(zone)
    val into = sessions.firstOrNull { it.id != s.id && !it.rest && !it.sample && it.day(zone) == day } ?: return Joined(s, false)
    val stations = into.stations + s.stations
    val classes = into.classes + s.classes
    return Joined(
        into.copy(
            words = listOf(into.words, s.words).filter { it.isNotEmpty() }.joinToString(", "),
            line = if (stations.isNotEmpty() || classes.isNotEmpty()) sessionLine(stations, classes) else into.line,
            stations = stations,
            classes = classes,
            offRails = into.offRails + s.offRails,
            quip = s.quip?.takeIf { it.isNotEmpty() } ?: into.quip,
        ),
        true,
    )
}
