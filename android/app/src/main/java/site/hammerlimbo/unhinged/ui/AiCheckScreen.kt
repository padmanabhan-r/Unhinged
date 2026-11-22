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
import site.hammerlimbo.unhinged.ai.DeviceStatus
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.ai.Served
import site.hammerlimbo.unhinged.core.AppSettings
import site.hammerlimbo.unhinged.core.Mode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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

private fun first(m: Mode): String = when (m) {
    Mode.PREFER_ON_DEVICE -> "On this phone first"
    Mode.ONLY_ON_DEVICE -> "On this phone only"
    Mode.PREFER_IN_CLOUD -> "In the cloud first"
    Mode.ONLY_IN_CLOUD -> "In the cloud only"
}

private fun clock(ms: Long): String =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** The settings in use, redrawn when Remote Config changes them. */
@Composable
private fun rememberSettingsVersion(): Int {
    var version by remember { mutableStateOf(0) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val stop = AppSettings.listen { version++ }
        onDispose { stop() }
    }
    return version
}

/**
 * Where the reading happens, and a one-tap check: whether this phone can read on the device, the
 * one-time model download when asked for, and one prompt through Firebase AI Logic with a badge
 * saying which path answered.
 */
@Composable
fun AiCheckScreen(model: ReadingModel, onClose: () -> Unit, modifier: Modifier = Modifier, backup: site.hammerlimbo.unhinged.sync.Backup? = null) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<DeviceStatus?>(null) }
    var deviceName by remember { mutableStateOf<String?>(null) }
    var bytes by remember { mutableStateOf<Long?>(null) }
    var answer by remember { mutableStateOf<Answer?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val settingsVersion = rememberSettingsVersion()
    val settings = remember(settingsVersion) { AppSettings.current }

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
            InfoRow("In the cloud", if (status == DeviceStatus.NO_FIREBASE) "Not set up in this build" else settings.cloudModel)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
            InfoRow("Your words are read", first(settings.readingMode))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
            InfoRow("Tomorrow is written", first(settings.planMode))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
            InfoRow(
                "These settings",
                if (AppSettings.remote) "From Firebase Remote Config" + (AppSettings.fetchedAt?.let { ", fetched ${clock(it)}" } ?: "") else "Built in",
            )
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

        BasicText("Where your log is kept", Modifier.padding(top = 30.dp).semantics { heading() }, style = Type.heading)
        Column(Modifier.padding(top = 12.dp, bottom = 12.dp).fillMaxWidth().card()) {
            InfoRow("On this phone", "Always")
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
            InfoRow("Notes about your body", "This phone only")
            Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
            val copy = backup?.state ?: site.hammerlimbo.unhinged.sync.CopyState.UNAVAILABLE
            val n = backup?.sessions
            InfoRow("Cloud copy", copy.text + if (n != null && copy != site.hammerlimbo.unhinged.sync.CopyState.OFF) ", $n ${if (n == 1) "session" else "sessions"}" else "")
        }
        if (backup != null) {
            when (backup.state) {
                site.hammerlimbo.unhinged.sync.CopyState.UNAVAILABLE -> Unit
                site.hammerlimbo.unhinged.sync.CopyState.OFF -> {
                    BasicText(
                        "A cloud copy keeps your sessions and suggested sessions in your own private space in Firebase, under an anonymous ID with no name or email, so they are not lost with this phone. Notes about your body are never copied.",
                        Modifier.padding(bottom = 12.dp),
                        style = Type.body,
                    )
                    Btn("Keep a cloud copy", Modifier.fillMaxWidth().heightIn(min = 52.dp)) { backup.turnOn() }
                }
                else -> Btn(
                    if (backup.state == site.hammerlimbo.unhinged.sync.CopyState.ERASING) "Erasing the cloud copy" else "Stop and erase the cloud copy",
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    enabled = backup.state != site.hammerlimbo.unhinged.sync.CopyState.ERASING,
                ) { backup.eraseAndTurnOff() }
            }
        }
        PrivacyLine(
            "For adults (18+). Unhinged keeps a log of what you tell it and does not give medical advice. Notes you type about your body never leave this phone; anything you say into the mic is sent to the cloud to be written down.",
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
