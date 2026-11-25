package site.hammerlimbo.unhinged.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import site.hammerlimbo.unhinged.R

/**
 * Where the system's opening screen drew the mark: the centre of the launcher icon's foreground and the side of
 * its whole 108-unit box, in pixels from the top left of the app's content.
 */
class OpeningMark(val centre: Offset, val side: Float)

/** The opening's timings in milliseconds, from the first frame the app draws it in place of the system's. */
object OpeningTimes {
    /** Each letter rises into place in [LETTER], the next one [LETTER_GAP] after the one before, as on the web. */
    const val LETTER = 200L
    const val LETTER_GAP = 30L

    /** The last letter is in place. */
    val LETTERS = (Wordmark.letters.size - 1) * LETTER_GAP + LETTER

    /** The whole name held long enough to read, then it lifts away in [LIFT]. */
    const val HOLD = 1200L
    const val LIFT = 240L
    val LIFT_AT = LETTERS + HOLD
    val END = LIFT_AT + LIFT
}

// The web's curves: the letters' cubic-bezier(0.2, 0.8, 0.2, 1), and CSS ease-in for the lift.
private val Rise = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
private val Lift = CubicBezierEasing(0.42f, 0f, 1f, 1f)

// The mark's 64-unit box inside the icon's 108-unit one: ic_launcher_foreground draws it 1.12 times over from
// (19.3, 18.2). The web draws the same mark in its own 64-unit box.
private const val MARK_LEFT = 19.3f
private const val MARK_TOP = 18.2f
private const val MARK_BOX = 64f * 1.12f

// The web's proportions against that box: the mark is min(34vw, 132px) wide, the name min(42vw, 160px) wide and
// 20px below it, centred under it.
private const val WORD_WIDTH = 160f / 132f
private const val WORD_GAP = 20f / 132f

/** Where the system puts the icon when nothing says otherwise: its whole box is 288dp, in the middle. */
private val SYSTEM_ICON = 288.dp

/**
 * The second half of a cold start. The system's opening screen can only show the mark, so it hands over to this:
 * the same mark in the same place on the same ground, with the name coming in under it a letter at a time from
 * the left, as on the web. Then the whole thing lifts off the first screen, already drawn underneath.
 *
 * [onShown] runs once this has been drawn, to take the system's screen (the same picture) away; [onDone] runs
 * once it has lifted, to take this away.
 */
@Composable
fun Opening(mark: OpeningMark?, onShown: () -> Unit, onDone: () -> Unit) {
    var elapsed by remember { mutableLongStateOf(0L) }
    val shown by rememberUpdatedState(onShown)
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        // By the time a frame comes round, the one with this in it has been drawn.
        val start = withFrameMillis { it }
        shown()
        while (elapsed < OpeningTimes.END) elapsed = withFrameMillis { it } - start
        done()
    }
    OpeningScene(mark, { elapsed })
}

/**
 * The opening as it is [elapsed] milliseconds in. Time is only read while drawing, so the frames of the
 * animation are drawn without composing anything again.
 */
@Composable
internal fun OpeningScene(mark: OpeningMark?, elapsed: () -> Long, modifier: Modifier = Modifier) {
    val icon = painterResource(R.drawable.ic_launcher_foreground)
    val letters = remember { Wordmark.letters.map { PathParser().parsePathString(it.d).toPath() } }
    // Until it starts to lift, a tap lands here and not on the screen underneath, as on the web.
    val blocking by remember(elapsed) { derivedStateOf { elapsed() < OpeningTimes.LIFT_AT } }
    Canvas(
        modifier
            .fillMaxSize()
            .graphicsLayer {
                val lift = Lift.transform(((elapsed() - OpeningTimes.LIFT_AT) / OpeningTimes.LIFT.toFloat()).coerceIn(0f, 1f))
                alpha = 1f - lift
                scaleX = 1f + 0.06f * lift
                scaleY = scaleX
            }
            .then(if (blocking) Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } } else Modifier)
            .clearAndSetSemantics { },
    ) {
        drawRect(Ink.ground)

        val side = mark?.side ?: SYSTEM_ICON.toPx()
        val centre = mark?.centre ?: center
        val left = centre.x - side / 2f
        val top = centre.y - side / 2f
        translate(left, top) { with(icon) { draw(Size(side, side)) } }

        val unit = side / 108f
        val box = MARK_BOX * unit
        val width = box * WORD_WIDTH
        val s = width / Wordmark.viewBox[2]
        val wordLeft = left + MARK_LEFT * unit + (box - width) / 2f
        val wordTop = top + (MARK_TOP + MARK_BOX) * unit + box * WORD_GAP
        val t = elapsed()
        translate(wordLeft - Wordmark.viewBox[0] * s, wordTop - Wordmark.viewBox[1] * s) {
            scale(s, pivot = Offset.Zero) {
                letters.forEachIndexed { i, path ->
                    val p = Rise.transform(((t - i * OpeningTimes.LETTER_GAP) / OpeningTimes.LETTER.toFloat()).coerceIn(0f, 1f))
                    if (p > 0f) translate(top = Wordmark.rise * (1f - p)) { drawPath(path, Ink.porcelain, alpha = p) }
                }
            }
        }
    }
}
