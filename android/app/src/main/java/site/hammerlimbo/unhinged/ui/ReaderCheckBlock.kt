package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.ai.DeviceStatus
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.ai.Served
import site.hammerlimbo.unhinged.core.CheckRead
import site.hammerlimbo.unhinged.core.CheckRow
import site.hammerlimbo.unhinged.core.Mode
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.casesFromLog
import site.hammerlimbo.unhinged.core.checkReader
import site.hammerlimbo.unhinged.core.readingFromRead
import site.hammerlimbo.unhinged.core.report
import site.hammerlimbo.unhinged.core.summarise

/** Cloud lines are spaced so a check stays inside the free tier's requests per minute. */
private const val CLOUD_GAP_MS = 4500L

private val Pill = RoundedCornerShape(50)

@Composable
private fun Choice(text: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .press(enabled = enabled, role = Role.RadioButton, sink = 0.96f, onClick = onClick)
            .semantics { selected = on }
            .heightIn(min = 48.dp)
            .clip(Pill)
            .background(Ink.card)
            .border(1.dp, if (on) Ink.mobility else Ink.ruleLift, Pill)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(text, style = Type.body.copy(color = if (on) Ink.porcelain else Ink.porcelain2))
    }
}

private fun seconds(ms: Long?) = if (ms == null) "–" else "%.1f s".format(ms / 1000.0)

/**
 * Reads the person's own saved sessions again on one path and compares each with what was saved. Under Developer
 * details; it saves and changes nothing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderCheckBlock(model: ReadingModel, sessions: List<Session>, status: DeviceStatus?, deviceName: String?) {
    val scope = rememberCoroutineScope()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val log = remember(sessions) { casesFromLog(sessions) }
    val ready = status == DeviceStatus.AVAILABLE
    var onDevice by remember(ready) { mutableStateOf(ready) }
    var rows by remember { mutableStateOf<List<CheckRow>?>(null) }
    var ranOnDevice by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var stop by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val count = log.cases.size
    val note = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp)

    Column(Modifier.padding(top = 22.dp).fillMaxWidth()) {
        Label("Check the reader", Modifier.semantics { heading() })
        BasicText("Reads your saved sessions again and compares each with what was saved. Nothing is saved or changed.", Modifier.padding(top = 6.dp, bottom = 10.dp), style = note)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice("On this phone", onDevice, enabled = running == null && ready) { onDevice = true }
            Choice("In the cloud", !onDevice, enabled = running == null) { onDevice = false }
        }
        if (!ready) BasicText("The on-device model is not ready on this phone, so only the cloud can be checked here.", Modifier.padding(top = 10.dp), style = note)
        if (!onDevice && count > 1) {
            BasicText("Cloud lines are spaced ${CLOUD_GAP_MS / 1000.0} s apart to stay inside the free allowance: about ${(count * (CLOUD_GAP_MS + 2500) + 59_999) / 60_000} min.", Modifier.padding(top = 10.dp), style = note)
        }
        if (log.skipped > 0) {
            BasicText("${log.skipped} saved ${if (log.skipped == 1) "session is" else "sessions are"} left out: rest days, and sessions with something added by hand.", Modifier.padding(top = 10.dp), style = note)
        }

        val r = running
        if (r != null) {
            Btn("Stop · ${r.first} of ${r.second}", Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 52.dp)) { stop = true }
        } else {
            Btn("Check $count ${if (count == 1) "line" else "lines"}", Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 52.dp), filled = true, enabled = count > 0 && (!onDevice || ready)) {
                val path = onDevice
                stop = false
                copied = false
                ranOnDevice = path
                rows = emptyList()
                running = 0 to count
                scope.launch {
                    var first = true
                    val out = checkReader(
                        log.cases,
                        { c ->
                            if (!path && !first) kotlinx.coroutines.delay(CLOUD_GAP_MS)
                            first = false
                            val m = model.read(c.text, c.text, lastWeight = { n -> c.lastWeights[n] }, only = if (path) Mode.ONLY_ON_DEVICE else Mode.ONLY_IN_CLOUD)
                            CheckRead(readingFromRead(m.read.orEmpty()), if (m.served == Served.ON_DEVICE) "on-device" else "cloud", m.ms)
                        },
                        onRow = { row, done ->
                            rows = rows.orEmpty() + row
                            running = done to count
                        },
                        stopped = { stop },
                    )
                    rows = out
                    running = null
                }
            }
        }

        val shown = rows
        if (!shown.isNullOrEmpty()) {
            val s = summarise(shown, ranOnDevice)
            Column(
                Modifier.padding(top = 14.dp).fillMaxWidth().card(Ink.lift, Ink.ruleLift).padding(horizontal = 14.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                BasicText("${s.passed} of ${s.total} read exactly as saved", style = Type.row.copy(fontSize = 20.sp, lineHeight = 26.sp))
                Label(
                    "median ${seconds(s.medianMs)} · ${s.onPath} of ${s.total} ${if (ranOnDevice) "on this phone" else "in the cloud"}" + if (s.errors > 0) " · ${s.errors} not read" else "",
                    Modifier.padding(top = 6.dp),
                )
                for (m in shown.filter { !it.ok }) {
                    Column(Modifier.padding(top = 10.dp)) {
                        BasicText("“${m.text}”", style = Type.bodyBright)
                        BasicText(if (m.served.startsWith("error")) m.served.replace("error: ", "Not read: ") else "Read differently", style = note)
                    }
                }
                if (running == null) {
                    TextAction(if (copied) "Copied" else "Copy the results", Modifier.padding(top = 6.dp), bright = true) {
                        val phone = listOfNotNull(android.os.Build.MANUFACTURER, android.os.Build.MODEL).joinToString(" ") + (deviceName?.let { ", $it" } ?: "")
                        clipboard.setText(
                            androidx.compose.ui.text.AnnotatedString(
                                report(shown, ranOnDevice, "Own log, ${shown.size} lines", phone, java.time.Instant.now().toString()),
                            ),
                        )
                        copied = true
                    }
                }
            }
        }
    }
}
