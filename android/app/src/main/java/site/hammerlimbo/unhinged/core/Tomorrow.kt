package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

// Tomorrow's session. The facts about the last four weeks are counted here in code; the model only chooses
// what to do next from them. Weights come from the person's own history, never from the model.
// Kept in step with web/src/lib/tomorrow.ts.

data class LineCount(val days: Int, val since: Int?, val minutes: Int, val sets: Int)
data class GroupCount(val sets7: Int, val sets28: Int, val since: Int?)
data class LiftSeen(val name: String, val group: Group?, val lastKg: Double?, val lastReps: Int?, val since: Int)
data class ActivitySeen(val name: String, val line: Line, val times: Int, val minutes: Int)

data class Digest(
    val activeDays: Int,
    val daysSinceAny: Int?,
    val lines: Map<Line, LineCount>,
    val groups: Map<Group, GroupCount>,
    val lifts: List<LiftSeen>,
    val activities: List<ActivitySeen>,
)

/** Counts the last 28 days. Body notes are not part of this: they never leave the device. */
fun digest(sessions: List<Session>, today: LocalDate, zone: ZoneId): Digest {
    val recent = sessions.mapNotNull { s -> ChronoUnit.DAYS.between(s.day(zone), today).toInt().takeIf { it in 0..27 }?.let { it to s } }
        .sortedByDescending { it.second.at }
    val lineDays = Line.entries.associateWith { mutableSetOf<Int>() }
    val lineSince = Line.entries.associateWith<Line, Int?> { null }.toMutableMap()
    val lineMinutes = Line.entries.associateWith { 0 }.toMutableMap()
    val lineSets = Line.entries.associateWith { 0 }.toMutableMap()
    val g7 = Group.entries.associateWith { 0 }.toMutableMap()
    val g28 = Group.entries.associateWith { 0 }.toMutableMap()
    val gSince = Group.entries.associateWith<Group, Int?> { null }.toMutableMap()
    val days = mutableSetOf<Int>()
    val lifts = LinkedHashMap<String, LiftSeen>()
    val acts = LinkedHashMap<String, ActivitySeen>()
    var since: Int? = null
    fun sooner(cur: Int?, d: Int) = if (cur == null || d < cur) d else cur
    for ((d, s) in recent) {
        if (s.stations.isNotEmpty() || s.classes.isNotEmpty()) { days += d; since = sooner(since, d) }
        for (st in s.stations) {
            lineDays.getValue(Line.STRENGTH) += d
            lineSince[Line.STRENGTH] = sooner(lineSince[Line.STRENGTH], d)
            lineSets[Line.STRENGTH] = lineSets.getValue(Line.STRENGTH) + st.sets
            st.group?.let { g ->
                g28[g] = g28.getValue(g) + st.sets
                if (d < 7) g7[g] = g7.getValue(g) + st.sets
                gSince[g] = sooner(gSince[g], d)
            }
            if (st.name !in lifts) lifts[st.name] = LiftSeen(st.name, st.group, st.kg, st.reps, d)
        }
        for (c in s.classes) {
            lineDays.getValue(c.line) += d
            lineSince[c.line] = sooner(lineSince[c.line], d)
            lineMinutes[c.line] = lineMinutes.getValue(c.line) + c.minutes
            val a = acts[c.name] ?: ActivitySeen(c.name, c.line, 0, 0)
            acts[c.name] = a.copy(times = a.times + 1, minutes = a.minutes + c.minutes)
        }
    }
    return Digest(
        activeDays = days.size,
        daysSinceAny = since,
        lines = Line.entries.associateWith { LineCount(lineDays.getValue(it).size, lineSince[it], lineMinutes.getValue(it), lineSets.getValue(it)) },
        groups = Group.entries.associateWith { GroupCount(g7.getValue(it), g28.getValue(it), gSince[it]) },
        lifts = lifts.values.toList(),
        activities = acts.values.toList(),
    )
}

private fun ago(d: Int?) = if (d == null) "never" else "$d days ago"
private val Line.key get() = name.lowercase()
private val Group.key get() = name.lowercase()

/**
 * The facts the planner sees, in plain lines, after its instructions (the same words as the web; they can be
 * changed from Remote Config). No names, no body notes, no dates: only counts.
 */
