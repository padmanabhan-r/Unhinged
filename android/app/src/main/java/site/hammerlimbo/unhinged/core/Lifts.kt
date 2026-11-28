package site.hammerlimbo.unhinged.core

enum class Muscle(val label: String) {
    CHEST("Chest"), SHOULDERS("Shoulders"), TRICEPS("Triceps"),
    BACK("Back"), BICEPS("Biceps"),
    QUADS("Quads"), HAMSTRINGS("Hamstrings"), GLUTES("Glutes"), CALVES("Calves"),
    CORE("Core"),
}

data class LiftInfo(
    val name: String,
    /** Null for a lift the table does not know. */
    val group: Group?,
    /** The muscle a lift mainly trains. Null for a lift the table does not know. */
    val muscle: Muscle? = null,
    /** Usually done with no added weight, so a missing weight is not a question. */
    val bodyweight: Boolean = false,
)

private fun lift(aliases: String, name: String, group: Group, muscle: Muscle, bodyweight: Boolean = false) =
    aliases.split('|') to LiftInfo(name, group, muscle, bodyweight)

// Spoken and typed gym shorthand mapped to a canonical lift, the part of the body it works and its main muscle.
// Kept in step with web/src/lib/lifts.ts.
private val TABLE: List<Pair<List<String>, LiftInfo>> = listOf(
    lift("bench|bench press|bp|flat bench", "Bench press", Group.PUSH, Muscle.CHEST),
    lift("incline|incline bench|incline press", "Incline press", Group.PUSH, Muscle.CHEST),
    lift("ohp|overhead press|shoulder press|military press|press|oh press", "Overhead press", Group.PUSH, Muscle.SHOULDERS),
    lift("laterals|lateral|lateral raise|lateral raises|side raise|side raises", "Lateral raise", Group.PUSH, Muscle.SHOULDERS),
    lift("dips|dip", "Dips", Group.PUSH, Muscle.TRICEPS, bodyweight = true),
    lift("pushups|push ups|push-ups|pushup|press ups", "Push-ups", Group.PUSH, Muscle.CHEST, bodyweight = true),
    lift("triceps|tricep pushdown|pushdowns|pushdown|tricep extension", "Triceps pushdown", Group.PUSH, Muscle.TRICEPS),
    lift("flyes|flies|fly|chest fly|pec deck", "Chest fly", Group.PUSH, Muscle.CHEST),
    lift("pullups|pull ups|pull-ups|pullup|chins|chin ups|chin-ups", "Pull-ups", Group.PULL, Muscle.BACK, bodyweight = true),
    lift("rows|row|barbell row|bent over row|bb row", "Barbell row", Group.PULL, Muscle.BACK),
    lift("db row|dumbbell row|one arm row", "Dumbbell row", Group.PULL, Muscle.BACK),
    lift("lat pulldown|lat pull down|lat pull downs|pulldown|pull down|pulldowns|lats", "Lat pulldown", Group.PULL, Muscle.BACK),
    lift("curls|curl|bicep curl|biceps|db curl", "Biceps curl", Group.PULL, Muscle.BICEPS),
    lift("face pulls|face pull|facepulls", "Face pull", Group.PULL, Muscle.BACK),
    lift("deadlift|deadlifts|dl|deads", "Deadlift", Group.PULL, Muscle.BACK),
    lift("squat|squats|back squat|sq", "Squat", Group.LEGS, Muscle.QUADS),
    lift("front squat|front squats", "Front squat", Group.LEGS, Muscle.QUADS),
    lift("goblet squat|goblet squats", "Goblet squat", Group.LEGS, Muscle.QUADS),
    lift("rdl|rdls|romanian deadlift", "Romanian deadlift", Group.LEGS, Muscle.HAMSTRINGS),
    lift("leg press", "Leg press", Group.LEGS, Muscle.QUADS),
    lift("lunges|lunge|walking lunges", "Lunges", Group.LEGS, Muscle.QUADS),
    lift("leg curl|leg curls|hamstring curl", "Leg curl", Group.LEGS, Muscle.HAMSTRINGS),
    lift("leg extension|leg extensions|leg ext|leg exts", "Leg extension", Group.LEGS, Muscle.QUADS),
    lift("calf raise|calf raises|calves", "Calf raise", Group.LEGS, Muscle.CALVES),
    lift("hip thrust|hip thrusts", "Hip thrust", Group.LEGS, Muscle.GLUTES),
    lift("glute bridge|glute bridges", "Glute bridge", Group.LEGS, Muscle.GLUTES, bodyweight = true),
    lift("plank|planks", "Plank", Group.CORE, Muscle.CORE, bodyweight = true),
    lift("bird dog|bird dogs|birddog", "Bird dog", Group.CORE, Muscle.CORE, bodyweight = true),
    lift("crunches|crunch|situps|sit ups|sit-ups", "Crunches", Group.CORE, Muscle.CORE, bodyweight = true),
    lift("leg raises|leg raise|hanging leg raise", "Leg raise", Group.CORE, Muscle.CORE, bodyweight = true),
    lift("ab wheel|rollouts|rollout", "Ab wheel", Group.CORE, Muscle.CORE, bodyweight = true),
    lift("russian twist|russian twists|twists", "Russian twist", Group.CORE, Muscle.CORE, bodyweight = true),
)

