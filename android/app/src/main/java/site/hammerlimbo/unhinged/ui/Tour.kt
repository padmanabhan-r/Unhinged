package site.hammerlimbo.unhinged.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.core.Dial
import site.hammerlimbo.unhinged.core.Line
import kotlin.math.abs

/** The small print under the first and last pages of the tour. */
const val SMALL_PRINT = "For adults (18+). Unhinged keeps a log of what you tell it. It does not give medical advice."

/**
 * The tour's pages: the line each is drawn in, its title and its words. The same words as the web app. The fifth,
 * on signing in, is there only while signing in can be offered and nobody is signed in.
 */
private val LINES = listOf(Line.STRENGTH, Line.SPORT, Line.CARDIO, Line.MOBILITY, Line.STRENGTH)
private val TITLES = listOf("Messy workouts in.\nClean logs out.", "Four lines. All of it counts.", "See how your week is going", "Tomorrow, sorted", "Your log on every device")
private val BODIES = listOf(
    "Lifting, a run, a game of badminton, a class: say what you did, the way you would text it. Unhinged counts it for you.",
    "Strength counts sets. Cardio, Sport and Mobility count minutes. Whatever the day allowed lands on one of them, and anything can be fixed with a tap.",
    "Home sums up your week and points out what needs attention, like a side you keep skipping or a week with no rest day.",
    "A session for the next day is suggested from what you have done. Change it, type your own, or bring a plan from a photo.",
    "Sign in with Google and what you log on your phone shows up on the web, and back again. Notes about your body stay on the device you wrote them on.",
)

/** The last page's sign-in, offered while signing in is possible and nobody is signed in. */
class TourAccount(val busy: Boolean, val error: String?, val onSignIn: () -> Unit)

/** The week shown on the third page. Made up, and drawn by the same dials as Home. */
private val SAMPLE_DIALS = mapOf(
    Line.STRENGTH to Dial(14, inMinutes = false, days = 2),
    Line.CARDIO to Dial(28, inMinutes = true, days = 1),
    Line.SPORT to Dial(60, inMinutes = true, days = 1),
    Line.MOBILITY to Dial(0, inMinutes = true, days = 0),
)

/** The second page's map: each line, what it counts, and three of its stations. */
private val LINE_MAP = listOf(
    Triple(Line.STRENGTH, "Sets", listOf("Bench press", "Squats", "Pull-ups")),
    Triple(Line.CARDIO, "Minutes", listOf("Run", "Ride", "Swim")),
    Triple(Line.SPORT, "Minutes", listOf("Badminton", "Football", "Climbing")),
    Triple(Line.MOBILITY, "Minutes", listOf("Yoga", "Pilates", "Stretching")),
)

/**
 * The first-run tour: four pages that say what the app does, each drawn with the app's own route, stations and
 * dials. Swiped, or moved with Next and Back. Shown once; Settings can open it again.
 */
