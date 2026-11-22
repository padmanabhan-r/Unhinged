package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

/** The same cases as web/src/lib/voice.test.ts. */
class VoiceTest {
    @Test fun `the recording is a 16 kHz, 16-bit, mono WAV file`() {
        val wav = wavFrom(shortArrayOf(0, 16384, -16384, 32767, -32768))
        val v = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        fun text(at: Int) = String(wav, at, 4, Charsets.US_ASCII)
        assertEquals("RIFF", text(0))
        assertEquals("WAVE", text(8))
        assertEquals(1, v.getShort(20).toInt())
        assertEquals(1, v.getShort(22).toInt())
        assertEquals(VOICE_RATE, v.getInt(24))
        assertEquals(16, v.getShort(34).toInt())
        assertEquals(10, v.getInt(40))
        assertEquals(44 + 10, wav.size)
        assertEquals(listOf(0, 16384, -16384, 32767, -32768), (0 until 5).map { v.getShort(44 + it * 2).toInt() })
    }

    @Test fun `silence is not sent`() {
        assertFalse(heardSomething(ShortArray(VOICE_RATE)))
        assertFalse(heardSomething(ShortArray(VOICE_RATE) { 16 }))
        assertFalse(heardSomething(ShortArray(VOICE_RATE / 10) { 6000 }))
        assertTrue(heardSomething(ShortArray(VOICE_RATE) { (6000 * sin(it / 10.0)).toInt().toShort() }))
    }

    @Test fun `what the model wrote down is tidied to one line with nothing around it`() {
        assertEquals("Bench four sets of eight at sixty", tidyTranscript("  \"Bench four sets of eight at sixty.\"\n"))
        assertEquals("squats five by five at 80, then a 20 minute run", tidyTranscript("squats five by five at 80,\nthen a 20 minute run"))
        for (t in listOf("", "  ", "[inaudible]", "Inaudible.", "(silence)", "No speech")) assertEquals("", tidyTranscript(t))
    }
}
