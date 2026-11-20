package site.hammerlimbo.unhinged.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import site.hammerlimbo.unhinged.core.ClassBlock
import site.hammerlimbo.unhinged.core.ClassEdit
import site.hammerlimbo.unhinged.core.Edit
import site.hammerlimbo.unhinged.core.LastWeight
import site.hammerlimbo.unhinged.core.Learned
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.Question
import site.hammerlimbo.unhinged.core.Read
import site.hammerlimbo.unhinged.core.ReadBy
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Station
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.applyClassEdit
import site.hammerlimbo.unhinged.core.applyEdit
import site.hammerlimbo.unhinged.core.blankClass
import site.hammerlimbo.unhinged.core.blankStation
import site.hammerlimbo.unhinged.core.changedByHand
import site.hammerlimbo.unhinged.core.classChangedByHand
import site.hammerlimbo.unhinged.core.openQuestion
import site.hammerlimbo.unhinged.core.readLine
import site.hammerlimbo.unhinged.core.sessionLine
import site.hammerlimbo.unhinged.core.toStation
import java.time.Instant
import java.util.UUID

enum class ByHand(val label: String) { ADDED("Added by hand"), CHANGED("Changed by hand") }
enum class Field { NAME, SETS, WORK, KG }

/** One row of the confirm sheet: a lift or a class as shown, and where it came from. */
sealed interface SheetItem {
    val key: String
    val byHand: ByHand?

    data class Lift(override val key: String, val shown: Station, val edit: Edit?, override val byHand: ByHand?, val question: Question?) : SheetItem
    /** [asking]: the app does not know this activity, and is asking which line it rides on. */
    data class Class(override val key: String, val shown: ClassBlock, val edit: ClassEdit?, override val byHand: ByHand?, val asking: Boolean) : SheetItem
}

/**
 * Everything the Log screen holds while a session is being put together: the words, what the user
 * changed on top of the reading, and what they added by hand. The same behaviour as web/src/screens/Log.tsx.
 */
class LogState(
    /** A saved session being changed. Its lifts and classes start on the sheet; new words add to it. */
    val revise: Session? = null,
    /** A suggested session being started. Its lifts start on the sheet, to be checked and saved as done. */
    val plan: Suggestion? = null,
) {
    var words by mutableStateOf("")
    var editing by mutableStateOf<Pair<String, Field>?>(null)
    var saved by mutableStateOf<Session?>(null)
    private val edits = mutableStateMapOf<String, Edit>()
    private val classEdits = mutableStateMapOf<String, ClassEdit>()
    private val added = mutableStateListOf<Pair<String, Boolean>>() // key, isClass
    private var nextId = 0

    fun read(lastWeight: LastWeight, learned: Learned = emptyMap()): List<Read> = readLine(words, lastWeight, learned)

    fun items(read: List<Read>, learned: Learned = emptyMap()): List<SheetItem> {
        val out = mutableListOf<SheetItem>()
        fun lift(key: String, from: Station, hand: Boolean) {
            val e = edits[key]
            if (e?.removed == true) return
            val shown = applyEdit(from, e)
            val by = if (hand) ByHand.ADDED else if (changedByHand(e)) ByHand.CHANGED else null
            out += SheetItem.Lift(key, shown, e, by, if (shown.name.isNotEmpty()) openQuestion(shown, e) else null)
        }
        fun cls(key: String, from: ClassBlock, hand: Boolean) {
            val e = classEdits[key]
            if (e?.removed == true) return
            val by = if (hand) ByHand.ADDED else if (classChangedByHand(e)) ByHand.CHANGED else null
            val shown = applyClassEdit(from, e, learned)
            out += SheetItem.Class(key, shown, e, by, asking = shown.name.isNotEmpty() && shown.unsure)
        }
        plan?.lifts?.forEachIndexed { i, l -> lift("plan#$i", l.toStation(), false) }
        revise?.stations?.forEachIndexed { i, s -> lift("saved-lift#$i", s, false) }
        revise?.classes?.forEachIndexed { i, c -> cls("saved-class#$i", c, false) }
        read.forEachIndexed { i, r ->
            when (r) {
                is Read.Lift -> lift("${r.station.source}#$i", r.station, false)
                is Read.Class -> cls("${r.block.source}#$i", r.block, false)
            }
        }
        for ((key, isClass) in added) if (isClass) cls(key, blankClass(), true) else lift(key, blankStation(), true)
        return out
    }

    fun patch(key: String, change: (Edit) -> Edit) { edits[key] = change(edits[key] ?: Edit()) }
    fun patchClass(key: String, change: (ClassEdit) -> ClassEdit) { classEdits[key] = change(classEdits[key] ?: ClassEdit()) }

    fun addByHand(isClass: Boolean) {
        val key = "hand#${nextId++}"
        added += key to isClass
        editing = key to Field.NAME
        saved = null
    }

    /** Closing the lift editor. An added lift that was never named is dropped, not left as an empty station. */
    fun closeLift(item: SheetItem.Lift, typedName: String) {
        if (item.shown.name.isEmpty() && typedName.isEmpty()) patch(item.key) { it.copy(removed = true) }
        else patch(item.key) { it.copy(kgChecked = true) }
        editing = null
    }

    fun closeClass(item: SheetItem.Class, typedName: String) {
        if (item.shown.name.isEmpty() && typedName.isEmpty()) patchClass(item.key) { it.copy(removed = true) }
        editing = null
    }

    /** The session as it would be saved now, or null when there is nothing on the sheet yet. */
    fun build(items: List<SheetItem>, hadReading: Boolean, now: Instant = Instant.now()): Session? {
        val stations = items.filterIsInstance<SheetItem.Lift>().map { it.shown }.filter { it.name.isNotEmpty() }
        val classes = items.filterIsInstance<SheetItem.Class>().map { it.shown }.filter { it.name.isNotEmpty() }
        if (stations.isEmpty() && classes.isEmpty()) return null
        // An activity saved while the app was still unsure of its line keeps the default; the flag is not stored.
        val line = sessionLine(stations, classes)
        val typed = words.trim()
        return revise?.copy(
            words = listOf(revise.words, typed).filter { it.isNotEmpty() }.joinToString(", "),
            line = line, stations = stations, classes = classes,
        ) ?: Session(
            id = UUID.randomUUID().toString(), at = now.toString(), words = typed, line = line,
            stations = stations, classes = classes, readBy = if (hadReading) ReadBy.RULES else ReadBy.MANUAL,
        )
    }

    fun clearAfterSave(session: Session) {
        saved = session
        words = ""
        edits.clear(); classEdits.clear(); added.clear()
        editing = null
    }
}

fun activeLine(items: List<SheetItem>): Line? {
    val stations = items.filterIsInstance<SheetItem.Lift>().map { it.shown }.filter { it.name.isNotEmpty() }
    val classes = items.filterIsInstance<SheetItem.Class>().map { it.shown }.filter { it.name.isNotEmpty() }
    return if (stations.isEmpty() && classes.isEmpty()) null else sessionLine(stations, classes)
}

fun savedSummary(s: Session): String = buildList {
    if (s.stations.isNotEmpty()) add("${s.stations.size} ${if (s.stations.size == 1) "lift" else "lifts"}")
    if (s.classes.isNotEmpty()) add("${s.classes.size} ${if (s.classes.size == 1) "activity" else "activities"}")
}.joinToString(" and ")
