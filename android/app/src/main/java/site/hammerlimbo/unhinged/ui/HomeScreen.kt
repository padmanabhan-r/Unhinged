package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import site.hammerlimbo.unhinged.core.Line
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import site.hammerlimbo.unhinged.core.KeptSummary
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.Progress
import site.hammerlimbo.unhinged.core.upNextDay
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.TodayView
import site.hammerlimbo.unhinged.core.progressLine
import site.hammerlimbo.unhinged.core.todayView
import java.time.LocalDate
import java.time.ZoneId

/** How many of a planned session's lifts and activities the Home card lists before "+ N more". */
private const val NEXT_SHOWN = 3

/**
 * Home, the first screen: how the person is doing, what looks off, the next session, and the week map. Every
 * number is counted in code (core/Progress.kt, core/Insights.kt); a model only phrases the line at the top.
 */
@Composable
fun HomeScreen(
    sessions: List<Session>,
    suggestions: List<Suggestion>,
    today: LocalDate,
    zone: ZoneId,
    progress: Progress,
    /** A model's phrasing of the line at the top, when it matches the facts as they stand; null for the line written by code. */
    summary: KeptSummary?,
    onLog: () -> Unit,
    onPlan: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens Log ready to type, the cursor in the field. */
    onLogNow: () -> Unit = onLog,
    /** Opens Log with one of the example lines typed, read at once. */
    onTry: (String) -> Unit = {},
    /** Fills the app with the sample week. */
    onSample: () -> Unit = {},
    /** Opens a line's page from its dial. */
    onLine: ((site.hammerlimbo.unhinged.core.Line) -> Unit)? = null,
    /** Opens History at a day, from the week's stations. */
    onDay: ((LocalDate) -> Unit)? = null,
    /** Count the dials up and draw the week's stations in: the first time Home is shown each day. */
    count: Boolean = false,
    /** The imported plan in use: with nothing planned, its next day is offered for tomorrow. */
    plan: Plan? = null,
    /** Sets that day of the plan as tomorrow's session. */
    onPlanDay: ((Int) -> Unit)? = null,
) {
    val view = remember(suggestions, sessions, today) { todayView(suggestions, sessions, today, zone) }
    Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (progress.empty) {
                EmptyHome(onLogNow, onPlan, onTry, onSample)
                Dials(sessions, null, today, zone, Modifier.padding(top = 10.dp), drop = false)
                // A session the person typed for a day ahead, before anything is logged.
                if (view is TodayView.Plan) NextSession(view, onPlan, Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp))
                Coming(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 28.dp))
            } else {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Label("How you're doing")
                    VSpace(6.dp)
                    BasicText(
                        summary?.text ?: progressLine(progress).orEmpty(),
                        style = Type.bodyBright.copy(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.W600),
                    )
                    if (summary != null && LocalShowWhere.current) {
                        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (summary.served == "on-device") Icons.phone else Icons.cloud, Ink.porcelain2, 16.dp, stroke = 2f)
                            HSpace(6.dp)
                            Label(if (summary.served == "on-device") "Written on this phone" else "Written in the cloud")
                        }
                    }
                }
                val u = remember(sessions, today) { site.hammerlimbo.unhinged.core.usual(sessions, today, zone) }
                Dials(sessions, null, today, zone, drop = false, usual = u, showUsual = true, onOpen = onLine, motion = if (count) DialMotion.COUNT else DialMotion.STILL)
                WeekStrip(sessions, today, zone, onDay, animate = count)

                if (progress.attention.isNotEmpty()) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
                        Label("Needs attention")
                        Column(Modifier.padding(top = 6.dp)) {
                            for (a in progress.attention) {
                                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(a.line.ink))
                                    HSpace(10.dp)
                                    BasicText(a.text, style = Type.body.copy(color = Ink.porcelain))
                                }
                            }
                        }
                    }
                }

                // With nothing planned and a plan in use, the day after the one last done is offered.
                val upNext = remember(plan, sessions, view) { if (view !is TodayView.Plan && plan != null && plan.days.isNotEmpty() && onPlanDay != null) upNextDay(plan, sessions) else -1 }
                NextSession(view, onPlan, Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp), plan = plan, upNext = upNext, onPlanDay = onPlanDay)
                Box(Modifier.padding(top = 26.dp, bottom = 28.dp)) { InsightsBody(sessions, today, zone, thisWeeksDials = false) }
            }
        }
        // With nothing logged the two cards at the top are the way in; the dock comes back once anything is.
        if (!progress.empty) {
            Box(Modifier.fillMaxWidth().background(Ink.dock).topRule().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
                SavePlate("Log a workout", Modifier.fillMaxWidth(), onClick = onLog)
            }
        }
    }
}

