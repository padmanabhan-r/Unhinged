package site.hammerlimbo.unhinged.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

// Sample data offered on first launch, so the app can be seen working before anything is logged.
// Every record is marked as sample, shown as sample, and removed together in one tap.
// The same eight weeks as web/src/lib/sample.ts.

/** To the nearest 2.5 kg, rounding halves up as the web does. */
private fun r25(kg: Double): Double = Math.round(kg / 2.5) * 2.5

/** "60" or "62.5", as it would be typed. */
private fun kg(n: Double): String = if (n == Math.floor(n)) n.toLong().toString() else n.toString()

private val BADMINTON = listOf(60, 90, 75, 60, 120, 60, 90, 75)

/**
 * Eight weeks of training, as days ago, the hour it was logged, and the words as someone would have typed them.
 * Lifts creep up over the weeks, one week is lighter, Saturdays are badminton, and the last week leans on
 * pushing (so Home has something that needs attention). Two lifts reach a new best in the last fortnight.
 */
private fun sampleLines(): List<Triple<Int, Int, String>> {
    val out = mutableListOf<Triple<Int, Int, String>>()
    for (d in 55 downTo 1) {
        val p = (55 - d) / 54.0
        val light = d in 28..34
        val lastWeek = d < 7
        when (d % 7) {
            1 -> out += Triple(
                d, 18,
                if (lastWeek) "bench 5x5 @62.5, ohp 3x8 @32.5, pushdowns 3x12 @25"
                else "bench 4x8 @${kg(r25(55 + 5 * p))}, ohp 3x10 @${kg(r25(27.5 + 2.5 * p))}, laterals 3x15 @8",
            )
            2 -> if (!light) out += Triple(d, 7, "ran 5k in ${Math.round(31 - 3 * p)} min")
            3 -> out += if (!lastWeek) Triple(d, 19, "pull ups 4x6, rows 4x10 @${kg(r25(45 + 7.5 * p))}, curls 3x12 @12${if (d % 14 == 3) ", crunches 3x20" else ""}")
            else Triple(d, 19, "incline 3x10 @20, dips 3x10, pushdowns 3x12 @25")
            5 -> if (!light) out += Triple(
                d, 18,
                if (d < 14) "squat 5x5 @85, rdl 3x10 @70, calf raise 3x15 @50"
                else "squat 5x5 @${kg(r25(70 + 12.5 * p))}, rdl 3x10 @${kg(r25(60 + 7.5 * p))}, calf raise 3x15 @50",
            )
            6 -> out += Triple(d, 11, if (d == 34) "football 1 hr" else "badminton ${BADMINTON[d / 7]} min")
            4 -> if (!lastWeek) {
                if (d % 14 == 4) out += Triple(d, 18, "pilates 50 min, plank 3x60s")
                else if (!light) out += Triple(d, 7, "yoga ${if (d % 21 == 11) 45 else 30} min")
            }
        }
    }
    return out
}

/**
 * The labelled sample sessions: eight weeks ending with a run this morning at 07:10, or half an hour before
 * [time] when it is not yet that late.
 */
fun sampleSessions(today: LocalDate, zone: ZoneId, time: LocalTime = LocalTime.now(zone)): List<Session> {
    val now = LocalDateTime.of(today, time)
    val morning = today.atTime(7, 10)
    val run = if (morning.isBefore(now.minusMinutes(30))) morning else now.minusMinutes(30)
    val all = sampleLines().map { (daysAgo, hour, words) -> today.minusDays(daysAgo.toLong()).atTime(hour, 10) to words } +
        (run to "ran 5k in 27 min")
    return all.mapIndexed { i, (at, words) ->
        val read = readLine(words)
        val stations = read.filterIsInstance<Read.Lift>().map { it.station }
        val classes = read.filterIsInstance<Read.Class>().map { it.block }
        Session(
            id = "sample-${i + 1}", at = at.atZone(zone).toInstant().toString(), words = words, line = sessionLine(stations, classes),
            stations = stations, classes = classes, readBy = ReadBy.RULES, sample = true,
        )
    }
}

/** A session for tomorrow, as the evening suggestion would have written it. */
fun sampleSuggestion(today: LocalDate, zone: ZoneId, time: LocalTime = LocalTime.now(zone)) = Suggestion(
    id = "sample-suggestion",
    forDay = dayKey(today.plusDays(1)),
    at = LocalDateTime.of(today, time).minusHours(1).atZone(zone).toInstant().toString(),
    servedBy = ServedBy.SAMPLE,
    line = Line.STRENGTH,
    why = "Back and biceps were last trained over a week ago. Chest, shoulders and legs have all had a turn since.",
    lifts = listOf(
        PlannedLift("Barbell row", Group.PULL, 4, reps = 10, kg = 50.0),
        PlannedLift("Lat pulldown", Group.PULL, 3, reps = 12, kg = 45.0),
        PlannedLift("Pull-ups", Group.PULL, 3, reps = 8),
        PlannedLift("Face pull", Group.PULL, 3, reps = 15, kg = 20.0),
    ),
)
