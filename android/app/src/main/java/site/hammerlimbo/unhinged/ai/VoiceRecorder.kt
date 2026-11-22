package site.hammerlimbo.unhinged.ai

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.core.MAX_SECONDS
import site.hammerlimbo.unhinged.core.VOICE_RATE
import site.hammerlimbo.unhinged.core.heardSomething
import kotlin.math.abs

/** Holds the microphone while the person speaks, and hands back what was said as samples. */
class VoiceRecorder {
    private var record: AudioRecord? = null
    private var job: Job? = null
    private val chunks = ArrayList<ShortArray>()

    /** How loud it is right now, 0 to 1, for the ring around the mic. */
    @Volatile var level: Float = 0f
        private set

    /** Starts recording. False when the microphone cannot be opened. The caller has checked the permission. */
    @SuppressLint("MissingPermission")
    fun start(scope: CoroutineScope): Boolean {
        val min = AudioRecord.getMinBufferSize(VOICE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val r = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, VOICE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
        } catch (_: Exception) {
            return false
        }
        if (r.state != AudioRecord.STATE_INITIALIZED) {
            r.release()
            return false
        }
        record = r
        chunks.clear()
        r.startRecording()
        job = scope.launch(Dispatchers.IO) {
            val buf = ShortArray(min)
            var total = 0
            // A long recording ends by itself.
            while (isActive && total < MAX_SECONDS * VOICE_RATE) {
                val n = r.read(buf, 0, buf.size)
                if (n <= 0) break
                chunks.add(buf.copyOf(n))
                total += n
                var peak = 0
                for (i in 0 until n) peak = maxOf(peak, abs(buf[i].toInt()))
                level = (peak / 16384f).coerceAtMost(1f)
            }
        }
        return true
    }

    /** True once the longest recording has been reached and the microphone has stopped by itself. */
    val full: Boolean get() = job?.isCompleted == true

    /** Stops, lets go of the microphone, and returns what was recorded, or null when it was too quiet or too short. */
    suspend fun stop(): ShortArray? {
        job?.cancelAndJoin()
        release()
        val out = ShortArray(chunks.sumOf { it.size })
        var at = 0
        for (c in chunks) {
            c.copyInto(out, at)
            at += c.size
        }
        chunks.clear()
        return out.takeIf { heardSomething(it) }
    }

    /** Lets go of the microphone without keeping anything. */
    fun release() {
        job?.cancel()
        job = null
        record?.let { r ->
            runCatching { r.stop() }
            r.release()
        }
        record = null
        level = 0f
    }
}