/** Lines to try, each opened on Log already typed. The same as the web app's. */
private val EXAMPLES = listOf("bench 4x8 @60, squats 5x5 @80", "5k run in 28 min", "badminton 1 hr", "yoga 30 min, then a 20 min walk")

/** What Home will say once something is logged, each in the colour of the line it is drawn in. */
private val COMING = listOf(
    Line.STRENGTH to "How this week compares with the last, in a line",
    Line.SPORT to "What needs attention: a lopsided week, a week far over your usual, no rest day",
    Line.CARDIO to "Your next session, written for you or set by you",
)

/** Home with nothing logged: what to do first, two ways in, and lines to try. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyHome(onLog: () -> Unit, onPlan: () -> Unit, onTry: (String) -> Unit, onSample: () -> Unit) {
    SlideIn {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp)) {
            BasicText("No plan? Start with what you did", Modifier.semantics { heading() }, style = Type.heading.copy(fontSize = 26.sp, lineHeight = 32.sp))
            BasicText(
                "Type or say a workout the way you would text a friend. Unhinged turns it into sets and minutes, and your week builds from there.",
                Modifier.padding(top = 6.dp), style = Type.body,
            )
            Choices(Modifier.padding(top = 18.dp), onLog, onPlan)
            Label("Or tap one to see how it is read", Modifier.padding(top = 24.dp))
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (line in EXAMPLES) Example(line) { onTry(line) }
            }
            // The text action carries its own side padding; pulled left so its words line up with the label.
            TextAction("Or see it with sample data", Modifier.padding(top = 8.dp).offset(x = (-8).dp), bright = true, onClick = onSample)
        }
    }
}

/** The two ways in, side by side; one above the other on a phone narrower than 360dp. */
@Composable
private fun Choices(modifier: Modifier, onLog: () -> Unit, onPlan: () -> Unit) {
    val log: @Composable (Modifier) -> Unit = { m ->
        Choice("Log a workout", "What you did today, in your own words", m, onClick = onLog) {
            // The roundel of the save plate.
            Canvas(Modifier.size(30.dp)) {
                drawCircle(Ink.porcelain)
                drawCircle(Ink.strength, radius = size.minDimension / 2 - 3.5.dp.toPx(), style = Stroke(7.dp.toPx()))
            }
        }
    }
    val plan: @Composable (Modifier) -> Unit = { m ->
        Choice("Plan a session", "Type one, or bring a plan from a photo", m, onClick = onPlan) {
            // An open stop: somewhere the route has not been yet.
            Canvas(Modifier.size(30.dp)) {
                drawCircle(
                    Ink.mobility, radius = size.minDimension / 2 - 1.5.dp.toPx(),
                    style = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))),
                )
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // One above the other at 360dp and under: the screen less its 16dp margins.
        if (maxWidth <= 328.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                log(Modifier.fillMaxWidth())
                plan(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                log(Modifier.weight(1f).fillMaxHeight().heightIn(min = 132.dp))
                plan(Modifier.weight(1f).fillMaxHeight().heightIn(min = 132.dp))
            }
        }
    }
}

private val ChoiceShape = RoundedCornerShape(16.dp)