@Composable
fun TourScreen(
    /** Skip, Not now, or Done: the first time, marks the person welcomed and opens Home; opened again, goes back. */
    onSkip: () -> Unit,
    /** The last button when there is no page on signing in and this is the first time: Log, ready to type. */
    onLog: () -> Unit,
    /** The page on signing in, or null to leave it out. */
    account: TourAccount?,
    /** Opened again from Settings: with no page on signing in, the last button is Done. */
    replay: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val count = if (account != null) TITLES.size else TITLES.size - 1
    val pager = rememberPagerState { count }
    val scope = rememberCoroutineScope()
    // With animations off on the phone, pages do not slide: they cross-fade in place.
    val reduced = remember { !ValueAnimator.areAnimatorsEnabled() }
    val page = pager.currentPage.coerceAtMost(count - 1)
    val last = count - 1
    fun goTo(p: Int) {
        if (p !in 0 until count) return
        scope.launch { if (reduced) pager.scrollToPage(p) else pager.animateScrollToPage(p, animationSpec = tween(420, easing = Out)) }
    }
    // The phone's back gesture steps back a page before it leaves the tour.
    BackHandler(enabled = page > 0) { goTo(page - 1) }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText("Unhinged", style = Type.wordmark)
                BasicText(caps("The Workout Tracker"), Modifier.offset(y = (-2).dp), style = Type.label.copy(fontSize = 13.sp, letterSpacing = 0.16.em))
            }
            TextAction("Skip", bright = true, onClick = onSkip)
        }

        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.Top) { i ->
            val fade = if (reduced) Modifier.graphicsLayer {
                // Undo the slide and fade instead: the page stays where it is while the next one shows through.
                val o = (pager.currentPage - i) + pager.currentPageOffsetFraction
                translationX = o * size.width
                alpha = 1f - abs(o).coerceIn(0f, 1f)
            } else Modifier
            BoxWithConstraints(fade.fillMaxSize()) {
                val room = maxHeight
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Page(
                        room,
                        words = {
                            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 22.dp)) {
                                BasicText(TITLES[i], Modifier.semantics { heading() }, style = Type.pitch)
                                BasicText(BODIES[i], Modifier.padding(top = 12.dp), style = Type.body)
                            }
                        },
                        picture = { Column(Modifier.padding(bottom = 12.dp).clearAndSetSemantics { }) { Picture(i) } },
                    )
                }
            }
        }

        Column(
            Modifier.fillMaxWidth().background(Ink.dock).topRule()
                .animateContentSize(tween(300, easing = Out))
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (page > 0) TextAction("Back", Modifier.offset(x = (-8).dp), bright = true) { goTo(page - 1) }
                }
                Dots(pager, count, ::goTo)
            }
            when {
                page < last -> SavePlate("Next", Modifier.fillMaxWidth()) { goTo(page + 1) }
                account != null -> {
                    // Text only: no third-party logo.
                    SavePlate(if (account.busy) "Signing in" else "Continue with Google", Modifier.fillMaxWidth(), enabled = !account.busy, onClick = account.onSignIn)
                    TextAction("Not now", Modifier.align(Alignment.CenterHorizontally), bright = true, onClick = onSkip)
                    account.error?.let {
                        BasicText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Type.small.copy(fontSize = 15.sp, lineHeight = 21.sp, color = Ink.strength))
                    }
                }
                replay -> SavePlate("Done", Modifier.fillMaxWidth(), onClick = onSkip)
                else -> SavePlate("Log my first workout", Modifier.fillMaxWidth(), onClick = onLog)
            }
            if (page == 0 || page == last) PrivacyLine(SMALL_PRINT)
        }
    }
}

/**
 * The words at the top, and the picture in the middle of the room left under them, so no page looks empty. When
 * the two are taller than the room (a small phone, a large font), the page scrolls instead.
 */
@Composable
private fun Page(room: Dp, words: @Composable () -> Unit, picture: @Composable () -> Unit) {
    Layout(content = { Box { words() }; Box { picture() } }) { (w, p), c ->
        val each = Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth)
        val top = w.measure(each)
        val pic = p.measure(each)
        val height = maxOf(room.roundToPx(), top.height + pic.height)
        layout(c.maxWidth, height) {
            top.place(0, 0)
            pic.place(0, top.height + (height - top.height - pic.height) / 2)
        }
    }
}

/** One dot a page, each a way to that page; the current one longer and filled in its page's line colour. */
@Composable
private fun Dots(pager: PagerState, count: Int, onPick: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LINES.take(count).forEachIndexed { i, line ->
            val on = i == pager.currentPage
            val fill by animateColorAsState(if (on) line.ink else Color.Transparent, tween(250), label = "dot")
            val edge by animateColorAsState(if (on) line.ink else Ink.porcelain3, tween(250), label = "dot-edge")
            val width by animateDpAsState(if (on) 22.dp else 10.dp, tween(250, easing = Out), label = "dot-width")
            Box(
                Modifier.press(label = "Page ${i + 1} of $count: ${TITLES[i].replace('\n', ' ')}", sink = 0.9f) { onPick(i) }.size(width = 30.dp, height = 44.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = width, height = 10.dp).clip(RoundedCornerShape(5.dp)).background(fill).border(2.dp, edge, RoundedCornerShape(5.dp)))
            }
        }
    }
}

