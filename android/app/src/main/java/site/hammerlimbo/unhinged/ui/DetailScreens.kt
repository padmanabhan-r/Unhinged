package site.hammerlimbo.unhinged.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import site.hammerlimbo.unhinged.core.Group
import site.hammerlimbo.unhinged.core.LiftEntry
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.UsualWeek
import site.hammerlimbo.unhinged.core.WeekBar
import site.hammerlimbo.unhinged.core.against
import site.hammerlimbo.unhinged.core.amount
import site.hammerlimbo.unhinged.core.bestSets
import site.hammerlimbo.unhinged.core.day
import site.hammerlimbo.unhinged.core.daysSince
import site.hammerlimbo.unhinged.core.liftHistory
import site.hammerlimbo.unhinged.core.liftsOn
import site.hammerlimbo.unhinged.core.lineDials
import site.hammerlimbo.unhinged.core.roundUsual
import site.hammerlimbo.unhinged.core.usual
import site.hammerlimbo.unhinged.core.weekRange
import site.hammerlimbo.unhinged.core.weekTotals
import site.hammerlimbo.unhinged.core.weeksOn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// The depth behind Home: the week as seven stations, a page for each line, and a page for each lift. Every number
// is counted in code (core/Depth.kt); the accent on each page is its line's colour and nothing else. The same
// pages and words as web/src/screens/Detail.tsx.

private val DAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")
private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
private fun short(d: LocalDate) = d.format(SHORT)

/** Small condensed capitals, as the web's labels on these pages. */
private fun cond(size: TextUnit, color: Color = Ink.porcelain2, weight: FontWeight = FontWeight.W700, spacing: Float = 0.1f, line: TextUnit = TextUnit.Unspecified) =
    Type.label.copy(fontSize = size, color = color, fontWeight = weight, letterSpacing = spacing.em, lineHeight = line)

private val Name = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 18.sp, lineHeight = 24.sp, color = Ink.porcelain)
private val Value = Type.kg.copy(fontSize = 24.sp, lineHeight = 26.sp)
private val Meta = cond(12.sp)

/** Where a detail page's rail runs, from its left edge, and where its content starts. */
private val RailCentre = 21.dp
private val ContentStart = 44.dp

/* ------------------------------------------------------------ the week as stations */

/** One day of the week strip: the lines it was active on, and whether it is gone, today, or still to come. */
private enum class When { PAST, TODAY, FUTURE }

/** A day of the strip: its lines, when it is, and whether a rest day was logged for it. */
private data class Day(val date: LocalDate, val lines: List<Line>, val whenIs: When, val rested: Boolean)

