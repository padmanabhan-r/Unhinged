package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Answers the on-device model really gave (reader check, 27 Nov 2026), checked against the rules in code
 * (shared/model-misses.json). Kept in step with web/src/lib/modelMisses.test.ts.
 */
class ModelMissesTest {
    private val doc = listOf("../../shared/model-misses.json", "../shared/model-misses.json", "shared/model-misses.json")
        .map(::File).first { it.exists() }.let { Json.parseToJsonElement(it.readText()).jsonObject }

    private fun shape(r: List<Read>?): String? = r?.let { read ->
        val lifts = read.filterIsInstance<Read.Lift>().map { it.station }.map { "${it.name} ${it.sets}x${it.reps ?: "-"} @${it.kg}" }
        val classes = read.filterIsInstance<Read.Class>().map { "${it.block.name} ${it.block.minutes} min" }
        val other = read.filterIsInstance<Read.Other>().map { "${it.item.name} ${it.item.count}" }
        (lifts + classes + other).joinToString("; ")
    }

    private fun expected(e: JsonObject?): String? = e?.let { x ->
        val lifts = x.getValue("lifts").jsonArray.map { it.jsonObject }.map {
            "${it.getValue("lift").jsonPrimitive.content} ${it.getValue("sets").jsonPrimitive.int}x${it["reps"]?.jsonPrimitive?.intOrNull ?: "-"} @${it["kg"]?.jsonPrimitive?.doubleOrNull}"
        }
        val classes = x.getValue("classes").jsonArray.map { it.jsonObject }.map { "${it.getValue("name").jsonPrimitive.content} ${it.getValue("minutes").jsonPrimitive.int} min" }
        val other = x["other"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        (lifts + classes + other).joinToString("; ")
    }

    @Test fun `model answers are checked against the rules`() {
        val failures = mutableListOf<String>()
        for (c in doc.getValue("cases").jsonArray.map { it.jsonObject }) {
            val json = buildJsonObject {
                put("intent", c.getValue("intent"))
                put("items", c.getValue("items"))
            }
            val got = shape(readModelAnswer(json, c.getValue("text").jsonPrimitive.content))
            val want = expected(c["expect"]?.takeUnless { it is JsonNull }?.jsonObject)
            if (got != want) failures += "${c.getValue("id").jsonPrimitive.content}: want <$want> got <$got>"
        }
        assertEquals("", failures.joinToString("\n"))
    }
}
