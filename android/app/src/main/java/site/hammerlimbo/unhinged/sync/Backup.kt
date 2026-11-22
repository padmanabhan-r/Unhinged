package site.hammerlimbo.unhinged.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.core.CloudRecord
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.TextStore
import site.hammerlimbo.unhinged.core.afterSending
import site.hammerlimbo.unhinged.core.backupOn
import site.hammerlimbo.unhinged.core.changes
import site.hammerlimbo.unhinged.core.cloudRecord
import site.hammerlimbo.unhinged.core.forgetSent
import site.hammerlimbo.unhinged.core.loadSent
import site.hammerlimbo.unhinged.core.ownSessions
import site.hammerlimbo.unhinged.core.ownSuggestions
import site.hammerlimbo.unhinged.core.saveSent
import site.hammerlimbo.unhinged.core.setBackupOn

/** Where a copy can be kept: Firestore in the app, a fake in tests. */
interface Cloud {
    /** Hands records to the cloud. Offline, they are queued on the phone and sent later; this does not wait for that. */
    suspend fun push(kind: String, put: List<CloudRecord>, remove: List<String>)
    suspend fun sendReport(report: CloudRecord)
    /** Returns once everything handed over so far has reached the cloud. */
    suspend fun settled()
    /** Deletes the whole copy, reports included, and the anonymous id with it. */
    suspend fun erase()
}

enum class CopyState(val text: String) {
    UNAVAILABLE("Not set up in this build"),
    OFF("Off"),
    COPYING("On, copying"),
    COPIED("On, up to date"),
    WAITING("On, waiting for a connection"),
    ERASING("Erasing"),
    ERROR("On, could not reach the cloud"),
}

/**
 * Keeps the cloud copy in step with the log on the phone, when the person has turned it on. The phone is
 * always the source: this only ever copies outwards, and never touches the private store of body notes.
 */
class Backup(
    private val storage: Storage,
    private val store: TextStore,
    private val cloud: Cloud?,
    private val scope: CoroutineScope,
    private val online: () -> Boolean = { true },
) {
    var state by mutableStateOf(if (cloud == null) CopyState.UNAVAILABLE else CopyState.OFF)
        private set

    /** How many sessions the copy holds, once known. */
    var sessions by mutableStateOf<Int?>(null)
        private set

    private var watching: Job? = null

    /** Starts keeping the copy in step, if it is turned on. Safe to call more than once. */
    fun start() {
        val c = cloud ?: return
        watching?.cancel()
        if (!backupOn(store)) {
            state = CopyState.OFF
            return
        }
        watching = scope.launch {
            combine(storage.sessions.items, storage.suggestions.items, storage.plans.items) { a, b, p -> Triple(a, b, p) }.collect { (all, suggested, plans) ->
                val now = mapOf(
                    "sessions" to ownSessions(all).map { it.cloudRecord() },
                    "suggestions" to ownSuggestions(suggested).map { it.cloudRecord() },
                    "plans" to plans.map { it.cloudRecord() },
                )
                var sent = loadSent(store)
                val todo = now.mapValues { (kind, records) -> changes(sent[kind].orEmpty(), records) }.filterValues { !it.isEmpty }
                sessions = now.getValue("sessions").size
                if (todo.isEmpty()) {
                    state = if (online()) CopyState.COPIED else CopyState.WAITING
                    return@collect
                }
                state = if (online()) CopyState.COPYING else CopyState.WAITING
                try {
                    for ((kind, change) in todo) {
                        c.push(kind, change.put, change.remove)
                        sent = sent + (kind to afterSending(sent[kind].orEmpty(), change))
                    }
                    // Firestore now holds the change in its own cache on the phone, so it is sent even after a restart.
                    saveSent(store, sent)
                    // Reaching the cloud can take as long as the phone is offline; it must not hold up the next change.
                    launch {
                        runCatching { c.settled() }.onSuccess { if (backupOn(store)) state = CopyState.COPIED }
                    }
                } catch (_: Exception) {
                    state = if (online()) CopyState.ERROR else CopyState.WAITING
                }
            }
        }
    }

    /** Turns the cloud copy on and makes the first copy. */
    fun turnOn() {
        if (cloud == null) return
        setBackupOn(store, true)
        start()
    }

    /** Turns the cloud copy off and erases it, along with the anonymous id. The log on the phone is untouched. */
    fun eraseAndTurnOff() {
        val c = cloud ?: return
        watching?.cancel()
        watching = null
        state = CopyState.ERASING
        scope.launch {
            try {
                c.erase()
                setBackupOn(store, false)
                forgetSent(store)
                sessions = null
                state = CopyState.OFF
            } catch (_: Exception) {
                // Not erased (no connection): the copy stays on, so it can be tried again.
                state = CopyState.ERROR
            }
        }
    }

    /**
     * Sends a flag on something a model wrote to us, so it can be looked at. The person pressed Report, so this
     * is sent whether or not the cloud copy is on; offline it waits in the queue.
     */
    fun report(r: Report) {
        val c = cloud ?: return
        scope.launch { runCatching { c.sendReport(r.cloudRecord()) } }
    }
}
