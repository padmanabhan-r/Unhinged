package site.hammerlimbo.unhinged.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.drawText
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.lineDials
import site.hammerlimbo.unhinged.core.UsualWeek
import site.hammerlimbo.unhinged.core.against
import site.hammerlimbo.unhinged.core.roundUsual
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneId

/** Fast out, long settle: the one easing everything on the route uses. */
val Out = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** The rail sits in a 68dp gutter; the route's centre line is 52dp from the left edge. */
val Gutter = 68.dp
val RailX = 52.dp
private val TrackWidth = 10.dp

enum class Stop { ORIGIN, PASS, STATION, OPEN, CLASS, PLANNED, NONE }

/**
 * One row of the route: the rail on the left with whatever sits on it, the content on the right.
 * Rows stack with no gap, so the tracks join into one line.
 */
@Composable
fun RouteRow(
    line: Color,
    stop: Stop,
    modifier: Modifier = Modifier,
    dashed: Boolean = false,
    ticks: Int = 0,
    dimTicks: Boolean = false,
    minHeight: Dp = 0.dp,
    /** A new best: once it has popped on, the station beats once with a red ring going out from it. */
    pulse: Boolean = false,
    /** How far down the station sits, when something (a New best plate) stands above the station's name. */
    lower: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(end = 16.dp)) {
        Rail(line, stop, dashed, ticks, dimTicks, pulse, lower, Modifier.width(Gutter).fillMaxHeight())
        // At least [minHeight]: taller when what it holds needs it (the saved message, the app's line and the hint), so
        // nothing runs over the row below.
        Box(Modifier.weight(1f).padding(start = 16.dp).then(if (minHeight > 0.dp) Modifier.heightIn(min = minHeight) else Modifier)) { content() }
    }
}

