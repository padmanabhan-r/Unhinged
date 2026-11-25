package site.hammerlimbo.unhinged.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** The same cases as web/src/lib/readerCheck.test.ts. */
class ReaderCheckTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun lift(name: String, sets: Int, reps: Int, kg: Double?, source: String = name) = Station(source, name, Group.PUSH, sets, reps, null, kg)
    private fun run(minutes: Int, source: String = "run") = ClassBlock(source, "Run", minutes, Line.CARDIO)
    private fun at(day: Int) = LocalDateTime.of(2026, 11, day, 18, 0).atZone(zone).toInstant().toString()
    private fun session(id: String, day: Int, stations: List<Station> = emptyList(), classes: List<ClassBlock> = emptyList()) =
        Session(id, at(day), id, Line.STRENGTH, stations, classes, readBy = ReadBy.CLOUD)

    @Test
    fun `each saved session becomes its words and what was saved, oldest first`() {
        val (cases, skipped) = casesFromLog(
            listOf(
                session("bench 4x8 @60", 20, listOf(lift("Bench press", 4, 8, 60.0, "bench 4x8 @60"))),
                session("ran 30 min", 18, classes = listOf(run(30, "ran 30 min"))),
            ),
        )
        assertEquals(0, skipped)
        assertEquals(listOf("ran 30 min", "bench 4x8 @60"), cases.map { it.text })
        assertEquals(Reading(listOf(ReadLift("Bench press", 4, 8, null, 60.0)), emptyList()), cases[1].expect)
        assertEquals(Reading(emptyList(), listOf(ReadClass("Run", 30))), cases[0].expect)
    }

    @Test
    fun `the sample, rest days, sessions with no words, and anything added by hand are left out`() {
        val squat = lift("Squat", 5, 5, 80.0)
        val (cases, skipped) = casesFromLog(
            listOf(
                session("sample", 10, listOf(squat)).copy(sample = true),
                session("rest", 11).copy(rest = true),
                session("", 12, listOf(squat)),
                session("squat 5x5", 13, listOf(squat, lift("Dips", 3, 10, null, ""))),
                session("typed by hand", 14, listOf(squat)).copy(readBy = ReadBy.MANUAL),
                session("squat 5x5 @80", 15, listOf(squat)),
            ),
        )
        assertEquals(listOf("squat 5x5 @80"), cases.map { it.text })
        assertEquals(4, skipped)
    }

    @Test
    fun `each line carries the weights known before it`() {
        val (cases) = casesFromLog(
            listOf(
                session("squat 5x5 @80", 10, listOf(lift("Squat", 5, 5, 80.0))),
                session("squat 5x5", 12, listOf(lift("Squat", 5, 5, 80.0))),
                session("squat 5x5 @90", 14, listOf(lift("Squat", 5, 5, 90.0))),
            ),
        )
        assertEquals(emptyMap<String, Double>(), cases[0].lastWeights)
        assertEquals(mapOf("Squat" to 80.0), cases[1].lastWeights)
        assertEquals(mapOf("Squat" to 80.0), cases[2].lastWeights)
    }

    private val two = casesFromLog(
        listOf(
            session("bench 4x8 @60", 20, listOf(lift("Bench press", 4, 8, 60.0))),
            session("ran 30 min", 21, classes = listOf(run(30))),
        ),
    ).cases

    @Test
    fun `every line is read and marked against what was saved, names in any case and weights within half a kilo`() = runBlocking {
        val rows = checkReader(two, { c ->
            if (c.text.startsWith("bench")) CheckRead(Reading(listOf(ReadLift("bench press", 4, 8, null, 60.2)), emptyList()), "on-device", 900)
            else CheckRead(Reading(emptyList(), listOf(ReadClass("Run", 25))), "on-device", 1100)
        })
        assertEquals(listOf(true, false), rows.map { it.ok })
    }

    @Test
    fun `a line that fails to read is a miss and the check goes on`() = runBlocking {
        val rows = checkReader(two, { c ->
            if (c.text.startsWith("ran")) throw java.io.IOException("network")
            CheckRead(c.expect, "cloud", 2000)
        })
        assertEquals(listOf(true to "cloud", false to "error: network"), rows.map { it.ok to it.served })
    }

    @Test
    fun `it reports each line as it goes and stops when asked`() = runBlocking {
        var stop = false
        val seen = mutableListOf<Int>()
        val rows = checkReader(two, { c -> stop = true; CheckRead(c.expect, "cloud", 10) }, onRow = { _, done -> seen += done }, stopped = { stop })
        assertEquals(listOf(1), seen)
        assertEquals(1, rows.size)
    }

    private fun row(ok: Boolean, served: String, ms: Long) = CheckRow("x", "x", ok, served, ms, Reading(emptyList(), emptyList()), Reading(emptyList(), emptyList()))

    @Test
    fun `the summary counts exact matches, the median time, and answers made where asked`() {
        val s = summarise(listOf(row(true, "on-device", 900), row(true, "on-device", 1500), row(false, "cloud", 4000), row(false, "error: x", 0)), onDevice = true)
        assertEquals(CheckSummary(passed = 2, total = 4, medianMs = 1500, onPath = 2, errors = 1), s)
        assertEquals(null, summarise(emptyList(), onDevice = false).medianMs)
    }

    @Test
    fun `the report lists each miss with what was wanted and what came back`() {
        val miss = CheckRow("x", "ran 30", false, "on-device", 800, Reading(emptyList(), listOf(ReadClass("Run", 30))), Reading(emptyList(), listOf(ReadClass("Run", 25))))
        val text = report(listOf(miss), onDevice = true, source = "Own log, 1 line", device = "Galaxy S25", whenIso = "2026-11-25T18:00")
        assertTrue(text, text.contains("0 of 1 read exactly as saved"))
        assertTrue(text, text.contains("wanted: Run 30 min"))
        assertTrue(text, text.contains("got:    Run 25 min"))
    }
}
