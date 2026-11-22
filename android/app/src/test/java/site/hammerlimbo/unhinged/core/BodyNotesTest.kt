package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** The same cases as web/src/lib/bodyNotes.test.ts. */
class BodyNotesTest {
    private val now = Instant.parse("2026-11-22T13:30:00Z")
    private fun daysAgo(n: Long) = now.minus(Duration.ofDays(n)).minus(Duration.ofHours(1))
    private fun note(words: String, ago: Long = 0, eased: Boolean = false) =
        noteFromRules(words, daysAgo(ago), "n$ago${words.length}").let { if (eased) it.copy(easedAt = now.toString()) else it }
    private fun json(s: String) = Json.parseToJsonElement(s)

    private fun session(ago: Long, vararg lifts: Triple<String, Group, Double>) = Session(
        id = "s$ago", at = daysAgo(ago).toString(), words = "", line = Line.STRENGTH,
        stations = lifts.map { (name, group, kg) -> Station(source = "", name = name, group = group, sets = 3, reps = 8, kg = kg) },
    )

    private val suggestion = Suggestion(
        id = "sg", forDay = "2026-11-23", at = now.toString(), servedBy = ServedBy.CLOUD, line = Line.STRENGTH,
        lifts = listOf(
            PlannedLift("Squat", Group.LEGS, 4, 6, null, 80.0),
            PlannedLift("Bench press", Group.PUSH, 3, 8, null, 60.0),
            PlannedLift("Lunges", Group.LEGS, 3, 10, null, 20.0),
        ),
        why = "Legs have rested longest.",
        activities = listOf(PlannedActivity("Run", 20, Line.CARDIO)),
    )

    @Test fun `finds each part of the body, its side and the words about it`() {
        assertEquals(
            listOf(Niggle("knee", "left knee a bit sore", "left"), Niggle("shoulder", "shoulder twingy")),
            nigglesIn("left knee a bit sore, shoulder twingy"),
        )
        assertEquals(listOf(Niggle("lower back", "lower back was tight")), nigglesIn("lower back was tight"))
        assertEquals(emptyList<Niggle>(), nigglesIn("felt heavy"))
    }

    @Test fun `reads body weight in kilograms or pounds, and how it felt`() {
        assertEquals(72.4, weightIn("weighed 72.4")!!, 0.0)
        assertEquals(72.6, weightIn("bodyweight is 160 lb")!!, 0.0)
        assertNull(weightIn("felt heavy"))
        assertEquals("felt heavy", feelIn("felt heavy, left knee sore"))
        assertNull(feelIn("left knee sore"))
    }

    @Test fun `keeps the words as typed`() {
        val n = noteFromRules("felt heavy, left knee twingy", now, "a", "s1")
        assertEquals("felt heavy, left knee twingy", n.words)
        assertEquals("s1", n.sessionId)
        assertEquals("felt heavy", n.feel)
        assertEquals(ReadBy.RULES, n.readBy)
        assertNull(n.weightKg)
        assertEquals(listOf(Niggle("knee", "left knee twingy", "left")), n.niggles)
    }

    @Test fun `the on-device model adds a part of the body the rules missed, in the person's own words`() {
        val n = withModelReading(
            noteFromRules("pulled something behind my thigh on the last set", now, "b"),
            json("""{"niggles":[{"area":"hamstring","side":null,"note":"pulled something behind my thigh"}],"feel":null}"""),
        )
        assertEquals(listOf(Niggle("hamstring", "pulled something behind my thigh")), n.niggles)
        assertEquals(ReadBy.ON_DEVICE, n.readBy)
    }

    @Test fun `never stores words the person did not write`() {
        val n = withModelReading(
            noteFromRules("pulled something behind my thigh", now, "c"),
            json("""{"niggles":[{"area":"hamstring","side":null,"note":"Probable hamstring strain. Rest and see a doctor."}],"feel":"You should stop training"}"""),
        )
        assertEquals(listOf(Niggle("hamstring", "pulled something behind my thigh")), n.niggles)
        assertNull(n.feel)
    }

    @Test fun `ignores an area it does not know and an answer that is not in shape`() {
        val base = noteFromRules("tweaked my hammy on the last set and felt wiped", now, "a")
        assertEquals(base.niggles, withModelReading(base, json("""{"niggles":[{"area":"spleen","side":null,"note":"x"}],"feel":null}""")).niggles)
        assertEquals(base, withModelReading(base, json("\"nonsense\"")))
        assertEquals(base, withModelReading(base, null))
        // It does not repeat what the rules already found.
        assertEquals(1, withModelReading(base, json("""{"niggles":[{"area":"hamstring","side":null,"note":"tweaked my hammy"}],"feel":"felt wiped"}""")).niggles.size)
    }

    @Test fun `tells the model to copy and not to advise`() {
        assertTrue(notePrompt("left knee sore").contains("give no advice"))
        assertTrue(notePrompt("left knee sore").endsWith("Note: left knee sore"))
    }

