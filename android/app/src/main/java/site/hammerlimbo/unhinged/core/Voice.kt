package site.hammerlimbo.unhinged.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

// Voice: hold the mic, say what you did, and the words land in the text box to be checked like typed ones.
// The recording is written down by the cloud model through Firebase AI Logic, because the on-device model
// cannot take audio through it. So speaking sends the recording off the phone, and the app says so before the
// first use; anything about the body is better typed, since typed notes never leave the phone.
// Kept in step with web/src/lib/voice.ts.

/** The longest recording that is sent. A gym line takes a few seconds to say. */
const val MAX_SECONDS = 20

/** What is recorded and sent: mono, 16 kHz, 16-bit. Small, and a format the model takes. */
const val VOICE_RATE = 16000

/** A WAV file (PCM, 16-bit, mono) from recorded samples. */
fun wavFrom(samples: ShortArray, rate: Int = VOICE_RATE): ByteArray {
    val out = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    out.put("RIFF".toByteArray(Charsets.US_ASCII)).putInt(36 + samples.size * 2).put("WAVE".toByteArray(Charsets.US_ASCII))
    out.put("fmt ".toByteArray(Charsets.US_ASCII)).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
    out.put("data".toByteArray(Charsets.US_ASCII)).putInt(samples.size * 2)
    for (s in samples) out.putShort(s)
    return out.array()
}

/** True when the samples hold something louder than room noise, so silence is not sent to the cloud. */
fun heardSomething(samples: ShortArray, rate: Int = VOICE_RATE): Boolean {
    if (samples.size <= rate * 0.3) return false
    var sum = 0.0
    for (s in samples) sum += (s / 32768.0) * (s / 32768.0)
    return sqrt(sum / samples.size) > 0.004
}

private val SPACE = Regex("\\s+")
private val QUOTES_START = Regex("^[\"'“‘]+")
private val QUOTES_END = Regex("[\"'”’]+$")
private val STOP = Regex("[.。]+$")
private val NOTHING = Regex("^\\[?\\(?(?:inaudible|silence|no speech|no audio|nothing|empty|blank)[^a-z]*$", RegexOption.IGNORE_CASE)

/**
 * Tidies what the model wrote down: one line, no quotation marks or full stop around it, and nothing at all
 * when the model says it heard nothing. The words themselves are left as they are for the person to check.
 */
fun tidyTranscript(raw: String): String {
    val t = raw.replace(SPACE, " ").trim().replace(QUOTES_START, "").replace(QUOTES_END, "").replace(STOP, "").trim()
    return if (t.isEmpty() || NOTHING.matches(t)) "" else t.take(400)
}
