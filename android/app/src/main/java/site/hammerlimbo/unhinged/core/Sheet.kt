package site.hammerlimbo.unhinged.core

/**
 * What the user changed or confirmed on one station of the confirm sheet.
 * Kept apart from the reading, so the reading can keep updating as they type.
 */
data class Edit(
    val name: String? = null,
    /** A line chosen by hand for a lift the table does not know. */
    val line: Line? = null,
    val sets: Int? = null,
    /** True once the user has chosen reps or a timed hold themselves; [reps] and [seconds] then apply. */
    val workSet: Boolean = false,
    val reps: Int? = null,
    val seconds: Int? = null,
    /** True once the user has set the weight themselves; [kg] then applies, including null for none. */
    val kgSet: Boolean = false,
    val kg: Double? = null,
    /** The user accepted the weight as shown, including "no weight". */
    val kgChecked: Boolean = false,
    val removed: Boolean = false,
)

/** A station as read, with the user's changes laid over it. */
fun applyEdit(read: Station, e: Edit?): Station {
    if (e == null) return read
    var name = read.name
    var line = read.line
    var guess = read.guess

    if (!e.name.isNullOrBlank()) {
        val (info, known) = findLift(e.name)
        name = info.name
        guess = guess - Guess.LIFT
        if (known) line = info.line else guess = guess + Guess.LIFT
    }
    if (e.line != null) {
        line = e.line
        guess = guess - Guess.LIFT
    }

    val kg = if (e.kgSet) e.kg else read.kg
    if (e.kgSet || e.kgChecked) guess = guess - Guess.KG

    val seconds = if (e.workSet) e.seconds else read.seconds
    val reps = if (e.workSet) e.reps else read.reps

    return read.copy(
        name = name,
        line = line,
        sets = e.sets ?: read.sets,
        // A station counts reps or holds for seconds, never both.
        reps = if (seconds != null) null else (reps ?: 1),
        seconds = seconds,
        kg = kg,
        guess = guess,
    )
}

enum class Question { KG_GUESS, KG_MISSING, LIFT }

/** Why a station still needs a glance, or null when it does not. */
fun openQuestion(shown: Station, e: Edit?): Question? {
    if (Guess.KG in shown.guess) return Question.KG_GUESS
    if (shown.kg == null && e?.kgChecked != true && e?.kgSet != true && !isBodyweight(shown.name)) return Question.KG_MISSING
    if (Guess.LIFT in shown.guess) return Question.LIFT
    return null
}

/** True when the user changed what was read, as opposed to only confirming it. */
fun changedByHand(e: Edit?): Boolean =
    e != null && (e.name != null || e.line != null || e.sets != null || e.workSet || e.kgSet)

/** A blank station for a lift added by hand. */
fun blankStation() = Station(source = "", name = "", line = Line.CORE, sets = 3, reps = 10, seconds = null, kg = null)

/** What the user changed on a class block of the confirm sheet. */
data class ClassEdit(
    val name: String? = null,
    val minutes: Int? = null,
    val line: Line? = null,
    val removed: Boolean = false,
)

/** A class as read, with the user's changes laid over it. A known class name brings its own line. */
fun applyClassEdit(read: ClassBlock, e: ClassEdit?): ClassBlock {
    if (e == null) return read
    var name = read.name
    var line = read.line
    if (!e.name.isNullOrBlank()) {
        val (info, known) = findClass(e.name)
        name = info.name
        if (known) line = info.line
    }
    return read.copy(name = name, line = e.line ?: line, minutes = e.minutes ?: read.minutes)
}

fun classChangedByHand(e: ClassEdit?): Boolean = e != null && (e.name != null || e.minutes != null || e.line != null)

/** A blank class for one added by hand. */
fun blankClass() = ClassBlock(source = "", name = "", minutes = 45, line = Line.CORE)

data class Limits(val min: Double, val max: Double, val step: Double) {
    fun clamp(n: Double): Double = n.coerceIn(min, max)
}

/** The range and step of each number on the confirm sheet. */
object Bounds {
    val sets = Limits(1.0, 20.0, 1.0)
    val reps = Limits(1.0, 200.0, 1.0)
    val seconds = Limits(5.0, 3600.0, 5.0)
    val kg = Limits(0.0, 500.0, 2.5)
    val minutes = Limits(5.0, 600.0, 5.0)
}
