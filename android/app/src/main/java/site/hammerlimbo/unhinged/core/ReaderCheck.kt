package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

// Checks the model reader against lines people really typed: each saved session's words, read again on one path
// (this phone or the cloud), and compared with what the person saved on the confirm sheet. Shown under
// Settings > Developer details. The same rules as web/src/lib/readerCheck.ts.

/** One lift as a check compares it: reps or seconds, weight in kg or null. */
data class ReadLift(val lift: String, val sets: Int, val reps: Int?, val seconds: Int?, val kg: Double?)

data class ReadClass(val name: String, val minutes: Int)

/** What a line was read as, whoever read it. */
data class Reading(val lifts: List<ReadLift>, val classes: List<ReadClass>)

data class CheckCase(val id: String, val text: String, val lastWeights: Map<String, Double>, val expect: Reading)

data class CheckRead(val reading: Reading, val served: String, val ms: Long)

data class CheckRow(val id: String, val text: String, val ok: Boolean, val served: String, val ms: Long, val expect: Reading, val got: Reading)

data class CheckSummary(val passed: Int, val total: Int, val medianMs: Long?, val onPath: Int, val errors: Int)

data class LogCases(val cases: List<CheckCase>, val skipped: Int)

fun readingOf(stations: List<Station>, classes: List<ClassBlock>) = Reading(
    stations.map { ReadLift(it.name, it.sets, it.reps, it.seconds, it.kg) },
    classes.map { ReadClass(it.name, it.minutes) },
)

/** What the app's reader produced. */
fun readingFromRead(read: List<Read>) = readingOf(read.filterIsInstance<Read.Lift>().map { it.station }, read.filterIsInstance<Read.Class>().map { it.block })

private fun sameKg(a: Double?, b: Double?) = if (a == null || b == null) a == b else abs(a - b) <= 0.5

/** True when a reading matches the expected one exactly, in order: names in any case, weights within half a kilo. */
fun matches(want: Reading, got: Reading): Boolean =
    want.lifts.size == got.lifts.size && want.classes.size == got.classes.size &&
        want.lifts.zip(got.lifts).all { (w, g) ->
            w.lift.equals(g.lift, ignoreCase = true) && w.sets == g.sets && w.reps == g.reps && w.seconds == g.seconds && sameKg(w.kg, g.kg)
        } &&
        want.classes.zip(got.classes).all { (w, g) -> w.name.equals(g.name, ignoreCase = true) && w.minutes == g.minutes }

/** A test-line file (shared/shorthand-cases.json or shared/heldout-cases.json) as cases, in file order. */
fun casesFromJson(text: String): List<CheckCase> =
    Json.parseToJsonElement(text).jsonObject.getValue("cases").jsonArray.map { e ->
        val c = e.jsonObject
        val expect = c.getValue("expect").jsonObject
        CheckCase(
            id = c.getValue("id").jsonPrimitive.content,
            text = c.getValue("text").jsonPrimitive.content,
            lastWeights = c["lastWeights"]?.jsonObject?.mapValues { it.value.jsonPrimitive.doubleOrNull ?: 0.0 }.orEmpty(),
            expect = Reading(
                expect.getValue("lifts").jsonArray.map { it.jsonObject }.map { l ->
                    ReadLift(
                        l.getValue("lift").jsonPrimitive.content,
                        l.getValue("sets").jsonPrimitive.int,
                        l["reps"]?.jsonPrimitive?.intOrNull,
                        l["seconds"]?.jsonPrimitive?.intOrNull,
                        l["kg"]?.jsonPrimitive?.takeIf { it.contentOrNull != null }?.doubleOrNull,
                    )
                },
                expect.getValue("classes").jsonArray.map { it.jsonObject }.map { k ->
                    ReadClass(k.getValue("name").jsonPrimitive.content, k.getValue("minutes").jsonPrimitive.int)
                },
            ),
        )
    }

/**
 * The person's own sessions as test lines, oldest first. Left out: the sample, rest days, sessions with no words,
 * sessions typed in by hand, and any with a lift or activity added by hand (it has no words to be read from).
 * Each line carries the weights known before it, as the app had them when it was typed.
 */
fun casesFromLog(sessions: List<Session>): LogCases {
    val known = mutableMapOf<String, Double>()
    val cases = mutableListOf<CheckCase>()
    var skipped = 0
    for (s in sessions.filter { !it.sample }.sortedBy { it.at }) {
        val checkable = !s.rest && s.readBy != ReadBy.MANUAL && s.words.isNotBlank() && s.stations.size + s.classes.size > 0 &&
            s.stations.all { it.source.isNotBlank() } && s.classes.all { it.source.isNotBlank() }
        if (checkable) cases += CheckCase(s.id, s.words, known.toMap(), readingOf(s.stations, s.classes)) else skipped++
        for (st in s.stations) st.kg?.let { known[st.name] = it }
    }
    return LogCases(cases, skipped)
}

/** Reads the lines one at a time, in order. A line that fails counts as a miss and the check goes on. */
suspend fun checkReader(
    cases: List<CheckCase>,
    read: suspend (CheckCase) -> CheckRead,
    onRow: (CheckRow, Int) -> Unit = { _, _ -> },
    stopped: () -> Boolean = { false },
): List<CheckRow> {
    val rows = mutableListOf<CheckRow>()
    for (c in cases) {
        if (stopped()) break
        val row = try {
            val r = read(c)
            CheckRow(c.id, c.text, matches(c.expect, r.reading), r.served, r.ms, c.expect, r.reading)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            CheckRow(c.id, c.text, false, "error: " + (e.message ?: e.toString()).take(80), 0, c.expect, Reading(emptyList(), emptyList()))
        }
        rows += row
        onRow(row, rows.size)
    }
    return rows
}

fun summarise(rows: List<CheckRow>, onDevice: Boolean): CheckSummary {
    val read = rows.filter { !it.served.startsWith("error") }
    val times = read.map { it.ms }.sorted()
    return CheckSummary(
        passed = rows.count { it.ok },
        total = rows.size,
        medianMs = times.getOrNull(times.size / 2),
        onPath = rows.count { it.served == if (onDevice) "on-device" else "cloud" },
        errors = rows.size - read.size,
    )
}

private fun kgText(kg: Double) = if (kg % 1.0 == 0.0) kg.toLong().toString() else kg.toString()

private fun show(r: Reading) = (
    r.lifts.map { "${it.lift} ${it.sets}x${it.reps ?: it.seconds?.let { s -> "${s}s" } ?: "?"}${it.kg?.let { k -> " @${kgText(k)}" } ?: ""}" } +
        r.classes.map { "${it.name} ${it.minutes} min" }
    ).joinToString("; ").ifEmpty { "nothing" }

/** Plain text to paste into field notes: the result, then each miss with what was wanted and what came back. */
fun report(rows: List<CheckRow>, onDevice: Boolean, source: String, device: String, whenIso: String): String {
    val s = summarise(rows, onDevice)
    val out = mutableListOf(
        "Reader check, ${whenIso.take(16).replace('T', ' ')}, $device",
        "$source, ${if (onDevice) "on this phone only" else "in the cloud only"}",
        "${s.passed} of ${s.total} read exactly as saved; median ${s.medianMs ?: "-"} ms; ${s.onPath} answered ${if (onDevice) "on the phone" else "in the cloud"}; ${s.errors} not read",
    )
    for (r in rows.filter { !it.ok }) {
        out += listOf("", "\"${r.text}\" (${r.served}, ${r.ms} ms)", "  wanted: ${show(r.expect)}", "  got:    ${show(r.got)}")
    }
    return out.joinToString("\n")
}
