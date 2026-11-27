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
import site.hammerlimbo.unhinged.sync.SyncState
import androidx.compose.foundation.border
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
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
    /** Opens the first-run tour again, over this screen. */
    onTour: (() -> Unit)? = null,
    /** Opens the confirm step for deleting the account, for rendering it in a test. */
    confirmOpen: Boolean = false,
    onSignIn: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onDelete: () -> Unit = {},
    /** The log, for checking the reader under Developer details. */
    sessions: List<site.hammerlimbo.unhinged.core.Session> = emptyList(),
    /** Whether weights are in pounds rather than kilograms. */
    pounds: Boolean = false,
    onPounds: (Boolean) -> Unit = {},
) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    var dev by remember { mutableStateOf(devOpen) }

    Column(modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText("Settings", Modifier.weight(1f).semantics { heading() }, style = Type.heading)
            TextAction("Close", onClick = onClose)
        }

        if (backup != null && backup.canSignIn) AccountBlock(backup, confirmOpen, onSignIn, onSignOut, onDelete)

        val signedIn = backup?.account != null
        Label("Your data", Modifier.padding(top = 18.dp))
        Column(Modifier.padding(top = 8.dp, bottom = 12.dp).fillMaxWidth().card()) {
            InfoRow("Your log", if (signedIn) "On this device and in your account" else "On this device")
            Rule()
            InfoRow("Notes about your body", "This device only, never sent")
        }
        // Only for someone who turned the old anonymous copy on before signing in existed: a way to end it.
        if (backup != null && !signedIn && backup.state != CopyState.OFF && backup.state != CopyState.UNAVAILABLE) {
            val n = backup.sessions
            BasicText(
                "An older anonymous cloud copy is on: ${backup.state.text}" + (if (n != null) ", $n ${if (n == 1) "session" else "sessions"}" else "") + ".",
                Modifier.padding(bottom = 12.dp),
                style = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp),
            )
            Btn(
                if (backup.state == CopyState.ERASING) "Erasing the cloud copy" else "Stop and erase the cloud copy",
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                enabled = backup.state != CopyState.ERASING,
            ) { backup.eraseAndTurnOff() }
        }

        Label("Units", Modifier.padding(top = 24.dp))
        SettingSwitch(
            "Weights in pounds",
            if (pounds) "A number typed with no unit is read as pounds. Type kg to log kilograms."
            else "A number typed with no unit is read as kilograms. Type lb to log pounds.",
            pounds,
            onPounds,
        )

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
        if (onTour != null) TextAction("Show the tour again", Modifier.offset(x = (-8).dp), bright = true, onClick = onTour)

        TextAction(if (dev) "Hide developer details" else "Developer details", Modifier.padding(top = 28.dp).offset(x = (-8).dp)) { dev = !dev }
        if (dev) {
            ShowWhereSwitch(LocalShowWhere.current, onShowWhere)
            DeveloperDetails(model, sessions)
        }
    }
}

/** How long ago the log was last in step with the account, in words, with the number of sessions. */
fun syncLine(sync: SyncState, syncedAt: Long?, sessions: Int, now: Long): String {
    val count = "$sessions ${if (sessions == 1) "session" else "sessions"}"
    return when {
        sync == SyncState.WAITING -> "Waiting for a connection · $count"
        sync == SyncState.ERROR -> "Could not sync. It will try again."
        sync == SyncState.SYNCING || syncedAt == null -> "Syncing · $count"
        else -> {
            val min = (now - syncedAt) / 60_000
            "Synced ${if (min < 1) "just now" else if (min < 60) "$min min ago" else "at ${clock(syncedAt)}"} · $count"
        }
    }
}

/**
 * The first block of Settings: signing in with Google, offered and never required. Signed in: who, how the sync is
 * going, and the ways out, with a confirm step before the account is deleted.
 */
