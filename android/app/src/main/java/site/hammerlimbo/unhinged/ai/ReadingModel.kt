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

// Every model call in the app goes through Firebase AI Logic. Nothing calls a model API directly.

/** The cloud model used when the device cannot answer. Free tier, small and fast. */
const val CLOUD_MODEL = "gemini-3.5-flash-lite"

/** Which path answered. Shown on every result. */
enum class Served { ON_DEVICE, CLOUD }

/** What the phone's on-device model can do, as Android's AI service reports it. */
enum class DeviceStatus { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE, NO_FIREBASE }

data class Answer(val text: String, val served: Served, val ms: Long)

/** What the model read from one part of a line, which path answered, and how long it took. */
data class ModelReading(val read: List<site.hammerlimbo.unhinged.core.Read>?, val served: Served, val ms: Long)

/**
 * One model for short reading jobs: on the phone when it can, in the cloud when it cannot.
 * The on-device model never downloads by itself on Android; [prepare] starts it.
 */
class ReadingModel(
    private val context: android.content.Context,
    /** Ask for the newest on-device model (PREVIEW) instead of the stable one most supported phones have. */
    private val preview: Boolean = false,
) {
    /** The model that reads workouts, asked to answer in JSON. */
    @OptIn(PublicPreviewAPI::class)
    private val reader: GenerativeModel? by lazy {
        if (FirebaseApp.getApps(context).isEmpty()) return@lazy null
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = CLOUD_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 400
                responseMimeType = "application/json"
            },
            onDeviceConfig = OnDeviceConfig(
                mode = InferenceMode.PREFER_ON_DEVICE,
                maxOutputTokens = 256,
                modelOption = if (preview) OnDeviceModelOption.PREVIEW else OnDeviceModelOption.STABLE,
            ),
        )
    }

    /**
     * Reads one part of a line that the rules could not. Body notes are removed before anything is sent,
     * because the answer may come from the cloud. Null readings when the model's answer does not fit.
     */
    @OptIn(PublicPreviewAPI::class)
    suspend fun read(workout: String, source: String, learned: site.hammerlimbo.unhinged.core.Learned = emptyMap()): ModelReading {
        val m = reader ?: error("Firebase is not configured in this build")
        val t0 = SystemClock.elapsedRealtime()
        val r = try {
            m.generateContent(site.hammerlimbo.unhinged.core.readingPrompt(site.hammerlimbo.unhinged.core.modelInput(workout)))
        } catch (e: Exception) {
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        val ms = SystemClock.elapsedRealtime() - t0
        val served = if (r.inferenceSource == InferenceSource.ON_DEVICE) Served.ON_DEVICE else Served.CLOUD
        if (served == Served.CLOUD) site.hammerlimbo.unhinged.ui.CloudHealth.note(null)
        return ModelReading(site.hammerlimbo.unhinged.core.fromModel(site.hammerlimbo.unhinged.core.parseModelText(r.text.orEmpty()), source, learned), served, ms)
    }

    /** The model that writes tomorrow's session: the cloud first; on the phone only when offline. */
    @OptIn(PublicPreviewAPI::class)
    private val planner: GenerativeModel? by lazy {
        if (FirebaseApp.getApps(context).isEmpty()) return@lazy null
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = CLOUD_MODEL,
            generationConfig = generationConfig {
                maxOutputTokens = 600
                responseMimeType = "application/json"
            },
            onDeviceConfig = OnDeviceConfig(mode = InferenceMode.PREFER_IN_CLOUD, maxOutputTokens = 256),
        )
    }

    /** Writes tomorrow's session from the last four weeks, or null when the answer does not fit. */
    @OptIn(PublicPreviewAPI::class)
    suspend fun planTomorrow(sessions: List<site.hammerlimbo.unhinged.core.Session>, today: java.time.LocalDate, zone: java.time.ZoneId): site.hammerlimbo.unhinged.core.Suggestion? {
        val m = planner ?: error("Firebase is not configured in this build")
        val own = sessions.filter { !it.sample }
        val r = try {
            m.generateContent(site.hammerlimbo.unhinged.core.planPrompt(site.hammerlimbo.unhinged.core.digest(own.ifEmpty { sessions }, today, zone)))
        } catch (e: Exception) {
            site.hammerlimbo.unhinged.ui.CloudHealth.note(site.hammerlimbo.unhinged.core.cloudProblemOf(e))
            throw e
        }
        site.hammerlimbo.unhinged.ui.CloudHealth.note(null)
        val served = if (r.inferenceSource == InferenceSource.ON_DEVICE) site.hammerlimbo.unhinged.core.ServedBy.ON_DEVICE else site.hammerlimbo.unhinged.core.ServedBy.CLOUD
        return site.hammerlimbo.unhinged.core.toSuggestion(site.hammerlimbo.unhinged.core.parseModelText(r.text.orEmpty()), sessions, today.plusDays(1), served, java.time.Instant.now())
    }

    /** Whether Firebase is set up in this build, so the model can be asked at all. */
    val available: Boolean get() = FirebaseApp.getApps(context).isNotEmpty()

    @OptIn(PublicPreviewAPI::class)
    private val model: GenerativeModel? by lazy {
        if (FirebaseApp.getApps(context).isEmpty()) return@lazy null
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = CLOUD_MODEL,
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

    /** Asks once and reports which path answered and how long it took. */
    @OptIn(PublicPreviewAPI::class)
    suspend fun ask(prompt: String): Answer {
        val m = model ?: error("Firebase is not configured in this build")
        val t0 = SystemClock.elapsedRealtime()
        val r = m.generateContent(prompt)
        val ms = SystemClock.elapsedRealtime() - t0
        return Answer(
            text = r.text?.trim().orEmpty(),
            served = if (r.inferenceSource == InferenceSource.ON_DEVICE) Served.ON_DEVICE else Served.CLOUD,
            ms = ms,
        )
    }
}
