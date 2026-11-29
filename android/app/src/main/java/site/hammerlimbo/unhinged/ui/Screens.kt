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
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import site.hammerlimbo.unhinged.core.ActiveNiggle
import site.hammerlimbo.unhinged.core.BodyNote
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.PlannedLift
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.activeNiggles
import site.hammerlimbo.unhinged.core.adjust
import site.hammerlimbo.unhinged.core.marksFor
import site.hammerlimbo.unhinged.core.niggleName
import site.hammerlimbo.unhinged.core.swapFor
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.TodayView
import site.hammerlimbo.unhinged.core.byDay
import site.hammerlimbo.unhinged.core.dayLabel
import site.hammerlimbo.unhinged.core.isBodyweight
import site.hammerlimbo.unhinged.core.linesOf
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
    /** Notes about the body, kept on this phone. */
    notes: List<BodyNote> = emptyList(),
    onDeleteNote: ((BodyNote) -> Unit)? = null,
    /** A day to open at, from the week's stations on Home; [onFocused] is called once it is in view. */
    focusDay: LocalDate? = null,
    onFocused: () -> Unit = {},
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
    // Which lifts in each session beat everything logged before it: their New best plate stays on the card.
    val bests = remember(sessions) { site.hammerlimbo.unhinged.core.bestsBySession(sessions) }
    // Notes saved alone, with no session, are listed above the days.
    val loose = remember(notes, sessions) { notes.filter { n -> n.sessionId == null || sessions.none { it.id == n.sessionId } }.sortedByDescending { it.at } }

    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // Opened at a day: its heading is brought to the top. Its place is counted the way the list below is built.
    LaunchedEffect(focusDay) {
        val day = focusDay ?: return@LaunchedEffect
        var i = if (status != null && deleted == null) 1 else 0
        if (loose.isNotEmpty()) i += 1 + loose.size
        for (g in groups) {
            if (g.day == day) {
                list.scrollToItem(i)
                break
            }
            i += 1 + g.sessions.size
        }
        onFocused()
    }

    Column(modifier) {
        // A lazy list: only the cards on screen are composed, however long the history grows.
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
            if (status != null && deleted == null) {
                item(key = "status") {
                    SlideIn { BasicText(status, Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.row) }
                }
            }
            if (loose.isNotEmpty()) {
                item(key = "notes-title", contentType = "day") {
                    BasicText("Notes about your body", Modifier.padding(top = 14.dp, bottom = 8.dp, start = 2.dp).semantics { heading() }, style = Type.day)
                }
                items(loose, key = { "note-" + it.id }, contentType = { "note" }) { n ->
                    Column(Modifier.animateItem()) {
                        NoteLine(n, dayLabel(Instant.parse(n.at).atZone(zone).toLocalDate(), today), onDeleteNote)
                        VSpace(8.dp)
                    }
                }
            }
            if (groups.isEmpty() && loose.isEmpty()) {
                item(key = "empty") {
                    BasicText("Nothing saved yet. Your sessions will appear here as routes.", Modifier.padding(top = 24.dp), style = Type.body)
                }
            }
            for (group in groups) {
                item(key = "day-${group.day}", contentType = "day") {
                    BasicText(dayLabel(group.day, today), Modifier.padding(top = 14.dp, bottom = 8.dp, start = 2.dp).semantics { heading() }, style = Type.day)
                }
                items(group.sessions, key = { it.id }, contentType = { if (it.rest) "rest" else if (it.untrained) "rails" else "session" }) { s ->
                    Column(Modifier.animateItem()) {
                        if (s.rest) RestCard(onDelete = {
                            onDelete(s)
                            deleted = s
                        }) else if (s.untrained) OffRailsCard(s, notes.filter { it.sessionId == s.id }, onDeleteNote, onDelete = {
                            onDelete(s)
                            deleted = s
                        }) else SessionCard(s, zone, notes.filter { it.sessionId == s.id }, onDeleteNote, bests[s.id].orEmpty(), onEdit = { onEdit(s) }, onDelete = {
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
                    BasicText(if (gone.rest) "Rest day deleted." else "Session deleted.", Modifier.weight(1f), style = Type.row.copy(fontSize = Type.small.fontSize * 1.14f))
                    Btn("Undo", filled = true) {
                        onRestore(gone)
                        deleted = null
                    }
                }
            }
        }
    }
}

/** A rest day the person logged: one muted line, with only Delete. */
@Composable
private fun RestCard(onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().card(Ink.card.copy(alpha = 0.8f), Ink.rule.copy(alpha = 0.8f)).padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.porcelain3))
        HSpace(8.dp)
        Label("Rest day", Modifier.weight(1f))
        TextAction("Delete", label = "Delete the rest day", onClick = onDelete)
    }
}

