package site.hammerlimbo.unhinged.sync

import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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

// The Firebase side of the cloud copy: anonymous sign-in and Firestore. Touched only when a copy is turned on
// or a report is sent, so nobody who keeps everything on the phone ever gets an id. Firestore keeps its own
// cache on the phone: a record saved with no signal is queued there and sent when the connection returns,
// even after the app has been closed and opened again.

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

class FirestoreCloud : Cloud {
    private val db get() = Firebase.firestore

    /** This phone's id: anonymous, with no name, email or password. Signs in the first time it is needed. */
    private suspend fun userId(): String {
        val auth = Firebase.auth
        return (auth.currentUser ?: auth.signInAnonymously().wait().user ?: error("Could not sign in")).uid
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
        val uid = userId()
        val user = db.collection("users").document(uid)
        for (kind in listOf("sessions", "suggestions", "plans", "reports")) {
            val all = user.collection(kind).get().wait().documents
            for (chunk in all.chunked(400)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().wait()
            }
        }
        runCatching { Firebase.auth.currentUser?.delete()?.wait() }
    }
}
