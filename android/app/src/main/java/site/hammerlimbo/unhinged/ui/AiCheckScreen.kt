package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.ai.Answer
import site.hammerlimbo.unhinged.ai.CLOUD_MODEL
import site.hammerlimbo.unhinged.ai.DeviceStatus
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.ai.Served

private const val LINE = "bench 4x8 @60"
private const val PROMPT = "A gym-goer typed \"$LINE\". In one short sentence, say what they did."

private fun statusLabel(s: DeviceStatus?): String = when (s) {
    null -> "Checking"
    DeviceStatus.AVAILABLE -> "Ready on this phone"
    DeviceStatus.DOWNLOADABLE -> "Supported, not downloaded yet"
    DeviceStatus.DOWNLOADING -> "Downloading"
    DeviceStatus.UNAVAILABLE -> "This phone cannot run it"
    DeviceStatus.NO_FIREBASE -> "Not set up in this build"
}

/**
 * Where the reading happens, and a one-tap check: whether this phone can read on the device, the
 * one-time model download when asked for, and one prompt through Firebase AI Logic with a badge
 * saying which path answered.
 */
@Composable
fun AiCheckScreen(model: ReadingModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<DeviceStatus?>(null) }
    var deviceName by remember { mutableStateOf<String?>(null) }
    var bytes by remember { mutableStateOf<Long?>(null) }
    var answer by remember { mutableStateOf<Answer?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        status = model.status()
        if (status == DeviceStatus.AVAILABLE) deviceName = model.deviceModelName()
    }

    Column(modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Where the reading happens", Modifier.weight(1f).semantics { heading() }, style = Type.heading)
            TextAction("Close", onClick = onClose)
        }
        BasicText(
            "Your words are read on this phone when it can, so it is instant, private and works with no signal. When it cannot, they go to the cloud. Every answer says which.",
            Modifier.padding(top = 6.dp),
            style = Type.body.copy(fontSize = Type.small.fontSize * 1.14f, lineHeight = Type.small.lineHeight * 1.16f),
        )

        Column(Modifier.padding(vertical = 16.dp).fillMaxWidth().card()) {
            InfoRow("On this phone", statusLabel(status) + (deviceName?.let { "\n$it" } ?: ""))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
            InfoRow("In the cloud", if (status == DeviceStatus.NO_FIREBASE) "Not set up in this build" else CLOUD_MODEL)
        }

        bytes?.let { b ->
            Label("Downloading the on-device model, ${b / 1_000_000} MB", Modifier.padding(bottom = 12.dp))
        }

        Btn(if (busy) "Asking" else "Try it: read \"$LINE\"", Modifier.fillMaxWidth().heightIn(min = 52.dp), filled = true, enabled = !busy && status != DeviceStatus.NO_FIREBASE) {
            busy = true
            error = null
            scope.launch {
                // Start the download in the background; the question is answered by the cloud until it is ready.
                if (status == DeviceStatus.DOWNLOADABLE) {
                    status = DeviceStatus.DOWNLOADING
                    launch {
                        runCatching { model.prepare { bytes = it } }
                        bytes = null
                        status = model.status()
                        if (status == DeviceStatus.AVAILABLE) deviceName = model.deviceModelName()
                    }
                } else if (status == DeviceStatus.AVAILABLE) {
                    runCatching { model.prepare() }
                }
                try {
                    answer = model.ask(PROMPT)
                } catch (e: Exception) {
                    error = e.message ?: e.toString()
                } finally {
                    busy = false
                }
            }
        }

        answer?.let { a ->
            SlideIn {
                Column(
                    Modifier.padding(top = 14.dp).fillMaxWidth().card(Ink.lift, Ink.ruleLift).padding(horizontal = 14.dp, vertical = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    ServedBadge(a.served)
                    BasicText(a.text, Modifier.padding(top = 8.dp, bottom = 4.dp), style = Type.bodyBright)
                    Label("${a.ms} ms")
                }
            }
        }
        error?.let { BasicText(it, Modifier.padding(top = 12.dp), style = Type.body.copy(color = Ink.strength)) }
        PrivacyLine(
            "For adults (18+). Unhinged keeps a log of what you tell it and does not give medical advice. Notes about your body never leave this phone.",
            Modifier.padding(top = 28.dp),
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Label(label)
        BasicText(value, style = Type.row.copy(fontSize = Type.small.fontSize * 1.14f, textAlign = androidx.compose.ui.text.style.TextAlign.End))
    }
}

/** Which path answered: always shown, in the same place, on every answer. */
@Composable
fun ServedBadge(served: Served) {
    Row(
        Modifier.height(26.dp).clip(RoundedCornerShape(13.dp)).background(Ink.porcelain).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (served == Served.ON_DEVICE) Ink.mobility else Ink.cardio))
        HSpace(7.dp)
        BasicText(caps(if (served == Served.ON_DEVICE) "Read on this phone" else "Read in the cloud"), style = Type.label.copy(color = Ink.ground, fontWeight = androidx.compose.ui.text.font.FontWeight.W800))
    }
}