/** No lifts and no activities: a day of only things off the rails. */
private val Session.untrained get() = stations.isEmpty() && classes.isEmpty()

/**
 * A day of only things off the rails: muted like a rest day, with the things, the app's line and any note about the
 * body kept with it. Only Delete, as for a rest day.
 */
@Composable
private fun OffRailsCard(s: Session, notes: List<BodyNote>, onDeleteNote: ((BodyNote) -> Unit)?, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().card(Ink.card.copy(alpha = 0.8f), Ink.rule.copy(alpha = 0.8f)).padding(start = 14.dp, end = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.porcelain3))
            HSpace(8.dp)
            // The card's heading already says it, so the things below are not labelled again.
            Label("Off the rails", Modifier.weight(1f).semantics { heading() })
            TextAction("Delete", Modifier.heightIn(min = 48.dp), label = "Delete the day off the rails", onClick = onDelete)
        }
        OffRailsRow(s, labelled = false, Modifier.padding(end = 8.dp))
        for (n in notes) NoteLine(n, null, onDeleteNote, Modifier.padding(top = 8.dp, end = 8.dp))
        VSpace(12.dp)
    }
}

/** What went off the rails that day, and the app's line about it; nothing when there was none. */
@Composable
private fun OffRailsRow(s: Session, labelled: Boolean, modifier: Modifier = Modifier) {
    if (s.offRails.isEmpty()) return
    val things = s.offRails.joinToString(", ") { r -> if (r.count != null) "${r.name} × ${r.count}" else r.name }
    Column(
        modifier.fillMaxWidth()
            .then(if (labelled) Modifier.padding(top = 10.dp).dashedTopRule(Ink.ruleLift).padding(top = 10.dp) else Modifier)
            .padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BasicText(
            buildAnnotatedString {
                if (labelled) {
                    withStyle(SpanStyle(fontFamily = Cond, fontWeight = FontWeight.W800, fontSize = 13.sp, letterSpacing = 0.08.em, color = Ink.porcelain2)) { append(caps("Off the rails")) }
                    append("  ")
                }
                append(things)
            },
            style = OFF_DAY,
        )
        s.quip?.let { BasicText(it, style = OFF_DAY.copy(color = Ink.porcelain)) }
    }
}

private val OFF_DAY = androidx.compose.ui.text.TextStyle(fontFamily = Sans, fontWeight = FontWeight.W400, fontSize = 15.sp, lineHeight = 20.sp, color = Ink.porcelain2)

