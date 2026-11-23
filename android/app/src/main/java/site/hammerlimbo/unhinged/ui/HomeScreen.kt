package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import site.hammerlimbo.unhinged.core.Progress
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
) {
    val view = remember(suggestions, sessions, today) { todayView(suggestions, sessions, today, zone) }
    Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (progress.empty) {
                SlideIn {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 20.dp)) {
                        BasicText("No workouts yet", Modifier.semantics { heading() }, style = Type.heading)
                        BasicText("Log your first one and your progress shows up here.", Modifier.padding(top = 6.dp), style = Type.body)
                    }
                }
                if (view is TodayView.Plan) NextSession(view, onPlan, Modifier.padding(horizontal = 16.dp))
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
                Dials(sessions, null, today, zone, drop = false)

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

                NextSession(view, onPlan, Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp))
                Box(Modifier.padding(top = 26.dp, bottom = 28.dp)) { InsightsBody(sessions, today, zone, thisWeeksDials = false) }
            }
        }
        Box(Modifier.fillMaxWidth().background(Ink.dock).topRule().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp)) {
            SavePlate("Log a workout", Modifier.fillMaxWidth(), onClick = onLog)
        }
    }
}

/** The next session in brief, with the way to the Plan tab. */
@Composable
private fun NextSession(view: TodayView, onPlan: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Label("Next session")
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().card().padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 6.dp)) {
            if (view is TodayView.Plan) {
                val s = view.suggestion
                Label(if (view.tomorrow) "Tomorrow" else "Today", bright = true)
                BasicText(s.why, Modifier.padding(top = 4.dp, end = 8.dp), style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val rows = s.lifts.map { it.name to fmtWork(it.sets, it.reps, it.seconds) + (it.kg?.let { kg -> " · ${fmtKg(kg)} kg" } ?: "") } +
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
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Nothing planned yet", Modifier.weight(1f), style = Type.bodyBright)
                    TextAction("Plan it", bright = true, onClick = onPlan)
                }
            }
        }
    }
}
