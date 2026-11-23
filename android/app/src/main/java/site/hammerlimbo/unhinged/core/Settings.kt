package site.hammerlimbo.unhinged.core

// What can be changed from the Firebase console without a new build: the cloud model, the instructions given
// to the model, where each feature runs first, and each phone's daily share of cloud calls. The values arrive
// through Firebase Remote Config (ai/RemoteSettings.kt) and are checked here; anything that does not fit is
// ignored and the built-in value is used instead. Body notes are not in here on purpose: they are read on the
// phone only, and no setting can change that. Kept in step with web/src/lib/settings.ts.

/** Where a feature runs first. The same words Firebase AI Logic uses for its inference modes. */
enum class Mode(val key: String) {
    PREFER_ON_DEVICE("prefer_on_device"),
    ONLY_ON_DEVICE("only_on_device"),
    PREFER_IN_CLOUD("prefer_in_cloud"),
    ONLY_IN_CLOUD("only_in_cloud"),
}

data class Settings(
    /** The cloud model used when the phone cannot answer. */
    val cloudModel: String,
    /** Where shorthand is read first. */
    val readingMode: Mode,
    /** Where tomorrow's session is written first. */
    val planMode: Mode,
    /** The instruction sent before the lift names and the line to read. */
    val readingInstructions: String,
    /** The instruction sent before the counts for tomorrow's session. */
    val planInstructions: String,
    /** The instruction sent with a voice recording to be written down. */
    val voiceInstructions: String,
    /** The instruction sent with a photo or a PDF of a training plan. */
    val importInstructions: String,
    /** Cloud calls one phone may make in a day. */
    val cloudCallsPerDay: Int,
)

/** The built-in values, used until Remote Config answers and whenever one of its values does not fit. */
val DEFAULT_SETTINGS = Settings(
    cloudModel = "gemini-3.5-flash-lite",
    readingMode = Mode.PREFER_ON_DEVICE,
    planMode = Mode.PREFER_IN_CLOUD,
    readingInstructions = listOf(
        "Read this gym log entry into JSON. Use only what is written; never invent a number.",
        "A lift: kind \"lift\", its usual name, sets, reps (or seconds for a timed hold), weight and unit (\"kg\", \"lb\", or \"none\" for bodyweight; null when no weight is given).",
        "When sets differ, write one item per distinct set, each with sets 1, in order. \"60x8\" means 60 kg for 8 reps.",
        "A run, a game or a class: kind \"activity\", its name and minutes.",
        "Numbers may be words (\"four sets of eight at sixty\"). \"20s\" means 20 kg dumbbells.",
    ).joinToString("\n"),
    planInstructions = listOf(
        "You suggest tomorrow's session for someone with no fixed programme who lifts, runs, plays sport and takes classes as the week allows.",
        "Choose from what they already do. Favour what has rested longest; do not repeat what they did yesterday. Keep it to 3 to 6 lifts, or one activity, or both if short.",
        "For each lift give sets and reps (or seconds for a hold), not weights. \"why\" is one plain sentence about the reason, under 25 words, with no medical or injury advice.",
    ).joinToString("\n"),
    voiceInstructions = "Write down what this person says about their workout, word for word, as one line of plain text. Keep their numbers and the names of exercises as said. Add nothing, explain nothing, and use no quotation marks. If no speech can be heard, answer with the single word: inaudible.",
    importInstructions = "This is a photo or a PDF of a training plan. Copy it into JSON. title: the plan's name, or a short description of it. days: each training day in order, with its name as written and its lifts. For each lift give its usual name, sets and reps (or seconds for a timed hold, with reps null). Leave out rest days, warm-ups, notes, weights and anything that is not a lift. Use only what is on the page; if it is not a training plan, answer with no days.",
    cloudCallsPerDay = 40,
)

/** The Remote Config key for each setting. The same keys are used on the web. */
object SettingKeys {
    const val CLOUD_MODEL = "cloud_model"
    const val READING_MODE = "reading_mode"
    const val PLAN_MODE = "plan_mode"
    const val READING_INSTRUCTIONS = "reading_instructions"
    const val PLAN_INSTRUCTIONS = "plan_instructions"
    const val VOICE_INSTRUCTIONS = "voice_instructions"
    const val IMPORT_INSTRUCTIONS = "import_instructions"
    const val CLOUD_CALLS_PER_DAY = "cloud_calls_per_day"
    val all = listOf(CLOUD_MODEL, READING_MODE, PLAN_MODE, READING_INSTRUCTIONS, PLAN_INSTRUCTIONS, VOICE_INSTRUCTIONS, IMPORT_INSTRUCTIONS, CLOUD_CALLS_PER_DAY)
}

