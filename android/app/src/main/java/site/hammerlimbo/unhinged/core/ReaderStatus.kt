package site.hammerlimbo.unhinged.core

// Where the reading can happen right now, and what still works. Kept in step with web/src/lib/readerStatus.ts.

enum class CloudProblem { QUOTA, APP_CHECK, NETWORK }

/** The on-device model as the phone reports it; NONE when the phone has none or Firebase is not set up. */
enum class DeviceModel { AVAILABLE, DOWNLOADABLE, DOWNLOADING, NONE }

enum class ReaderState(val text: String) {
    DEVICE("Read on this phone"),
    DOWNLOADING("Phone model downloading; the cloud reads meanwhile"),
    CLOUD("No model on this phone; messy lines are read in the cloud"),
    OFFLINE_DEVICE("Offline: read on this phone"),
    OFFLINE_RULES("Offline: clean shorthand only; the rest waits for a signal"),
    QUOTA_DEVICE("Cloud allowance used up for today: read on this phone"),
    QUOTA_RULES("Cloud allowance used up for today: clean shorthand only"),
    BLOCKED("Reading in the cloud is paused for now; clean shorthand still reads"),
    RULES("Read on this phone"),
    ;

    /** Whether a messy line can be sent to a model in this state. */
    val modelCanRead: Boolean get() = this !in setOf(OFFLINE_RULES, QUOTA_RULES, BLOCKED, RULES)
}

/** Works out the state from the device model, the connection and the last cloud answer. */
fun readerState(device: DeviceModel?, online: Boolean, problem: CloudProblem?, configured: Boolean = true): ReaderState {
    if (!configured) return ReaderState.RULES
    val onDevice = device == DeviceModel.AVAILABLE
    if (!online) return if (onDevice) ReaderState.OFFLINE_DEVICE else ReaderState.OFFLINE_RULES
    if (problem == CloudProblem.QUOTA) return if (onDevice) ReaderState.QUOTA_DEVICE else ReaderState.QUOTA_RULES
    if (problem == CloudProblem.APP_CHECK && !onDevice) return ReaderState.BLOCKED
    if (onDevice) return ReaderState.DEVICE
    if (device == DeviceModel.DOWNLOADING) return ReaderState.DOWNLOADING
    return ReaderState.CLOUD
}

/**
 * An error that says the cloud allowance is used up. Whole words only: every Firebase AI error carries a URL ending
 * in ":generateContent", which a bare "rate" would match, so any failure would read as the allowance used up.
 * The same pattern as web/src/lib/readerStatus.ts.
 */
val QUOTA_ERROR = Regex("""quota|\b429\b|resource.?exhausted|rate.?limit|too many requests""", RegexOption.IGNORE_CASE)

// The cloud model sometimes refuses a request because it is busy ("experiencing high demand", HTTP 500 or 503),
// and the same request works a few seconds later. Such a refusal is asked once more after a pause before the
// person sees anything. A used-up allowance, a refused App Check token or a timeout is not repeated: waiting a
// moment does not fix those. The same rule as web/src/lib/retry.ts.
private val BUSY_ERROR = Regex("""high demand|overloaded|\b50[03]\b|internal|unavailable""", RegexOption.IGNORE_CASE)

/** Whether a failed cloud call is worth asking again in a moment. */
fun isBusy(error: Throwable): Boolean {
    val t = error.toString()
    return !QUOTA_ERROR.containsMatchIn(t) && BUSY_ERROR.containsMatchIn(t)
}

/** Asks, and when the cloud says it is busy, asks once more after a pause. */
suspend fun <T> onceMoreIfBusy(waitMs: Long = 2_000, ask: suspend () -> T): T =
    try {
        ask()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException || !isBusy(e)) throw e
        kotlinx.coroutines.delay(waitMs)
        ask()
    }

/** What a failed cloud call says about the cloud. */
fun cloudProblemOf(error: Throwable): CloudProblem? {
    val t = error.toString()
    return when {
        QUOTA_ERROR.containsMatchIn(t) -> CloudProblem.QUOTA
        Regex("app.?check|401|unauthenticated", RegexOption.IGNORE_CASE).containsMatchIn(t) -> CloudProblem.APP_CHECK
        Regex("unknownhost|unable to resolve|network|timeout|connect", RegexOption.IGNORE_CASE).containsMatchIn(t) -> CloudProblem.NETWORK
        else -> null
    }
}