    @Test fun `keeps the newest note for each part of the body for a week`() {
        val notes = listOf(note("left knee sore", 9), note("left knee twingy", 2), note("shoulder tight", 1), note("felt great", 0))
        assertEquals(
            listOf("shoulder: shoulder tight", "left knee: left knee twingy"),
            activeNiggles(notes, now).map { "${niggleName(it.area, it.side)}: ${it.note}" },
        )
        assertEquals(emptyList<ActiveNiggle>(), activeNiggles(listOf(note("left knee sore", 1, eased = true)), now))
    }

    @Test fun `marks the lifts and activities a remembered note touches`() {
        val knee = activeNiggles(listOf(note("left knee twingy", 1)), now)
        val m = marksFor(suggestion, knee)
        assertEquals(listOf("knee", null, "knee"), m.lifts.map { it?.area })
        assertEquals(listOf("knee"), m.activities.map { it?.area })
        assertEquals(listOf(null, null, null), marksFor(suggestion, emptyList()).lifts)
    }

    @Test fun `knows which lifts load which part of the body`() {
        assertTrue(loads("shoulder", "Overhead press", Group.PUSH))
        assertTrue(loads("shoulder", "Pull-ups", Group.PULL))
        assertFalse(loads("shoulder", "Squat", Group.LEGS))
        assertTrue(loads("lower back", "Deadlift", Group.PULL))
        assertTrue(loads("wrist", "Biceps curl", Group.PULL))
        assertFalse(loads("knee", "Biceps curl", Group.PULL))
    }

    @Test fun `offers a swap from the person's own history that the note does not touch`() {
        val knee = activeNiggles(listOf(note("left knee twingy", 1)), now)
        val history = listOf(
            session(3, Triple("Barbell row", Group.PULL, 50.0), Triple("Leg press", Group.LEGS, 120.0)),
            session(5, Triple("Biceps curl", Group.PULL, 12.0)),
            session(40, Triple("Dips", Group.PUSH, 0.0)),
        )
        // Every legs lift is marked for a knee, so the swap comes from another part of the body: the one rested longest.
        assertEquals(PlannedLift("Biceps curl", Group.PULL, 4, 8, null, 12.0), swapFor(suggestion.lifts[0], suggestion, history, knee, now))
        assertNull(swapFor(suggestion.lifts[0], suggestion, emptyList(), knee, now))
    }

    @Test fun `prefers the same part of the body when one is free`() {
        val shoulder = activeNiggles(listOf(note("right shoulder sore", 0)), now)
        val s2 = suggestion.copy(lifts = listOf(PlannedLift("Pull-ups", Group.PULL, 3, 8)))
        val history = listOf(session(2, Triple("Squat", Group.LEGS, 80.0), Triple("Biceps curl", Group.PULL, 12.0)))
        assertEquals("Biceps curl", swapFor(s2.lifts[0], s2, history, shoulder, now)?.name)
    }

    @Test fun `swaps or leaves out a lift and records the change`() {
        val swapped = adjust(suggestion, 0, PlannedLift("Barbell row", Group.PULL, 4, 8, null, 50.0))
        assertEquals(listOf("Barbell row", "Bench press", "Lunges"), swapped.lifts.map { it.name })
        assertEquals(listOf(Adjusted("Squat", "Barbell row")), swapped.adjusted)
        val left = adjust(swapped, 2, null)
        assertEquals(listOf("Barbell row", "Bench press"), left.lifts.map { it.name })
        assertEquals(listOf(Adjusted("Squat", "Barbell row"), Adjusted("Lunges", null)), left.adjusted)
    }

    @Test fun `a note is split off the line and is not in the planner's facts`() {
        val parts = readParts("squat 5x5 @80 knee felt tight, weighed 72.4, bench 4x8 @60", { null })
        assertEquals(listOf("squat 5x5 @80", "", "bench 4x8 @60"), parts.map { it.workout })
        assertEquals(listOf("knee felt tight", "weighed 72.4"), parts.map { it.note }.filter { it.isNotEmpty() })
        val s = session(0, Triple("Squat", Group.LEGS, 80.0)).copy(words = "squat 5x5 @80 knee felt tight, weighed 72.4")
        val prompt = planPrompt(digest(listOf(s), LocalDate.of(2026, 11, 22), ZoneOffset.UTC))
        assertFalse(Regex("knee|tight|72\\.4|weighed", RegexOption.IGNORE_CASE).containsMatchIn(prompt))
    }

    @Test fun `a note survives a restart, in its own store`() {
        val store = MemoryTextStore()
        privateStorage(store).bodyNotes.put(noteFromRules("left knee twingy", now, "n1", "s1"))
        val again = privateStorage(store).bodyNotes.items.value
        assertEquals(listOf("left knee twingy"), again.map { it.words })
        assertEquals("left", again.single().niggles.single().side)
        // Nothing about the body is in the store that could be synced.
        assertTrue(store.data.keys.all { it.startsWith("private.") })
    }
}
