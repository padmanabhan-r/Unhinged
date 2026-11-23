package site.hammerlimbo.unhinged.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.ai.VoiceRecorder
import site.hammerlimbo.unhinged.core.wavFrom

/** The mic: idle, asking once whether recordings may go to the cloud, listening, or waiting for the words. */
enum class Mic { IDLE, ASK, RECORDING, WRITING }

private val QUOTA = Regex("quota|429|exhausted", RegexOption.IGNORE_CASE)

/** A press shorter than this is a tap: the mic keeps listening until it is tapped again. */
private const val HOLD_MS = 400L

private const val MIC_READY = "Tap the mic and say what you did."

/**
 * The text field with the mic beside it. Tap the mic, say what you did, tap again; or hold it and let go.
 * The recording is written down in the cloud through Firebase AI Logic and the words land in the field to
 * be checked like typed ones. With no connection the mic says so and typing still works.
 */
@Composable
fun VoiceEntry(
    state: LogState,
    placeholder: String,
    /** The model that writes the recording down, or null to show the field alone. */
    reading: ReadingModel?,
    online: Boolean,
    /** Whether the person has agreed to recordings being sent to the cloud. Asked once. */
    agreed: Boolean,
    onAgree: () -> Unit,
    /** For rendering a state in a test without a microphone. */
    initial: Mic = Mic.IDLE,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mic by remember { mutableStateOf(initial) }
    var note by remember { mutableStateOf<String?>(null) }
    var secs by remember { mutableIntStateOf(0) }
    var level by remember { mutableFloatStateOf(0f) }
    // Whether this recording ends when the finger lifts (held) or on the next tap (tapped).
    var held by remember { mutableStateOf(true) }
    val recorder = remember { VoiceRecorder() }
    // Leaving the screen lets go of the microphone.
    DisposableEffect(Unit) { onDispose { recorder.release() } }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        note = if (granted) MIC_READY else "The microphone is off for this app. Typing still works."
    }

    suspend fun finish() {
        if (mic != Mic.RECORDING) return
        mic = Mic.WRITING
        try {
            val samples = recorder.stop()
            val heard = if (samples != null && reading != null) reading.transcribe(wavFrom(samples)) else null
            if (heard == null || heard.text.isEmpty()) note = "Did not catch that. Tap the mic and say it again."
            else {
                state.words = listOf(state.words.trim(), heard.text).filter { it.isNotEmpty() }.joinToString(", ")
                state.spoken = true
                state.finished = true
                state.saved = null
                state.savedNote = false
            }
        } catch (e: Exception) {
            note = if (QUOTA.containsMatchIn(e.toString())) "The free cloud allowance is used up for now. Typing still works." else "Could not reach the cloud. Typing still works."
        } finally {
            mic = Mic.IDLE
        }
    }

    // While listening: the ring follows the voice, and a long recording ends by itself.
    LaunchedEffect(mic) {
        if (mic != Mic.RECORDING) return@LaunchedEffect
        val began = SystemClock.elapsedRealtime()
        while (mic == Mic.RECORDING) {
            level = recorder.level
            secs = ((SystemClock.elapsedRealtime() - began) / 1000).toInt()
            if (recorder.full) {
                finish()
                break
            }
            delay(90)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (mic == Mic.ASK) {
            SlideIn {
                Column(Modifier.fillMaxWidth().card().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText("Speaking sends a recording to the cloud to be written down. Type anything about your body instead: typed notes stay on this phone.", style = Type.body)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn("Use the mic", filled = true) {
                            onAgree()
                            mic = Mic.IDLE
                            // Straight on to Android's own question, so the next tap on the mic records.
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) note = MIC_READY
                            else askPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                        Btn("Not now") { mic = Mic.IDLE }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                WordsField(state.words, placeholder, onDone = { state.finished = true }, focus = state.focus, onFocused = { state.focus = false }) {
                    state.words = it
                    state.finished = false
                    state.saved = null
                    state.savedNote = false
                    if (it.isBlank()) state.spoken = false
                }
            }
            if (reading != null) {
                HSpace(8.dp)
                val on = mic == Mic.RECORDING
                Box(
                    Modifier.size(56.dp)
                        .graphicsLayer { val s = if (on) 0.96f else 1f; scaleX = s; scaleY = s; alpha = if (mic == Mic.WRITING) 0.5f else 1f }
                        // A ring that follows the voice while it listens.
                        .drawBehind {
                            if (!on) return@drawBehind
                            val grow = 4.dp.toPx() + level * 4.dp.toPx()
                            drawRoundRect(
                                Ink.strength.copy(alpha = 0.25f + level * 0.75f),
                                topLeft = Offset(-grow, -grow),
                                size = Size(size.width + grow * 2, size.height + grow * 2),
                                cornerRadius = CornerRadius(18.dp.toPx()),
                                style = Stroke(2.dp.toPx()),
                            )
                        }
                        .clip(CardShape)
                        .background(if (on) Ink.strength else Ink.well)
                        .border(1.dp, if (on) Ink.strength else Ink.ruleLift, CardShape)
                        .semantics {
                            contentDescription = if (on) "Listening. Tap to finish" else "Tap to say what you did"
                            role = Role.Button
                        }
                        .pointerInput(online, agreed) {
                            detectTapGestures(onPress = {
                                // A recording begun with a tap ends on the next one.
                                if (mic == Mic.RECORDING) {
                                    scope.launch { finish() }
                                    return@detectTapGestures
                                }
                                if (mic != Mic.IDLE) return@detectTapGestures
                                note = null
                                when {
                                    !online -> note = "The mic needs a connection. Typing still works."
                                    // Asked once: speaking sends a recording off this phone.
                                    !agreed -> mic = Mic.ASK
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                                        askPermission.launch(Manifest.permission.RECORD_AUDIO)
                                    !recorder.start(scope) -> note = "The microphone is not available. Typing still works."
                                    else -> {
                                        secs = 0
                                        held = true
                                        mic = Mic.RECORDING
                                        val began = SystemClock.elapsedRealtime()
                                        val lifted = tryAwaitRelease()
                                        // Held: letting go ends it. A tap leaves it listening until the next tap.
                                        if (!lifted || SystemClock.elapsedRealtime() - began >= HOLD_MS) scope.launch { finish() }
                                        else held = false
                                    }
                                }
                            })
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.mic, Ink.porcelain, 22.dp, stroke = 2.2f) }
            }
        }
        val line = when (mic) {
            Mic.RECORDING -> "Listening, 0:${secs.toString().padStart(2, '0')}. ${if (held) "Let go" else "Tap the mic"} to finish."
            Mic.WRITING -> if (LocalShowWhere.current) "Writing it down in the cloud" else "Writing it down"
            else -> note
        }
        if (line != null) {
            Box(Modifier.heightIn(min = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }) { Label(line, bright = mic == Mic.RECORDING || mic == Mic.WRITING) }
        }
    }
}
