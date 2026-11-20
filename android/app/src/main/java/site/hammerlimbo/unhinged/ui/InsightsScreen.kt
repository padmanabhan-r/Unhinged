package site.hammerlimbo.unhinged.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import site.hammerlimbo.unhinged.core.Best
import site.hammerlimbo.unhinged.core.BestBy
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.MUSCLES
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.bestLifts
import site.hammerlimbo.unhinged.core.classesInRange
import site.hammerlimbo.unhinged.core.day
import site.hammerlimbo.unhinged.core.dayLabel
import site.hammerlimbo.unhinged.core.daysSince
import site.hammerlimbo.unhinged.core.setsInRange
import site.hammerlimbo.unhinged.core.weekRange
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
private const val MAX_TICKS = 30
private const val BESTS_SHOWN = 6

private fun sinceLabel(days: Int?): String = when (days) {
    null -> "Not logged yet"
    0 -> "Today"
    1 -> "Yesterday"
    else -> "$days days ago"
}

private val unit = SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)

/**
 * The week as a network: each line carries its muscles as stations, each set is a tick.
 * Every number here is counted in code from saved sessions (core/Insights.kt). No model is involved.
 */
@Composable
fun InsightsScreen(sessions: List<Session>, today: LocalDate, zone: ZoneId, modifier: Modifier = Modifier) {
    var offset by remember { mutableIntStateOf(0) }
    var allBests by remember { mutableStateOf(false) }
    val (start, end) = weekRange(today, offset)
    val week = remember(sessions, start) { setsInRange(sessions, start, end, zone) }
    val since = remember(sessions, today) { daysSince(sessions, today, zone) }
    val bests = remember(sessions) { bestLifts(sessions) }
    val classes = remember(sessions, start) { classesInRange(sessions, start, end, zone) }
    val hasEarlier = sessions.any { it.day(zone) < start }
    val title = when (offset) { 0 -> "This week"; -1 -> "Last week"; else -> "${-offset} weeks ago" }

    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 28.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundArrow(Icons.left, "Earlier week", hasEarlier) { offset-- }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(title, Modifier.semantics { heading() }, style = Type.heading.copy(lineHeight = Type.day.lineHeight * 1.08f))
                Label("${start.format(DAY)} to ${end.minusDays(1).format(DAY)}")
            }
            RoundArrow(Icons.right, "Later week", offset < 0) { offset++ }
        }
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(fontFamily = Cond, fontWeight = FontWeight.W800, fontSize = Type.work.fontSize, color = Ink.porcelain)) { append("${week.sets}") }
                append(if (week.sets == 1) " set in " else " sets in ")
                withStyle(SpanStyle(fontFamily = Cond, fontWeight = FontWeight.W800, fontSize = Type.work.fontSize, color = Ink.porcelain)) { append("${week.sessions}") }
                append(if (week.sessions == 1) " session" else " sessions")
                if (sessions.isEmpty()) append("\nLog a session and this map fills in.")
            },
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp, start = 16.dp, end = 16.dp),
            style = Type.body.copy(textAlign = TextAlign.Center),
        )

        // Re-keyed by week so the dials sweep and the ticks count in again when the week changes.
        key(offset) {
            Dials(sessions, null, today, zone, Modifier.padding(bottom = 18.dp), offset = offset, drop = false, aligned = false)
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                for (line in Line.entries) {
                    Column {
                        Row(Modifier.height(30.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(32.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(line.ink))
                            HSpace(10.dp)
                            BasicText(line.label, Modifier.weight(1f).semantics { heading() }, style = Type.heading.copy(fontSize = Type.nameField.fontSize))
                            Count(week.lines.getValue(line), small = true)
                        }
                        val muscles = MUSCLES.getValue(line)
                        muscles.forEachIndexed { i, m ->
                            MuscleRow(line.ink, m.label, week.muscles.getValue(m), since[m], first = i == 0, last = i == muscles.lastIndex && week.other.getValue(line) == 0)
                        }
                        val other = week.other.getValue(line)
                        if (other > 0) {
                            Row(Modifier.padding(start = 44.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicText("Other lifts", Modifier.weight(1f), style = Type.body.copy(fontWeight = FontWeight.W600, fontSize = Type.small.fontSize * 1.14f))
                                Count(other, small = true)
                            }
                        }
                    }
                }
            }
        }

        if (classes.count > 0) {
            Block("Classes", buildAnnotatedString {
                withStyle(SpanStyle(fontFamily = Cond, fontWeight = FontWeight.W800, fontSize = Type.work.fontSize, color = Ink.porcelain, letterSpacing = Type.kg.letterSpacing)) { append("${classes.count}") }
                append(" IN ")
                withStyle(SpanStyle(fontFamily = Cond, fontWeight = FontWeight.W800, fontSize = Type.work.fontSize, color = Ink.porcelain, letterSpacing = Type.kg.letterSpacing)) { append(fmtMinutes(classes.minutes).uppercase()) }
            }) {
                classes.byName.forEachIndexed { i, c ->
                    TimetableRow(c.line.ink, c.name, if (c.count == 1) "once" else "${c.count} times", buildAnnotatedString { append(fmtMinutes(c.minutes)) }, rule = i > 0)
                }
            }
        }

        Block("Best lifts", buildAnnotatedString { append("ALL TIME") }) {
            if (bests.isEmpty()) {
                BasicText("Your heaviest set of each lift will be kept here.", Modifier.padding(top = 6.dp), style = Type.body.copy(fontSize = Type.small.fontSize * 1.14f))
            } else {
                (if (allBests) bests else bests.take(BESTS_SHOWN)).forEachIndexed { i, b ->
                    TimetableRow(b.line.ink, b.name, dayLabel(Instant.parse(b.at).atZone(zone).toLocalDate(), today), bestValue(b), rule = i > 0)
                }
                if (bests.size > BESTS_SHOWN) TextAction(if (allBests) "Show fewer" else "Show all ${bests.size}", Modifier.padding(start = 0.dp, top = 4.dp)) { allBests = !allBests }
            }
        }
    }
}

