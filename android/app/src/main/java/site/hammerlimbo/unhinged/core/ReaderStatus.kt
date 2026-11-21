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
    BLOCKED("The cloud did not accept this app; clean shorthand only"),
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

/** What a failed cloud call says about the cloud. */
fun cloudProblemOf(error: Throwable): CloudProblem? {
    val t = error.toString()
    return when {
        Regex("quota|429|exhausted|rate", RegexOption.IGNORE_CASE).containsMatchIn(t) -> CloudProblem.QUOTA
        Regex("app.?check|401|unauthenticated", RegexOption.IGNORE_CASE).containsMatchIn(t) -> CloudProblem.APP_CHECK
        Regex("unknownhost|unable to resolve|network|timeout|connect", RegexOption.IGNORE_CASE).containsMatchIn(t) -> CloudProblem.NETWORK
        else -> null
    }
}