/** Monday to Sunday as seven stations: filled in the colours of the lines that day, rest drawn as a station too. */
@Composable
fun WeekStrip(sessions: List<Session>, today: LocalDate, zone: ZoneId, onDay: ((LocalDate) -> Unit)?, animate: Boolean, modifier: Modifier = Modifier) {
    val start = weekRange(today).first
    val days = remember(sessions, today) {
        (0 until 7).map { i ->
            val d = start.plusDays(i.toLong())
            val those = sessions.filter { it.day(zone) == d }
            val lines = Line.entries.filter { l ->
                those.any { s -> if (l == Line.STRENGTH) s.stations.isNotEmpty() || s.classes.any { it.line == l } else s.classes.any { it.line == l } }
            }
            // Today counts as rest once a rest day is logged for it, as an earlier day with nothing logged does.
            Day(d, lines, if (d == today) When.TODAY else if (d < today) When.PAST else When.FUTURE, rested = those.any { it.rest })
        }
    }
    // Drawn in left to right, 40 ms a station, the first time Home is shown each day.
    val pop = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) { if (animate) pop.animateTo(1f, tween(400 + 6 * 40, easing = LinearEasing)) }

    Box(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)) {
        // The thin line the stations sit on, from the first to the last.
        Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            val cell = size.width / 7
            drawRoundRect(Ink.porcelain3.copy(alpha = 0.18f), Offset(cell / 2, 15.5.dp.toPx()), Size(size.width - cell, 3.dp.toPx()), CornerRadius(1.5.dp.toPx()))
        }
        Row(Modifier.fillMaxWidth()) {
            days.forEachIndexed { i, (d, lines, w, rested) ->
                val label = "${DAY_LETTERS[i]}: " + when {
                    lines.isNotEmpty() -> lines.joinToString(" and ") { it.label }
                    w == When.PAST || rested -> "rest"
                    w == When.TODAY -> "nothing yet today"
                    else -> "to come"
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    val tap = if (lines.isNotEmpty() && onDay != null) Modifier.press(label = "$label. Open in History", sink = 0.9f) { onDay(d) }
                    else Modifier.semantics { contentDescription = label }
                    Box(Modifier.size(34.dp).then(tap), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.size(30.dp)) {
                            val k = Out.transform(((pop.value * (400 + 6 * 40) - i * 40) / 400f).coerceIn(0f, 1f))
                            if (k <= 0f) return@Canvas
                            val c = center
                            val r = 12.dp.toPx() * k
                            if (lines.isNotEmpty()) {
                                drawCircle(Ink.ground, r + 3.dp.toPx() * k, c)
                                val each = 360f / lines.size
                                lines.forEachIndexed { j, l -> drawArc(l.ink, -90f + j * each, each, true, Offset(c.x - r, c.y - r), Size(r * 2, r * 2)) }
                            } else {
                                drawCircle(Ink.ground, r, c)
                                val ring = when (w) {
                                    When.TODAY -> Stroke(3.dp.toPx() * k)
                                    When.PAST -> Stroke(3.dp.toPx() * k)
                                    When.FUTURE -> Stroke(2.dp.toPx() * k, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                                }
                                val inset = ring.width / 2
                                drawCircle(if (w == When.TODAY) Ink.porcelain else Ink.porcelain3, r - inset, c, style = ring)
                            }
                        }
                    }
                    VSpace(6.dp)
                    BasicText(DAY_LETTERS[i], Modifier.clearAndSetSemantics { }, style = cond(12.sp, if (w == When.TODAY) Ink.porcelain else Ink.porcelain2, FontWeight.W800))
                    if (lines.isEmpty() && (w == When.PAST || rested)) {
                        BasicText(caps("Rest"), Modifier.padding(top = 2.dp).clearAndSetSemantics { }, style = cond(10.sp, Ink.porcelain3, spacing = 0.12f))
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ the pages */

/** A detail page's top: the way back, the title, and what sits on the right. */
@Composable
private fun Header(title: String, onBack: () -> Unit, end: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.press(label = "Back", sink = 0.92f, onClick = onBack).size(44.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.left, Ink.porcelain, 24.dp, stroke = 2.4f)
        }
        HSpace(4.dp)
        BasicText(title, Modifier.weight(1f).semantics { heading() }, style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 24.sp, lineHeight = 30.sp, color = Ink.porcelain), maxLines = 2)
        end()
    }
}

/** The page's body, scrolling, with the line's thick rail down its left edge. */
@Composable
private fun RailPage(ink: Color, scroll: ScrollState, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(scroll)
            .drawBehind { drawRoundRect(ink, Offset((RailCentre - 3.dp).toPx(), 6.dp.toPx()), Size(6.dp.toPx(), size.height), CornerRadius(3.dp.toPx())) }
            .padding(start = ContentStart, end = 16.dp),
    ) {
        content()
        VSpace(32.dp)
    }
}

/** A section of a detail page: a station on the page's rail, with its heading. */
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = 26.dp)) {
        BasicText(
            caps(title),
            Modifier.semantics { heading() }.drawBehind {
                val c = Offset((RailCentre - ContentStart).toPx(), size.height / 2)
                drawCircle(Ink.ground, 9.dp.toPx(), c)
                drawCircle(Ink.porcelain, 5.5.dp.toPx(), c)
            },
            style = cond(13.sp, line = 18.sp),
        )
        content()
    }
}

@Composable
private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.rule))

/** A comparison with the usual week, as a small line under a number. */
@Composable
private fun UsualTag(value: Int, usual: Double?, line: Line, modifier: Modifier = Modifier) {
    BasicText(usualLine(usual, value, line, soon = "Usual after 2 weeks"), modifier, style = cond(12.sp))
}

