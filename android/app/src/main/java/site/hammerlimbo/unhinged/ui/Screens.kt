package site.hammerlimbo.unhinged.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.TodayView
import site.hammerlimbo.unhinged.core.byDay
import site.hammerlimbo.unhinged.core.dayLabel
import site.hammerlimbo.unhinged.core.isBodyweight
import site.hammerlimbo.unhinged.core.todayView
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
private val WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.UK)

/* -------------------------------------------------------------- history */

/** Saved sessions by day, newest first. A session can be changed on the confirm sheet, or deleted with an undo. */
@Composable
fun HistoryScreen(
    sessions: List<Session>,
    today: LocalDate,
    zone: ZoneId,
    status: String?,
    onEdit: (Session) -> Unit,
    onDelete: (Session) -> Unit,
    onRestore: (Session) -> Unit,
    modifier: Modifier = Modifier,
) {
    var deleted by remember { mutableStateOf<Session?>(null) }
    // The offer to undo stays for a few seconds, then the delete stands.
    LaunchedEffect(deleted) {
        if (deleted != null) {
            delay(7000)
            deleted = null
        }
    }
    val groups = remember(sessions, zone) { byDay(sessions, zone) }

    Column(modifier) {
        // A lazy list: only the cards on screen are composed, however long the history grows.
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
            if (status != null && deleted == null) {
                item(key = "status") {
                    SlideIn { BasicText(status, Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.row) }
                }
            }
            if (groups.isEmpty()) {
                item(key = "empty") {
                    BasicText("Nothing saved yet. Your sessions will appear here as routes.", Modifier.padding(top = 24.dp), style = Type.body)
                }
            }
            for (group in groups) {
                item(key = "day-${group.day}", contentType = "day") {
                    BasicText(dayLabel(group.day, today), Modifier.padding(top = 14.dp, bottom = 8.dp, start = 2.dp).semantics { heading() }, style = Type.day)
                }
                items(group.sessions, key = { it.id }, contentType = { "session" }) { s ->
                    Column(Modifier.animateItem()) {
                        SessionCard(s, zone, onEdit = { onEdit(s) }, onDelete = {
                            onDelete(s)
                            deleted = s
                        })
                        VSpace(8.dp)
                    }
                }
            }
        }
        deleted?.let { gone ->
            RiseIn {
                Row(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).fillMaxWidth().card(Ink.lift, Ink.ruleLift).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText("Session deleted.", Modifier.weight(1f), style = Type.row.copy(fontSize = Type.small.fontSize * 1.14f))
                    Btn("Undo", filled = true) {
                        onRestore(gone)
                        deleted = null
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionCard(s: Session, zone: ZoneId, onEdit: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().card().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 0.dp)) {
        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(s.line.ink))
            HSpace(8.dp)
            Label("${s.line.label} line", Modifier.weight(1f), bright = true)
            if (s.sample) {
                Label("Sample", Modifier.dashedBorder(Ink.porcelain3, 4.dp).padding(horizontal = 6.dp, vertical = 1.dp))
                HSpace(8.dp)
            }
            Label(Instant.parse(s.at).atZone(zone).format(TIME))
        }
        if (s.words.isNotEmpty()) BasicText(s.words, Modifier.padding(top = 6.dp, end = 8.dp), style = Type.words.copy(fontSize = Type.small.fontSize * 1.07f, lineHeight = Type.small.lineHeight, color = Ink.porcelain2))
        VSpace(8.dp)
        for (st in s.stations) {
            ListRow(st.name, fmtWork(st.sets, st.reps, st.seconds), if (st.kg == null) "bodyweight" else "${fmtKg(st.kg)} kg", numberMiddle = true)
        }
        for (c in s.classes) ListRow(c.name, c.line.label, fmtMinutes(c.minutes), numberMiddle = false)
        Box(Modifier.padding(top = 8.dp, end = 8.dp).fillMaxWidth().height(1.dp).background(Ink.rule))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextAction("Change", onClick = onEdit)
            HSpace(4.dp)
            TextAction("Delete", onClick = onDelete)
        }
    }
}

@Composable
private fun ListRow(name: String, middle: String, right: String, numberMiddle: Boolean) {
    Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(name, Modifier.weight(1f), style = Type.row)
        if (numberMiddle) BasicText(middle, style = Type.listNum) else Label(middle)
        BasicText(right, Modifier.width(96.dp), style = Type.listNum.copy(textAlign = TextAlign.End))
    }
}

/** Something that arrives from below: the undo bar. */
@Composable
private fun RiseIn(content: @Composable () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(350, easing = Out)) }
    Box(Modifier.graphicsLayer { alpha = t.value; translationY = 10.dp.toPx() * (1f - t.value) }) { content() }
}

/* ---------------------------------------------------------------- today */