/** The settings as Remote Config holds them: every value a string. */
fun Settings.toRaw(): Map<String, String> = mapOf(
    SettingKeys.CLOUD_MODEL to cloudModel,
    SettingKeys.READING_MODE to readingMode.key,
    SettingKeys.PLAN_MODE to planMode.key,
    SettingKeys.READING_INSTRUCTIONS to readingInstructions,
    SettingKeys.PLAN_INSTRUCTIONS to planInstructions,
    SettingKeys.VOICE_INSTRUCTIONS to voiceInstructions,
    SettingKeys.IMPORT_INSTRUCTIONS to importInstructions,
    SettingKeys.CLOUD_CALLS_PER_DAY to cloudCallsPerDay.toString(),
)

private val MODEL_NAME = Regex("^gemini-[a-z0-9.-]{2,48}$")

private fun mode(v: String?, fallback: Mode): Mode = Mode.entries.firstOrNull { it.key == v?.trim() } ?: fallback

private fun words(v: String?, fallback: String): String = v?.trim().orEmpty().let { if (it.length in 20..2000) it else fallback }

/** Checks each value from Remote Config; one that does not fit falls back to the built-in value. */
fun settingsFrom(raw: Map<String, String?>): Settings {
    val model = raw[SettingKeys.CLOUD_MODEL]?.trim().orEmpty()
    val calls = raw[SettingKeys.CLOUD_CALLS_PER_DAY]?.trim()?.toIntOrNull()
    return Settings(
        cloudModel = if (MODEL_NAME.matches(model)) model else DEFAULT_SETTINGS.cloudModel,
        readingMode = mode(raw[SettingKeys.READING_MODE], DEFAULT_SETTINGS.readingMode),
        planMode = mode(raw[SettingKeys.PLAN_MODE], DEFAULT_SETTINGS.planMode),
        readingInstructions = words(raw[SettingKeys.READING_INSTRUCTIONS], DEFAULT_SETTINGS.readingInstructions),
        planInstructions = words(raw[SettingKeys.PLAN_INSTRUCTIONS], DEFAULT_SETTINGS.planInstructions),
        voiceInstructions = words(raw[SettingKeys.VOICE_INSTRUCTIONS], DEFAULT_SETTINGS.voiceInstructions),
        importInstructions = words(raw[SettingKeys.IMPORT_INSTRUCTIONS], DEFAULT_SETTINGS.importInstructions),
        cloudCallsPerDay = calls?.takeIf { it in 0..500 } ?: DEFAULT_SETTINGS.cloudCallsPerDay,
    )
}

/** A short tag that changes when the reading instructions or the model change, so old cached readings are not reused. */
fun readingTag(s: Settings): String = "${s.cloudModel}\n${s.readingInstructions}\n$READING_RULES".hashCode().toUInt().toString(36)

/** The settings in use right now, and where they came from. */
object AppSettings {
    @Volatile var current: Settings = DEFAULT_SETTINGS
        private set

    /** Whether the values in use came from Remote Config, and when they were last fetched (epoch ms). */
    @Volatile var remote: Boolean = false
        private set
    @Volatile var fetchedAt: Long? = null
        private set

    private val listeners = mutableSetOf<() -> Unit>()

    /** Puts values from Remote Config into use, after checking them. */
    fun apply(raw: Map<String, String?>, remote: Boolean, fetchedAt: Long?) {
        current = settingsFrom(raw)
        this.remote = remote
        this.fetchedAt = fetchedAt
        synchronized(listeners) { listeners.toList() }.forEach { it() }
    }

    /** Back to the built-in values. For tests. */
    fun reset() = apply(emptyMap(), false, null)

    fun listen(f: () -> Unit): () -> Unit {
        synchronized(listeners) { listeners.add(f) }
        return { synchronized(listeners) { listeners.remove(f) } }
    }
}