/** A number in the heavy condensed face with its unit in small capitals. */
private fun valueWith(n: String, unit: String) = buildAnnotatedString {
    append(n)
    withStyle(SpanStyle(fontSize = 12.sp, letterSpacing = 0.12.em, fontFamily = Cond, fontWeight = FontWeight.W700, color = Ink.porcelain2)) { append(" " + caps(unit)) }
}

/** How many whole days since a part of the body was last trained, or null if never. */
private fun groupSince(sessions: List<Session>, g: Group, today: LocalDate, zone: ZoneId): Int? =
    sessions.filter { s -> s.stations.any { it.group == g } }.maxOfOrNull { it.day(zone) }?.let { ChronoUnit.DAYS.between(it, today).toInt() }

/** A line's page: this week (or one before it) on the line, against the usual, and what it was made of. */
@Composable
fun LinePage(
    line: Line,
    sessions: List<Session>,
    today: LocalDate,
    zone: ZoneId,
    onBack: () -> Unit,
    onLift: (String) -> Unit,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
) {
    // Early in a week with nothing on this line yet, open on last week, which has something to show.
    var offset by remember(line) {
        fun amountIn(k: Int) = weekRange(today, k).let { (a, b) -> weekTotals(sessions, a, b, zone).amount(line) }
        mutableIntStateOf(if (amountIn(0) == 0 && amountIn(-1) > 0) -1 else 0)
    }
    val (start, end) = weekRange(today, offset)
    val week = remember(sessions, start) { weekTotals(sessions, start, end, zone) }
    // The usual is the weeks before the one shown.
    val shownDay = start.plusDays(3)
    val u = remember(sessions, shownDay) { usual(sessions, shownDay, zone) }
    val bars = remember(sessions, line, shownDay) { weeksOn(sessions, shownDay, zone, line) }
    val first = remember(sessions) { sessions.minOfOrNull { it.day(zone) } }
    val canBack = first != null && first < weekRange(today, offset - 1).second
    val which = when (offset) { 0 -> "this week"; -1 -> "last week"; else -> "the week of ${short(start)}" }
    val dial = lineDials(week).getValue(line)
    val since = remember(sessions, today) { daysSince(sessions, today, zone) }
    val lifts = remember(sessions, today, line) { if (line == Line.STRENGTH) liftsOn(sessions, today, zone) else emptyList() }
    val usualValue = u?.line?.getValue(line)
    val word = usualValue?.let { against(dial.value.toDouble(), it).word }
    val compared = if (usualValue != null) ", $word your usual ${roundUsual(usualValue, line)}" else ""
    val behind = if (line == Line.STRENGTH && offset == 0) Group.entries.filter { (groupSince(sessions, it, today, zone) ?: -1) > 7 } else emptyList()
    val sentence = (if (line == Line.STRENGTH) "${dial.value} ${if (dial.value == 1) "set" else "sets"} $which$compared."
    else "${dial.value} minutes over ${dial.days} ${if (dial.days == 1) "day" else "days"} $which$compared.") +
        if (behind.isNotEmpty()) " ${behind.joinToString(" and ") { it.label }} last trained over a week ago." else ""

    Column(modifier) {
        Header(line.label, onBack) {
            // The week stepper: the same weeks as Insights.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.press(enabled = canBack, label = "The week before", sink = 0.9f) { offset -= 1 }.size(width = 34.dp, height = 44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.left, Ink.porcelain2, 18.dp, stroke = 2.4f)
                }
                BasicText(
                    caps(when (offset) { 0 -> "This week"; -1 -> "Last week"; else -> "${short(start)} – ${short(end.minusDays(1))}" }),
                    Modifier.widthIn(min = 78.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = cond(13.sp).copy(textAlign = TextAlign.Center),
                )
                Box(Modifier.press(enabled = offset < 0, label = "The week after", sink = 0.9f) { offset = minOf(0, offset + 1) }.size(width = 34.dp, height = 44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.right, Ink.porcelain2, 18.dp, stroke = 2.4f)
                }
            }
        }
        RailPage(line.ink, scroll) {
            key(offset) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val big = if (maxWidth < 330.dp) 124.dp else 156.dp
                    Row(Modifier.padding(top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BigDial(line, dial.value, if (dial.inMinutes) "min" else "sets", dial.filled, big)
                        HSpace(if (big < 156.dp) 16.dp else 22.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            UsualTag(dial.value, usualValue, line)
                            BasicText(buildAnnotatedString {
                                append("Active ")
                                withStyle(SpanStyle(color = Ink.porcelain, fontWeight = FontWeight.W700)) { append("${dial.days}") }
                                append(" of 7 days")
                            }, style = Type.body.copy(fontSize = 16.sp, lineHeight = 22.sp))
                            BasicText(sentence, style = Type.body.copy(fontSize = 16.sp, lineHeight = 22.sp, color = Ink.porcelain))
                        }
                    }
                }
            }

            if (line == Line.STRENGTH) {
                Section("By part of the body") {
                    Column(Modifier.padding(top = 8.dp)) {
                        Group.entries.forEachIndexed { i, g ->
                            if (i > 0) Rule()
                            val d = groupSince(sessions, g, today, zone)
                            val n = week.groups.getValue(g)
                            Column(Modifier.padding(vertical = 11.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BasicText(g.label, Modifier.weight(1f), style = Name)
                                    BasicText(valueWith("$n", "sets"), style = Value)
                                }
                                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    UsualTag(n, u?.groups?.getValue(g), Line.STRENGTH, Modifier.weight(1f))
                                    BasicText(caps(when (d) { null -> "Not yet"; 0 -> "Today"; 1 -> "Yesterday"; else -> "$d days ago" }), style = cond(12.sp, Ink.porcelain3))
                                }
                            }
                        }
                    }
                }
                Section("Push and pull") { Balance(week.groups.getValue(Group.PUSH), week.groups.getValue(Group.PULL)) }
            } else {
                Section("By activity") {
                    val rows = week.activities.getValue(line)
                    if (rows.isNotEmpty()) {
                        Row(
                            Modifier.padding(top = 12.dp).fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))
                                .semantics { contentDescription = rows.joinToString(", ") { "${it.name} ${it.minutes} minutes" } },
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            rows.forEachIndexed { i, a -> Box(Modifier.weight(a.minutes.toFloat().coerceAtLeast(1f)).height(14.dp).background(line.ink.copy(alpha = (1f - i * 0.22f).coerceAtLeast(0.2f)))) }
                        }
                        Column(Modifier.padding(top = 8.dp)) {
                            rows.forEachIndexed { i, a ->
                                if (i > 0) Rule()
                                Column(Modifier.padding(vertical = 11.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        BasicText(a.name, Modifier.weight(1f), style = Name)
                                        BasicText(valueWith("${a.minutes}", "min"), style = Value)
                                    }
                                    BasicText(caps("${a.count} ${if (a.count == 1) "time" else "times"}"), Modifier.padding(top = 2.dp), style = cond(12.sp))
                                }
                            }
                        }
                    } else {
                        val last = since.lines.getValue(line)
                        BasicText(
                            "Nothing on ${line.label} $which" + if (offset == 0 && last != null) ". Last time: ${if (last == 1) "yesterday" else "$last days ago"}." else ".",
                            Modifier.padding(top = 10.dp),
                            style = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp),
                        )
                    }
                }
            }

            Section(if (line == Line.STRENGTH) "Sets per week" else "Minutes per week") {
                key(offset) { WeekBars(bars, line, u, current = offset == 0) }
            }

            if (line == Line.STRENGTH) {
                Section("Lifts") {
                    if (lifts.isEmpty()) {
                        BasicText("Lifts logged in the last eight weeks show here.", Modifier.padding(top = 10.dp), style = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp))
                    } else {
                        Column(Modifier.padding(top = 8.dp)) {
                            lifts.forEachIndexed { i, l ->
                                if (i > 0) Rule()
                                val top = l.top
                                // Reps, or a hold in seconds; with neither said (sets only), the number of sets instead of "× nulls".
                                val each = top.reps?.let { " × $it" } ?: top.seconds?.let { " × ${it}s" } ?: if (top.sets > 0) " · ${top.sets} ${if (top.sets == 1) "set" else "sets"}" else ""
                                val best = if (top.kg != null && top.kg > 0) "Top ${fmtKg(top.kg)} ${unitLabel()}$each" else "Top ${fmtWork(top.sets, top.reps, top.seconds)}"
                                Row(
                                    Modifier.fillMaxWidth().press(sink = 0.99f) { onLift(l.name) }.semantics { role = Role.Button }.padding(vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        BasicText(l.name, style = Name)
                                        BasicText(caps("$best · ${l.times} ${if (l.times == 1) "time" else "times"}"), Modifier.padding(top = 2.dp), style = Meta)
                                    }
                                    Icon(Icons.right, Ink.porcelain3, 18.dp, stroke = 2.4f)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The line's dial at about two and a half times Home's size, counting up as it arrives. */
@Composable
private fun BigDial(line: Line, value: Int, unit: String, filled: Float, size: Dp) {
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(filled) { sweep.animateTo(filled, tween(900, easing = Out)) }
    Box(
        Modifier.sharedDial(line).size(size).semantics(mergeDescendants = true) { contentDescription = "$value ${if (unit == "min") "minutes" else "sets"}" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = this.size.width * 6f / 74f
            val inset = this.size.width * 6f / 74f
            val arc = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(Ink.ring, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            if (sweep.value > 0f) drawArc(line.ink, -90f, 360f * sweep.value, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
            CountUp(value, run = true, style = Type.kg.copy(fontSize = if (size < 156.dp) 42.sp else 52.sp, lineHeight = if (size < 156.dp) 42.sp else 50.sp))
            BasicText(caps(unit), style = cond(13.sp, weight = FontWeight.W800, spacing = 0.16f))
        }
    }
}

/** Push against pull, centred on even: push extends left, pull right, with an even zone in the middle. */
@Composable
private fun Balance(push: Int, pull: Int) {
    val most = maxOf(push, pull, 1).toFloat()
    val grow = remember { Animatable(0f) }
    LaunchedEffect(push, pull) { grow.animateTo(1f, tween(700, easing = Out)) }
    Column(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) { contentDescription = "Push $push sets, pull $pull sets this week" }) {
        Canvas(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp))) {
            val w = size.width
            val h = size.height
            drawRect(Ink.rule)
            drawRect(Ink.porcelain.copy(alpha = 0.08f), Offset(w * 0.4f, 0f), Size(w * 0.2f, h))
            val inset = 3.dp.toPx()
            val r = CornerRadius(6.dp.toPx())
            val pw = push / most * w / 2 * grow.value
            val lw = pull / most * w / 2 * grow.value
            if (pw > 0) drawRoundRect(Ink.strength, Offset(w / 2 - pw, inset), Size(pw + r.x, h - inset * 2), r)
            if (lw > 0) drawRoundRect(Ink.strength.copy(alpha = 0.55f), Offset(w / 2 - r.x, inset), Size(lw + r.x, h - inset * 2), r)
            // Square ends at the centre, where the two meet the tick.
            if (pw > 0) drawRect(Ink.strength, Offset(w / 2 - r.x, inset), Size(r.x, h - inset * 2))
            if (lw > 0) drawRect(Ink.strength.copy(alpha = 0.55f), Offset(w / 2, inset), Size(r.x, h - inset * 2))
            drawRect(Ink.porcelain, Offset(w / 2 - 1.dp.toPx(), 0f), Size(2.dp.toPx(), h))
        }
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().clearAndSetSemantics { }) {
            val s = cond(13.sp, Ink.porcelain, FontWeight.W800)
            BasicText(caps("Push $push"), Modifier.weight(1f), style = s)
            BasicText(caps("Even"), style = s.copy(color = Ink.porcelain3))
            BasicText(caps("Pull $pull"), Modifier.weight(1f), style = s.copy(textAlign = TextAlign.End))
        }
    }
}

/** Eight weeks as bars on a line, this week brightest, with the usual range as a pale band behind them. */
@Composable
private fun WeekBars(bars: List<WeekBar>, line: Line, usual: UsualWeek?, current: Boolean) {
    val measurer = rememberTextMeasurer()
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(1000, easing = LinearEasing)) }
    val values = bars.map { it.value }
    val most = values.maxOrNull() ?: 0
    val label = cond(13.sp, Ink.porcelain, FontWeight.W800, spacing = 0f)
    val axis = cond(10.sp, Ink.porcelain3, spacing = 0.08f)
    Column(Modifier.padding(top = 10.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).semantics {
                contentDescription = "${line.label}, ${if (line == Line.STRENGTH) "sets" else "minutes"} per week for eight weeks: ${values.joinToString(", ")}"
            },
        ) {
            val w = size.width
            val h = size.height
            val ms = t.value * 1000f
            val top = maxOf(1, most, usual?.range?.getValue(line)?.second ?: 0) * 1.15f
            fun y(v: Float) = h - 22.dp.toPx() - v / top * (h - 40.dp.toPx())
            val step = w / bars.size
            val bw = minOf(28.dp.toPx(), step * 0.56f)
            if (usual != null) {
                val a = ((ms - 500f) / 400f).coerceIn(0f, 1f)
                val (lo, hi) = usual.range.getValue(line)
                val y1 = y(hi.toFloat())
                drawRect(Ink.porcelain.copy(alpha = 0.07f * a), Offset(0f, y1), Size(w, maxOf(2.dp.toPx(), y(lo.toFloat()) - y1)))
                val ya = y(usual.line.getValue(line).toFloat())
                drawLine(Ink.porcelain3.copy(alpha = Ink.porcelain3.alpha * a), Offset(0f, ya), Offset(w, ya), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
            }
            bars.forEachIndexed { i, b ->
                val x = i * step + (step - bw) / 2
                val last = i == bars.lastIndex
                val k = Out.transform(((ms - i * 30f) / 600f).coerceIn(0f, 1f))
                val full = h - 22.dp.toPx() - y(b.value.toFloat())
                val bh = (full * k).coerceAtLeast(0f)
                if (bh > 0f) drawRoundRect(line.ink.copy(alpha = if (last) 1f else 0.45f), Offset(x, h - 22.dp.toPx() - bh), Size(bw, bh), CornerRadius(3.dp.toPx()))
                if ((last || b.value == most) && b.value > 0 && k > 0.5f) {
                    val tl = measurer.measure("${b.value}", label)
                    drawText(tl, topLeft = Offset(x + bw / 2 - tl.size.width / 2f, y(b.value.toFloat()) - 6.dp.toPx() - tl.size.height))
                }
                val al = measurer.measure(if (last && current) "NOW" else caps(short(b.start)), axis)
                drawText(al, topLeft = Offset(x + bw / 2 - al.size.width / 2f, h - al.size.height.toFloat()))
            }
        }
        if (usual != null) BasicText(caps("Pale band: your usual range. Line: your usual week."), Modifier.padding(top = 8.dp), style = cond(11.sp, Ink.porcelain3))
    }
}

/* ------------------------------------------------------------------ lift page */

/** A lift's page: its best set, its estimated one-rep max, every time it was logged, and its best sets. */
@Composable
fun LiftPage(name: String, sessions: List<Session>, zone: ZoneId, onBack: () -> Unit, modifier: Modifier = Modifier, scroll: ScrollState = rememberScrollState()) {
    val history = remember(sessions, name) { liftHistory(sessions, name) }
    val best = remember(history) { bestSets(history) }
    val top = best.firstOrNull()?.station
    val group = history.lastOrNull()?.station?.group
    val e1rm = history.mapNotNull { it.e1rm }.maxOrNull()
    val weighted = history.any { (it.station.kg ?: 0.0) > 0 }
    fun date(at: String) = Instant.parse(at).atZone(zone).toLocalDate()

    Column(modifier) {
        Header(history.lastOrNull()?.station?.name ?: name, onBack) {
            BasicText(caps(if (group != null) "${group.label} · Strength" else "Strength"), style = cond(13.sp))
        }
        RailPage(Ink.strength, scroll) {
            Row(Modifier.padding(top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                Column {
                    BasicText(caps("Best"), style = cond(12.sp))
                    val big = Type.kg.copy(fontSize = 46.sp, lineHeight = 48.sp)
                    val unit = SpanStyle(fontSize = 16.sp, letterSpacing = 0.1.em, color = Ink.porcelain2)
                    BasicText(
                        buildAnnotatedString {
                            when {
                                top == null -> append("–")
                                weighted -> {
                                    append(fmtKg(top.kg ?: 0.0))
                                    withStyle(unit) { append(" " + unitLabel().uppercase() + " ") }
                                    append("× ${top.reps ?: "${top.seconds}s"}")
                                }
                                else -> {
                                    append("${top.reps ?: top.seconds}")
                                    withStyle(unit) { append(if (top.reps != null) " REPS" else " S") }
                                }
                            }
                        },
                        style = big,
                    )
                }
                if (e1rm != null) {
                    HSpace(28.dp)
                    Column {
                        BasicText(caps("Est. 1RM"), style = cond(12.sp))
                        BasicText(buildAnnotatedString {
                            append(fmtKg(e1rm))
                            withStyle(SpanStyle(fontSize = 16.sp, letterSpacing = 0.1.em)) { append(" " + unitLabel().uppercase()) }
                        }, style = Type.kg.copy(fontSize = 30.sp, lineHeight = 48.sp, color = Ink.porcelain2))
                    }
                }
            }

            Section("Every time, top set") {
                if (history.size >= 3 && weighted) LiftChart(history)
                else {
                    Row(
                        Modifier.padding(top = 12.dp).fillMaxWidth().dashedBorder(Ink.ruleLift, 14.dp, 1.dp).padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (i in 0 until 3) {
                                val on = i < history.size
                                Canvas(Modifier.size(14.dp)) {
                                    if (on) drawCircle(Ink.strength) else drawCircle(Ink.porcelain3, size.minDimension / 2 - 1.5.dp.toPx(), style = Stroke(3.dp.toPx()))
                                }
                            }
                        }
                        HSpace(14.dp)
                        BasicText(if (weighted) "The chart starts at 3 sessions." else "A chart appears for lifts logged with a weight.", style = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp))
                    }
                }
            }

            if (best.isNotEmpty()) {
                Section("Best sets") {
                    Column(Modifier.padding(top = 8.dp)) {
                        best.forEachIndexed { i, b ->
                            if (i > 0) Rule()
                            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                val st = b.station
                                BasicText(if (weighted) "${fmtKg(st.kg ?: 0.0)} ${unitLabel()} × ${st.reps ?: "${st.seconds}s"}" else fmtWork(st.sets, st.reps, st.seconds), Modifier.weight(1f), style = Name)
                                BasicText(caps(short(date(b.at))), style = Meta)
                            }
                        }
                    }
                }
            }

            Section("Sessions") {
                Column(Modifier.padding(top = 8.dp)) {
                    history.reversed().forEachIndexed { i, h ->
                        if (i > 0) Rule()
                        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(caps(short(date(h.at))), Modifier.width(64.dp), style = Meta)
                            val st = h.station
                            BasicText(fmtWork(st.sets, st.reps, st.seconds) + if (st.kg != null && st.kg > 0) " · ${fmtKg(st.kg)} ${unitLabel()}" else "", Modifier.weight(1f), style = Name.copy(fontSize = 16.sp))
                            h.change?.let { c ->
                                BasicText(c, style = cond(12.sp, if (c == "SAME") Ink.porcelain3 else if (c.startsWith("+")) Ink.porcelain else Ink.porcelain2))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Each session as a station on the top set's weight, the estimated one-rep max dashed above, sets as ticks below. */
@Composable
private fun LiftChart(history: List<LiftEntry>) {
    val measurer = rememberTextMeasurer()
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(1100, easing = LinearEasing)) }
    val pts = history.takeLast(12)
    val kgs = pts.map { (it.station.kg ?: 0.0).toFloat() }
    val est = pts.map { (it.e1rm ?: it.station.kg ?: 0.0).toFloat() }
    Column(Modifier.padding(top = 10.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(190.dp).semantics {
                contentDescription = "Top set over the last ${pts.size} sessions: " + kgs.joinToString(", ") { "${fmtKg(it.toDouble())} ${unitLabel()}" }
            },
        ) {
            val w = size.width
            val h = size.height
            val ms = t.value * 1100f
            val lo = (kgs.minOrNull() ?: 0f) * 0.92f
            val hi = (est.maxOrNull() ?: 1f) * 1.04f
            val left = 14.dp.toPx()
            val right = 44.dp.toPx()
            fun x(i: Int) = left + i.toFloat() / maxOf(1, pts.size - 1) * (w - left - right)
            fun y(v: Float) = 14.dp.toPx() + (1 - (v - lo) / maxOf(1f, hi - lo)) * (h - 64.dp.toPx())
            fun path(vals: List<Float>) = Path().apply { vals.forEachIndexed { i, v -> if (i == 0) moveTo(x(i), y(v)) else lineTo(x(i), y(v)) } }
            val last = pts.lastIndex

            // The estimate fades in once the line has run out.
            val ea = ((ms - 600f) / 500f).coerceIn(0f, 1f)
            if (ea > 0f) drawPath(path(est), Ink.porcelain2.copy(alpha = Ink.porcelain2.alpha * ea), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())), cap = StrokeCap.Round, join = StrokeJoin.Round))
            // The top set's line draws left to right.
            val run = Out.transform((ms / 900f).coerceIn(0f, 1f))
            clipRect(right = left + (w - left) * run + 8.dp.toPx()) {
                drawPath(path(kgs), Ink.strength, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            pts.forEachIndexed { i, p ->
                val k = Out.transform(((ms - 200f - i * 40f) / 350f).coerceIn(0f, 1f))
                if (k > 0f) {
                    val r = (if (i == last) 6.5f else 4.5f).dp.toPx() * k
                    drawCircle(Ink.ground, r + 3.dp.toPx() * k, Offset(x(i), y(kgs[i])))
                    drawCircle(Ink.porcelain, r, Offset(x(i), y(kgs[i])))
                }
                for (s in 0 until minOf(p.station.sets, 6)) {
                    drawRoundRect(Ink.porcelain2, Offset(x(i) - 6.dp.toPx(), h - 20.dp.toPx() - s * 5.dp.toPx()), Size(12.dp.toPx(), 3.dp.toPx()), CornerRadius(1.dp.toPx()))
                }
            }
            if (run > 0.9f) {
                val kl = measurer.measure(fmtKg(kgs[last].toDouble()), cond(15.sp, Ink.porcelain, FontWeight.W800, spacing = 0f))
                drawText(kl, topLeft = Offset(x(last) + 10.dp.toPx(), y(kgs[last]) + 4.dp.toPx() - kl.size.height * 0.75f))
                pts[last].e1rm?.let { e ->
                    val el = measurer.measure(fmtKg(e), cond(13.sp, Ink.porcelain2, FontWeight.W800, spacing = 0f))
                    drawText(el, topLeft = Offset(x(last) + 10.dp.toPx(), y(est[last]) + 4.dp.toPx() - el.size.height * 0.75f), alpha = ea)
                }
            }
        }
        // The key: the solid line, the dashed estimate, and the ticks.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.padding(top = 8.dp).clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val k = cond(11.sp, Ink.porcelain3)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Key { drawRect(Ink.strength, size = Size(16.dp.toPx(), 3.dp.toPx())) }
                BasicText(caps("Top set, ${unitLabel()}"), style = k)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Key { drawLine(Ink.porcelain2, Offset(0f, 1.5.dp.toPx()), Offset(16.dp.toPx(), 1.5.dp.toPx()), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))) }
                BasicText(caps("Estimated one-rep max"), style = k)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Key { drawRect(Ink.porcelain2, Offset(3.dp.toPx(), 0f), Size(10.dp.toPx(), 3.dp.toPx())) }
                BasicText(caps("Sets"), style = k)
            }
        }
    }
}

@Composable
private fun Key(draw: DrawScope.() -> Unit) {
    Canvas(Modifier.padding(end = 6.dp).size(width = 16.dp, height = 3.dp), onDraw = draw)
}
