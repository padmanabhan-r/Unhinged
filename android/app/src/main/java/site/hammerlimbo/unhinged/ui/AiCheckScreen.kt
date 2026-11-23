package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.BuildConfig
import site.hammerlimbo.unhinged.ai.Answer
import site.hammerlimbo.unhinged.ai.DeviceStatus
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.ai.Served
import site.hammerlimbo.unhinged.core.AppSettings
import site.hammerlimbo.unhinged.core.Mode
import site.hammerlimbo.unhinged.sync.CopyState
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
 * Settings: what a person needs (where their log is kept, the cloud copy, the small print), and, folded away at
 * the very bottom, the developer details: where the reading happens, the models, Remote Config and a one-tap
 * check through Firebase AI Logic with a badge saying which path answered. Every row is its label above its
 * value, so nothing overlaps at large font sizes.
 */
@Composable
fun SettingsScreen(
    /** The model behind Firebase AI Logic, or null in a build with no Firebase. */
    model: ReadingModel?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    backup: site.hammerlimbo.unhinged.sync.Backup? = null,
    /** Opens the developer details, for rendering them in a test. */
    devOpen: Boolean = false,
    /** Turns the labels saying where each answer was made on or off. */
    onShowWhere: (Boolean) -> Unit = {},
) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var dev by remember { mutableStateOf(devOpen) }

    Column(modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Settings", Modifier.weight(1f).semantics { heading() }, style = Type.heading)
            TextAction("Close", onClick = onClose)
        }

        Label("Your data", Modifier.padding(top = 18.dp))
        Column(Modifier.padding(top = 8.dp, bottom = 12.dp).fillMaxWidth().card()) {
            InfoRow("Your log", "On this device")
            Rule()
            InfoRow("Notes about your body", "This device only, never sent")
            Rule()
            val copy = backup?.state ?: CopyState.UNAVAILABLE
            val n = backup?.sessions
            InfoRow("Cloud copy", copy.text + if (n != null && copy != CopyState.OFF) ", $n ${if (n == 1) "session" else "sessions"}" else "")
        }
        if (backup != null) {
            when (backup.state) {
                CopyState.UNAVAILABLE -> Unit
                CopyState.OFF -> {
                    BasicText(
                        "A private backup of your sessions under an anonymous ID. Notes about your body are never copied.",
                        Modifier.padding(bottom = 12.dp),
                        style = Type.small,
                    )
                    Btn("Keep a cloud copy", Modifier.fillMaxWidth().heightIn(min = 52.dp)) { backup.turnOn() }
                }
                else -> Btn(
                    if (backup.state == CopyState.ERASING) "Erasing the cloud copy" else "Stop and erase the cloud copy",
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    enabled = backup.state != CopyState.ERASING,
                ) { backup.eraseAndTurnOff() }
            }
        }

        Label("About", Modifier.padding(top = 24.dp))
        BasicText(
            "For adults (18+). Unhinged keeps a log of what you tell it and does not give medical advice.",
            Modifier.padding(top = 8.dp),
            style = Type.small,
        )
        // The text actions carry their own side padding; they are pulled left so their words line up with the labels.
        Row(Modifier.padding(top = 4.dp).offset(x = (-8).dp), verticalAlignment = Alignment.CenterVertically) {
            TextAction("Privacy policy", bright = true) { runCatching { uri.openUri(PRIVACY_URL) } }
            HSpace(8.dp)
            Label("Version ${BuildConfig.VERSION_NAME}")
        }

        TextAction(if (dev) "Hide developer details" else "Developer details", Modifier.padding(top = 28.dp).offset(x = (-8).dp)) { dev = !dev }
        if (dev) {
            ShowWhereSwitch(LocalShowWhere.current, onShowWhere)
            DeveloperDetails(model)
        }
    }
}

/** The one switch under Developer details: labels on every answer saying where it was made. */
@Composable
private fun ShowWhereSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.padding(top = 8.dp, bottom = 12.dp).fillMaxWidth().card()
            .press(role = androidx.compose.ui.semantics.Role.Switch, label = "Show where each answer was made") { onChange(!on) }
            .semantics { stateDescription = if (on) "On" else "Off" }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText("Show where each answer was made", style = Type.row)
            BasicText("On this phone or in the cloud, on every reading, summary and session", Modifier.padding(top = 3.dp), style = Type.body)
        }
        HSpace(14.dp)
        val knob by androidx.compose.animation.core.animateDpAsState(if (on) 20.dp else 0.dp, label = "knob")
        Box(Modifier.size(width = 48.dp, height = 28.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Ink.mobility else Ink.ruleLift)) {
            Box(Modifier.padding(start = 3.dp + knob, top = 3.dp).size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Ink.porcelain))
        }
    }
}

/** What runs where, the models in use, where the settings came from, and a one-tap check. */
@Composable
private fun DeveloperDetails(model: ReadingModel?) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<DeviceStatus?>(if (model == null) DeviceStatus.NO_FIREBASE else null) }
    var deviceName by remember { mutableStateOf<String?>(null) }
    var bytes by remember { mutableStateOf<Long?>(null) }
    var answer by remember { mutableStateOf<Answer?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val settingsVersion = rememberSettingsVersion()
    val settings = remember(settingsVersion) { AppSettings.current }

    LaunchedEffect(model) {
        if (model == null) return@LaunchedEffect
        status = model.status()
        if (status == DeviceStatus.AVAILABLE) deviceName = model.deviceModelName()
    }

    Column(Modifier.padding(top = 4.dp)) {
        Column(Modifier.padding(bottom = 16.dp).fillMaxWidth().card()) {
            InfoRow("On this device", statusLabel(status) + (deviceName?.let { "\n$it" } ?: ""))
            Rule()
            InfoRow("In the cloud", if (status == DeviceStatus.NO_FIREBASE) "Not set up in this build" else settings.cloudModel)
            Rule()
            InfoRow("Your words are read", first(settings.readingMode))
            Rule()
            InfoRow("Tomorrow is written", first(settings.planMode))
            Rule()
            InfoRow(
                "These settings",
                if (AppSettings.remote) "From Firebase Remote Config" + (AppSettings.fetchedAt?.let { ", fetched ${clock(it)}" } ?: "") else "Built in",
            )
        }

        bytes?.let { b ->
            Label("Downloading the on-device model, ${b / 1_000_000} MB", Modifier.padding(bottom = 12.dp))
        }

        if (model != null) {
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
    }
}

@Composable
private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))

/** A label above its value: never side by side, so a long value or a large font wraps instead of overlapping. */
@Composable
private fun InfoRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
        Label(label)
        VSpace(3.dp)
        BasicText(value, style = Type.row.copy(fontSize = Type.small.fontSize * 1.14f, lineHeight = Type.small.lineHeight * 1.14f))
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