@Composable
private fun AccountBlock(backup: site.hammerlimbo.unhinged.sync.Backup, confirmOpen: Boolean, onSignIn: () -> Unit, onSignOut: () -> Unit, onDelete: () -> Unit) {
    val account = backup.account
    var confirm by remember { mutableStateOf(confirmOpen) }
    // Signed out, by deleting or otherwise: the confirm step closes with it.
    LaunchedEffect(account) { if (account == null) confirm = false }
    val note = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp)

    Label("Account", Modifier.padding(top = 18.dp))
    if (account == null) {
        BasicText("Sign in to keep your log on your phone and on the web.", Modifier.padding(top = 12.dp, bottom = 12.dp), style = note)
        // Text only: no third-party logo.
        Btn(if (backup.signingIn) "Signing in" else "Continue with Google", Modifier.fillMaxWidth().heightIn(min = 52.dp), filled = true, enabled = !backup.signingIn, onClick = onSignIn)
    } else {
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(Ink.strength), contentAlignment = Alignment.Center) {
                BasicText((account.name.ifBlank { account.email }.trim().firstOrNull() ?: '?').uppercase(), style = Type.row.copy(fontSize = 20.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.W800))
            }
            HSpace(14.dp)
            Column(Modifier.weight(1f)) {
                BasicText(account.name.ifBlank { account.email }, style = Type.row.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.W800))
                if (account.name.isNotBlank()) BasicText(account.email, style = note)
            }
        }
        SyncLine(backup)
        if (confirm) {
            SlideIn(modifier = Modifier.padding(top = 14.dp)) {
                Column(
                    Modifier.fillMaxWidth().clip(CardShape).background(Ink.strength.copy(alpha = 0.08f)).border(1.dp, Ink.strength, CardShape).padding(16.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    BasicText("Delete your account?", Modifier.semantics { heading() }, style = Type.row.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.W800))
                    BasicText("This deletes your account and everything kept in it. The log on this device stays.", Modifier.padding(top = 6.dp), style = note)
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(top = 14.dp).fillMaxWidth()) {
                        val delete: @Composable (Modifier) -> Unit = { m ->
                            Btn(if (backup.deleting) "Deleting" else "Delete account", m.heightIn(min = 52.dp), danger = true, enabled = !backup.deleting, onClick = onDelete)
                        }
                        val cancel: @Composable (Modifier) -> Unit = { m -> Btn("Cancel", m.heightIn(min = 52.dp), enabled = !backup.deleting) { confirm = false } }
                        // Side by side while both labels fit on one line; one above the other on a narrow phone or a large font.
                        if (maxWidth / androidx.compose.ui.platform.LocalDensity.current.fontScale < 340.dp) {
                            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                                delete(Modifier.fillMaxWidth())
                                cancel(Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                                delete(Modifier.weight(1f))
                                cancel(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        } else {
            Row(Modifier.padding(top = 6.dp).offset(x = (-8).dp)) {
                TextAction("Sign out", bright = true, onClick = onSignOut)
                HSpace(8.dp)
                TextAction("Delete my account", bright = true) { confirm = true }
            }
        }
    }
    backup.error?.let {
        BasicText(it, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = note.copy(color = Ink.strength))
    }
    VSpace(6.dp)
}

/** How the sync is going: a dot in the colour of the state, and the line. Kept current while shown. */
@Composable
private fun SyncLine(backup: site.hammerlimbo.unhinged.sync.Backup) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(backup.syncedAt) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(30_000)
        }
    }
    val dot = when (backup.sync) {
        SyncState.SYNCED -> Ink.mobility
        SyncState.SYNCING -> Ink.sport
        SyncState.WAITING -> Ink.porcelain3
        SyncState.ERROR -> Ink.strength
    }
    Row(Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        HSpace(10.dp)
        BasicText(
            syncLine(backup.sync, backup.syncedAt, backup.sessions ?: 0, now),
            style = Type.label.copy(fontSize = 14.sp, lineHeight = 18.sp, letterSpacing = 0.06.em),
        )
    }
}

/** The one switch under Developer details: labels on every answer saying where it was made. */
@Composable
private fun ShowWhereSwitch(on: Boolean, onChange: (Boolean) -> Unit) =
    SettingSwitch("Show where each answer was made", "On this phone or in the cloud, on every reading, summary and session", on, onChange)

/** A setting that is on or off, in a card, with what it does under its name. */
@Composable
private fun SettingSwitch(title: String, detail: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.padding(top = 8.dp, bottom = 12.dp).fillMaxWidth().card()
            .press(role = androidx.compose.ui.semantics.Role.Switch, label = title) { onChange(!on) }
            .semantics { stateDescription = if (on) "On" else "Off" }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(title, style = Type.row)
            BasicText(detail, Modifier.padding(top = 3.dp), style = Type.body)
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
private fun DeveloperDetails(model: ReadingModel?, sessions: List<site.hammerlimbo.unhinged.core.Session> = emptyList()) {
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

        if (model != null && status != DeviceStatus.NO_FIREBASE) ReaderCheckBlock(model, sessions, status, deviceName)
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
