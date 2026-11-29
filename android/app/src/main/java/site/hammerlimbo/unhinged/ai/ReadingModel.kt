package site.hammerlimbo.unhinged.ai

import android.os.SystemClock
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.DownloadStatus
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.InferenceSource
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.OnDeviceModelOption
import com.google.firebase.ai.OnDeviceModelStatus
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.sync.withLock
import site.hammerlimbo.unhinged.core.AppSettings
import site.hammerlimbo.unhinged.core.DEFAULT_SETTINGS
import site.hammerlimbo.unhinged.core.Mode
import site.hammerlimbo.unhinged.core.readingTag

// Every model call in the app goes through Firebase AI Logic. Nothing calls a model API directly.

/** The cloud model used when the device cannot answer, unless Remote Config names another. Free tier, small and fast. */
val CLOUD_MODEL = DEFAULT_SETTINGS.cloudModel

@OptIn(PublicPreviewAPI::class)
private fun Mode.inference(): InferenceMode = when (this) {
    Mode.PREFER_ON_DEVICE -> InferenceMode.PREFER_ON_DEVICE
    Mode.ONLY_ON_DEVICE -> InferenceMode.ONLY_ON_DEVICE
    Mode.PREFER_IN_CLOUD -> InferenceMode.PREFER_IN_CLOUD
    Mode.ONLY_IN_CLOUD -> InferenceMode.ONLY_IN_CLOUD
}

/** Which path answered. Shown on every result. */
enum class Served { ON_DEVICE, CLOUD }

/** What the phone's on-device model can do, as Android's AI service reports it. */
enum class DeviceStatus { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE, NO_FIREBASE }

data class Answer(val text: String, val served: Served, val ms: Long)

/** What was said, written down in the cloud, or an empty string when nothing could be made out. */
data class Heard(val text: String, val ms: Long)

/** What the model read from a line, what it judged the line was for, which path answered, and how long it took. */
data class ModelReading(
    val read: List<site.hammerlimbo.unhinged.core.Read>?,
    val served: Served,
    val ms: Long,
    val intent: site.hammerlimbo.unhinged.core.Intent? = null,
)

/**
 * The shape every reading must take, enforced by the cloud model. The on-device model is given the same shape in
 * the prompt, and every answer is checked in code either way. Kept in step with READING_SCHEMA in the web app.
 */
private val READING_SCHEMA: com.google.firebase.ai.type.Schema = com.google.firebase.ai.type.Schema.let { S ->
    S.obj(
        mapOf(
            "intent" to S.enumeration(listOf("log", "note", "question", "unclear")),
            "items" to S.array(
                S.obj(
                    mapOf(
                        "kind" to S.enumeration(listOf("lift", "activity", "other")),
                        "name" to S.string(),
                        "sets" to S.integer(nullable = true),
                        "reps" to S.integer(nullable = true),
                        "seconds" to S.integer(nullable = true),
                        "weight" to S.double(nullable = true),
                        "unit" to S.enumeration(listOf("kg", "lb", "none"), nullable = true),
                        "minutes" to S.integer(nullable = true),
                        "line" to S.enumeration(listOf("strength", "cardio", "sport", "mobility"), nullable = true),
                        // For something that is not training: how many, when said or countable.
                        "count" to S.integer(nullable = true),
                    ),
                ),
            ),
        ),
    )
}

/**
 * The shape a plan read from a photo or a PDF must take, enforced by the cloud model, so sets come back as whole
 * numbers. Kept in step with IMPORT_SCHEMA in web/src/lib/planImport.ts.
 */
