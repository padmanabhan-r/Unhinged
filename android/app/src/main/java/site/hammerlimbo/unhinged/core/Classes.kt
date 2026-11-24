package site.hammerlimbo.unhinged.core

data class ActivityInfo(
    val name: String,
    /** Which of the four lines it rides on. */
    val line: Line,
)

private fun act(aliases: String, name: String, line: Line) = aliases.split('|') to ActivityInfo(name, line)

// Anything logged as a stretch of time with no sets: a run, a game, a class. What people call it,
// and which of the four lines it rides on. A name not listed here asks the user once and is remembered.
// Kept in step with web/src/lib/classes.ts.
private val TABLE: List<Pair<List<String>, ActivityInfo>> = listOf(
    // Cardio
    act("run|ran|running|jog|jogged|jogging|treadmill", "Run", Line.CARDIO),
    act("walk|walked|walking|hike|hiked|hiking|trek|trekking", "Walk", Line.CARDIO),
    act("cycle|cycled|cycling|bike|biked|ride", "Cycling", Line.CARDIO),
    act("spin|spinning", "Spin", Line.CARDIO),
    act("swim|swam|swimming", "Swim", Line.CARDIO),
    act("rowing|rowed|erg|rower", "Rowing", Line.CARDIO),
    act("hiit|circuit|circuits|bootcamp|boot camp", "HIIT", Line.CARDIO),
    act("skipping|jump rope|skipped", "Skipping", Line.CARDIO),
    act("stairs|stair climber|stepper|elliptical|cross trainer", "Stairs", Line.CARDIO),
    act("dance|danced|dancing|zumba|aerobics", "Dance", Line.CARDIO),
    // Sport
    act("badminton|played badminton|shuttle", "Badminton", Line.SPORT),
    act("tennis|played tennis", "Tennis", Line.SPORT),
    act("table tennis|ping pong|tt", "Table tennis", Line.SPORT),
    act("squash|played squash", "Squash", Line.SPORT),
    act("padel|pickleball", "Padel", Line.SPORT),
    act("football|played football|soccer|futsal|five a side", "Football", Line.SPORT),
    act("cricket|played cricket|nets", "Cricket", Line.SPORT),
    act("basketball|played basketball|hoops", "Basketball", Line.SPORT),
    act("volleyball|played volleyball", "Volleyball", Line.SPORT),
    act("hockey|played hockey", "Hockey", Line.SPORT),
    act("golf|played golf", "Golf", Line.SPORT),
    act("boxing|boxed|kickboxing|pads|sparring", "Boxing", Line.SPORT),
    act("martial arts|bjj|jiu jitsu|judo|karate|taekwondo|muay thai|mma", "Martial arts", Line.SPORT),
    act("climbing|climbed|bouldering", "Climbing", Line.SPORT),
    // Mobility
    act("yoga|vinyasa|hot yoga", "Yoga", Line.MOBILITY),
    act("pilates|reformer|reformer pilates", "Pilates", Line.MOBILITY),
    act("stretching|stretch|stretched|mobility|foam rolling|foam rolled", "Stretching", Line.MOBILITY),
    act("barre", "Barre", Line.MOBILITY),
    act("tai chi", "Tai chi", Line.MOBILITY),
    // Strength, when it is logged as time and not as sets
    act("kettlebell|kettlebells|kb|kbs", "Kettlebells", Line.STRENGTH),
    act("weights|gym|lifting|lifted|strength|strength training", "Weights", Line.STRENGTH),
    act("calisthenics|bodyweight", "Calisthenics", Line.STRENGTH),
)

private val INDEX: Map<String, ActivityInfo> = buildMap { for ((aliases, info) in TABLE) for (a in aliases) put(a, info) }

/** Lines the user has chosen for activities the table does not know, by lower-case name. */
typealias Learned = Map<String, Line>

data class FoundClass(val info: ActivityInfo, val known: Boolean)

/**
 * Looks up an activity by what the user called it. A name the table does not know is kept as typed;
 * it rides on the line the user chose for it last time, or on Cardio and flagged as unsure.
 */
/** Words that describe how or where, not what: dropped when the whole phrase is not known. The same list as the web. */
private val FILLER = Regex("""\b(an?|the|some|of|on|in|at|then|after|before|easy|light|gentle|steady|slow|quick|fast|hard|long|short|flow|session|class)\b""")

fun findClass(raw: String, learned: Learned = emptyMap()): FoundClass {
    val key = normalise(raw)
    // Words around an activity ("an easy jog", "on the bike", "vinyasa flow") are dropped before giving up on it.
    val core = key.replace(FILLER, " ").replace(Regex("\\s+"), " ").trim()
    (INDEX[key] ?: INDEX[key.removePrefix("played ")] ?: INDEX[core])?.let { return FoundClass(it, true) }
    val name = titled(key)
    learned[key]?.let { return FoundClass(ActivityInfo(name, it), true) }
    return FoundClass(ActivityInfo(name, Line.CARDIO), false)
}