/** Each page's picture, drawn from the screens it describes. Seen, not read: the words above say it. */
@Composable
private fun Picture(page: Int) {
    when (page) {
        // A line as typed on the Log screen, and the stations it becomes.
        0 -> {
            RouteRow(Ink.strength, Stop.ORIGIN) {
                Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().card().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                    Label("You type")
                    VSpace(3.dp)
                    BasicText("bench 4x8 @60, badminton 1 hr", style = Type.words)
                }
            }
            RouteRow(Ink.strength, Stop.STATION, ticks = 4) {
                SlideIn(delayMs = 260) {
                    Column(Modifier.padding(bottom = 18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("Bench press", Modifier.weight(1f), style = Type.name)
                            Amount("60", " " + unitLabel().uppercase())
                        }
                        Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText("4 × 8", style = Type.work)
                            HSpace(8.dp)
                            Label("Sets × reps")
                        }
                    }
                }
            }
            RouteRow(Ink.sport, Stop.CLASS) {
                SlideIn(delayMs = 420) {
                    Column(Modifier.padding(bottom = 18.dp).heightIn(min = 56.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText("Badminton", Modifier.weight(1f), style = Type.name)
                            Amount("60", " MIN")
                        }
                        Label("Sport line", Modifier.padding(top = 4.dp))
                    }
                }
            }
            RouteRow(Ink.sport, Stop.PASS, minHeight = 30.dp) {}
        }
        1 -> LineMap()
        4 -> Devices()
        // Home: the line it writes, the dials, and something that needs attention. A made-up week.
        2 -> {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp)) {
                Label("How you're doing")
                VSpace(6.dp)
                BasicText("A strong start: two strength days and a run. Pull has had no sets yet this week.", style = Summary)
            }
            Dials(SAMPLE_DIALS, null, drop = false)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
                Label("Needs attention")
                Row(Modifier.padding(top = 12.dp)) {
                    val barTop = with(LocalDensity.current) { (Type.body.lineHeight.toDp() - 6.dp) / 2 }
                    Box(Modifier.padding(top = barTop).width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Ink.strength))
                    HSpace(10.dp)
                    BasicText("Push 14 sets, pull 0 this week: lopsided", style = Type.body.copy(color = Ink.porcelain))
                }
            }
        }
        // The Plan screen: why tomorrow is what it is, where the route starts, then the session as open stops.
        else -> {
            RouteRow(Ink.strength, Stop.ORIGIN) {
                Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().card().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                    Label("Tomorrow")
                    VSpace(3.dp)
                    BasicText("Pull has rested longest this week, so tomorrow is back and biceps.", style = Type.bodyBright.copy(lineHeight = Type.words.lineHeight))
                }
            }
            listOf(Triple("Barbell row", "3 × 8", "50"), Triple("Lat pulldown", "3 × 10", "45"), Triple("Face pull", "3 × 15", "15")).forEachIndexed { i, (name, work, kg) ->
                RouteRow(Ink.strength, Stop.PLANNED, ticks = 3, dimTicks = true) {
                    SlideIn(delayMs = i * 80) {
                        Column(Modifier.padding(bottom = 18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BasicText(name, Modifier.weight(1f), style = Type.name)
                                Amount(kg, " " + unitLabel().uppercase())
                            }
                            Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicText(work, style = Type.work)
                                HSpace(8.dp)
                                Label("Sets × reps")
                            }
                        }
                    }
                }
            }
            RouteRow(Ink.strength, Stop.PASS, minHeight = 30.dp) {}
        }
    }
}

/** The line at the top of Home, as Home sets it. */
private val Summary = Type.bodyBright.copy(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.W600)

/** The four lines as a small transit map: each line's name and what it counts, then its track with three stations. */
@Composable
private fun LineMap() {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        LINE_MAP.forEachIndexed { i, (line, counts, stops) ->
            SlideIn(delayMs = i * 90) {
                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        BasicText(line.label, style = Type.name.copy(fontSize = 22.sp, lineHeight = 28.sp))
                        HSpace(10.dp)
                        BasicText(caps(counts), Modifier.padding(bottom = 5.dp), style = Type.label.copy(fontSize = 13.sp, letterSpacing = 0.16.em))
                    }
                    // The track, with a station at the start of each third.
                    Canvas(Modifier.padding(top = 8.dp).fillMaxWidth().height(18.dp)) {
                        val y = size.height / 2
                        val bar = 8.dp.toPx()
                        drawRoundRect(line.ink, Offset(0f, y - bar / 2), Size(size.width, bar), CornerRadius(bar / 2))
                        for (s in 0 until 3) {
                            val c = Offset(s * size.width / 3 + 8.dp.toPx(), y)
                            drawCircle(Ink.ground, 8.dp.toPx(), c)
                            drawCircle(Ink.porcelain, 4.5.dp.toPx(), c)
                        }
                    }
                    Row(Modifier.padding(top = 6.dp)) {
                        for (s in stops) BasicText(s, Modifier.weight(1f).padding(end = 6.dp), style = Type.small.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.W600))
                    }
                }
            }
        }
    }
}

/**
 * A phone and a laptop side by side, each showing the same station on the red line, joined by the route with a
 * stop between them: one log on both. Drawn at a fixed size, so it reads as a picture whatever the font size.
 */