@Composable
private fun Rail(line: Color, stop: Stop, dashed: Boolean, ticks: Int, dimTicks: Boolean, pulse: Boolean, lower: Dp, modifier: Modifier) {
    // A station pops onto the line when it first appears; its ticks count in after it.
    val pop = remember { Animatable(0f) }
    val count = remember { Animatable(0f) }
    // A new best: one beat of the station (1 to 1.25 and back over 420 ms) and a red ring going out over 700 ms.
    val beat = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, tween(450, easing = Out)) }
    LaunchedEffect(pulse) {
        if (pulse) {
            beat.snapTo(0f)
            beat.animateTo(1f, tween(700, delayMillis = 450, easing = Out))
        }
    }
    LaunchedEffect(ticks) { count.animateTo(ticks.coerceAtMost(8).toFloat(), tween(120 + ticks.coerceAtMost(8) * 45 + 180, easing = Out)) }

    Canvas(modifier.clearAndSetSemantics { }) {
        val x = RailX.toPx()
        val w = TrackWidth.toPx()
        if (stop != Stop.NONE) {
            if (dashed) {
                // The first dashed station keeps a short solid lead-in down to its circle.
                if (stop == Stop.OPEN) drawRect(line, Offset(x - w / 2, 0f), Size(w, 4.dp.toPx()))
                drawLine(line, Offset(x, 4.dp.toPx()), Offset(x, size.height), w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14.dp.toPx(), 7.dp.toPx())))
            } else {
                drawRect(line, Offset(x - w / 2, 0f), Size(w, size.height))
            }
        }
        val t = beat.value
        val k = (t * 700f / 420f).coerceIn(0f, 1f)
        val s = pop.value * (1f + 0.25f * (if (k < 0.5f) k * 2 else (1 - k) * 2))
        when (stop) {
            Stop.ORIGIN -> {
                val c = Offset(x, 25.dp.toPx())
                drawLine(Ink.porcelain, c, Offset(x + 34.dp.toPx(), c.y), 2.5.dp.toPx())
                drawCircle(Ink.ground, 8.dp.toPx(), c)
                drawCircle(Ink.porcelain, 5.5.dp.toPx(), c)
            }
            Stop.STATION -> {
                val c = Offset(x, (17.dp + lower).toPx())
                if (t > 0f && t < 1f) drawCircle(Ink.strength.copy(alpha = 1f - t), 15.dp.toPx() * (1f + 1.2f * t), c, style = Stroke(3.dp.toPx()))
                drawCircle(Ink.ground, 15.dp.toPx() * s, c)
                drawCircle(Ink.porcelain, 11.dp.toPx() * s, c)
            }
            Stop.OPEN -> {
                val c = Offset(x, 16.5.dp.toPx())
                drawCircle(Ink.ground, 15.5.dp.toPx() * s, c)
                drawCircle(Ink.porcelain, 11.dp.toPx() * s, c, style = Stroke(2.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
            }
            Stop.PLANNED -> {
                val c = Offset(x, 16.dp.toPx())
                drawCircle(Ink.ground, 16.dp.toPx() * s, c)
                drawCircle(Ink.porcelain, 11.5.dp.toPx() * s, c, style = Stroke(3.dp.toPx()))
            }
            Stop.CLASS -> {
                // A class is a stretch of time, so its station is long.
                val h = 52.dp.toPx() * s
                val top = 2.dp.toPx() + (52.dp.toPx() - h) / 2
                drawRoundRect(Ink.ground, Offset(x - 15.dp.toPx(), top), Size(30.dp.toPx(), h), CornerRadius(15.dp.toPx()))
                drawRoundRect(Ink.porcelain, Offset(x - 11.dp.toPx(), top + 4.dp.toPx()), Size(22.dp.toPx(), (h - 8.dp.toPx()).coerceAtLeast(0f)), CornerRadius(11.dp.toPx()))
            }
            else -> {}
        }
        // One tick per set, to the right of the line, counted in.
        val shown = count.value
        val tickColor = if (dimTicks) Ink.porcelain2 else Ink.porcelain
        for (i in 0 until ticks.coerceAtMost(8)) {
            val grow = (shown - i).coerceIn(0f, 1f)
            if (grow <= 0f) continue
            val y = (34.dp + lower).toPx() + i * 7.dp.toPx()
            drawRect(tickColor, Offset(x + w / 2, y), Size(16.dp.toPx() * grow, 3.dp.toPx()))
        }
    }
}

/** How the dials arrive: sweeping in (every screen but Home), counting up (Home's first show of a day), or drawn still. */
enum class DialMotion { SWEEP, COUNT, STILL }

/**
 * Home's dials grow into a line page's dial: the scope of the shared move and the scope of the screen it is in.
 * Null where there is no such move.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
val LocalShared = androidx.compose.runtime.compositionLocalOf<androidx.compose.animation.SharedTransitionScope?> { null }
val LocalShown = androidx.compose.runtime.compositionLocalOf<androidx.compose.animation.AnimatedVisibilityScope?> { null }

/** The dial of [line] as one shared element between Home and the line's page, when there is a move to share it in. */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedDial(line: Line): Modifier {
    val shared = LocalShared.current ?: return this
    val shown = LocalShown.current ?: return this
    return with(shared) {
        this@sharedDial.sharedBounds(
            rememberSharedContentState("dial-${line.name}"),
            shown,
            boundsTransform = { _, _ -> tween(320, easing = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)) },
        )
    }
}

/**
 * The week at a glance: one dial for each of the four lines, in the line's own colour. Strength shows
 * sets; Cardio, Sport and Mobility show minutes. The ring fills by how many of the seven days that line
 * was active. When a line is active now, today's route drops out from under its dial onto the rail below.
 */
