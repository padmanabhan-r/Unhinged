package site.hammerlimbo.unhinged.ui

import androidx.compose.ui.graphics.vector.PathParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The name on the opening screen is drawn from the same outlines as the web app's (shared/wordmark.json), so
 * the two openings stay in step. If the web's outlines change, this fails until [Wordmark] is updated.
 */
class WordmarkTest {
    // Unit tests run from the app module, or from the project root in some runners.
    private val shared = listOf("../../shared/wordmark.json", "../shared/wordmark.json", "shared/wordmark.json")
        .map(::File).first { it.exists() }
    private val json = Json.parseToJsonElement(shared.readText()).jsonObject
    private val letters = json.getValue("letters").jsonArray.map { it.jsonObject }

    @Test
    fun spellsTheNameInTheSameOrder() {
        assertEquals("Unhinged", Wordmark.letters.joinToString("") { it.char.toString() })
        assertEquals(letters.map { it.getValue("char").jsonPrimitive.content }, Wordmark.letters.map { it.char.toString() })
    }

    @Test
    fun drawsTheSameOutlines() {
        assertEquals(letters.size, Wordmark.letters.size)
        letters.zip(Wordmark.letters).forEach { (web, kotlin) ->
            assertEquals("the outline of ${kotlin.char}", web.getValue("d").jsonPrimitive.content, kotlin.d)
        }
    }

    @Test
    fun drawsInTheSameBox() {
        assertEquals(json.getValue("viewBox").jsonArray.map { it.jsonPrimitive.float }, Wordmark.viewBox.toList())
        assertEquals(json.getValue("unitsPerEm").jsonPrimitive.int, Wordmark.unitsPerEm)
    }

    @Test
    fun everyOutlineIsReadable() {
        Wordmark.letters.forEach { assertTrue("${it.char} has no outline", PathParser().parsePathString(it.d).toNodes().isNotEmpty()) }
    }
}