/** A dashed hairline along the top edge. */
private fun Modifier.dashedTopRule(color: androidx.compose.ui.graphics.Color): Modifier = this.drawBehind {
    drawLine(color, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(size.width, 0f), 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
}

@Composable
private fun SessionCard(s: Session, zone: ZoneId, notes: List<BodyNote>, onDeleteNote: ((BodyNote) -> Unit)?, bests: Set<String>, onEdit: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.fillMaxWidth().card().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 0.dp)) {
        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // Every line the session touches, each with its own colour.
            val lines = linesOf(s.stations, s.classes)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                for (l in lines) {
                    Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(l.ink))
                    HSpace(8.dp)
                    Label(l.label, bright = true)
                    HSpace(8.dp)
                }
                Label(if (lines.size > 1) "lines" else "line", bright = true)
            }
            if (s.sample) {
                Label("Sample", Modifier.dashedBorder(Ink.porcelain3, 4.dp).padding(horizontal = 6.dp, vertical = 1.dp))
                HSpace(8.dp)
            }
            Label(Instant.parse(s.at).atZone(zone).format(TIME))
        }
        if (s.words.isNotEmpty()) BasicText(s.words, Modifier.padding(top = 6.dp, end = 8.dp), style = Type.words.copy(fontSize = Type.small.fontSize * 1.07f, lineHeight = Type.small.lineHeight, color = Ink.porcelain2))
        for (n in notes) NoteLine(n, null, onDeleteNote, Modifier.padding(top = 8.dp, end = 8.dp))
        VSpace(8.dp)
        for (st in s.stations) {
            ListRow(st.name, fmtWork(st.sets, st.reps, st.seconds), if (st.kg == null) "bodyweight" else "${fmtKg(st.kg)} ${unitLabel()}", numberMiddle = true, best = st.name.lowercase() in bests)
        }
        for (c in s.classes) ListRow(c.name, c.line.label, fmtClassTime(c.minutes), numberMiddle = false)
        OffRailsRow(s, labelled = true, Modifier.padding(end = 8.dp))
        Box(Modifier.padding(top = 8.dp, end = 8.dp).fillMaxWidth().height(1.dp).background(Ink.rule))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextAction("Change", onClick = onEdit)
            HSpace(4.dp)
            TextAction("Delete", onClick = onDelete)
        }
    }
}

@Composable
private fun ListRow(name: String, middle: String, right: String, numberMiddle: Boolean, best: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            BasicText(name, Modifier.weight(1f, fill = false), style = Type.row)
            if (best) {
                HSpace(8.dp)
                // The New best plate from the Log sheet, small, after the lift's name.
                BasicText(
                    caps("New best"),
                    Modifier.clip(RoundedCornerShape(4.dp)).background(Ink.porcelain).padding(start = 5.dp, end = 5.dp, top = 1.dp),
                    style = Type.label.copy(fontSize = 9.5.sp, lineHeight = 14.sp, letterSpacing = 0.16.em, fontWeight = FontWeight.W800, color = Ink.ground),
                    maxLines = 1, softWrap = false,
                )
            }
            HSpace(8.dp)
        }
        if (numberMiddle) BasicText(middle, style = Type.listNum) else Label(middle)
        BasicText(right, Modifier.width(96.dp), style = Type.listNum.copy(textAlign = TextAlign.End))
    }
}

/** A note about the body as it was typed, with what was picked out of it. Shown only here, on this phone. */
@Composable
private fun NoteLine(note: BodyNote, day: String?, onDelete: ((BodyNote) -> Unit)?, modifier: Modifier = Modifier) {
    val picked = listOfNotNull(note.weightKg?.let { "${fmtKg(it)} ${unitLabel()}" }) + note.niggles.map { niggleName(it.area, it.side) }
    Column(modifier.fillMaxWidth().dashedBorder(Ink.ruleLift, 12.dp, 1.dp).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = if (onDelete != null) 0.dp else 10.dp)) {
        LockLabel("Note, kept on this phone" + (day?.let { " · $it" } ?: "") + if (note.easedAt != null) " · gone now" else "")
        BasicText(note.words, Modifier.padding(top = 2.dp, end = 8.dp), style = Type.words.copy(fontSize = Type.small.fontSize * 1.07f, lineHeight = Type.small.lineHeight))
        if (picked.isNotEmpty()) BasicText(picked.joinToString(" · "), Modifier.padding(top = 2.dp), style = Type.small.copy(color = Ink.porcelain2, fontWeight = FontWeight.W600))
        if (onDelete != null) TextAction("Delete note", Modifier.padding(start = 0.dp).graphicsLayer { translationX = -8.dp.toPx() }) { onDelete(note) }
    }
}

