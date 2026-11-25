package site.hammerlimbo.unhinged.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Whether each answer says where it was made ("Read on this phone", "Written in the cloud"). People using the app
 * do not need it, so it is off; the switch is under Developer details, for demos and testing. Privacy, the mic's
 * consent and anything that stops a line being read are said whatever this is.
 */
val LocalShowWhere = androidx.compose.runtime.staticCompositionLocalOf { false }

val CardShape = RoundedCornerShape(14.dp)
val ControlShape = RoundedCornerShape(12.dp)

/**
 * A tap target with the app's own press response: it sinks slightly and springs back.
 * No ripple; nothing here is Material.
 */
@Composable
fun Modifier.press(
    enabled: Boolean = true,
    label: String? = null,
    role: Role = Role.Button,
    sink: Float = 0.97f,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed && enabled) sink else 1f, spring(dampingRatio = 0.6f, stiffness = 900f), label = "press")
    return this
        .scale(s)
        .alpha(if (enabled) 1f else 0.4f)
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
}

/** A dark card: charcoal with a hairline edge. */
fun Modifier.card(color: Color = Ink.card, edge: Color = Ink.rule): Modifier =
    this.clip(CardShape).background(color).border(1.dp, edge, CardShape)

/** A line of small capitals. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, bright: Boolean = false, color: Color? = null) {
    val style = if (bright) Type.labelBright else Type.label
    BasicText(caps(text), modifier, style = if (color != null) style.copy(color = color) else style)
}

/** An outline or filled button, 48dp tall, label in capitals. [danger] fills it red, for the one step that cannot be undone. */
@Composable
fun Btn(text: String, modifier: Modifier = Modifier, filled: Boolean = false, enabled: Boolean = true, minWidth: Dp = 60.dp, danger: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier
            .press(enabled = enabled, onClick = onClick)
            .defaultMinSize(minWidth = minWidth)
            .height(48.dp)
            .clip(ControlShape)
            .then(
                when {
                    danger -> Modifier.background(Ink.strength)
                    filled -> Modifier.background(Ink.porcelain)
                    else -> Modifier.border(1.5.dp, Ink.porcelain, ControlShape)
                },
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(caps(text), style = Type.button.copy(color = if (filled && !danger) Ink.ground else Ink.porcelain))
    }
}

/** The small text control used for "Change", "Cancel", "Remove", "Delete". 44dp tall. [label] is what a screen reader says, if not the text. */
@Composable
fun TextAction(text: String, modifier: Modifier = Modifier, bright: Boolean = false, label: String? = null, onClick: () -> Unit) {
    Box(modifier.press(label = label, onClick = onClick).height(44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Label(text, bright = bright)
    }
}

/** A label with a small lock: something kept on this phone only. */
@Composable
fun LockLabel(text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.lock, Ink.porcelain2, 14.dp, stroke = 2.2f)
        HSpace(6.dp)
        Label(text)
    }
}

/** The one destination on a screen: a porcelain plate with a scarlet roundel and an arrow. */
@Composable
fun SavePlate(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier
            .press(enabled = enabled, sink = 0.985f, onClick = onClick)
            .height(56.dp)
            .clip(CardShape)
            .background(Ink.porcelain)
            .padding(start = 12.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Canvas(Modifier.size(32.dp)) {
            drawCircle(Ink.strength, radius = size.minDimension / 2 - 3.5.dp.toPx(), style = Stroke(7.dp.toPx()))
        }
        BasicText(caps(text), Modifier.weight(1f), style = Type.save)
        Icon(Icons.arrow, Ink.ground, 28.dp, stroke = 3.2f, cap = StrokeCap.Square)
    }
}

/** Icons are drawn from path data in a 24 or 28 unit box, in one stroke weight, like the web app's. */
object Icons {
    const val log = "M9 3v4.5M9 16.5V21M15 9.5h5M15 14.5h5M13.4 12a4.4 4.4 0 1 1-8.8 0 4.4 4.4 0 0 1 8.8 0Z"
    const val today = "M6.5 5h11A2.5 2.5 0 0 1 20 7.5V18a2.5 2.5 0 0 1-2.5 2.5h-11A2.5 2.5 0 0 1 4 18V7.5A2.5 2.5 0 0 1 6.5 5ZM4 10h16M8.5 3v4M15.5 3v4"
    const val history = "M20.6 12a8.6 8.6 0 1 1-17.2 0 8.6 8.6 0 0 1 17.2 0ZM12 7.4V12l3.2 2"
    const val insights = "M6 20v-6M12 20V5M18 20V10"
    const val phone = "M9 2.5h6A2.5 2.5 0 0 1 17.5 5v14a2.5 2.5 0 0 1-2.5 2.5H9A2.5 2.5 0 0 1 6.5 19V5A2.5 2.5 0 0 1 9 2.5ZM10.5 18h3"
    const val cloud = "M7 19a4.6 4.6 0 0 1-.6-9.2 6.4 6.4 0 0 1 12.3 1.3A4 4 0 0 1 18 19Z"
    const val tag = "M3.5 12.5V4.5h8l9 9-8 8Z"
    const val plus = "M12 4v16M4 12h16"
    const val minus = "M4 12h16"
    const val arrow = "M4 14h18M14 5.5l8.5 8.5-8.5 8.5"
    const val left = "M15 5 8 12l7 7"
    const val right = "M9 5l7 7-7 7"
    const val mic = "M12 3a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0V6a3 3 0 0 1 3-3ZM5.5 11.5a6.5 6.5 0 0 0 13 0M12 18v3"
    const val lock = "M7 10.5h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2ZM8 10.5V7.5a4 4 0 0 1 8 0v3"
    const val home = "M3.5 11.5 12 4l8.5 7.5M6 9.5V20h12V9.5M10 20v-5.5h4V20"
    const val gear = "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6ZM18.4 12a6.4 6.4 0 1 1-12.8 0 6.4 6.4 0 0 1 12.8 0ZM12 2.6v3M12 18.4v3M2.6 12h3M18.4 12h3M5.4 5.4l2.1 2.1M16.5 16.5l2.1 2.1M5.4 18.6l2.1-2.1M16.5 7.5l2.1-2.1"
    const val pencil = "M4 20h4L19 9l-4-4L4 16v4ZM13.5 6.5l4 4"
    const val chip ="M8.5 6h7A2.5 2.5 0 0 1 18 8.5v7a2.5 2.5 0 0 1-2.5 2.5h-7A2.5 2.5 0 0 1 6 15.5v-7A2.5 2.5 0 0 1 8.5 6ZM9.5 3v3M14.5 3v3M9.5 18v3M14.5 18v3M3 9.5h3M3 14.5h3M18 9.5h3M18 14.5h3"
}

@Composable
fun Icon(
    path: String,
    tint: Color,
    size: Dp = 24.dp,
    stroke: Float = 2.2f,
    cap: StrokeCap = StrokeCap.Round,
    box: Float = if (path == Icons.arrow) 28f else 24f,
    modifier: Modifier = Modifier,
) {
    val p = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / box, pivot = Offset.Zero) {
            drawPath(p, tint, style = Stroke(width = stroke, cap = cap, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun HSpace(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun VSpace(h: Dp) = Spacer(Modifier.height(h))

/** A dashed outline with rounded corners, for anything provisional: a guess, sample data, "add". */
fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.5.dp): Modifier = this.drawBehind {
    val w = width.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(w / 2, w / 2),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}
