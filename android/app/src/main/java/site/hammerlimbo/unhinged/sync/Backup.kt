package site.hammerlimbo.unhinged.sync

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import site.hammerlimbo.unhinged.core.CloudRecord
import site.hammerlimbo.unhinged.core.Plan
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Sides
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.TextStore
import site.hammerlimbo.unhinged.core.afterSending
import site.hammerlimbo.unhinged.core.backupOn
import site.hammerlimbo.unhinged.core.changes
import site.hammerlimbo.unhinged.core.cloudRecord
import site.hammerlimbo.unhinged.core.forgetSent
import site.hammerlimbo.unhinged.core.loadSent
import site.hammerlimbo.unhinged.core.merge
import site.hammerlimbo.unhinged.core.ownSessions
import site.hammerlimbo.unhinged.core.ownSuggestions
import site.hammerlimbo.unhinged.core.saveSent
import site.hammerlimbo.unhinged.core.setBackupOn

/** The person signed in with Google, as Settings shows them. */
data class Account(val uid: String, val name: String, val email: String)

/** Firebase wants a fresh sign-in before it deletes an account. */
class FreshSignInNeeded : Exception()

/** Where the log is kept beside the phone: Firebase in the app, a fake in tests. */
interface Cloud {
    /** Hands records to the cloud. Offline, they are queued on the phone and sent later; this does not wait for that. */
    suspend fun push(kind: String, put: List<CloudRecord>, remove: List<String>)
    suspend fun sendReport(report: CloudRecord)
    /** Returns once everything handed over so far has reached the cloud. */
    suspend fun settled()
    /** Deletes the old anonymous copy, reports included, and the anonymous id with it. */
    suspend fun erase()

    /** The Google account signed in on this phone, or null. An anonymous id (the old cloud copy) is not an account. */
    fun account(): Account?
    /**
     * Signs in with a Google ID token. An anonymous id is linked to it, keeping its records; if that Google account
     * is already in use, the anonymous copy is erased and the account is signed in instead.
     */
    suspend fun signInWithGoogle(idToken: String): Account
    suspend fun signOut()
    /** Whether Firebase will want a fresh sign-in before deleting the account: the last one was a few minutes ago or more. */
    fun needsFreshSignIn(): Boolean
    suspend fun reauthenticate(idToken: String)
    /** Deletes every document under the account (sessions, suggestions, plans, reports), then the account. */
    suspend fun deleteAccount()

    /** The account's records of [kind] as the phone's copy holds them now, with changes handed over but not yet sent. */
    suspend fun pull(kind: String): List<CloudRecord>
    /**
     * Calls [onChange] whenever the account's records of [kind] change, saying whether the phone's copy is known to
     * match the cloud (a copy that was never filled must not read as deletions). Returns a way to stop.
     */
    fun watch(kind: String, onChange: (confirmed: Boolean) -> Unit, onError: () -> Unit): () -> Unit
}

/** The account's side of signing in: Google's own account sheet, through Credential Manager. A fake in tests. */
interface GoogleIds {
    /** Shows the sheet over [activity]. The ID token of the account chosen, or null when the sheet was closed. */
    suspend fun idToken(activity: android.content.Context): String?
    /** Forgets the account chosen, so the next sign-in asks again. */
    suspend fun forget()
}

/** The old anonymous cloud copy, kept for anyone who turned it on before signing in existed. */
enum class CopyState(val text: String) {
    UNAVAILABLE("Not set up in this build"),
    OFF("Off"),
    COPYING("On, copying"),
    COPIED("On, up to date"),
    WAITING("On, waiting for a connection"),
    ERASING("Erasing"),
    ERROR("On, could not reach the cloud"),
}

/** How keeping the phone and the account in step is going. */
enum class SyncState { SYNCING, SYNCED, WAITING, ERROR }

const val SIGN_IN_FAILED = "Could not sign in. Check the connection and try again."
const val DELETE_FAILED = "Could not delete the account. Check the connection and try again."
const val WIPED = "Your account was deleted or emptied on another device. Your log is still here."