internal val IMPORT_SCHEMA: com.google.firebase.ai.type.Schema = com.google.firebase.ai.type.Schema.let { S ->
    // Reps and seconds may come as text: a range ("8-10") is kept and read as its top number in code; held to
    // whole numbers only, the model sometimes left a range empty and the lift was lost. A whole number, text, or null.
    fun numberOrText() = S.anyOf(listOf(S.integer(nullable = true), S.string(nullable = true)))
    S.obj(
        mapOf(
            "title" to S.string(),
            "days" to S.array(
                S.obj(
                    mapOf(
                        "name" to S.string(),
                        "lifts" to S.array(
                            S.obj(
                                mapOf(
                                    "name" to S.string(),
                                    "sets" to S.integer(),
                                    "reps" to numberOrText(),
                                    "seconds" to numberOrText(),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )
}

/**
 * The shape every answer of the coach must take, enforced by the cloud model: its words, and the whole revised plan
 * or null. Kept in step with COACH_SCHEMA in web/src/lib/coach.ts. Every property is required, as there.
 */
private val COACH_SCHEMA: com.google.firebase.ai.type.Schema = com.google.firebase.ai.type.Schema.let { S ->
    S.obj(
        mapOf(
            "reply" to S.string(),
            "plan" to S.obj(
                mapOf(
                    "title" to S.string(),
                    "days" to S.array(
                        S.obj(
                            mapOf(
                                "name" to S.string(),
                                "lifts" to S.array(
                                    S.obj(
                                        mapOf(
                                            "name" to S.string(),
                                            "sets" to S.integer(),
                                            "reps" to S.integer(nullable = true),
                                            "seconds" to S.integer(nullable = true),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
                nullable = true,
            ),
        ),
    )
}

/** What the coach answered, as JSON (null when it was not JSON), and how long it took. */
data class CoachAnswer(val json: kotlinx.serialization.json.JsonElement?, val ms: Long)

/**
 * One model for short reading jobs: on the phone when it can, in the cloud when it cannot.
 * The on-device model never downloads by itself on Android; [prepare] starts it.
 */
class ReadingModel(
    private val context: android.content.Context,
    /** Ask for the newest on-device model (PREVIEW) instead of the stable one most supported phones have. */
    private val preview: Boolean = false,
    /** Where the daily cloud share and the reading cache are kept; memory only if none is given. */
    store: site.hammerlimbo.unhinged.core.TextStore = site.hammerlimbo.unhinged.core.MemoryTextStore(),
) {
    private val budget = site.hammerlimbo.unhinged.core.CloudBudget(store)

    // The on-device model answers one question at a time; a burst is refused as busy. So every call that may
    // run on the phone waits its turn.
    private val turn = kotlinx.coroutines.sync.Mutex()

    // Performance Monitoring traces around each model call, labelled with where it was served. Only the path,
    // the feature and the time are recorded, never the workout. A failure here never breaks the reading.
    private fun startTrace(name: String): com.google.firebase.perf.metrics.Trace? =
        if (FirebaseApp.getApps(context).isEmpty()) null
        else runCatching { com.google.firebase.perf.FirebasePerformance.getInstance().newTrace(name).also { it.start() } }.getOrNull()

    private fun stopTrace(trace: com.google.firebase.perf.metrics.Trace?, served: String) {
        runCatching { trace?.putAttribute("served", served); trace?.stop() }
    }

    private inline fun traced(name: String, served: String, block: () -> Unit) {
        val t = startTrace(name)
        block()
        stopTrace(t, served)
    }

    // A model keeps its configuration for life, so there is one per configuration: when Remote Config changes
    // the cloud model or where a feature runs first, the next call builds a new one.
    private val models = java.util.concurrent.ConcurrentHashMap<String, GenerativeModel>()

    private fun modelFor(key: String, build: (cloudModel: String) -> GenerativeModel): GenerativeModel? {
        if (FirebaseApp.getApps(context).isEmpty()) return null
        val cloudModel = AppSettings.current.cloudModel
        return models.getOrPut("$key|$cloudModel") { build(cloudModel) }
    }

    /** The model that reads workouts, asked to answer in JSON: on the phone first unless Remote Config says otherwise. */
    @OptIn(PublicPreviewAPI::class)
    private fun reader(mode: Mode): GenerativeModel? = modelFor("read|${mode.key}") { cloudModel ->
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = cloudModel,
            generationConfig = generationConfig {
                // Room for a long session: each item is about 60 tokens, and a line of nine items was cut off at 600 (25 Nov).
                maxOutputTokens = 1000
                responseMimeType = "application/json"
                responseSchema = READING_SCHEMA
            },
            onDeviceConfig = OnDeviceConfig(
                mode = mode.inference(),
                maxOutputTokens = 256,
                modelOption = if (preview) OnDeviceModelOption.PREVIEW else OnDeviceModelOption.STABLE,
            ),
        )
    }

    /**
     * Reads a whole line as typed or said. Body notes are removed before anything is sent, because the answer may
     * come from the cloud. Null readings when the model's answer does not fit; the intent says what the line was for.
     */
    @OptIn(PublicPreviewAPI::class)
    suspend fun read(
        workout: String,
        source: String,
        learned: site.hammerlimbo.unhinged.core.Learned = emptyMap(),
        /** Last time's weight for a lift, offered as a guess where none was said. */
        lastWeight: site.hammerlimbo.unhinged.core.LastWeight = { null },
        /**
         * The reader check: asked on this path only, whatever was read before, outside the day's cloud share, and
         * never handed to the other path. Null for the app's own reading.
         */
        only: Mode? = null,
    ): ModelReading {
        if (!available) error("Firebase is not configured in this build")
        val now = AppSettings.current
        val input = site.hammerlimbo.unhinged.core.modelInput(workout)
        // A line already read is not sent again. The tag changes with the instructions and the model, so a
        // reading made under old instructions is not reused.
        val cacheAs = "${readingTag(now)} $input"
        if (only == null) budget.cached(cacheAs)?.let { c ->
            traced("model_read", "cache") {}
            return ModelReading(site.hammerlimbo.unhinged.core.readModelAnswer(c.json, source, learned, lastWeight), if (c.onDevice) Served.ON_DEVICE else Served.CLOUD, 0, site.hammerlimbo.unhinged.core.intentOf(c.json))
        }
        // A cloud call needs a share of today's allowance. With the share spent, a phone that has the model
        // reads on the phone only; one that does not cannot read this line today.
        var mode = only ?: now.readingMode
        if (only == null && budget.callsLeft(perDay = now.cloudCallsPerDay) == 0) {
            if (status() != DeviceStatus.AVAILABLE) {
                val e = site.hammerlimbo.unhinged.core.DailyShareUsed()
                site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
                throw e
            }
            mode = Mode.ONLY_ON_DEVICE
        }
        val prompt = site.hammerlimbo.unhinged.core.readingPrompt(input, now.readingInstructions)
        val t0 = SystemClock.elapsedRealtime()
        suspend fun ask(m: GenerativeModel): Pair<Served, kotlinx.serialization.json.JsonElement?> {
            var trace: com.google.firebase.perf.metrics.Trace? = null
            val r = try {
                turn.withLock {
                    trace = startTrace("model_read")
                    // A reading that has not come back in 20 seconds is given up on, so a station never waits for ever.
                    kotlinx.coroutines.withTimeoutOrNull(20_000) { m.generateContent(prompt) }
                        ?: throw java.io.IOException("network: the model took too long")
                }
            } catch (e: Exception) {
                site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
                throw e
            }
            val served = if (r.inferenceSource == InferenceSource.ON_DEVICE) Served.ON_DEVICE else Served.CLOUD
            stopTrace(trace, if (served == Served.ON_DEVICE) "on-device" else "cloud")
            if (served == Served.CLOUD) {
                site.hammerlimbo.unhinged.ui.CloudHealth.note(null)
                if (only == null) budget.spend()
            }
            return served to site.hammerlimbo.unhinged.core.parseModelText(r.text.orEmpty())
        }
        var (served, json) = ask(reader(mode) ?: error("Firebase is not configured in this build"))
        // A long line can run past what the phone's model may write; its answer is then cut off and does not parse.
        // The cloud reads it instead, once, when it may be asked today.
        if (only == null && site.hammerlimbo.unhinged.core.askCloudAfter(served == Served.ON_DEVICE, json, mode, budget.callsLeft(perDay = now.cloudCallsPerDay))) {
            val cloud = reader(Mode.ONLY_IN_CLOUD)
            if (cloud != null) {
                val again = ask(cloud)
                served = again.first
                json = again.second
            }
        }
        var read = site.hammerlimbo.unhinged.core.readModelAnswer(json, source, learned, lastWeight)
        // A model now and then answers a line that has things in it ("had 4 beers and a pizza") with nothing at all,
        // called a note or a log. Such an empty answer is asked once more, and never kept, so the same words are not
        // read as empty again. A question, or words with no workout in them, are answered once and kept. As on the web.
        fun settled(j: kotlinx.serialization.json.JsonElement?) = site.hammerlimbo.unhinged.core.intentOf(j).let {
            it == site.hammerlimbo.unhinged.core.Intent.QUESTION || it == site.hammerlimbo.unhinged.core.Intent.UNCLEAR
        }
        if (read.isNullOrEmpty() && !settled(json) && Regex("[a-zA-Z]{3,}").containsMatchIn(input)) {
            try {
                val again = ask(reader(mode) ?: error("Firebase is not configured in this build"))
                val read2 = site.hammerlimbo.unhinged.core.readModelAnswer(again.second, source, learned, lastWeight)
                if (!read2.isNullOrEmpty()) {
                    served = again.first
                    json = again.second
                    read = read2
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // The first answer stands.
            }
        }
        val ms = SystemClock.elapsedRealtime() - t0
        val intent = site.hammerlimbo.unhinged.core.intentOf(json)
        if (only == null && json != null && (!read.isNullOrEmpty() || settled(json))) budget.remember(cacheAs, json, served == Served.ON_DEVICE)
        return ModelReading(read, served, ms, intent)
    }

    /**
     * Reads a note about the body with the on-device model, and only with it. Our own check comes first: with
     * no model ready on the phone this refuses to run and returns null, so the words are never offered to the
     * cloud. The mode is fixed here in code and no setting can change it. An answer that did not come from the
     * phone is thrown away.
     */
    @OptIn(PublicPreviewAPI::class)
    suspend fun readNote(note: String): kotlinx.serialization.json.JsonElement? {
        if (!available || status() != DeviceStatus.AVAILABLE) return null
        val m = modelFor("note") { cloudModel ->
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = cloudModel,
                generationConfig = generationConfig { maxOutputTokens = 256 },
                onDeviceConfig = OnDeviceConfig(
                    mode = InferenceMode.ONLY_ON_DEVICE,
                    maxOutputTokens = 256,
                    modelOption = if (preview) OnDeviceModelOption.PREVIEW else OnDeviceModelOption.STABLE,
                ),
            )
        } ?: return null
        var trace: com.google.firebase.perf.metrics.Trace? = null
        return try {
            val r = turn.withLock {
                trace = startTrace("model_note")
                m.generateContent(site.hammerlimbo.unhinged.core.notePrompt(note))
            }
            if (r.inferenceSource != InferenceSource.ON_DEVICE) null
            else {
                stopTrace(trace, "on-device")
                site.hammerlimbo.unhinged.core.parseModelText(r.text.orEmpty())
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Reads a training plan from a photo (a JPEG) or a PDF. Cloud only: the on-device model cannot take a PDF
     * through Firebase AI Logic, and a page of small type needs the larger model. Null when no plan could be
     * found in it. It counts against this phone's daily share like any other cloud call.
     */
    suspend fun importPlan(bytes: ByteArray, mimeType: String): site.hammerlimbo.unhinged.core.Plan? {
        val now = AppSettings.current
        if (budget.callsLeft(perDay = now.cloudCallsPerDay) == 0) {
            val e = site.hammerlimbo.unhinged.core.DailyShareUsed()
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        val m = modelFor("import") { cloudModel ->
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = cloudModel,
                generationConfig = generationConfig {
                    // A four-day plan of 34 lifts took up to 1,598 tokens (25 Nov); at 1,500 it was cut off mid-answer and lost.
                    maxOutputTokens = 4096
                    responseMimeType = "application/json"
                    responseSchema = IMPORT_SCHEMA
                },
            )
        } ?: error("Firebase is not configured in this build")
        val trace = startTrace("model_import")
        val r = try {
            // A busy cloud is asked once more before the person sees anything.
            site.hammerlimbo.unhinged.core.onceMoreIfBusy {
                kotlinx.coroutines.withTimeoutOrNull(45_000) {
                    m.generateContent(com.google.firebase.ai.type.content {
                        inlineData(bytes, mimeType)
                        text(now.importInstructions)
                    })
                } ?: throw java.io.IOException("network: the cloud took too long")
            }
        } catch (e: Exception) {
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        stopTrace(trace, "cloud")
        site.hammerlimbo.unhinged.ui.CloudHealth.note(null)
        budget.spend()
        return site.hammerlimbo.unhinged.core.toPlan(
            site.hammerlimbo.unhinged.core.parseModelText(r.text.orEmpty()),
            if (mimeType == "application/pdf") "pdf" else "photo",
            java.time.Instant.now(),
            java.util.UUID.randomUUID().toString(),
        )
    }

    /**
     * Asks the coach, with the conversation so far, [turns] (the person's as "user", the coach's as "model"), after
     * [context]: the instructions, the day, the plan, the counts and the limits shared (core/Coach.kt). Cloud only:
     * Firebase AI Logic holds a conversation only in the cloud. It counts against this phone's daily share like any
     * other cloud call, and an answer that has not come in 40 seconds is given up on.
     */
    suspend fun askCoach(turns: List<site.hammerlimbo.unhinged.core.CoachTurn>, context: String): CoachAnswer {
        val now = AppSettings.current
        if (budget.callsLeft(perDay = now.cloudCallsPerDay) == 0) {
            val e = site.hammerlimbo.unhinged.core.DailyShareUsed()
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        if (!available) error("Firebase is not configured in this build")
        // Not kept with the other models: the context, given as the system instruction, changes with every question.
        val m = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = now.cloudModel,
            generationConfig = generationConfig {
                maxOutputTokens = 2000
                responseMimeType = "application/json"
                responseSchema = COACH_SCHEMA
            },
            systemInstruction = com.google.firebase.ai.type.content { text(context) },
        )
        val contents = turns.map { t ->
            com.google.firebase.ai.type.content(role = if (t.role == site.hammerlimbo.unhinged.core.Speaker.USER) "user" else "model") { text(t.text) }
        }
        val t0 = SystemClock.elapsedRealtime()
        val trace = startTrace("model_coach")
        val r = try {
            // A busy cloud is asked once more before the person sees anything.
            site.hammerlimbo.unhinged.core.onceMoreIfBusy {
                kotlinx.coroutines.withTimeoutOrNull(40_000) { m.generateContent(contents) }
                    ?: throw java.io.IOException("network: the cloud took too long")
            }
        } catch (e: Exception) {
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        val ms = SystemClock.elapsedRealtime() - t0
        stopTrace(trace, "cloud")
        site.hammerlimbo.unhinged.ui.CloudHealth.note(null)
        budget.spend()
        return CoachAnswer(site.hammerlimbo.unhinged.core.parseModelText(r.text.orEmpty()), ms)
    }

    /**
     * Writes down a voice recording (a WAV file). Cloud only: the on-device model cannot take audio through
     * Firebase AI Logic. It counts against this phone's daily share like any other cloud call, and a recording
     * that is not written down in 20 seconds is given up on, so the mic never hangs.
     */
    suspend fun transcribe(wav: ByteArray): Heard {
        val now = AppSettings.current
        if (budget.callsLeft(perDay = now.cloudCallsPerDay) == 0) {
            val e = site.hammerlimbo.unhinged.core.DailyShareUsed()
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        val m = modelFor("say") { cloudModel ->
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(modelName = cloudModel, generationConfig = generationConfig { maxOutputTokens = 200 })
        } ?: error("Firebase is not configured in this build")
        val t0 = SystemClock.elapsedRealtime()
        val trace = startTrace("model_say")
        val r = try {
            kotlinx.coroutines.withTimeoutOrNull(20_000) {
                m.generateContent(com.google.firebase.ai.type.content {
                    inlineData(wav, "audio/wav")
                    text(now.voiceInstructions)
                })
            } ?: throw java.io.IOException("network: the cloud took too long")
        } catch (e: Exception) {
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        val ms = SystemClock.elapsedRealtime() - t0
        stopTrace(trace, "cloud")
        site.hammerlimbo.unhinged.ui.CloudHealth.note(null)
        budget.spend()
        return Heard(site.hammerlimbo.unhinged.core.tidyTranscript(r.text.orEmpty()), ms)
    }

    /**
     * The model that writes tomorrow's session: the cloud first; on the phone only when offline. Remote Config
     * can change where it runs first.
     */
    @OptIn(PublicPreviewAPI::class)
    private fun planner(mode: Mode): GenerativeModel? = modelFor("plan|${mode.key}") { cloudModel ->
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = cloudModel,
            generationConfig = generationConfig {
                maxOutputTokens = 600
                responseMimeType = "application/json"
            },
            onDeviceConfig = OnDeviceConfig(mode = mode.inference(), maxOutputTokens = 256),
        )
    }

    /** Writes tomorrow's session from the last four weeks, or null when the answer does not fit. */
    @OptIn(PublicPreviewAPI::class)
    suspend fun planTomorrow(
        sessions: List<site.hammerlimbo.unhinged.core.Session>,
        today: java.time.LocalDate,
        zone: java.time.ZoneId,
        /** The training plan the person imported, for the planner to follow, if there is one. */
        plan: site.hammerlimbo.unhinged.core.Plan? = null,
    ): site.hammerlimbo.unhinged.core.Suggestion? {
        val now = AppSettings.current
        val m = planner(now.planMode) ?: error("Firebase is not configured in this build")
        val own = sessions.filter { !it.sample }
        if (budget.callsLeft(today, now.cloudCallsPerDay) == 0) {
            val e = site.hammerlimbo.unhinged.core.DailyShareUsed()
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        var trace: com.google.firebase.perf.metrics.Trace? = null
        val r = try {
            turn.withLock {
                trace = startTrace("model_plan")
                m.generateContent(site.hammerlimbo.unhinged.core.planPrompt(site.hammerlimbo.unhinged.core.digest(own.ifEmpty { sessions }, today, zone), now.planInstructions, plan))
            }
        } catch (e: Exception) {
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        site.hammerlimbo.unhinged.ui.CloudHealth.note(null)
        val served = if (r.inferenceSource == InferenceSource.ON_DEVICE) site.hammerlimbo.unhinged.core.ServedBy.ON_DEVICE else site.hammerlimbo.unhinged.core.ServedBy.CLOUD
        stopTrace(trace, if (served == site.hammerlimbo.unhinged.core.ServedBy.ON_DEVICE) "on-device" else "cloud")
        if (served == site.hammerlimbo.unhinged.core.ServedBy.CLOUD) budget.spend(today)
        return site.hammerlimbo.unhinged.core.toSuggestion(site.hammerlimbo.unhinged.core.parseModelText(r.text.orEmpty()), sessions, today.plusDays(1), served, java.time.Instant.now(), plan)
    }

    /** Whether Firebase is set up in this build, so the model can be asked at all. */
    val available: Boolean get() = FirebaseApp.getApps(context).isNotEmpty()

    @OptIn(PublicPreviewAPI::class)
    private val model: GenerativeModel? get() = modelFor("ask") { cloudModel ->
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = cloudModel,
            generationConfig = generationConfig { maxOutputTokens = 200 },
            onDeviceConfig = OnDeviceConfig(
                mode = InferenceMode.PREFER_ON_DEVICE,
                maxOutputTokens = 200,
                modelOption = if (preview) OnDeviceModelOption.PREVIEW else OnDeviceModelOption.STABLE,
            ),
        )
    }

    @OptIn(PublicPreviewAPI::class)
    suspend fun status(): DeviceStatus {
        val m = model ?: return DeviceStatus.NO_FIREBASE
        val ext = m.onDeviceExtension ?: return DeviceStatus.UNAVAILABLE
        return try {
            when (ext.checkStatus()) {
                OnDeviceModelStatus.AVAILABLE -> DeviceStatus.AVAILABLE
                OnDeviceModelStatus.DOWNLOADABLE -> DeviceStatus.DOWNLOADABLE
                OnDeviceModelStatus.DOWNLOADING -> DeviceStatus.DOWNLOADING
                else -> DeviceStatus.UNAVAILABLE
            }
        } catch (_: Exception) {
            DeviceStatus.UNAVAILABLE
        }
    }

    /** The name of the on-device model in use, for the field notes, or null when there is none. */
    @OptIn(PublicPreviewAPI::class)
    suspend fun deviceModelName(): String? = try {
        model?.onDeviceExtension?.getModelName()
    } catch (_: Exception) {
        null
    }

    /** Downloads the on-device model if it needs it, reporting bytes as they arrive, then warms it up. */
    @OptIn(PublicPreviewAPI::class)
    suspend fun prepare(onBytes: (Long) -> Unit = {}) {
        val ext = model?.onDeviceExtension ?: return
        if (status() == DeviceStatus.DOWNLOADABLE) {
            ext.download().collect { s ->
                when (s) {
                    is DownloadStatus.DownloadInProgress -> onBytes(s.totalBytesDownloaded)
                    is DownloadStatus.DownloadFailed -> throw s.exception
                    else -> Unit
                }
            }
        }
        if (status() == DeviceStatus.AVAILABLE) runCatching { ext.warmUp() }
    }

    /**
     * Phrases the line at the top of Home from facts counted in code (core/Progress.kt): on the phone when it
     * can, in the cloud when it cannot. Null when no model can be asked now, or the answer did not fit; the line
     * written by code is shown then. A cloud answer counts against this phone's daily share.
     */
    @OptIn(PublicPreviewAPI::class)
    suspend fun summarize(facts: String): Answer? {
        if (!available) return null
        val onPhone = status() == DeviceStatus.AVAILABLE
        if (!onPhone && budget.callsLeft(perDay = AppSettings.current.cloudCallsPerDay) == 0) return null
        val m = modelFor("summary") { cloudModel ->
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = cloudModel,
                generationConfig = generationConfig { maxOutputTokens = 100 },
                onDeviceConfig = OnDeviceConfig(
                    mode = InferenceMode.PREFER_ON_DEVICE,
                    maxOutputTokens = 100,
                    modelOption = if (preview) OnDeviceModelOption.PREVIEW else OnDeviceModelOption.STABLE,
                ),
            )
        } ?: return null
        return try {
            var t0 = 0L
            var trace: com.google.firebase.perf.metrics.Trace? = null
            val r = turn.withLock {
                t0 = SystemClock.elapsedRealtime()
                trace = startTrace("model_summary")
                kotlinx.coroutines.withTimeoutOrNull(20_000) { m.generateContent(site.hammerlimbo.unhinged.core.summaryPrompt(facts)) }
            } ?: return null
            val served = if (r.inferenceSource == InferenceSource.ON_DEVICE) Served.ON_DEVICE else Served.CLOUD
            stopTrace(trace, if (served == Served.ON_DEVICE) "on-device" else "cloud")
            if (served == Served.CLOUD) budget.spend()
            val text = site.hammerlimbo.unhinged.core.cleanSummary(r.text) ?: return null
            Answer(text, served, SystemClock.elapsedRealtime() - t0)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Writes the app's one line about a day off the rails from facts made in code (core/Quip.kt), never the words as
     * typed: on the phone when it can, in the cloud when it cannot, as the line at the top of Home is. Null when no
     * model can be asked now, or the line is not usable; the line written in code stays then. A cloud answer counts
     * against this phone's daily share.
     */
    @OptIn(PublicPreviewAPI::class)
    suspend fun quip(facts: String): Answer? {
        if (!available) return null
        val onPhone = status() == DeviceStatus.AVAILABLE
        if (!onPhone && budget.callsLeft(perDay = AppSettings.current.cloudCallsPerDay) == 0) return null
        val m = modelFor("quip") { cloudModel ->
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = cloudModel,
                generationConfig = generationConfig { maxOutputTokens = 80 },
                onDeviceConfig = OnDeviceConfig(
                    mode = InferenceMode.PREFER_ON_DEVICE,
                    maxOutputTokens = 80,
                    modelOption = if (preview) OnDeviceModelOption.PREVIEW else OnDeviceModelOption.STABLE,
                ),
            )
        } ?: return null
        return try {
            var t0 = 0L
            var trace: com.google.firebase.perf.metrics.Trace? = null
            val r = turn.withLock {
                t0 = SystemClock.elapsedRealtime()
                trace = startTrace("model_quip")
                kotlinx.coroutines.withTimeoutOrNull(20_000) { m.generateContent(site.hammerlimbo.unhinged.core.quipPrompt(facts)) }
            } ?: return null
            val served = if (r.inferenceSource == InferenceSource.ON_DEVICE) Served.ON_DEVICE else Served.CLOUD
            stopTrace(trace, if (served == Served.ON_DEVICE) "on-device" else "cloud")
            if (served == Served.CLOUD) budget.spend()
            val text = site.hammerlimbo.unhinged.core.tidyQuip(r.text.orEmpty(), facts) ?: return null
            Answer(text, served, SystemClock.elapsedRealtime() - t0)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** Asks once and reports which path answered and how long it took. */
    @OptIn(PublicPreviewAPI::class)
    suspend fun ask(prompt: String): Answer {
        val m = model ?: error("Firebase is not configured in this build")
        var t0 = 0L
        val r = turn.withLock {
            t0 = SystemClock.elapsedRealtime()
            m.generateContent(prompt)
        }
        val ms = SystemClock.elapsedRealtime() - t0
        return Answer(
            text = r.text?.trim().orEmpty(),
            served = if (r.inferenceSource == InferenceSource.ON_DEVICE) Served.ON_DEVICE else Served.CLOUD,
            ms = ms,
        )
    }
}
