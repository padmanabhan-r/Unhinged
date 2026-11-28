package site.hammerlimbo.unhinged.core

import kotlin.math.abs
import kotlin.math.roundToLong

// Kilograms or pounds. Every weight is stored in kilograms; the unit says how a number typed with no unit is read
// and how every weight is shown and edited. Kept in step with web/src/lib/units.ts.

enum class WeightUnit(val label: String, val word: String) { KG("kg", "kilos"), LB("lb", "pounds") }

const val POUND = 0.45359237

/** Where gyms weigh in pounds: the United States, Canada, Liberia and Myanmar. */
private val POUND_REGIONS = setOf("US", "CA", "LR", "MM")

/** The unit a person in this region most likely uses, from a region code such as "US". */
fun unitForRegion(region: String?): WeightUnit = if (region?.uppercase() in POUND_REGIONS) WeightUnit.LB else WeightUnit.KG

/** Time zones that agree with each pound region. */
private val POUND_ZONES = mapOf(
    "US" to Regex("^(America|US|Pacific/Honolulu).*"),
    "CA" to Regex("^(America|Canada).*"),
    "LR" to Regex("^Africa/Monrovia$"),
    "MM" to Regex("^Asia/(Yangon|Rangoon)$"),
)

/**
 * Where the phone is, for the weight unit: the SIM's country, else the network's, else the language's region when the
 * time zone agrees with it. Many phones in India run English (US), so the language alone is not enough.
 */
fun phoneRegion(sim: String?, network: String?, localeRegion: String?, timeZone: String?): String? {
    sim?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.uppercase() }
    network?.trim()?.takeIf { it.isNotEmpty() }?.let { return it.uppercase() }
    val region = localeRegion?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
    val zones = POUND_ZONES[region] ?: return region
    return if (timeZone == null || zones.matches(timeZone)) region else null
}

/** The unit in use now. Set at start from what was kept, else the phone's region, and from Settings. */
object Units {
    @Volatile var current: WeightUnit = WeightUnit.KG
}

fun weightUnit(): WeightUnit = Units.current

/** A number in [unit] as kilograms, to the gram, so 135 lb shows as 135 lb again. */
fun toKg(n: Double, unit: WeightUnit = Units.current): Double =
    if (unit == WeightUnit.LB) (n * POUND * 1000).roundToLong() / 1000.0 else n

/** Kilograms in [unit]. */
fun fromKg(kg: Double, unit: WeightUnit = Units.current): Double = if (unit == WeightUnit.LB) kg / POUND else kg

/** A weight in the unit in use, for a field or a sentence: pounds to the half, kilograms to a decimal place. */
fun weightValue(kg: Double, unit: WeightUnit = Units.current): Double {
    val v = fromKg(kg, unit)
    return if (unit == WeightUnit.LB) (v * 2).roundToLong() / 2.0 else (v * 10).roundToLong() / 10.0
}

/** "60", "62.5", "135": a weight in the unit in use, without the unit. */
fun fmtWeight(kg: Double, unit: WeightUnit = Units.current): String {
    val v = weightValue(kg, unit)
    return if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, v)
}

/** "60 kg", "135 lb". */
fun fmtWeightWithUnit(kg: Double, unit: WeightUnit = Units.current): String = "${fmtWeight(kg, unit)} ${unit.label}"

private val KG_WORD = Regex("\\b\\d*\\s*(?:kg|kgs|kilos?|kilograms?)\\b", RegexOption.IGNORE_CASE)
private val LB_WORD = Regex("\\b\\d*\\s*(?:lb|lbs|pounds?)\\b", RegexOption.IGNORE_CASE)

/** Which units are written in a line. */
fun writtenUnits(text: String): Pair<Boolean, Boolean> = KG_WORD.containsMatchIn(text) to LB_WORD.containsMatchIn(text)

/**
 * The unit a line's weights are in: the one written in it, when only one is; else the unit in use. A model's own
 * "kg" or "lb" is not trusted on its own, since a small model says "kg" for a number with no unit.
 */
fun unitOfLine(text: String): WeightUnit {
    val (kg, lb) = writtenUnits(text)
    return if (kg && !lb) WeightUnit.KG else if (lb && !kg) WeightUnit.LB else Units.current
}

/** The unit named by a word written with a number ("kg", "lbs", "pounds"), or the unit in use when none is. */
fun unitOfWord(word: String?): WeightUnit {
    val w = word.orEmpty().lowercase()
    return when {
        w.matches(Regex("lb|lbs|pounds?")) -> WeightUnit.LB
        w.matches(Regex("kg|kgs|kilos?|kilograms?")) -> WeightUnit.KG
        else -> Units.current
    }
}

/** Two weights in kilograms that are the same to within a few grams. */
fun sameWeight(a: Double, b: Double) = abs(a - b) < 0.05
