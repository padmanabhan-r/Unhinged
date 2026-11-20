package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Runs the Kotlin reader over the shared test set (shared/shorthand-cases.json) and holds it to the same
 * baseline as the web reader (shared/rules-passing.json).
 */
class SharedCasesTest {
    private fun shared(name: String): JsonObject {
        // Unit tests run from the app module, or from the project root in some runners.
        val file = listOf("../../shared/$name", "../shared/$name", "shared/$name").map(::File).first { it.exists() }
        return Json.parseToJsonElement(file.readText()).jsonObject
    }

    private val cases = shared("shorthand-cases.json").getValue("cases").jsonArray.map { it.jsonObject }
    private val baseline = shared("rules-passing.json").getValue("ids").jsonArray.map { it.jsonPrimitive.content }

    private fun sameKg(a: Double?, b: Double?) = if (a == null || b == null) a == b else abs(a - b) <= 0.5

    private fun passes(case: JsonObject): Boolean {
        val last = case["lastWeights"]?.jsonObject
        val read = readLine(case.getValue("text").jsonPrimitive.content, { name -> last?.get(name)?.jsonPrimitive?.doubleOrNull })
        val lifts = read.filterIsInstance<Read.Lift>().map { it.station }
        val classes = read.filterIsInstance<Read.Class>().map { it.block }
        val expect = case.getValue("expect").jsonObject
        val wantLifts = expect.getValue("lifts").jsonArray.map { it.jsonObject }
        val wantClasses = expect.getValue("classes").jsonArray.map { it.jsonObject }
        if (wantLifts.size != lifts.size || wantClasses.size != classes.size) return false
        val liftsOk = wantLifts.zip(lifts).all { (w, g) ->
            w.getValue("lift").jsonPrimitive.content.equals(g.name, ignoreCase = true) &&
                w.getValue("sets").jsonPrimitive.int == g.sets &&
                w["reps"]?.jsonPrimitive?.intOrNull == g.reps &&
                w["seconds"]?.jsonPrimitive?.intOrNull == g.seconds &&
                sameKg(w["kg"]?.jsonPrimitive?.takeIf { it.contentOrNull != null }?.doubleOrNull, g.kg)
        }
        val classesOk = wantClasses.zip(classes).all { (w, g) ->
            w.getValue("name").jsonPrimitive.content.equals(g.name, ignoreCase = true) &&
                w.getValue("minutes").jsonPrimitive.int == g.minutes
        }
        return liftsOk && classesOk
    }

    @Test
    fun readsEveryCleanLine() {
        for (c in cases.filter { it.getValue("category").jsonPrimitive.content == "clean" }) {
            assertTrue(c.getValue("id").jsonPrimitive.content, passes(c))
        }
    }

    @Test
    fun readsExactlyTheLinesTheWebReaderReads() {
        val passing = cases.filter(::passes).map { it.getValue("id").jsonPrimitive.content }
        assertEquals(baseline, passing)
    }
}
