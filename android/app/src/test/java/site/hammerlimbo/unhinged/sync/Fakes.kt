package site.hammerlimbo.unhinged.sync

import android.content.Context
import site.hammerlimbo.unhinged.core.CloudRecord

/** The account the fakes sign in to. */
val SAM = Account("uid-sam", "Sam Rivera", "sam@example.com")

/**
 * A stand-in for Firebase: an account's records in memory, a listener per kind, and the sign-in steps. Tests never
 * call live services.
 */
class FakeCloud(var signedIn: Account? = null) : Cloud {
    /** The records kept in the account (or in the old anonymous copy), by kind. */
    val docs = mutableMapOf<String, MutableMap<String, CloudRecord>>()
    val reports = mutableListOf<CloudRecord>()
    /** Every push, as kind to ids put and removed: what this phone sent. */
    val pushes = mutableListOf<Triple<String, List<String>, List<String>>>()
    val tokens = mutableListOf<String>()
    var erased = false
    var deleted = false
    var fail = false
    var signInFails = false
    /** Whether Firebase holds a recent enough sign-in to delete the account. */
    var fresh = true
    /** Whether the phone's copy has heard from the server, so its records can be trusted. */
    var confirmed = true
    private val watchers = mutableMapOf<String, MutableList<(Boolean) -> Unit>>()

    private fun col(kind: String) = docs.getOrPut(kind) { linkedMapOf() }

    override suspend fun push(kind: String, put: List<CloudRecord>, remove: List<String>) {
        if (fail) error("no cloud")
        pushes += Triple(kind, put.map { it.id }, remove)
        put.forEach { col(kind)[it.id] = it }
        remove.forEach(col(kind)::remove)
        tell(kind)
    }

    override suspend fun sendReport(report: CloudRecord) {
        reports += report
    }

    /** Whether what is handed over reaches the cloud; with no connection it waits for one. */
    var reachable = true

    override suspend fun settled() {
        if (!reachable) kotlinx.coroutines.awaitCancellation()
    }

    override suspend fun erase() {
        if (fail) error("no cloud")
        docs.clear()
        reports.clear()
        erased = true
    }

    override fun account(): Account? = signedIn

    override suspend fun signInWithGoogle(idToken: String): Account {
        if (signInFails) error("no connection")
        tokens += idToken
        signedIn = SAM
        fresh = true
        return SAM
    }

    override suspend fun signOut() {
        signedIn = null
    }

    override fun needsFreshSignIn() = !fresh

    override suspend fun reauthenticate(idToken: String) {
        tokens += idToken
        fresh = true
    }

    override suspend fun deleteAccount() {
        if (!fresh) throw FreshSignInNeeded()
        docs.clear()
        reports.clear()
        signedIn = null
        deleted = true
    }

    override suspend fun pull(kind: String): List<CloudRecord> = col(kind).values.toList()

    override fun watch(kind: String, onChange: (confirmed: Boolean) -> Unit, onError: () -> Unit): () -> Unit {
        watchers.getOrPut(kind) { mutableListOf() } += onChange
        onChange(confirmed)
        return { watchers[kind]?.remove(onChange) }
    }

    /** Another device changes the account. */
    fun elsewhere(kind: String, put: List<CloudRecord> = emptyList(), remove: List<String> = emptyList()) {
        put.forEach { col(kind)[it.id] = it }
        remove.forEach(col(kind)::remove)
        tell(kind)
    }

    /** The server answers at last: the phone's copy is known to match it. */
    fun confirm() {
        confirmed = true
        watchers.keys.toList().forEach(::tell)
    }

    val watching: Int get() = watchers.values.sumOf { it.size }

    private fun tell(kind: String) = watchers[kind]?.toList()?.forEach { it(confirmed) }
}

/** Google's sheet: hands back [token], or null as if it were closed. */
class FakeGoogle(var token: String? = "google-token") : GoogleIds {
    var asked = 0
    var forgot = 0
    override suspend fun idToken(activity: Context): String? {
        asked++
        return token
    }

    override suspend fun forget() {
        forgot++
    }
}