private val SERVED = mapOf(ServedBy.CLOUD to "Written in the cloud", ServedBy.ON_DEVICE to "Written on this phone", ServedBy.SAMPLE to "Sample session")

/** The session suggested for today, or for tomorrow once today is logged. Stored, so it reads with no signal. */
@Composable
fun TodayScreen(
    suggestions: List<Suggestion>,
    sessions: List<Session>,
    today: LocalDate,
    zone: ZoneId,
    onStart: (Suggestion) -> Unit,
    onLog: () -> Unit,
    modifier: Modifier = Modifier,
    /** Writes tomorrow's session now, or null when there is no model to ask. */
    onPlan: (() -> Unit)? = null,
    planning: Boolean = false,
    planError: String? = null,
    /** Stores a flag on a suggested session. */
    onReport: ((Report) -> Unit)? = null,
) {
    val view = remember(suggestions, sessions, today) { todayView(suggestions, sessions, today, zone) }
    val canPlan = onPlan != null && sessions.any { !it.sample }
    Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (view) {
                is TodayView.Plan -> {
                    val s = view.suggestion
                    val ink = s.line.ink
                    Dials(sessions, s.line, today, zone)
                    RouteRow(ink, Stop.ORIGIN) {
                        Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().card().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                            Label("${if (view.tomorrow) "Tomorrow" else "Today"} on the ${s.line.label} line")
                            VSpace(3.dp)
                            BasicText(s.why, style = Type.bodyBright.copy(lineHeight = Type.words.lineHeight))
                        }
                    }
                    RouteRow(ink, Stop.PASS) {
                        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(when (s.servedBy) { ServedBy.CLOUD -> Icons.cloud; ServedBy.ON_DEVICE -> Icons.phone; ServedBy.SAMPLE -> Icons.tag }, Ink.porcelain2, 16.dp, stroke = 2f)
                            HSpace(6.dp)
                            Label(SERVED.getValue(s.servedBy) + if (s.servedBy == ServedBy.SAMPLE) "" else ", " + Instant.parse(s.at).atZone(zone).format(WHEN), Modifier.weight(1f, fill = false))
                            if (onReport != null && s.servedBy != ServedBy.SAMPLE) {
                                HSpace(4.dp)
                                ReportControl({ reason ->
                                    onReport(Report(java.util.UUID.randomUUID().toString(), Instant.now().toString(), "suggestion", reason, "Counts from the last 28 days",
                                        (listOf(s.why) + s.lifts.map { "${it.name} ${fmtWork(it.sets, it.reps, it.seconds)}" } + s.activities.map { "${it.name} ${it.minutes} min" }).joinToString("; "),
                                        if (s.servedBy == ServedBy.ON_DEVICE) "on-device" else "cloud"))
                                })
                            }
                        }
                    }
                    s.lifts.forEachIndexed { i, l ->
                        RouteRow(ink, Stop.PLANNED, ticks = l.sets, dimTicks = true) {
                            SlideIn(delayMs = i * 50) {
                                Column(Modifier.padding(bottom = 18.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(l.name, Modifier.weight(1f), style = Type.name)
                                        if (l.kg == null) Label(if (isBodyweight(l.name)) "Bodyweight" else "Your call")
                                        else BasicText(buildAnnotatedString {
                                            append(fmtKg(l.kg))
                                            withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(" KG") }
                                        }, style = Type.kg)
                                    }
                                    Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(fmtWork(l.sets, l.reps, l.seconds), style = Type.work)
                                        HSpace(8.dp)
                                        Label(if (l.seconds != null) "Sets × hold" else "Sets × reps")
                                    }
                                }
                            }
                        }
                    }
                    s.activities.forEachIndexed { i, a ->
                        RouteRow(ink, Stop.CLASS) {
                            SlideIn(delayMs = (s.lifts.size + i) * 50) {
                                Column(Modifier.padding(bottom = 18.dp).heightIn(min = 56.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(a.name, Modifier.weight(1f), style = Type.name)
                                        BasicText(buildAnnotatedString {
                                            append("${a.minutes}")
                                            withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(" MIN") }
                                        }, style = Type.kg)
                                    }
                                    Label("${a.line.label} line", Modifier.padding(top = 4.dp))
                                }
                            }
                        }
                    }
                    RouteRow(ink, Stop.PASS) {
                        val sets = s.lifts.sumOf { it.sets }
                        val parts = listOfNotNull(
                            if (s.lifts.isNotEmpty()) "${s.lifts.size} ${if (s.lifts.size == 1) "lift" else "lifts"}, $sets sets" else null,
                            s.activities.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name },
                        )
                        Label(parts.joinToString(" and "), Modifier.padding(top = 8.dp, bottom = 24.dp))
                    }
                }
                is TodayView.Done -> {
                    Dials(sessions, null, today, zone, drop = false)
                    Quiet("Logged today", "Tomorrow’s session is written in the evening, while you are online, and kept here for the gym.") {
                        for (s in view.sessions) {
                            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(s.line.ink))
                                HSpace(8.dp)
                                BasicText("${s.line.label} line", Modifier.weight(1f), style = Type.row)
                                BasicText(savedSummary(s), style = Type.body)
                            }
                        }
                    }
                    if (canPlan) PlanButton(onPlan!!, planning, planError)
                }
                is TodayView.Empty -> {
                    Dials(sessions, null, today, zone, drop = false)
                    Quiet(
                        if (view.hasHistory) "Nothing written for today" else "No session yet",
                        if (view.hasHistory) "A session for the next day is written each evening from what you have logged, while you are online. It is kept here, so it reads in the gym with no signal."
                        else "Log what you do for a few days. Each evening a session for the next day is written from it and kept here, so it reads in the gym with no signal.",
                    ) {}
                    if (canPlan) PlanButton(onPlan!!, planning, planError)
                }
            }
        }
        Box(Modifier.fillMaxWidth().background(Ink.dock).topRule().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
            when (view) {
                is TodayView.Plan -> SavePlate(if (view.tomorrow) "Do it now instead" else "Start this session", Modifier.fillMaxWidth()) { onStart(view.suggestion) }
                else -> SavePlate("Log a session", Modifier.fillMaxWidth(), onClick = onLog)
            }
        }
    }
}

