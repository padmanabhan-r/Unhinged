package site.hammerlimbo.unhinged.core

import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

// The cloud copy. The log lives on the phone; a person can also keep a copy in their own private space in
// Firestore, under an anonymous id, so it is not lost with the phone. It is off until they turn it on. This
// file is the part with no Firebase in it: what a record looks like when it is copied, and working out what
// has changed since the last copy. Notes about the body are never copied: they are not in these records, and
// anything that looks like one is removed here again before a record leaves.
// Kept in step with web/src/lib/backup.ts.

private val JSON = Json { encodeDefaults = true }

/** A record as it is handed to the cloud: its id and its fields. */
data class CloudRecord(val id: String, val json: JsonObject)

/**
 * A session as it is copied to the cloud: the words about the workout only. Newer sessions hold nothing about
 * the body; this also cleans ones saved before that, and the fragments each station was read from.
 */
fun sessionForCloud(s: Session): Session = s.copy(
    words = scrubForCloud(s.words),
    stations = s.stations.map { it.copy(source = splitNote(it.source).workout) },
    classes = s.classes.map { it.copy(source = splitNote(it.source).workout) },
)

fun Session.cloudRecord() = CloudRecord(id, JSON.encodeToJsonElement(Session.serializer(), sessionForCloud(this)).jsonObject)
fun Suggestion.cloudRecord() = CloudRecord(id, JSON.encodeToJsonElement(Suggestion.serializer(), this).jsonObject)
fun Plan.cloudRecord() = CloudRecord(id, JSON.encodeToJsonElement(Plan.serializer(), this).jsonObject)

/** A report as it is sent: what the model was given goes through the same cleaning once more. */
fun Report.cloudRecord() = CloudRecord(id, JSON.encodeToJsonElement(Report.serializer(), copy(input = scrubForCloud(input))).jsonObject)

/** Sample data is not the person's own and is never copied. */
fun ownSessions(all: List<Session>) = all.filter { !it.sample }
fun ownSuggestions(all: List<Suggestion>) = all.filter { it.servedBy != ServedBy.SAMPLE }

/** A short fingerprint of a record, to tell whether it changed since it was last copied. */
fun fingerprint(record: CloudRecord): String {
    val text = record.json.toString()
    return "${text.length}.${text.hashCode().toUInt().toString(36)}"
}

/** Records that are new or different from what was last copied, and ids that were copied before and are gone now. */
data class Change(val put: List<CloudRecord>, val remove: List<String>) {
    val isEmpty get() = put.isEmpty() && remove.isEmpty()
}

/** What has to be sent so the cloud copy matches [now], given the fingerprints of what was sent before. */
fun changes(sent: Map<String, String>, now: List<CloudRecord>): Change {
    val ids = now.map { it.id }.toSet()
    return Change(now.filter { sent[it.id] != fingerprint(it) }, sent.keys.filter { it !in ids })
}

/** The fingerprints after a change has been handed to Firestore. */
fun afterSending(sent: Map<String, String>, change: Change): Map<String, String> =
    sent - change.remove.toSet() + change.put.associate { it.id to fingerprint(it) }

private val SENT = MapSerializer(String.serializer(), MapSerializer(String.serializer(), String.serializer()))
private const val ON_KEY = "backup.v1"
private const val SENT_KEY = "backup.sent.v1"

/** Whether the person has turned the cloud copy on. Off unless they did. */
fun backupOn(store: TextStore) = store.read(ON_KEY) == "on"
fun setBackupOn(store: TextStore, on: Boolean) = store.write(ON_KEY, if (on) "on" else "off")

/** The fingerprints of what has been copied so far, per kind of record ("sessions", "suggestions"). */
fun loadSent(store: TextStore): Map<String, Map<String, String>> =
    runCatching { store.read(SENT_KEY)?.let { JSON.decodeFromString(SENT, it) } }.getOrNull().orEmpty()

fun saveSent(store: TextStore, sent: Map<String, Map<String, String>>) {
    runCatching { store.write(SENT_KEY, JSON.encodeToString(SENT, sent)) }
}

fun forgetSent(store: TextStore) = store.write(SENT_KEY, "{}")