private val INDEX: Map<String, LiftInfo> = buildMap { for ((aliases, info) in TABLE) for (a in aliases) put(a, info) }
private val BY_NAME: Map<String, LiftInfo> = TABLE.associate { it.second.name to it.second }

private val SPACES = Regex("\\s+")

internal fun normalise(raw: String): String = raw.trim().lowercase().replace(SPACES, " ")
internal fun titled(key: String): String = key.replaceFirstChar { it.uppercase() }

data class FoundLift(val info: LiftInfo, val known: Boolean)

/** Whether this is a lift's own name or alias exactly, with no near-miss guessing ("chips" is not chin-ups). */
fun isLiftName(raw: String): Boolean {
    val key = normalise(raw)
    return key in INDEX || key.removeSuffix("s") in INDEX
}

fun findLift(raw: String): FoundLift {
    val key = normalise(raw)
    (INDEX[key] ?: INDEX[key.removeSuffix("s")] ?: closest(key))?.let { return FoundLift(it, true) }
    return FoundLift(LiftInfo(titled(key), null), false)
}

/** Edits needed to turn one word into another. */
private fun distance(a: String, b: String): Int {
    val d = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        var prev = d[0]
        d[0] = i
        for (j in 1..b.length) {
            val cur = d[j]
            d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
    }
    return d[b.length]
}

/**
 * A typo of a known name: "bnech", "dedlift", "shoulder pres". One slip is allowed in a short name,
 * two in a longer one, and only when a single name is that close, so a typo is never read as the wrong lift.
 */
private fun closest(key: String): LiftInfo? {
    if (key.length < 4) return null
    val allowed = if (key.length >= 8) 2 else 1
    var best: LiftInfo? = null
    var bestD = allowed + 1
    var tie = false
    for ((alias, info) in INDEX) {
        if (kotlin.math.abs(alias.length - key.length) > allowed) continue
        val d = distance(key, alias)
        if (d < bestD) {
            bestD = d; best = info; tie = false
        } else if (d == bestD && best != null && info.name != best.name) tie = true
    }
    return if (bestD <= allowed && !tie) best else null
}

/** Every lift name the app knows, for the model to use when it fits. */
val LIFT_NAMES: List<String> = TABLE.map { it.second.name }.distinct()

/** True for a lift that is usually done with no added weight. */
fun isBodyweight(name: String): Boolean = BY_NAME[name]?.bodyweight == true

/** The muscles in each part of the body, in the order they are drawn. A lift's muscle is always in the lift's own group. */
val MUSCLES: Map<Group, List<Muscle>> = mapOf(
    Group.PUSH to listOf(Muscle.CHEST, Muscle.SHOULDERS, Muscle.TRICEPS),
    Group.PULL to listOf(Muscle.BACK, Muscle.BICEPS),
    Group.LEGS to listOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.CALVES),
    Group.CORE to listOf(Muscle.CORE),
)

/** The muscle a lift mainly trains, by its canonical name, or null for a lift the table does not know. */
fun muscleOf(name: String): Muscle? = BY_NAME[name]?.muscle