/** "today", "yesterday", or "on Fri 20 Nov". */
private fun noted(at: String, today: LocalDate, zone: ZoneId): String {
    val label = dayLabel(Instant.parse(at).atZone(zone).toLocalDate(), today)
    return if (label == "Today" || label == "Yesterday") label.lowercase() else "on $label"
}

/** A line under a lift or an activity that a remembered note touches. It states what was noted and offers a choice; it does not advise. */
@Composable
private fun Marked(niggle: ActiveNiggle, today: LocalDate, zone: ZoneId, swap: PlannedLift? = null, onSwap: ((PlannedLift?) -> Unit)? = null) {
    Column(Modifier.padding(top = 8.dp).fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
        LockLabel("You noted your ${niggleName(niggle.area, niggle.side)} ${noted(niggle.at, today, zone)}.", Modifier.padding(top = 8.dp))
        if (onSwap != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (swap != null) TextAction("Swap for ${swap.name}", bright = true) { onSwap(swap) }
                TextAction("Leave it out", bright = true) { onSwap(null) }
            }
        }
    }
}

/** What the app is remembering about the body, with a way to say it has passed. Kept on this phone. */
@Composable
private fun Remembered(niggles: List<ActiveNiggle>, today: LocalDate, zone: ZoneId, onEased: ((String) -> Unit)?, modifier: Modifier = Modifier) {
    if (niggles.isEmpty()) return
    Column(modifier.fillMaxWidth().dashedBorder(Ink.ruleLift, 14.dp, 1.dp).padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 4.dp)) {
        LockLabel("Remembered on this phone")
        for (n in niggles) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.W700, color = Ink.porcelain)) { append(niggleName(n.area, n.side).replaceFirstChar { it.uppercase() }) }
                    append(", noted ${noted(n.at, today, zone)}: ")
                    withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) { append(n.note) }
                }, Modifier.weight(1f).padding(vertical = 6.dp), style = Type.body)
                if (onEased != null) TextAction("Gone now") { onEased(n.noteId) }
            }
        }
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