@Composable
fun Dials(
    sessions: List<Session>,
    active: Line?,
    today: LocalDate,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    offset: Int = 0,
    drop: Boolean = true,
    aligned: Boolean = true,
    /** The usual week, shown under each dial when [showUsual]; null while there is not enough history yet. */
    usual: UsualWeek? = null,
    showUsual: Boolean = false,
    /** Makes each dial a button that opens its line. */
    onOpen: ((Line) -> Unit)? = null,
    motion: DialMotion = DialMotion.SWEEP,
) {
    val dials = remember(sessions, today, offset) { lineDials(sessions, today, zone, offset) }
    Dials(dials, active, modifier, drop, aligned, usual, showUsual, onOpen, motion)
}

/** The dials for counts already made: the week's, or a made-up one to show what they look like. */
@Composable
fun Dials(
    dials: Map<Line, site.hammerlimbo.unhinged.core.Dial>,
    active: Line?,
    modifier: Modifier = Modifier,
    drop: Boolean = true,
    aligned: Boolean = true,
    usual: UsualWeek? = null,
    showUsual: Boolean = false,
    onOpen: ((Line) -> Unit)? = null,
    motion: DialMotion = DialMotion.SWEEP,
) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 4.dp)) {
        val size = if (maxWidth <= 340.dp) 64.dp else 74.dp
        val left = if (aligned) RailX - size / 2 else 22.dp
        val right = if (maxWidth <= 340.dp) 12.dp else 22.dp
        val gap = (maxWidth - left - right - size * 4) / 3
        Column {
            Row(Modifier.padding(start = left, end = right)) {
                Line.entries.forEachIndexed { i, line ->
                    val d = dials.getValue(line)
                    if (i > 0) HSpace(gap)
                    val words = "${d.value} ${if (d.inMinutes) "minutes" else d.unit}"
                    Column(
                        Modifier.width(size).then(
                            if (onOpen != null) Modifier.press(label = "${line.label}, $words this week. Open ${line.label}", sink = 0.95f) { onOpen(line) }
                            else Modifier.semantics(mergeDescendants = true) { contentDescription = "${line.label}: $words, on ${d.days} of 7 days" },
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Dial(line.ink, d.value, d.unit, d.filled, size, motion, i, if (onOpen != null) Modifier.sharedDial(line) else Modifier)
                        VSpace(7.dp)
                        BasicText(caps(line.label), Modifier.clearAndSetSemantics { }, style = Type.label.copy(lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified, color = if (line == active) Ink.porcelain else Ink.porcelain3))
                        if (showUsual) {
                            // A second, smaller line: it grows with the font size only so far, so four fit side by side,
                            // and may run a little past its dial's width rather than be cut.
                            val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
                            BasicText(
                                usualLine(usual?.line?.getValue(line), d.value, line, soon = "Usual soon"),
                                Modifier.padding(top = 3.dp).wrapContentWidth(unbounded = true).clearAndSetSemantics { },
                                style = Type.label.copy(fontSize = (11f * minOf(fs, 1.15f) / fs).sp, lineHeight = (13f * minOf(fs, 1.15f) / fs).sp, letterSpacing = 0.1.em, color = Ink.porcelain3),
                                maxLines = 1, softWrap = false,
                            )
                        }
                    }
                }
            }
            if (drop) {
                val i = active?.let { Line.entries.indexOf(it) } ?: -1
                key(active) { DropRoute(active?.ink, cx = left + size / 2 + (size + gap) * i.coerceAtLeast(0), straight = i <= 0) }
            }
        }
    }
}

/** "USUAL 12 ▲" with the glyph in the line's colour, or [soon] while there is no usual yet. */
fun usualLine(usual: Double?, value: Int, line: Line, soon: String) = buildAnnotatedString {
    if (usual == null) {
        append(caps(soon))
        return@buildAnnotatedString
    }
    append(caps("Usual ${roundUsual(usual, line)} "))
    withStyle(SpanStyle(color = line.ink)) { append(against(value.toDouble(), usual).glyph) }
}

