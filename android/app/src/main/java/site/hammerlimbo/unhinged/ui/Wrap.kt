package site.hammerlimbo.unhinged.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lays its children out left to right and starts a new line when the next one does not fit, each line centred on its
 * tallest child. Unlike FlowRow it answers intrinsic height for a given width, so it wraps correctly inside the
 * route's rows, which size themselves with IntrinsicSize.Min (a FlowRow there was cut to one line on narrow phones,
 * and the second button vanished).
 */
@Composable
fun WrapRow(modifier: Modifier = Modifier, gap: Dp = 8.dp, lineGap: Dp = 8.dp, content: @Composable () -> Unit) {
    Layout(content, modifier, androidx.compose.runtime.remember(gap, lineGap) { WrapPolicy(gap, lineGap) })
}

private class WrapPolicy(val gap: Dp, val lineGap: Dp) : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val placeables = measurables.map { it.measure(Constraints(maxWidth = maxW)) }
        val g = gap.roundToPx()
        val lg = lineGap.roundToPx()
        // Lines of child indexes.
        val lines = mutableListOf(mutableListOf<Int>())
        var x = 0
        placeables.forEachIndexed { i, p ->
            val line = lines.last()
            val needed = if (line.isEmpty()) p.width else x + g + p.width
            if (line.isNotEmpty() && needed > maxW) {
                lines += mutableListOf(i)
                x = p.width
            } else {
                line += i
                x = needed
            }
        }
        val heights = lines.map { l -> l.maxOfOrNull { placeables[it].height } ?: 0 }
        val widths = lines.map { l -> l.sumOf { placeables[it].width } + g * (l.size - 1).coerceAtLeast(0) }
        val w = (widths.maxOrNull() ?: 0).coerceIn(constraints.minWidth, maxW.coerceAtLeast(constraints.minWidth))
        val h = (heights.sum() + lg * (lines.size - 1).coerceAtLeast(0)).coerceIn(constraints.minHeight, constraints.maxHeight)
        return layout(w, h) {
            var y = 0
            lines.forEachIndexed { li, l ->
                var lx = 0
                for (i in l) {
                    val p = placeables[i]
                    p.place(lx, y + (heights[li] - p.height) / 2)
                    lx += p.width + g
                }
                y += heights[li] + lg
            }
        }
    }

    private fun IntrinsicMeasureScope.wrappedHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int {
        if (measurables.isEmpty()) return 0
        val g = gap.roundToPx()
        val lg = lineGap.roundToPx()
        var x = 0
        var lineH = 0
        var total = 0
        var first = true
        for (m in measurables) {
            val w = m.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(width)
            val h = m.minIntrinsicHeight(w)
            if (!first && x + g + w > width) {
                total += lineH + lg
                x = w
                lineH = h
            } else {
                x = if (first) w else x + g + w
                lineH = maxOf(lineH, h)
            }
            first = false
        }
        return total + lineH
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        wrappedHeight(measurables, width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        wrappedHeight(measurables, width)

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.maxOfOrNull { it.minIntrinsicWidth(height) } ?: 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        val g = gap.roundToPx()
        return measurables.sumOf { it.maxIntrinsicWidth(height) } + g * (measurables.size - 1).coerceAtLeast(0)
    }
}