@Composable
private fun Devices() {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        // Laid out for 340dp across; smaller on a narrower phone.
        val k = minOf(1f, maxWidth / 340.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The phone: narrow and tall.
            Box(
                Modifier.size(width = 116.dp * k, height = 204.dp * k).clip(RoundedCornerShape(22.dp * k)).background(Ink.card)
                    .border(2.dp, Ink.ruleLift, RoundedCornerShape(22.dp * k)),
            ) {
                Rail(k, Modifier.padding(start = 8.dp * k, top = 26.dp * k))
                Box(Modifier.align(Alignment.TopCenter).padding(top = 9.dp * k).size(width = 30.dp * k, height = 5.dp * k).clip(RoundedCornerShape(3.dp * k)).background(Ink.ruleLift))
                Box(Modifier.fillMaxSize().padding(start = 8.dp * k, end = 6.dp * k), contentAlignment = Alignment.CenterStart) { MiniStation(k, wide = false) }
            }
            // The route between them, with a stop.
            Canvas(Modifier.size(width = 44.dp * k, height = 24.dp * k)) {
                val y = size.height / 2
                drawRect(Ink.strength, Offset(0f, y - 3.dp.toPx() * k), Size(size.width, 6.dp.toPx() * k))
                drawCircle(Ink.ground, 8.dp.toPx() * k, Offset(size.width / 2, y))
                drawCircle(Ink.porcelain, 5.dp.toPx() * k, Offset(size.width / 2, y))
            }
            // The laptop: a wide screen on a base.
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(width = 180.dp * k, height = 116.dp * k).clip(RoundedCornerShape(10.dp * k)).background(Ink.card)
                        .border(2.dp, Ink.ruleLift, RoundedCornerShape(10.dp * k)),
                ) {
                    Rail(k, Modifier.padding(start = 10.dp * k))
                    Box(Modifier.fillMaxSize().padding(start = 10.dp * k, end = 10.dp * k), contentAlignment = Alignment.CenterStart) { MiniStation(k, wide = true) }
                }
                Box(
                    Modifier.size(width = 204.dp * k, height = 8.dp * k)
                        .clip(RoundedCornerShape(bottomStart = 6.dp * k, bottomEnd = 6.dp * k, topStart = 1.dp, topEnd = 1.dp)).background(Ink.ruleLift),
                )
            }
        }
    }
}

/** The red line running down a device's screen, under its station. */
@Composable
private fun Rail(k: Float, modifier: Modifier) {
    Canvas(modifier.width(26.dp * k).fillMaxHeight()) {
        val w = 6.dp.toPx() * k
        drawRect(Ink.strength, Offset(size.width / 2 - w / 2, 0f), Size(w, size.height))
    }
}

/** Bench press, 4 × 8 at 60 kg, as a station on a device's screen. */
@Composable
private fun MiniStation(k: Float, wide: Boolean) {
    val d = LocalDensity.current
    fun Dp.sp() = with(d) { (this@sp * k).toSp() }
    val name = Type.name.copy(fontSize = 14.dp.sp(), lineHeight = 17.dp.sp())
    val work = Type.work.copy(fontSize = 17.dp.sp(), lineHeight = 20.dp.sp())
    val small = Type.label.copy(fontSize = 9.dp.sp(), lineHeight = 12.dp.sp(), letterSpacing = 0.12.em)
    val kg = buildAnnotatedString {
        append("60")
        withStyle(SpanStyle(fontSize = small.fontSize, letterSpacing = small.letterSpacing, fontWeight = small.fontWeight, color = Ink.porcelain2)) { append(" " + unitLabel().uppercase()) }
    }
    Row {
        Canvas(Modifier.size(width = 26.dp * k, height = 44.dp * k)) {
            val c = Offset(size.width / 2, 11.dp.toPx() * k)
            drawCircle(Ink.ground, 10.dp.toPx() * k, c)
            drawCircle(Ink.porcelain, 7.dp.toPx() * k, c)
            for (i in 0 until 4) drawRect(Ink.porcelain, Offset(size.width / 2 + 3.dp.toPx() * k, 24.dp.toPx() * k + i * 4.5.dp.toPx() * k), Size(9.dp.toPx() * k, 2.dp.toPx() * k))
        }
        Column(Modifier.padding(start = 4.dp * k)) {
            if (wide) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText("Bench press", Modifier.weight(1f), style = name, maxLines = 1)
                    BasicText(kg, style = work)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText("4 × 8", style = work)
                    HSpace(6.dp * k)
                    BasicText(caps("Sets × reps"), style = small)
                }
            } else {
                BasicText("Bench press", style = name)
                BasicText("4 × 8", Modifier.padding(top = 2.dp * k), style = work)
                BasicText(kg, style = work)
            }
        }
    }
}

/** A number in the heavy condensed face with its unit in small capitals, as on every station. */
@Composable
private fun Amount(number: String, unit: String) {
    BasicText(buildAnnotatedString {
        append(number)
        withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(unit) }
    }, style = Type.kg)
}
