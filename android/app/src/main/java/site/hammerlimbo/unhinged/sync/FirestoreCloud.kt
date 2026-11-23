package site.hammerlimbo.unhinged.sync

import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import site.hammerlimbo.unhinged.core.CloudRecord
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// The Firebase side: signing in with Google, the account's records in Firestore, and reports. Auth is only asked
// who is signed in until someone signs in or sends a report, so nobody who keeps everything on the phone ever
// gets an id. Firestore keeps its own cache on the phone: a record saved with no signal is queued there and sent
// when the connection returns, even after the app has been closed and opened again.

private suspend fun <T> Task<T>.wait(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}

/** A JSON value as Firestore takes it: maps, lists, strings, numbers, booleans and nulls. */
internal fun plain(e: JsonElement): Any? = when (e) {
    is JsonNull -> null
    is JsonObject -> e.mapValues { plain(it.value) }
    is JsonArray -> e.map(::plain)
    is JsonPrimitive -> if (e.isString) e.content else e.booleanOrNull ?: e.longOrNull ?: e.doubleOrNull ?: e.content
}

/** A Firestore value as JSON, the way the app's records are read: the opposite of [plain]. */
internal fun json(v: Any?): JsonElement = when (v) {
    null -> JsonNull
    is Map<*, *> -> JsonObject(v.entries.associate { it.key.toString() to json(it.value) })
    is List<*> -> JsonArray(v.map(::json))
    is String -> JsonPrimitive(v)
    is Boolean -> JsonPrimitive(v)
    is Number -> JsonPrimitive(v)
    is com.google.firebase.Timestamp -> JsonPrimitive(v.toDate().toInstant().toString())
    else -> JsonPrimitive(v.toString())
}

/** How recent a sign-in Firebase accepts before deleting an account, with a little to spare. */
private const val FRESH_MS = 4 * 60_000L

class FirestoreCloud : Cloud {
    private val db get() = Firebase.firestore

    /** The id records are kept under: the signed-in account, or an anonymous id made the first time a report is sent. */
    private suspend fun userId(): String {
        val auth = Firebase.auth
        return (auth.currentUser ?: auth.signInAnonymously().wait().user ?: error("Could not sign in")).uid
    }

    private fun accountOf(user: FirebaseUser): Account {
        val google = user.providerData.firstOrNull { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        return Account(user.uid, google?.displayName ?: user.displayName.orEmpty(), google?.email ?: user.email.orEmpty())
    }

    override fun account(): Account? = Firebase.auth.currentUser?.takeIf { !it.isAnonymous }?.let(::accountOf)

    override suspend fun signInWithGoogle(idToken: String): Account {
        val auth = Firebase.auth
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val was = auth.currentUser
        val user = if (was != null && was.isAnonymous) {
            try {
                // Someone with the old anonymous copy keeps the same id, and its records with it.
                was.linkWithCredential(credential).wait().user
            } catch (e: FirebaseAuthUserCollisionException) {
                if (e.errorCode != "ERROR_CREDENTIAL_ALREADY_IN_USE") throw e
                // That Google account was signed in somewhere first. The anonymous copy is erased and its id deleted;
                // this phone's log then joins the account on the first sync.
                runCatching { eraseData(was.uid) }
                runCatching { was.delete().wait() }
                auth.signInWithCredential(e.updatedCredential ?: credential).wait().user
            }
        } else {
            auth.signInWithCredential(credential).wait().user
        }
        return accountOf(user ?: error("Could not sign in"))
    }

    override suspend fun signOut() = Firebase.auth.signOut()

    override fun needsFreshSignIn(): Boolean {
        val last = Firebase.auth.currentUser?.metadata?.lastSignInTimestamp ?: return true
        return System.currentTimeMillis() - last >= FRESH_MS
    }

    override suspend fun reauthenticate(idToken: String) {
        val user = Firebase.auth.currentUser ?: error("Not signed in")
        user.reauthenticate(GoogleAuthProvider.getCredential(idToken, null)).wait()
    }

    override suspend fun deleteAccount() {
        val user = Firebase.auth.currentUser ?: error("Not signed in")
        eraseData(user.uid)
        try {
            user.delete().wait()
        } catch (_: FirebaseAuthRecentLoginRequiredException) {
            throw FreshSignInNeeded()
        }
    }

    override suspend fun pull(kind: String): List<CloudRecord> {
        val uid = Firebase.auth.currentUser?.uid ?: error("Not signed in")
        // From the phone's copy, which the listener keeps current; it also holds what was just handed over.
        return db.collection("users").document(uid).collection(kind).get(Source.CACHE).wait().documents.map { d ->
            CloudRecord(d.id, JsonObject(d.data.orEmpty().mapValues { json(it.value) }))
        }
    }

    override fun watch(kind: String, onChange: (confirmed: Boolean) -> Unit, onError: () -> Unit): () -> Unit {
        val uid = Firebase.auth.currentUser?.uid ?: run {
            onError()
            return {}
        }
        val registration = db.collection("users").document(uid).collection(kind)
            .addSnapshotListener(MetadataChanges.INCLUDE) { snap, e ->
                if (e != null || snap == null) onError() else onChange(!snap.metadata.isFromCache)
            }
        return { registration.remove() }
    }

    /** Deletes everything kept under an id: sessions, suggested sessions, plans and reports. */
    private suspend fun eraseData(uid: String) {
        val user = db.collection("users").document(uid)
        for (kind in listOf("sessions", "suggestions", "plans", "reports")) {
            val all = user.collection(kind).get().wait().documents
            for (chunk in all.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().wait()
            }
        }
    }

    private fun fields(r: CloudRecord): Map<String, Any?> = r.json.mapValues { plain(it.value) }

    override suspend fun push(kind: String, put: List<CloudRecord>, remove: List<String>) {
        val uid = userId()
        val col = db.collection("users").document(uid).collection(kind)
        for (r in put) col.document(r.id).set(fields(r))
        for (id in remove) col.document(id).delete()
    }

    override suspend fun sendReport(report: CloudRecord) {
        val uid = userId()
        db.collection("users").document(uid).collection("reports").document(report.id).set(fields(report))
    }

    override suspend fun settled() {
        db.waitForPendingWrites().wait()
    }

    override suspend fun erase() {
        eraseData(userId())
        runCatching { Firebase.auth.currentUser?.takeIf { it.isAnonymous }?.delete()?.wait() }
    }
}
