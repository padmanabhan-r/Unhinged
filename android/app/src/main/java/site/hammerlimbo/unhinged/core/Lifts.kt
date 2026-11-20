package site.hammerlimbo.unhinged.core

enum class Muscle(val label: String) {
    CHEST("Chest"), SHOULDERS("Shoulders"), TRICEPS("Triceps"),
    BACK("Back"), BICEPS("Biceps"),
    QUADS("Quads"), HAMSTRINGS("Hamstrings"), GLUTES("Glutes"), CALVES("Calves"),
    CORE("Core"),
}

data class LiftInfo(
    val name: String,
    val line: Line,
    /** The muscle a lift mainly trains. Null for a lift the table does not know. */
    val muscle: Muscle? = null,
    /** Usually done with no added weight, so a missing weight is not a question. */
    val bodyweight: Boolean = false,
)

private fun lift(aliases: String, name: String, line: Line, muscle: Muscle, bodyweight: Boolean = false) =
    aliases.split('|') to LiftInfo(name, line, muscle, bodyweight)

// Spoken and typed gym shorthand mapped to a canonical lift, the line it rides on and the muscle it trains.
// Kept in step with web/src/lib/lifts.ts.
private val TABLE: List<Pair<List<String>, LiftInfo>> = listOf(
    lift("bench|bench press|bp|flat bench", "Bench press", Line.PUSH, Muscle.CHEST),
    lift("incline|incline bench|incline press", "Incline press", Line.PUSH, Muscle.CHEST),
    lift("ohp|overhead press|shoulder press|military press|press", "Overhead press", Line.PUSH, Muscle.SHOULDERS),
    lift("laterals|lateral|lateral raise|lateral raises|side raise|side raises", "Lateral raise", Line.PUSH, Muscle.SHOULDERS),
    lift("dips|dip", "Dips", Line.PUSH, Muscle.TRICEPS, bodyweight = true),
    lift("pushups|push ups|push-ups|pushup|press ups", "Push-ups", Line.PUSH, Muscle.CHEST, bodyweight = true),
    lift("triceps|tricep pushdown|pushdowns|pushdown|tricep extension", "Triceps pushdown", Line.PUSH, Muscle.TRICEPS),
    lift("flyes|flies|fly|chest fly|pec deck", "Chest fly", Line.PUSH, Muscle.CHEST),
    lift("pullups|pull ups|pull-ups|pullup|chins|chin ups|chin-ups", "Pull-ups", Line.PULL, Muscle.BACK, bodyweight = true),
    lift("rows|row|barbell row|bent over row|bb row", "Barbell row", Line.PULL, Muscle.BACK),
    lift("db row|dumbbell row|one arm row", "Dumbbell row", Line.PULL, Muscle.BACK),
    lift("lat pulldown|pulldown|pulldowns|lats", "Lat pulldown", Line.PULL, Muscle.BACK),
    lift("curls|curl|bicep curl|biceps|db curl", "Biceps curl", Line.PULL, Muscle.BICEPS),
    lift("face pulls|face pull|facepulls", "Face pull", Line.PULL, Muscle.BACK),
    lift("deadlift|deadlifts|dl|deads", "Deadlift", Line.PULL, Muscle.BACK),
    lift("squat|squats|back squat|sq", "Squat", Line.LEGS, Muscle.QUADS),
    lift("front squat|front squats", "Front squat", Line.LEGS, Muscle.QUADS),
    lift("rdl|rdls|romanian deadlift", "Romanian deadlift", Line.LEGS, Muscle.HAMSTRINGS),
    lift("leg press", "Leg press", Line.LEGS, Muscle.QUADS),
    lift("lunges|lunge|walking lunges", "Lunges", Line.LEGS, Muscle.QUADS),
    lift("leg curl|leg curls|hamstring curl", "Leg curl", Line.LEGS, Muscle.HAMSTRINGS),
    lift("leg extension|leg extensions", "Leg extension", Line.LEGS, Muscle.QUADS),
    lift("calf raise|calf raises|calves", "Calf raise", Line.LEGS, Muscle.CALVES),
    lift("hip thrust|hip thrusts", "Hip thrust", Line.LEGS, Muscle.GLUTES),
    lift("plank|planks", "Plank", Line.CORE, Muscle.CORE, bodyweight = true),
    lift("crunches|crunch|situps|sit ups|sit-ups", "Crunches", Line.CORE, Muscle.CORE, bodyweight = true),
    lift("leg raises|leg raise|hanging leg raise", "Leg raise", Line.CORE, Muscle.CORE, bodyweight = true),
    lift("ab wheel|rollouts|rollout", "Ab wheel", Line.CORE, Muscle.CORE, bodyweight = true),
    lift("russian twist|russian twists|twists", "Russian twist", Line.CORE, Muscle.CORE, bodyweight = true),
)

private val INDEX: Map<String, LiftInfo> = buildMap { for ((aliases, info) in TABLE) for (a in aliases) put(a, info) }
private val BY_NAME: Map<String, LiftInfo> = TABLE.associate { it.second.name to it.second }

private val SPACES = Regex("\\s+")

internal fun normalise(raw: String): String = raw.trim().lowercase().replace(SPACES, " ")
internal fun titled(key: String): String = key.replaceFirstChar { it.uppercase() }

data class FoundLift(val info: LiftInfo, val known: Boolean)

fun findLift(raw: String): FoundLift {
    val key = normalise(raw)
    INDEX[key]?.let { return FoundLift(it, true) }
    return FoundLift(LiftInfo(titled(key), Line.CORE), false)
}

/** True for a lift that is usually done with no added weight. */
fun isBodyweight(name: String): Boolean = BY_NAME[name]?.bodyweight == true

/** The muscles on each line, in the order they are drawn. A lift's muscle is always on the lift's own line. */
val MUSCLES: Map<Line, List<Muscle>> = mapOf(
    Line.PUSH to listOf(Muscle.CHEST, Muscle.SHOULDERS, Muscle.TRICEPS),
    Line.PULL to listOf(Muscle.BACK, Muscle.BICEPS),
    Line.LEGS to listOf(Muscle.QUADS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.CALVES),
    Line.CORE to listOf(Muscle.CORE),
)

/** The muscle a lift mainly trains, by its canonical name, or null for a lift the table does not know. */
fun muscleOf(name: String): Muscle? = BY_NAME[name]?.muscle
