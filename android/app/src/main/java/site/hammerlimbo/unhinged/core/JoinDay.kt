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

/** Sessions to keep changed and the ids to remove, to make the log one session a day; [into] says which kept session each removed one joined. */
data class Folded(val put: List<Session>, val remove: List<String>, val into: Map<String, String> = emptyMap())

/**
 * The log made one session a day, for days saved twice before [joinDay] did it at the save: in time order, each
 * later session joins the first of its day, as a second save would have. Nothing to do when every day has one.
 */
fun foldDays(sessions: List<Session>, zone: ZoneId): Folded {
    val kept = mutableListOf<Session>()
    val changed = linkedSetOf<String>()
    val remove = mutableListOf<String>()
    val into = mutableMapOf<String, String>()
    for (s in sessions.sortedBy { java.time.Instant.parse(it.at) }) {
        val (j, joined) = if (s.rest || s.sample) Joined(s, false) else joinDay(kept, s, zone)
        if (!joined) { kept += s; continue }
        kept[kept.indexOfFirst { it.id == j.id }] = j
        changed += j.id
        remove += s.id
        into[s.id] = j.id
    }
    return Folded(kept.filter { it.id in changed }, remove, into)
}