/** A whole card that is one choice: its mark, a title and a line under it. */
@Composable
private fun Choice(title: String, line: String, modifier: Modifier, onClick: () -> Unit, mark: @Composable () -> Unit) {
    Column(modifier.press(sink = 0.98f, onClick = onClick).clip(ChoiceShape).background(Ink.card).border(1.dp, Ink.ruleLift, ChoiceShape).padding(16.dp)) {
        mark()
        BasicText(title, Modifier.padding(top = 14.dp), style = Type.row.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.W800))
        BasicText(line, Modifier.padding(top = 4.dp), style = Type.small.copy(fontSize = 15.sp, lineHeight = 20.sp))
    }
}

/** A line to try, in the person's own italic, as it would be typed. */
@Composable
private fun Example(words: String, onClick: () -> Unit) {
    Box(
        Modifier.press(sink = 0.98f, onClick = onClick).heightIn(min = 44.dp).clip(ControlShape).background(Ink.card).border(1.dp, Ink.ruleLift, ControlShape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText(words, style = Type.words.copy(fontSize = 16.sp, lineHeight = 22.sp))
    }
}

/** What Home says once something is logged, as a short list. */
@Composable
private fun Coming(modifier: Modifier) {
    val text = Type.body.copy(fontSize = 16.sp, lineHeight = 22.sp)
    // Each bar sits level with the first line of its text, at any font size.
    val barTop = with(LocalDensity.current) { (text.lineHeight.toDp() - 6.dp) / 2 }
    Column(modifier) {
        Label("Once you log, Home tells you")
        Column(Modifier.padding(top = 8.dp)) {
            COMING.forEachIndexed { i, (line, words) ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
                Row(Modifier.padding(vertical = 9.dp)) {
                    Box(Modifier.padding(top = barTop).width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(line.ink))
                    HSpace(12.dp)
                    BasicText(words, style = text)
                }
            }
        }
    }
}

/** The next session in brief, with the way to the Plan tab. */
@Composable
private fun NextSession(view: TodayView, onPlan: () -> Unit, modifier: Modifier = Modifier, plan: Plan? = null, upNext: Int = -1, onPlanDay: ((Int) -> Unit)? = null) {
    Column(modifier) {
        Label("Next session")
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().card().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp)) {
            if (view is TodayView.Plan) {
                val s = view.suggestion
                Label(if (view.tomorrow) "Tomorrow" else "Today", bright = true)
                BasicText(s.why, Modifier.padding(top = 4.dp, end = 8.dp), style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val rows = s.lifts.map { it.name to fmtWork(it.sets, it.reps, it.seconds) + (it.kg?.let { kg -> " · ${fmtKg(kg)} ${unitLabel()}" } ?: "") } +
                    s.activities.map { it.name to fmtMinutes(it.minutes) }
                Column(Modifier.padding(top = 8.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((name, work) in rows.take(NEXT_SHOWN)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(name, Modifier.weight(1f), style = Type.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            HSpace(10.dp)
                            BasicText(work, style = Type.body)
                        }
                    }
                    if (rows.size > NEXT_SHOWN) Label("+ ${rows.size - NEXT_SHOWN} more")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextAction("Open plan", bright = true, onClick = onPlan) }
            } else if (plan != null && upNext >= 0 && onPlanDay != null) {
                val d = plan.days[upNext]
                Label("Next in your plan", bright = true)
                BasicText("${d.name}, day ${upNext + 1} of ${plan.days.size}", Modifier.padding(top = 4.dp, end = 8.dp), style = Type.bodyBright, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Column(Modifier.padding(top = 8.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (l in d.lifts.take(NEXT_SHOWN)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(l.name, Modifier.weight(1f), style = Type.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            HSpace(10.dp)
                            BasicText(fmtWork(l.sets, l.reps, l.seconds), style = Type.body)
                        }
                    }
                    if (d.lifts.size > NEXT_SHOWN) Label("+ ${d.lifts.size - NEXT_SHOWN} more")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextAction("Use it for tomorrow", bright = true) { onPlanDay(upNext) } }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Nothing planned yet", Modifier.weight(1f), style = Type.bodyBright)
                    TextAction("Plan it", bright = true, onClick = onPlan)
                }
            }
        }
    }
}
