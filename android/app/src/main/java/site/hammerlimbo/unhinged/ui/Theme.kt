package site.hammerlimbo.unhinged.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import site.hammerlimbo.unhinged.R
import site.hammerlimbo.unhinged.core.Line

/**
 * Line Map with an instrument-panel finish. The same tokens as the web app (web/src/index.css):
 * a near-black ground, charcoal cards, four line inks that carry all the colour.
 */
object Ink {
    val ground = Color(0xFF0B0E14)
    val bloom = Color(0xFF151B29)
    val dock = Color(0xFF0A0C11)
    val well = Color(0xFF07090D)
    val lift = Color(0xFF1B2030)
    val card = Color(0xFF151920)
    val rule = Color(0xFF262B36)
    val ruleLift = Color(0xFF3A4152)
    val ring = Color(0xFF1D222D)
    val porcelain = Color(0xFFF4F1E8)
    val porcelain2 = porcelain.copy(alpha = 0.68f)
    val porcelain3 = porcelain.copy(alpha = 0.30f)
    // The four lines: the four kinds of activity.
    val strength = Color(0xFFE23B2E)
    val cardio = Color(0xFF2F6BFF)
    val sport = Color(0xFFF2A900)
    val mobility = Color(0xFF1F9D55)
}

val Line.ink: Color
    get() = when (this) {
        Line.STRENGTH -> Ink.strength
        Line.CARDIO -> Ink.cardio
        Line.SPORT -> Ink.sport
        Line.MOBILITY -> Ink.mobility
    }

val Sans = FontFamily(
    Font(R.font.sofia_sans_400, FontWeight.W400),
    Font(R.font.sofia_sans_500, FontWeight.W500),
    Font(R.font.sofia_sans_500_italic, FontWeight.W500, FontStyle.Italic),
    Font(R.font.sofia_sans_600, FontWeight.W600),
    Font(R.font.sofia_sans_700, FontWeight.W700),
    Font(R.font.sofia_sans_800, FontWeight.W800),
)

val Cond = FontFamily(
    Font(R.font.sofia_sans_condensed_700, FontWeight.W700),
    Font(R.font.sofia_sans_condensed_800, FontWeight.W800),
)

private const val NUMS = "tnum, lnum"

/** Sizes are in sp, so they follow the system font size. */
object Type {
    val wordmark = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 30.sp, lineHeight = 40.sp, letterSpacing = (-0.012).em, color = Ink.porcelain)

    /** Small labels: condensed capitals with open tracking. Pass text through [caps]. */
    val label = TextStyle(fontFamily = Cond, fontWeight = FontWeight.W700, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.14.em, color = Ink.porcelain2, fontFeatureSettings = NUMS)
    val labelBright = label.copy(color = Ink.porcelain)
    val tiny = label.copy(fontSize = 9.sp, lineHeight = 10.sp)

    val name = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 23.sp, lineHeight = 30.sp, letterSpacing = (-0.005).em, color = Ink.porcelain)
    val heading = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 23.sp, lineHeight = 30.sp, letterSpacing = (-0.005).em, color = Ink.porcelain)
    val pitch = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.018).em, color = Ink.porcelain)
    val day = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 19.sp, lineHeight = 26.sp, color = Ink.porcelain)
    val body = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W400, fontSize = 17.sp, lineHeight = 24.sp, color = Ink.porcelain2)
    val bodyBright = body.copy(fontWeight = FontWeight.W500, color = Ink.porcelain)
    val small = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W400, fontSize = 14.sp, lineHeight = 19.sp, color = Ink.porcelain2)
    val row = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W700, fontSize = 17.sp, lineHeight = 24.sp, color = Ink.porcelain)

    /** The user's own words are the only italic in the app. */
    val words = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W500, fontStyle = FontStyle.Italic, fontSize = 17.sp, lineHeight = 22.sp, color = Ink.porcelain)
    val field = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W500, fontSize = 18.sp, lineHeight = 24.sp, color = Ink.porcelain)
    val nameField = TextStyle(fontFamily = Sans, fontWeight = FontWeight.W800, fontSize = 21.sp, lineHeight = 26.sp, color = Ink.porcelain)

    /** Key numbers: the heavier condensed face. */
    val kg = TextStyle(fontFamily = Cond, fontWeight = FontWeight.W800, fontSize = 30.sp, lineHeight = 30.sp, letterSpacing = (-0.005).em, color = Ink.porcelain, fontFeatureSettings = NUMS)
    val work = kg.copy(fontSize = 21.sp, lineHeight = 26.sp)
    val dial = kg.copy(fontSize = 26.sp, lineHeight = 26.sp)
    val stepper = kg.copy(fontSize = 24.sp, lineHeight = 28.sp)
    val listNum = kg.copy(fontSize = 19.sp, lineHeight = 24.sp)

    val button = TextStyle(fontFamily = Cond, fontWeight = FontWeight.W800, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.14.em, color = Ink.porcelain)
    val save = button.copy(fontSize = 15.sp, lineHeight = 20.sp, color = Ink.ground)
    val nav = TextStyle(fontFamily = Cond, fontWeight = FontWeight.W700, fontSize = 11.5.sp, lineHeight = 14.sp, letterSpacing = 0.14.em)
}

/** Labels are set in capitals. Done to the text, not by a font feature, so screen readers read plain words. */
fun caps(s: String): String = s.uppercase()

/** "60" or "62.5": no trailing ".0". */
/** A number as typed: "4", "62.5". */
fun fmtNumber(n: Double): String = if (n == n.toLong().toDouble()) n.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, n)

/** A weight stored in kilograms, shown in the unit in use (kilograms or pounds), without the unit. */
fun fmtKg(n: Double): String = site.hammerlimbo.unhinged.core.fmtWeight(n)

/** "kg" or "lb", the unit in use. */
fun unitLabel(): String = site.hammerlimbo.unhinged.core.weightUnit().label

/** "4 × 8", "3 × 45s"; "3 sets" when only the sets were said; "Amount not known" when nothing was (sets 0). */
fun fmtWork(sets: Int, reps: Int?, seconds: Int?): String = when {
    sets == 0 -> "Amount not known"
    seconds != null -> "$sets × ${seconds}s"
    reps == null -> "$sets ${if (sets == 1) "set" else "sets"}"
    else -> "$sets × $reps"
}

/** "50 min", "2 h". */
fun fmtMinutes(m: Int): String = if (m < 90 || m % 60 != 0) "$m min" else "${m / 60} h"

/** One activity's time: "Time not known" when none was said (0), else as fmtMinutes. Totals use fmtMinutes. */
fun fmtClassTime(m: Int): String = if (m == 0) "Time not known" else fmtMinutes(m)