fun planPrompt(d: Digest, instructions: String = DEFAULT_SETTINGS.planInstructions, plan: Plan? = null): String = listOfNotNull(
    instructions,
    // The answer is read the day before and in the gym the next day, so its reason names no day.
    "The session is for tomorrow, and every \"days ago\" below counts back from today. In \"why\", give the reason without the words today, yesterday or tomorrow: it is read both the day before and on the day.",
    "Active ${d.activeDays} of the last 28 days; last session ${d.daysSinceAny?.let { "$it days ago" } ?: "never"}.",
    // Only the lines the person uses: a line with nothing logged is not "rested", and was read as if it were.
    "Lines: " + Line.entries.filter { d.lines.getValue(it).since != null }.joinToString("; ") { "${it.key}: ${d.lines.getValue(it).days} days in 4 weeks, last ${ago(d.lines.getValue(it).since)}" }.ifEmpty { "none yet" },
    // Only the parts trained: "core: last never" read as "rested longest", and a plank came back for someone who had
    // never done one.
    "Strength by part of the body: " + Group.entries.filter { d.groups.getValue(it).since != null }.joinToString("; ") { val g = d.groups.getValue(it); "${it.key}: ${g.sets7} sets this week, ${g.sets28} in 4 weeks, last ${ago(g.since)}" }.ifEmpty { "none yet" },
    "Lifts done: " + (d.lifts.take(20).joinToString("; ") { "${it.name} (${it.group?.key ?: "other"}) ${it.lastReps ?: ""} reps, ${it.since} days ago" }.ifEmpty { "none" }),
    "Activities done: " + (d.activities.joinToString("; ") { "${it.name} (${it.line.key}) ${it.times} times, ${it.minutes} min" }.ifEmpty { "none" }),
    "Suggest only lifts and activities from the lists above. A line or an activity with nothing logged is not rested: leave it out.",
    // A plan the person imported: the planner picks the day of it that suits tomorrow.
    plan?.let { "Their plan, \"${it.title}\". Follow it: pick the day that suits tomorrow, keep to its lifts, sets and reps, and name the day in \"why\". ${planLines(it).joinToString(" | ").take(1500)}" },
    "Answer with JSON only: {\"line\":\"strength|cardio|sport|mobility\",\"why\":\"\",\"lifts\":[{\"name\":\"\",\"sets\":0,\"reps\":0,\"seconds\":null}],\"activities\":[{\"name\":\"\",\"minutes\":0}]}",
).joinToString("\n")