private fun bestValue(b: Best) = buildAnnotatedString {
    when (b.by) {
        BestBy.KG -> { append(fmtKg(b.kg!!)); withStyle(unit) { append(" KG") }; if (b.reps != null) withStyle(unit.copy(fontSize = Type.small.fontSize, letterSpacing = Type.kg.letterSpacing)) { append("  × ${b.reps}") } }
        BestBy.SECONDS -> { append("${b.seconds}"); withStyle(unit) { append(" SEC") } }
        BestBy.REPS -> { append("${b.reps ?: 0}"); withStyle(unit) { append(" REPS") } }
    }
}

@Composable
private fun RoundArrow(icon: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.press(enabled = enabled, label = label, sink = 0.94f, onClick = onClick).size(48.dp).border(1.dp, Ink.ruleLift, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, Ink.porcelain, 22.dp, stroke = 2.8f, cap = androidx.compose.ui.graphics.StrokeCap.Square)
    }
}

@Composable
private fun Count(n: Int, small: Boolean = false, dim: Boolean = false) {
    BasicText(buildAnnotatedString {
        append("$n")
        withStyle(unit) { append(if (n == 1) " SET" else " SETS") }
    }, style = (if (small) Type.work else Type.kg.copy(fontSize = Type.kg.fontSize * 0.93f)).copy(color = if (dim) Ink.porcelain2 else Ink.porcelain))
}

/** One muscle as a station on its line: solid when trained this week, a small ring when not. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MuscleRow(ink: Color, name: String, sets: Int, since: Int?, first: Boolean, last: Boolean) {
    val idle = sets == 0
    val pop = remember { Animatable(0f) }
    val count = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, tween(450, easing = Out)) }
    LaunchedEffect(sets) { count.animateTo(sets.coerceAtMost(MAX_TICKS).toFloat(), tween(80 + sets.coerceAtMost(MAX_TICKS) * 22 + 200, easing = Out)) }

    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) {
            contentDescription = "$name: $sets ${if (sets == 1) "set" else "sets"} this week. Last trained: ${sinceLabel(since).lowercase()}."
        },
    ) {
        Canvas(Modifier.width(44.dp).fillMaxHeight()) {
            val x = 16.dp.toPx()
            val top = if (first) -6.dp.toPx() else 0f
            val bottom = if (last) 26.dp.toPx() else size.height
            drawRoundRect(ink, Offset(x - 3.dp.toPx(), top), Size(6.dp.toPx(), bottom - top), CornerRadius(if (last) 3.dp.toPx() else 0f))
            val c = Offset(x, 22.dp.toPx())
            if (idle) {
                drawCircle(Ink.ground, 10.5.dp.toPx() * pop.value, c)
                drawCircle(Ink.porcelain2, 6.75.dp.toPx() * pop.value, c, style = Stroke(2.5.dp.toPx()))
            } else {
                drawCircle(Ink.ground, 11.dp.toPx() * pop.value, c)
                drawCircle(Ink.porcelain, 8.dp.toPx() * pop.value, c)
            }
        }
        Column(Modifier.weight(1f).padding(top = 7.dp, bottom = 9.dp).clearAndSetSemantics { }) {
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(name, Modifier.weight(1f), style = Type.row.copy(fontSize = Type.day.fontSize, lineHeight = Type.day.lineHeight * 1.08f, color = if (idle) Ink.porcelain2 else Ink.porcelain))
                Count(sets, dim = idle)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // More than a week since: the label carries the weight; the colour stays the line's own.
                Label(sinceLabel(since), Modifier.weight(1f), bright = since != null && since > 7)
                if (sets > 0) {
                    FlowRow(Modifier.widthIn(max = 190.dp), horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val shown = count.value
                        repeat(sets.coerceAtMost(MAX_TICKS)) { i ->
                            val grow = (shown - i).coerceIn(0f, 1f)
                            Canvas(Modifier.width(3.dp).height(12.dp)) {
                                drawRect(Ink.porcelain, Offset(0f, size.height * (1f - grow)), Size(size.width, size.height * grow))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Block(title: String, total: androidx.compose.ui.text.AnnotatedString, content: @Composable () -> Unit) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))
        Row(Modifier.padding(top = 14.dp).height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, Modifier.weight(1f).semantics { heading() }, style = Type.heading.copy(fontSize = Type.nameField.fontSize))
            BasicText(total, style = Type.label)
        }
        Column(Modifier.padding(top = 6.dp)) { content() }
    }
}

/** A plain timetable row, marked with a dash of its line's ink. */
@Composable
private fun TimetableRow(ink: Color, name: String, note: String, value: androidx.compose.ui.text.AnnotatedString, rule: Boolean) {
    Column {
        if (rule) Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule.copy(alpha = 0.6f)))
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(ink))
                    HSpace(8.dp)
                    BasicText(name, style = Type.row)
                }
                Label(note, Modifier.padding(start = 26.dp))
            }
            BasicText(value, style = Type.kg.copy(fontSize = Type.kg.fontSize * 0.87f))
        }
    }
}