private val SERVED = mapOf(ServedBy.CLOUD to "Written in the cloud", ServedBy.ON_DEVICE to "Written on this phone", ServedBy.SAMPLE to "Sample session", ServedBy.YOU to "Set by you")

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
    /** Notes about the body, kept on this phone. The session is marked from them here, never in the cloud. */
    notes: List<BodyNote> = emptyList(),
    /** Stores a session changed on this phone: a lift swapped or left out. */
    onAdjust: ((Suggestion) -> Unit)? = null,
    /** The person says a remembered note no longer bothers them. */
    onEased: ((String) -> Unit)? = null,
    now: Instant = Instant.now(),
    /**
     * The import of a plan from a photo or a PDF, and the plan in use, drawn inline as the third way to change the
     * plan, given the session shown so the plan opens on the day it follows. Null when there is no
     * cloud model to read a plan.
     */
    planBox: (@Composable (Modifier, Suggestion?) -> Unit)? = null,
    /** Opens the shown session on the Log screen to be changed, and kept as the session for its day. */
    onEdit: ((Suggestion) -> Unit)? = null,
    /**
     * Opens the Log screen to type a session from nothing, for the day of the session shown (so it takes that
     * one's place), or for tomorrow when none is shown.
     */
    onType: ((LocalDate) -> Unit)? = null,
    /** Opens the coach, to talk the plan through, in place of this screen. Null when there is no cloud model. */
    onCoach: (() -> Unit)? = null,
) {
    val view = remember(suggestions, sessions, today) { todayView(suggestions, sessions, today, zone) }
    val niggles = remember(notes, today) { activeNiggles(notes, now) }
    val canPlan = onPlan != null && sessions.any { !it.sample }
    val change: @Composable (Suggestion?, Modifier) -> Unit = { shown, m ->
        ChangeBlock(
            onCoach = onCoach,
            onEdit = if (shown != null && onEdit != null) ({ onEdit(shown) }) else null,
            onType = onType?.let { type -> { type(shown?.let { LocalDate.parse(it.forDay) } ?: today.plusDays(1)) } },
            import = planBox,
            shown = shown,
            onPlan = if (canPlan) onPlan else null,
            planning = planning, error = planError, modifier = m,
        )
    }
    Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (view) {
                is TodayView.Plan -> {
                    val s = view.suggestion
                    // Each station is drawn on its own line: lifts on Strength, an activity on the line it rides.
                    val firstLine = if (s.lifts.isNotEmpty()) Line.STRENGTH else s.activities.firstOrNull()?.line ?: s.line
                    val ink = firstLine.ink
                    val tailInk = (s.activities.lastOrNull()?.line ?: firstLine).ink
                    val lines = (if (s.lifts.isEmpty()) emptyList() else listOf(Line.STRENGTH)) + s.activities.map { it.line }.distinct().filter { it != Line.STRENGTH || s.lifts.isEmpty() }
                    val marks = remember(s, niggles) { marksFor(s, niggles) }
                    Dials(sessions, firstLine, today, zone)
                    RouteRow(ink, Stop.ORIGIN) {
                        Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().card().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                            Label("${if (view.tomorrow) "Tomorrow" else "Today"} on the ${lines.joinToString(" and ") { it.label }} ${if (lines.size > 1) "lines" else "line"}")
                            VSpace(3.dp)
                            BasicText(s.why, style = Type.bodyBright.copy(lineHeight = Type.words.lineHeight))
                        }
                    }
                    RouteRow(ink, Stop.PASS) {
                        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            // Who wrote it: the person, the sample, or a model; which path a model ran on only when asked for.
                            val byModel = s.servedBy == ServedBy.CLOUD || s.servedBy == ServedBy.ON_DEVICE
                            val showWhere = LocalShowWhere.current
                            if (!byModel || showWhere) {
                                Icon(when (s.servedBy) { ServedBy.CLOUD -> Icons.cloud; ServedBy.ON_DEVICE -> Icons.phone; ServedBy.SAMPLE -> Icons.tag; ServedBy.YOU -> Icons.pencil }, Ink.porcelain2, 16.dp, stroke = 2f)
                                HSpace(6.dp)
                            }
                            Label((if (byModel && !showWhere) "Suggested" else if (s.servedBy == ServedBy.ON_DEVICE && s.why.startsWith("From your own log")) "Written from your log" else SERVED.getValue(s.servedBy)) + if (s.servedBy == ServedBy.SAMPLE) "" else ", " + Instant.parse(s.at).atZone(zone).format(WHEN), Modifier.weight(1f, fill = false))
                            // Only something a model wrote can be reported.
                            if (onReport != null && (s.servedBy == ServedBy.CLOUD || s.servedBy == ServedBy.ON_DEVICE)) {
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
                        RouteRow(Line.STRENGTH.ink, Stop.PLANNED, ticks = l.sets, dimTicks = true) {
                            SlideIn(delayMs = i * 50) {
                                Column(Modifier.padding(bottom = 18.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(l.name, Modifier.weight(1f), style = Type.name)
                                        if (l.kg == null) Label(if (isBodyweight(l.name)) "Bodyweight" else "Your call")
                                        else BasicText(buildAnnotatedString {
                                            append(fmtKg(l.kg))
                                            withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(" " + unitLabel().uppercase()) }
                                        }, style = Type.kg)
                                    }
                                    Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(fmtWork(l.sets, l.reps, l.seconds), style = Type.work)
                                        HSpace(8.dp)
                                        Label(if (l.seconds != null) "Sets × hold" else "Sets × reps")
                                    }
                                    s.adjusted.firstOrNull { it.to == l.name }?.let { LockLabel("In place of ${it.from}, changed on this phone", Modifier.padding(top = 2.dp)) }
                                    marks.lifts.getOrNull(i)?.let { n ->
                                        Marked(n, today, zone, swap = remember(s, sessions, niggles) { swapFor(l, s, sessions, niggles, now) }, onSwap = onAdjust?.let { store -> { to -> store(adjust(s, i, to)) } })
                                    }
                                }
                            }
                        }
                    }
                    s.activities.forEachIndexed { i, a ->
                        RouteRow(a.line.ink, Stop.CLASS) {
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
                                    marks.activities.getOrNull(i)?.let { Marked(it, today, zone) }
                                }
                            }
                        }
                    }
                    RouteRow(tailInk, Stop.PASS) {
                        val sets = s.lifts.sumOf { it.sets }
                        val parts = listOfNotNull(
                            if (s.lifts.isNotEmpty()) "${s.lifts.size} ${if (s.lifts.size == 1) "lift" else "lifts"}, $sets sets" else null,
                            s.activities.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name },
                        )
                        Column(Modifier.padding(bottom = 24.dp)) {
                            val left = s.adjusted.filter { it.to == null }
                            if (left.isNotEmpty()) LockLabel("Left out on this phone: ${left.joinToString(", ") { it.from }}", Modifier.padding(bottom = 10.dp))
                            Remembered(niggles, today, zone, onEased, Modifier.padding(bottom = 10.dp))
                            Label(parts.joinToString(" and "), Modifier.padding(top = 8.dp))
                            change(s, Modifier.padding(top = 22.dp))
                        }
                    }
                }
                is TodayView.Done -> {
                    Dials(sessions, null, today, zone, drop = false)
                    Quiet("Logged today", "Tomorrow’s session is written later today, while you are online, and kept here for the gym.") {
                        for (s in view.sessions) {
                            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(s.line.ink))
                                HSpace(8.dp)
                                // The lines the session is on, from what is in it: lifts and a run are on Strength and Cardio.
                                val on = site.hammerlimbo.unhinged.core.linesOf(s.stations, s.classes).ifEmpty { listOf(s.line) }.map { it.label }
                                BasicText(if (on.size == 1) "${on[0]} line" else on.dropLast(1).joinToString(", ") + " and " + on.last(), Modifier.weight(1f), style = Type.row)
                                BasicText(savedSummary(s), style = Type.body)
                            }
                        }
                    }
                    change(null, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp))
                    Remembered(niggles, today, zone, onEased, Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp))
                }
                is TodayView.Empty -> {
                    Dials(sessions, null, today, zone, drop = false)
                    Quiet(
                        if (view.hasHistory) "Nothing written for today" else "No session yet",
                        if (view.hasHistory) "A session for the next day is written once a day from what you have logged, while you are online. It is kept here, so it reads in the gym with no signal."
                        else "Log what you do for a few days. A session for the next day is then written from it and kept here, so it reads in the gym with no signal.",
                    ) {}
                    change(null, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp))
                    Remembered(niggles, today, zone, onEased, Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp))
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

