package site.hammerlimbo.unhinged.core

import java.time.LocalDate
import java.time.ZoneId

// Sample data offered on first launch, so the app can be seen working before anything is logged.
// Every record is marked as sample, shown as sample, and removed together in one tap.
// The same eight lines as web/src/lib/sample.ts.

/** Days ago, the hour it was logged, and the words as someone would have typed them. */
private val LINES = listOf(
    Triple(12, 18, "bench 4x8 @57.5, ohp 3x10 @27.5, laterals 3x15 @8"),
    Triple(10, 7, "squat 5x5 @75, rdl 3x10 @65, calf raise 3x15 @50"),
    Triple(9, 18, "pilates 50 min"),
    Triple(7, 19, "pull ups 4x6, rows 4x10 @47.5, curls 3x12 @12"),
    Triple(5, 18, "bench 4x8 @60, incline 3x10 @20, pushdowns 3x12 @25"),
    Triple(2, 19, "badminton 1 hr"),
    Triple(4, 7, "ran 5k in 28 min"),
    Triple(3, 18, "squat 5x5 @80, lunges 3x12 @16, leg raises 3x12"),
    Triple(1, 19, "kettlebell class 45 mins, crunches 3x20"),
)

fun sampleSessions(today: LocalDate, zone: ZoneId): List<Session> = LINES.mapIndexed { i, (daysAgo, hour, words) ->
    val at = today.minusDays(daysAgo.toLong()).atTime(hour, 10).atZone(zone).toInstant()
    val read = readLine(words)
    val stations = read.filterIsInstance<Read.Lift>().map { it.station }
    val classes = read.filterIsInstance<Read.Class>().map { it.block }
    Session(
        id = "sample-${i + 1}", at = at.toString(), words = words, line = sessionLine(stations, classes),
        stations = stations, classes = classes, readBy = ReadBy.RULES, sample = true,
    )
}

/** A session for today, as the evening suggestion would have written it. */
fun sampleSuggestion(today: LocalDate, zone: ZoneId) = Suggestion(
    id = "sample-suggestion",
    forDay = dayKey(today),
    at = today.minusDays(1).atTime(21, 0).atZone(zone).toInstant().toString(),
    servedBy = ServedBy.SAMPLE,
    line = Line.STRENGTH,
    why = "Back and biceps were last trained a week ago. Chest, legs and a run have all had a turn since.",
    lifts = listOf(
        PlannedLift("Barbell row", Group.PULL, 4, reps = 10, kg = 50.0),
        PlannedLift("Lat pulldown", Group.PULL, 3, reps = 12, kg = 45.0),
        PlannedLift("Pull-ups", Group.PULL, 3, reps = 8),
        PlannedLift("Face pull", Group.PULL, 3, reps = 15, kg = 20.0),
    ),
)