/** An account that suddenly holds nothing after this phone synced several records with it. The same rule as the web. */
fun wiped(remoteCount: Int, syncedCount: Int) = remoteCount == 0 && syncedCount >= 3

private val KINDS = listOf("sessions", "suggestions", "plans")
private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** How long after a change here the account is brought up to date, so a burst of edits goes as one. */
private const val SETTLE_MS = 1000L

/** How long after a failure the sync tries again. */
private const val RETRY_MS = 30_000L

/**
 * Keeps the log on the phone and the log in the person's Google account in step, both ways, once they sign in.
 * Signing in is offered, never required. Sessions, suggested sessions and plans are synced; notes about the body
 * are in a store this class never sees, and reports only ever go one way. For anyone who turned on the old
 * anonymous cloud copy and has not signed in, that one-way copy carries on.
 */
@OptIn(FlowPreview::class)
class Backup(
    private val storage: Storage,
    private val store: TextStore,
    private val cloud: Cloud?,
    private val scope: CoroutineScope,
    private val online: () -> Boolean = { true },
    private val google: GoogleIds? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** The old anonymous copy's state. */
    var state by mutableStateOf(if (cloud == null) CopyState.UNAVAILABLE else CopyState.OFF)
        private set

    /** How many of the person's own sessions there are, once known. */
    var sessions by mutableStateOf<Int?>(null)
        private set

    /** Whether signing in can be offered: Firebase and Google's sheet are both set up in this build. */
    val canSignIn: Boolean get() = cloud != null && google != null

    /** The Google account signed in, or null. */
    var account by mutableStateOf<Account?>(null)
        private set

    var sync by mutableStateOf(SyncState.SYNCING)
        private set

    /** When the phone and the account last matched, in milliseconds. */
    var syncedAt by mutableStateOf<Long?>(null)
        private set

    var signingIn by mutableStateOf(false)
        private set

    var deleting by mutableStateOf(false)
        private set

    /** A line to show under the account's buttons after something failed. */
    var error by mutableStateOf<String?>(null)
        private set

    private var watching: Job? = null
    private var syncing: Job? = null
    private var confirming: Job? = null
    private var wake: Channel<Unit>? = null

    /** At app start: someone signed in carries on syncing; anyone with the old copy on keeps that. Safe to call more than once. */
    fun start() {
        val c = cloud ?: return
        val a = if (google != null) c.account() else null
        if (a != null) {
            account = a
            startSync()
        } else startCopy()
    }

    /* ------------------------------------------------------------- the account */

    /** Shows Google's sheet over [activity] and signs in with the account chosen. [onSignedIn] runs once it has. */
    fun signIn(activity: android.content.Context, onSignedIn: () -> Unit = {}) {
        val g = google ?: return
        signInWith({ g.idToken(activity) }, onSignedIn)
    }

    /** Signs in with the ID token [ask] returns; null means the sheet was closed, and nothing happens. */
    fun signInWith(ask: suspend () -> String?, onSignedIn: () -> Unit = {}) {
        val c = cloud ?: return
        if (signingIn) return
        error = null
        signingIn = true
        scope.launch {
            try {
                val token = ask() ?: return@launch
                val a = c.signInWithGoogle(token)
                // The old one-way copy ends here. Whatever it sent is now part of the account, joined on the first sync,
                // which starts from no base so that it keeps every record on both sides.
                watching?.cancel()
                watching = null
                setBackupOn(store, false)
                forgetSent(store)
                state = CopyState.OFF
                account = a
                startSync()
                onSignedIn()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = SIGN_IN_FAILED
            } finally {
                signingIn = false
            }
        }
    }

    /** Stops syncing and signs out. The log on the phone stays as it is. */
    fun signOut() {
        val c = cloud ?: return
        stopSync()
        forgetSent(store)
        account = null
        syncedAt = null
        error = null
        scope.launch {
            runCatching { c.signOut() }
            runCatching { google?.forget() }
        }
    }

    /** Deletes the account and everything kept in it, asking Google again first when Firebase wants a fresh sign-in. */
    fun deleteAccount(activity: android.content.Context, onDone: () -> Unit = {}) {
        val g = google ?: return
        deleteWith({ g.idToken(activity) }, onDone)
    }

    fun deleteWith(ask: suspend () -> String?, onDone: () -> Unit = {}) {
        val c = cloud ?: return
        if (deleting || account == null) return
        stopSync()
        // From here the account is about to be emptied: what both sides held is forgotten first, so an empty account
        // can never read as records deleted on another device.
        forgetSent(store)
        deleting = true
        error = null
        scope.launch {
            try {
                if (c.needsFreshSignIn()) {
                    val token = ask()
                    if (token == null) {
                        // The sheet was closed: nothing is deleted, and syncing carries on.
                        startSync()
                        return@launch
                    }
                    c.reauthenticate(token)
                }
                try {
                    c.deleteAccount()
                } catch (_: FreshSignInNeeded) {
                    val token = ask() ?: throw FreshSignInNeeded()
                    c.reauthenticate(token)
                    c.deleteAccount()
                }
                account = null
                syncedAt = null
                runCatching { google?.forget() }
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = DELETE_FAILED
                startSync()
            } finally {
                deleting = false
            }
        }
    }

    /** The connection is back: catch up now. */
    fun onOnline() {
        scope.launch { wake?.trySend(Unit) }
    }

    /** The connection is gone: say so while signed in. */
    fun onOffline() {
        scope.launch { if (account != null && syncing != null) sync = SyncState.WAITING }
    }

    private fun stopSync() {
        syncing?.cancel()
        syncing = null
        confirming?.cancel()
        confirming = null
        wake = null
    }

    /** Keeps the phone and the account in step until stopped. */
    private fun startSync() {
        val c = cloud ?: return
        stopSync()
        val signal = Channel<Unit>(Channel.CONFLATED)
        wake = signal
        sync = if (online()) SyncState.SYNCING else SyncState.WAITING
        sessions = ownSessions(storage.sessions.items.value).size
        // Which kinds the phone's copy of the account is known to match, so a copy never filled is not read as deletions.
        val confirmed = mutableSetOf<String>()
        syncing = scope.launch {
            val stops = KINDS.map { kind ->
                c.watch(
                    kind,
                    onChange = { ok ->
                        if (ok) confirmed += kind
                        if (kind in confirmed) signal.trySend(Unit)
                    },
                    onError = { failed(signal) },
                )
            }
            try {
                // A short while after each change here.
                launch {
                    combine(storage.sessions.items, storage.suggestions.items, storage.plans.items) { _, _, _ -> Unit }
                        .drop(1).debounce(SETTLE_MS).collect { signal.trySend(Unit) }
                }
                for (x in signal) runOnce(c, confirmed.toSet(), signal)
            } finally {
                stops.forEach { runCatching { it() } }
            }
        }
    }

    private fun failed(signal: Channel<Unit>) {
        sync = if (online()) SyncState.ERROR else SyncState.WAITING
        scope.launch {
            delay(RETRY_MS)
            if (wake === signal) startSync()
        }
    }

    /** One round: for each kind, what changed on either side since they last matched, applied to the other. */
    private suspend fun runOnce(c: Cloud, ready: Set<String>, signal: Channel<Unit>) {
        if (ready.isEmpty()) return
        var base = loadSent(store)
        var sending = false
        try {
            for (kind in KINDS) {
                if (kind !in ready) continue
                val pulled = c.pull(kind)
                // The account emptied while this phone still held records it had synced: it was deleted or wiped on
                // another device. Keep this phone's log, stop syncing and sign out, rather than deleting everything here.
                if (wiped(pulled.size, base[kind].orEmpty().size)) {
                    leave(c, WIPED)
                    return
                }
                val remote = pulled.map { r -> r.id to canonical(kind, r) }
                // A record this build cannot read (written by a newer version) is left alone on both sides.
                val unreadable = remote.filter { it.second == null }.map { it.first }.toSet()
                val was = base[kind].orEmpty()
                val m = merge(
                    local(kind).filter { it.id !in unreadable },
                    remote.mapNotNull { it.second },
                    was - unreadable,
                )
                applyHere(kind, m.here)
                if (!m.there.isEmpty) {
                    c.push(kind, m.there.put, m.there.remove)
                    sending = true
                }
                base = base + (kind to (m.base + was.filterKeys { it in unreadable }))
            }
            saveSent(store, base)
            sessions = ownSessions(storage.sessions.items.value).size
            if (sending || ready.size < KINDS.size) sync = if (online()) SyncState.SYNCING else SyncState.WAITING
            else if (!online()) sync = SyncState.WAITING
            if (ready.size == KINDS.size) confirm(c, signal)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed(signal)
        }
    }

    /** Stops syncing and signs out without touching the log here, saying why. */
    private fun leave(c: Cloud, why: String) {
        stopSync()
        forgetSent(store)
        account = null
        syncedAt = null
        error = why
        scope.launch {
            runCatching { c.signOut() }
            runCatching { google?.forget() }
        }
    }

    /** Once everything handed over has reached the account, the two match. */
    private fun confirm(c: Cloud, signal: Channel<Unit>) {
        confirming?.cancel()
        confirming = scope.launch {
            runCatching { c.settled() }.onSuccess {
                if (wake === signal) {
                    sync = SyncState.SYNCED
                    syncedAt = clock()
                }
            }
        }
    }

    /** The person's own records of [kind] on this phone, in the form kept in the account. Never sample data. */
    private fun local(kind: String): List<CloudRecord> = when (kind) {
        "sessions" -> ownSessions(storage.sessions.items.value).map { it.cloudRecord() }
        "suggestions" -> ownSuggestions(storage.suggestions.items.value).map { it.cloudRecord() }
        else -> storage.plans.items.value.map { it.cloudRecord() }
    }

    private fun <T> read(serializer: KSerializer<T>, r: CloudRecord): T = JSON.decodeFromJsonElement(serializer, r.json)

    /** A record from the account in the same form as one from this phone, so the two compare; null when it cannot be read. */
    private fun canonical(kind: String, r: CloudRecord): CloudRecord? = runCatching {
        when (kind) {
            "sessions" -> read(Session.serializer(), r).copy(id = r.id).takeIf { !it.sample }?.cloudRecord()
            "suggestions" -> read(Suggestion.serializer(), r).copy(id = r.id).takeIf { it.servedBy != ServedBy.SAMPLE }?.cloudRecord()
            else -> read(Plan.serializer(), r).copy(id = r.id).cloudRecord()
        }
    }.getOrNull()

    /** Writes what came from the account as it came: not stamped, so it is not sent back as a change made here. */
    private fun applyHere(kind: String, here: Sides) {
        if (here.isEmpty) return
        when (kind) {
            "sessions" -> storage.sessions.apply(here.put.map { read(Session.serializer(), it) }, here.remove)
            "suggestions" -> storage.suggestions.apply(here.put.map { read(Suggestion.serializer(), it) }, here.remove)
            else -> storage.plans.apply(here.put.map { read(Plan.serializer(), it) }, here.remove)
        }
    }

    /* ------------------------------------------------- the old anonymous copy */

    /** Keeps the old one-way copy in step, for someone who turned it on before signing in existed. */
    private fun startCopy() {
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

    /** Turns the old copy on and makes the first copy. Kept for its tests; Settings no longer offers it. */
    fun turnOn() {
        if (cloud == null) return
        setBackupOn(store, true)
        startCopy()
    }

    /** Turns the old copy off and erases it, along with the anonymous id. The log on the phone is untouched. */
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
     * Sends a flag on something a model wrote to us, so it can be looked at. One way only: reports never come back.
     * The person pressed Report, so this is sent whether or not they are signed in; offline it waits in the queue.
     */
    fun report(r: Report) {
        val c = cloud ?: return
        scope.launch { runCatching { c.sendReport(r.cloudRecord()) } }
    }
}