@Composable
private fun PlanButton(onPlan: () -> Unit, planning: Boolean, error: String?) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Btn(if (planning) "Writing tomorrow’s session" else "Write tomorrow’s session now", Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !planning, onClick = onPlan)
        error?.let { BasicText(it, Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.body.copy(color = Ink.strength)) }
    }
}

@Composable
private fun Quiet(title: String, text: String, list: @Composable () -> Unit) {
    SlideIn {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 24.dp)) {
            BasicText(title, Modifier.semantics { heading() }, style = Type.heading)
            Column(Modifier.padding(top = 6.dp)) { list() }
            BasicText(text, Modifier.padding(top = 4.dp), style = Type.body)
        }
    }
}

/* -------------------------------------------------------------- welcome */

/** First launch: what the app is, shown by example, and two ways in. */
@Composable
fun WelcomeScreen(today: LocalDate, zone: ZoneId, onStart: () -> Unit, onSample: () -> Unit, modifier: Modifier = Modifier) {
    val ink = Line.STRENGTH.ink
    Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SlideIn {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 18.dp)) {
                    BasicText("A workout tracker for those who do not have a structured workout.", Modifier.semantics { heading() }, style = Type.pitch)
                    BasicText("Lifting, a run, a game of badminton, a class: type what you did, the way you would text it. It comes back sorted for you to check, and nothing is saved until you have looked.", Modifier.padding(top = 8.dp), style = Type.body)
                }
            }
            Dials(emptyList(), Line.STRENGTH, today, zone)
            RouteRow(ink, Stop.ORIGIN) {
                Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().card().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                    Label("You type")
                    VSpace(3.dp)
                    BasicText("bench 4x8 @60, ohp 3x10 @30", style = Type.words)
                }
            }
            for ((i, row) in listOf(Triple("Bench press", "4 × 8", "60"), Triple("Overhead press", "3 × 10", "30")).withIndex()) {
                RouteRow(ink, Stop.STATION, ticks = if (i == 0) 4 else 3) {
                    SlideIn(delayMs = 350 + i * 250) {
                        Column(Modifier.padding(bottom = 18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BasicText(row.first, Modifier.weight(1f), style = Type.name)
                                BasicText(buildAnnotatedString {
                                    append(row.third)
                                    withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(" KG") }
                                }, style = Type.kg)
                            }
                            Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicText(row.second, style = Type.work)
                                HSpace(8.dp)
                                Label("Sets × reps")
                            }
                        }
                    }
                }
            }
            RouteRow(ink, Stop.PASS, minHeight = 30.dp) {}
        }
        Column(Modifier.fillMaxWidth().background(Ink.dock).topRule().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SavePlate("Start logging", Modifier.fillMaxWidth(), onClick = onStart)
            Btn("Try with sample data", Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = onSample)
            PrivacyLine("For adults (18+). Unhinged keeps a log of what you tell it. It does not give medical advice.")
        }
    }
}

@Suppress("unused")
private val keepFontWeight = FontWeight.W800

const val PRIVACY_URL = "https://unhinged-log.web.app/privacy"

/** The small print, with a link to the privacy policy that opens in the browser. */
@Composable
fun PrivacyLine(text: String, modifier: Modifier = Modifier) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    Row(modifier.padding(horizontal = 2.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(text, Modifier.weight(1f), style = Type.small)
        TextAction("Privacy", bright = true) { runCatching { uri.openUri(PRIVACY_URL) } }
    }
}

