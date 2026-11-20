package site.hammerlimbo.unhinged.core

data class ClassInfo(
    val name: String,
    /** The line a class mostly works, so it has a place on the week's network. */
    val line: Line,
)

private fun cls(aliases: String, name: String, line: Line) = aliases.split('|') to ClassInfo(name, line)

// Classes and other timed sessions with no sets. Kept in step with web/src/lib/classes.ts.
private val TABLE: List<Pair<List<String>, ClassInfo>> = listOf(
    cls("pilates|reformer|reformer pilates", "Pilates", Line.CORE),
    cls("yoga|vinyasa|hot yoga", "Yoga", Line.CORE),
    cls("kettlebell|kettlebells|kb|kbs", "Kettlebells", Line.LEGS),
    cls("spin|spinning", "Spin", Line.LEGS),
    cls("hiit|circuit|circuits|bootcamp|boot camp", "HIIT", Line.LEGS),
    cls("run|ran|running|jog|jogged|jogging|treadmill", "Run", Line.LEGS),
    cls("walk|walked|walking|hike|hiked", "Walk", Line.LEGS),
    cls("cycle|cycled|cycling|bike|biked|ride", "Cycling", Line.LEGS),
    cls("swim|swam|swimming", "Swim", Line.PULL),
    cls("rowing|rowed|erg|rower", "Rowing", Line.PULL),
    cls("climbing|climbed|bouldering", "Climbing", Line.PULL),
    cls("boxing|boxed|kickboxing|pads", "Boxing", Line.PUSH),
    cls("barre", "Barre", Line.LEGS),
    cls("dance|danced|dancing|zumba", "Dance", Line.LEGS),
    cls("stretching|stretch|stretched|mobility", "Stretching", Line.CORE),
)

private val INDEX: Map<String, ClassInfo> = buildMap { for ((aliases, info) in TABLE) for (a in aliases) put(a, info) }

data class FoundClass(val info: ClassInfo, val known: Boolean)

fun findClass(raw: String): FoundClass {
    val key = normalise(raw)
    INDEX[key]?.let { return FoundClass(it, true) }
    return FoundClass(ClassInfo(titled(key), Line.CORE), false)
}
