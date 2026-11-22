package site.hammerlimbo.unhinged.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A set of records that screens read and write without knowing where they live.
 * The local implementation below keeps them in files; a synced one can replace it.
 */
interface Records<T> {
    /** The records as last known. Emits again after every change. */
    val items: StateFlow<List<T>>

    /** Adds a record, or replaces the one with the same id. */
    fun put(item: T)
    fun remove(id: String)
}

/** Records that may be synced to the user's account. */
class Storage(val sessions: Records<Session>, val suggestions: Records<Suggestion>, val reports: Records<Report>, val plans: Records<Plan>)

/** Records that stay on this device, whatever else is synced. */
class PrivateStorage(val bodyNotes: Records<BodyNote>)

/** Where the text of a set of records is kept: a file on the phone, or memory in a test. */
interface TextStore {
    fun read(key: String): String?
    fun write(key: String, value: String)
}

class MemoryTextStore(seed: Map<String, String> = emptyMap()) : TextStore {
    val data = seed.toMutableMap()
    override fun read(key: String) = data[key]
    override fun write(key: String, value: String) { data[key] = value }
}

/** One file per key. A write goes to a temporary file first, so a crash cannot leave half a file. */
class FileTextStore(private val dir: File) : TextStore {
    override fun read(key: String): String? = File(dir, "$key.json").takeIf { it.exists() }?.readText()

    override fun write(key: String, value: String) {
        dir.mkdirs()
        val tmp = File(dir, "$key.json.tmp")
        tmp.writeText(value)
        if (!tmp.renameTo(File(dir, "$key.json"))) {
            File(dir, "$key.json").writeText(value)
            tmp.delete()
        }
    }
}

private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private class LocalRecords<T>(
    private val store: TextStore,
    private val key: String,
    serializer: KSerializer<T>,
    private val idOf: (T) -> String,
) : Records<T> {
    private val list = ListSerializer(serializer)
    private val state = MutableStateFlow(load())
    override val items: StateFlow<List<T>> = state

    private fun load(): List<T> = try {
        store.read(key)?.let { JSON.decodeFromString(list, it) } ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    private fun commit(next: List<T>) {
        state.value = next
        store.write(key, JSON.encodeToString(list, next))
    }

    @Synchronized
    override fun put(item: T) {
        val cur = state.value
        val i = cur.indexOfFirst { idOf(it) == idOf(item) }
        commit(if (i == -1) cur + item else cur.toMutableList().also { it[i] = item })
    }

    @Synchronized
    override fun remove(id: String) {
        val cur = state.value
        if (cur.any { idOf(it) == id }) commit(cur.filterNot { idOf(it) == id })
    }
}

fun localStorage(store: TextStore) = Storage(
    sessions = LocalRecords(store, "sessions.v2", Session.serializer()) { it.id },
    suggestions = LocalRecords(store, "suggestions.v2", Suggestion.serializer()) { it.id },
    reports = LocalRecords(store, "reports.v1", Report.serializer()) { it.id },
    plans = LocalRecords(store, "plans.v1", Plan.serializer()) { it.id },
)

fun privateStorage(store: TextStore) = PrivateStorage(
    bodyNotes = LocalRecords(store, "private.bodynotes.v1", BodyNote.serializer()) { it.id },
)

private val LEARNED = MapSerializer(String.serializer(), Line.serializer())

/** The lines the user has chosen for activities the app did not know. Asked once, then remembered. */
fun loadLearned(store: TextStore): Learned = try {
    store.read("learned.v1")?.let { JSON.decodeFromString(LEARNED, it) } ?: emptyMap()
} catch (_: Exception) {
    emptyMap()
}

/** Remembers which line an activity rides on. Returns the updated record. */
fun learn(store: TextStore, learned: Learned, name: String, line: Line): Learned {
    val next = learned + (normalise(name) to line)
    store.write("learned.v1", JSON.encodeToString(LEARNED, next))
    return next
}

/** Sessions as the web app stores them, for reading a session saved on the other platform. */
fun decodeSessions(json: String): List<Session> = JSON.decodeFromString(ListSerializer(Session.serializer()), json)