private fun JsonObject.int(key: String, lo: Int, hi: Int): Int? =
    (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.jsonPrimitive?.intOrNull?.takeIf { it in lo..hi }
private fun JsonObject.str(key: String): String? = (this[key] as? JsonElement)?.takeIf { it !is JsonNull }?.jsonPrimitive?.contentOrNull

/**
 * Turns the planner's answer into a stored suggestion, or null when it does not fit. Names are matched to the
 * app's own lifts; each weight is the person's last weight for that lift, counted in code.
 */
fun toSuggestion(json: JsonElement?, sessions: List<Session>, forDay: LocalDate, servedBy: ServedBy, now: Instant, plan: Plan? = null): Suggestion? {
    val p = json as? JsonObject ?: return null
    val last = lastWeightFrom(sessions)
    // A lift counts only if the person has logged it or their plan has it, as with activities below.
    val known = (sessions.flatMap { s -> s.stations.map { it.name } } + plan?.days.orEmpty().flatMap { d -> d.lifts.map { it.name } })
        .map { findLift(it).info.name }.toSet()
    val lifts = mutableListOf<PlannedLift>()
    for (raw in (p["lifts"] as? JsonArray).orEmpty()) {
        val l = raw as? JsonObject ?: continue
        val name = l.str("name")?.trim().orEmpty()
        if (name.isEmpty()) continue
        val sets = l.int("sets", 1, 10) ?: continue
        val seconds = l.int("seconds", 5, 600)
        val reps = if (seconds == null) l.int("reps", 1, 50) else null
        if (reps == null && seconds == null) continue
        val info = findLift(name).info
        if (info.name !in known || lifts.any { it.name == info.name }) continue
        lifts += PlannedLift(info.name, info.group, sets, reps, seconds, last(info.name))
    }
    // An activity counts only if the person has logged it: the model once offered football to someone who never plays.
    val done = sessions.flatMap { s -> s.classes.map { it.name.lowercase() } }.toSet()
    val activities = (p["activities"] as? JsonArray).orEmpty().mapNotNull { raw ->
        val a = raw as? JsonObject ?: return@mapNotNull null
        val minutes = a.int("minutes", 5, 240) ?: return@mapNotNull null
        val name = a.str("name") ?: return@mapNotNull null
        val info = findClass(name).info
        if (info.name.lowercase() in done) PlannedActivity(info.name, minutes, info.line) else null
    }
    if (lifts.isEmpty() && activities.isEmpty()) return null
    // The heading line is one the session is on, whatever the model said.
    val on = (if (lifts.isNotEmpty()) listOf(Line.STRENGTH) else emptyList()) + activities.map { it.line }
    val line = Line.entries.firstOrNull { it.key == p.str("line") }?.takeIf { it in on } ?: if (lifts.isNotEmpty()) Line.STRENGTH else activities.first().line
    val why = p.str("why")?.trim()?.take(200)?.ifEmpty { null } ?: "A session from what you have been doing."
    return Suggestion(
        id = "suggestion-${dayKey(forDay)}-${now.toEpochMilli()}", forDay = dayKey(forDay), at = now.toString(), servedBy = servedBy,
        line = line, lifts = lifts.take(8), why = why, activities = activities.take(2),
    )
}

/**
 * Tomorrow's session written in plain code from the person's own log, for when the cloud cannot write one (offline,
 * the allowance used up, the request refused): the line that has rested longest among the ones they use, with their
 * last session on it. Null with nothing logged. The same as fallbackSuggestion in web/src/lib/tomorrow.ts.
 */
fun fallbackSuggestion(sessions: List<Session>, forDay: LocalDate, now: Instant): Suggestion? {
    val own = sessions.filter { !it.sample }
    val log = own.ifEmpty { sessions }.filter { it.stations.isNotEmpty() || it.classes.isNotEmpty() }.sortedByDescending { it.at }
    if (log.isEmpty()) return null
    // When each line was last done; the one done longest ago has rested longest.
    val lastOn = linkedMapOf<Line, Session>()
    for (s in log) {
        if (s.stations.isNotEmpty()) lastOn.putIfAbsent(Line.STRENGTH, s)
        for (c in s.classes) lastOn.putIfAbsent(c.line, s)
    }
    val (line, from) = lastOn.entries.minBy { it.value.at }.toPair()
    val last = lastWeightFrom(log)
    // A lift or activity logged with no amount said is left out: there is nothing to repeat.
    val lifts = if (line == Line.STRENGTH) from.stations.filter { it.sets > 0 && (it.reps != null || it.seconds != null) }.take(6).map { PlannedLift(it.name, it.group, it.sets, it.reps, it.seconds, last(it.name)) } else emptyList()
    val activities = if (line == Line.STRENGTH) emptyList() else from.classes.filter { it.line == line && it.minutes > 0 }.take(1).map { PlannedActivity(it.name, it.minutes, line) }
    return Suggestion(
        id = "suggestion-${dayKey(forDay)}-${now.toEpochMilli()}", forDay = dayKey(forDay), at = now.toString(), servedBy = ServedBy.ON_DEVICE,
        line = line, lifts = lifts, why = if (lastOn.size == 1) "From your own log: your last ${line.label} session again." else "From your own log: ${line.label} has had the longest rest of the lines you use.", activities = activities,
    )
}

/** Whether it is time to write tomorrow's session: from 5 pm, once a day, with something logged to go on. */
fun shouldPlan(suggestions: List<Suggestion>, sessions: List<Session>, now: LocalDateTime, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Boolean {
    if (now.hour < 17 || sessions.none { !it.sample }) return false
    val tomorrow = dayKey(now.toLocalDate().plusDays(1))
    val mine = suggestions.filter { it.forDay == tomorrow && it.servedBy != ServedBy.SAMPLE }
    if (mine.isEmpty()) return true
    // A session the person set is never replaced; one the app wrote is written again when something was logged after it
    // (a walk logged after the plan would otherwise leave "Cardio has rested longest" standing).
    if (mine.any { it.servedBy == ServedBy.YOU || it.adjusted.isNotEmpty() }) return false
    val written = mine.mapNotNull { instantOf(it.at) }.maxOrNull() ?: return false
    val logged = lastLogged(sessions) ?: return false
    return logged.isAfter(written)
}

/** When the log's training last changed: the latest save or change of a real session. */
fun lastLogged(sessions: List<Session>): java.time.Instant? =
    sessions.filter { !it.sample }.mapNotNull { instantOf(it.changedAt ?: it.at) }.maxOrNull()

private fun instantOf(iso: String?): java.time.Instant? =
    iso?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() ?: runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() }
