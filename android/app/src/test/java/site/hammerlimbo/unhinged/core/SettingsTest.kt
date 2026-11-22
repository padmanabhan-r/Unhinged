package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsTest {
    @After fun reset() = AppSettings.reset()

    @Test fun `uses the built-in values when nothing arrives`() {
        assertEquals(DEFAULT_SETTINGS, settingsFrom(emptyMap()))
        assertEquals(DEFAULT_SETTINGS, settingsFrom(DEFAULT_SETTINGS.toRaw()))
    }

    @Test fun `takes a value that fits`() {
        val s = settingsFrom(mapOf("cloud_model" to "gemini-3.8-flash", "reading_mode" to "only_in_cloud", "plan_mode" to "only_on_device", "cloud_calls_per_day" to "12"))
        assertEquals("gemini-3.8-flash", s.cloudModel)
        assertEquals(Mode.ONLY_IN_CLOUD, s.readingMode)
        assertEquals(Mode.ONLY_ON_DEVICE, s.planMode)
        assertEquals(12, s.cloudCallsPerDay)
    }

    @Test fun `ignores a value that does not fit, one setting at a time`() {
        val s = settingsFrom(mapOf("cloud_model" to "some other model", "reading_mode" to "cloud please", "reading_instructions" to "too short", "cloud_calls_per_day" to "-3", "plan_mode" to "only_in_cloud"))
        assertEquals(DEFAULT_SETTINGS.cloudModel, s.cloudModel)
        assertEquals(DEFAULT_SETTINGS.readingMode, s.readingMode)
        assertEquals(DEFAULT_SETTINGS.readingInstructions, s.readingInstructions)
        assertEquals(DEFAULT_SETTINGS.cloudCallsPerDay, s.cloudCallsPerDay)
        assertEquals(Mode.ONLY_IN_CLOUD, s.planMode)
        assertEquals(DEFAULT_SETTINGS.cloudCallsPerDay, settingsFrom(mapOf("cloud_calls_per_day" to "")).cloudCallsPerDay)
        assertEquals(DEFAULT_SETTINGS.cloudCallsPerDay, settingsFrom(mapOf("cloud_calls_per_day" to "9999")).cloudCallsPerDay)
        assertEquals(0, settingsFrom(mapOf("cloud_calls_per_day" to "0")).cloudCallsPerDay)
    }

    @Test fun `changes the prompt when the instructions change, and the tag that keeps old readings apart`() {
        val before = readingTag(AppSettings.current)
        val instructions = "Read this gym log entry into JSON. Answer in kilograms only, whatever is written."
        var told = 0
        val stop = AppSettings.listen { told++ }
        AppSettings.apply(DEFAULT_SETTINGS.toRaw() + ("reading_instructions" to instructions), remote = true, fetchedAt = 1)
        stop()
        assertTrue(readingPrompt("bench 4x8", AppSettings.current.readingInstructions).startsWith(instructions))
        assertNotEquals(before, readingTag(AppSettings.current))
        assertEquals(1, told)
        assertTrue(AppSettings.remote)
    }

    @Test fun `has the same defaults as the template published to Remote Config`() {
        // The same file the web app's tests check, so both apps and the console start from the same words.
        val file = listOf("../../remoteconfig.template.json", "../remoteconfig.template.json", "remoteconfig.template.json").map(::File).first { it.exists() }
        val published = Json.parseToJsonElement(file.readText()).jsonObject.getValue("parameters").jsonObject
            .mapValues { it.value.jsonObject.getValue("defaultValue").jsonObject.getValue("value").jsonPrimitive.content }
        assertEquals(DEFAULT_SETTINGS.toRaw(), published)
        assertEquals(SettingKeys.all.sorted(), published.keys.sorted())
    }

    @Test fun `a phone's share of cloud calls follows the setting`() {
        val budget = CloudBudget(MemoryTextStore())
        val day = java.time.LocalDate.of(2026, 11, 22)
        repeat(5) { budget.spend(day) }
        assertEquals(35, budget.callsLeft(day))
        assertEquals(0, budget.callsLeft(day, perDay = 5))
        assertEquals(7, budget.callsLeft(day, perDay = 12))
    }
}