/** The ring's sweep and the number's count: ease out, fast at first and settling at the end, as the web's. */
val CountEasing = androidx.compose.animation.core.Easing { 1f - (1f - it).let { k -> k * k * k * k } }

@Composable
private fun Dial(ink: Color, value: Int, unit: String, covered: Float, size: Dp, motion: DialMotion, index: Int, modifier: Modifier) {
    val sweep = remember { Animatable(if (motion == DialMotion.STILL) covered else 0f) }
    LaunchedEffect(covered) {
        if (motion == DialMotion.COUNT) sweep.animateTo(covered, tween(700, delayMillis = index * 50, easing = CountEasing))
        else sweep.animateTo(covered, tween(900, easing = Out))
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 7.dp.toPx() * (this.size.width / 74.dp.toPx())
            val inset = stroke / 2 + 2.5.dp.toPx() * (this.size.width / 74.dp.toPx())
            val arc = Size(this.size.width - inset * 2, this.size.height - inset * 2)
            drawArc(Ink.ring, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(stroke))
            if (sweep.value > 0f) {
                drawArc(ink, -90f, 360f * sweep.value, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
            CountUp(value, run = motion == DialMotion.COUNT, delayMs = index * 50, style = if (size < 74.dp) Type.dial.copy(fontSize = Type.dial.fontSize * 0.85f) else Type.dial)
            BasicText(caps(unit), style = Type.tiny)
        }
    }
}

/**
 * A number that counts up from zero on the rings' curve, once, when asked to; otherwise shown as it is. Drawn, not
 * composed: the count runs in the draw phase alone, in the space the final number takes (the figures are tabular).
 */
@Composable
fun CountUp(to: Int, run: Boolean, style: androidx.compose.ui.text.TextStyle, delayMs: Int = 0, ms: Int = 700, modifier: Modifier = Modifier) {
    val shown = remember { Animatable(if (run) 0f else to.toFloat()) }
    LaunchedEffect(to) {
        if (run) shown.animateTo(to.toFloat(), tween(ms, delayMillis = delayMs, easing = CountEasing)) else shown.snapTo(to.toFloat())
    }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val final = remember(to, style) { measurer.measure("$to", style) }
    val d = androidx.compose.ui.platform.LocalDensity.current
    Canvas(modifier.size(with(d) { final.size.width.toDp() }, with(d) { final.size.height.toDp() })) {
        val now = measurer.measure("${Math.round(shown.value)}", style)
        drawText(now, topLeft = Offset((size.width - now.size.width) / 2f, 0f))
    }
}

/** The active line's route, running from under its dial to the rail, turning only at 45 degrees. */
@Composable
private fun DropRoute(ink: Color?, cx: Dp, straight: Boolean) {
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(450, easing = Out)) }
    Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(34.dp).clearAndSetSemantics { }) {
        if (ink == null) return@Canvas
        val x = RailX.toPx()
        val path = Path().apply {
            if (straight) {
                moveTo(x, 0f); lineTo(x, size.height)
            } else {
                val c = cx.toPx()
                val k = 10.dp.toPx()
                moveTo(c, 0f); lineTo(c, 4.dp.toPx()); lineTo(c - k, 4.dp.toPx() + k)
                lineTo(x + k, 4.dp.toPx() + k); lineTo(x, 4.dp.toPx() + 2 * k); lineTo(x, size.height)
            }
        }
        val length = PathMeasure().apply { setPath(path, false) }.length
        drawPath(
            path, ink,
            style = Stroke(TrackWidth.toPx(), join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(length * drawn.value + 0.01f, length))),
        )
    }
}

/** Content that slides a few dp into place when it first appears. Nothing fades in from nowhere. */
@Composable
fun SlideIn(delayMs: Int = 0, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(400, delayMs, Out)) }
    Box(modifier.graphicsLayer { alpha = t.value; translationY = -8.dp.toPx() * (1f - t.value) }) { content() }
}

@Suppress("unused")
private fun DrawScope.noop() = Unit