/**
 * The ways to change the next session: talk the plan through with the coach, edit the one shown, type one from
 * nothing, import a plan from a photo or a PDF, or have one written. Each is left out when it cannot be done here.
 */
@Composable
private fun ChangeBlock(
    onCoach: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onType: (() -> Unit)?,
    import: (@Composable (Modifier, Suggestion?) -> Unit)?,
    onPlan: (() -> Unit)?,
    planning: Boolean,
    error: String?,
    modifier: Modifier = Modifier,
    /** The session shown, if one is. */
    shown: Suggestion? = null,
) {
    if (onCoach == null && onEdit == null && onType == null && import == null && onPlan == null) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label("Change the plan", Modifier.padding(bottom = 2.dp))
        val full = Modifier.fillMaxWidth().heightIn(min = 52.dp)
        onCoach?.let { Btn("Talk it through with the coach", full, filled = true, onClick = it) }
        onEdit?.let { Btn("Edit this session", full, onClick = it) }
        onType?.let { Btn("Type your own", full, onClick = it) }
        import?.invoke(Modifier, shown)
        onPlan?.let { Btn(if (planning) "Writing it…" else "Write it for me", full, enabled = !planning, onClick = it) }
        error?.let { BasicText(it, Modifier.padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.body.copy(color = Ink.strength)) }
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

/* ---------------------------------------------------------- small print */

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

