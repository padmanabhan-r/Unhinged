package site.hammerlimbo.unhinged.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import site.hammerlimbo.unhinged.core.ClassBlock
import site.hammerlimbo.unhinged.core.ClassEdit
import site.hammerlimbo.unhinged.core.Edit
import site.hammerlimbo.unhinged.ai.Served
import site.hammerlimbo.unhinged.core.LastWeight
import site.hammerlimbo.unhinged.core.Part
import site.hammerlimbo.unhinged.core.readParts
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

    /** [served] is set when the model read this lift: which path answered. */
    data class Lift(override val key: String, val shown: Station, val edit: Edit?, override val byHand: ByHand?, val question: Question?, val served: Served? = null) : SheetItem
    /** [asking]: the app does not know this activity, and is asking which line it rides on. */
    data class Class(override val key: String, val shown: ClassBlock, val edit: ClassEdit?, override val byHand: ByHand?, val asking: Boolean, val served: Served? = null) : SheetItem
}

/** What the model made of the whole line. */
sealed interface ModelState {
    data object Pending : ModelState
    /** [intent] is what the model judged the line was for; [read] may be empty when it found nothing to log. */
    data class Done(val read: List<Read>, val served: Served, val intent: site.hammerlimbo.unhinged.core.Intent? = null, val untimed: List<String> = emptyList()) : ModelState
    /** [why] is what the cloud said was wrong, or null when the answer simply did not fit. */
    data class Failed(val why: site.hammerlimbo.unhinged.core.CloudProblem? = null) : ModelState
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
    /** A session being written or changed for a coming day. Saving keeps it as that day's suggested session, not as a log. */
    val draft: Draft? = null,
) {
    var words by mutableStateOf("")
    var editing by mutableStateOf<Pair<String, Field>?>(null)
    var saved by mutableStateOf<Session?>(null)
    /** True after a note about the body was kept with the last save, or by itself. */
    var savedNote by mutableStateOf(false)
    /** True when some of the words were spoken and written down in the cloud. */
    var spoken by mutableStateOf(false)
    /**
     * True once the words are finished: the keyboard's Done, the keyboard closed, or the mic's words written in.
     * The line is then read at once, not after a pause. Typing makes it false again.
     */
    var finished by mutableStateOf(false)
    /** Set to put the cursor in the words field, keyboard up, when the screen opens. Cleared once done. */
    var focus by mutableStateOf(false)
    private val edits = mutableStateMapOf<String, Edit>()
    private val classEdits = mutableStateMapOf<String, ClassEdit>()
    private val added = mutableStateListOf<Pair<String, Boolean>>() // key, isClass
    private var nextId = 0

    fun read(lastWeight: LastWeight, learned: Learned = emptyMap()): List<Read> = readLine(words, lastWeight, learned)

    /** What the model made of the line, and the exact text it was given (the line with any body note removed). */
    var line by mutableStateOf<LineRead?>(null)

    /** What is sent to the model for the words as they stand: never a body note. */
    val input: String get() = site.hammerlimbo.unhinged.core.modelInput(words.trim())

    /** The model's answer for the words as they stand, or null while there is none. */
    val current: ModelState? get() = line?.takeIf { it.input == input }?.state

    fun parts(lastWeight: LastWeight, learned: Learned = emptyMap()): List<Part> = readParts(words, lastWeight, learned)

    /**
     * The reading: the model's for the whole line once it has answered with something to log; until then, or
     * when it cannot be asked, what the rules read straight away.
     */
    fun reading(parts: List<Part>): List<Pair<Read, Served?>> {
        val m = current
        if (m is ModelState.Done && m.read.isNotEmpty()) return m.read.map { it to m.served }
        return parts.flatMap { p -> p.read.map { it to null } }
    }

    fun items(read: List<Read>, learned: Learned = emptyMap()): List<SheetItem> = itemsServed(read.map { it to null }, learned)

    fun itemsServed(read: List<Pair<Read, Served?>>, learned: Learned = emptyMap()): List<SheetItem> {
        val out = mutableListOf<SheetItem>()
        fun lift(key: String, from: Station, hand: Boolean, served: Served? = null) {
            val e = edits[key]
            if (e?.removed == true) return
            val shown = applyEdit(from, e)
            val by = if (hand) ByHand.ADDED else if (changedByHand(e)) ByHand.CHANGED else null
            out += SheetItem.Lift(key, shown, e, by, if (shown.name.isNotEmpty()) openQuestion(shown, e) else null, served)
        }
        fun cls(key: String, from: ClassBlock, hand: Boolean, served: Served? = null) {
            val e = classEdits[key]
            if (e?.removed == true) return
            val by = if (hand) ByHand.ADDED else if (classChangedByHand(e)) ByHand.CHANGED else null
            val shown = applyClassEdit(from, e, learned)
            out += SheetItem.Class(key, shown, e, by, asking = shown.name.isNotEmpty() && shown.unsure, served = served)
        }
        plan?.lifts?.forEachIndexed { i, l -> lift("plan#$i", l.toStation(), false) }
        draft?.from?.lifts?.forEachIndexed { i, l -> lift("draft#$i", l.toStation(), false) }
        draft?.from?.activities?.forEachIndexed { i, a -> cls("draft-class#$i", ClassBlock(source = "", name = a.name, minutes = a.minutes, line = a.line), false) }
        revise?.stations?.forEachIndexed { i, s -> lift("saved-lift#$i", s, false) }
        revise?.classes?.forEachIndexed { i, c -> cls("saved-class#$i", c, false) }
        read.forEachIndexed { i, (r, served) ->
            val tag = served?.name ?: "rules"
            when (r) {
                is Read.Lift -> lift("${r.station.source}#$tag#$i", r.station, false, served)
                is Read.Class -> cls("${r.block.source}#$tag#$i", r.block, false, served)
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
    fun build(
        items: List<SheetItem>,
        hadReading: Boolean,
        now: Instant = Instant.now(),
        servedBy: Served? = null,
        /** The words about the workout, when something about the body was split off them; null to keep the words as typed. */
        said: String? = null,
    ): Session? {
        val stations = items.filterIsInstance<SheetItem.Lift>().map { it.shown }.filter { it.name.isNotEmpty() }
        val classes = items.filterIsInstance<SheetItem.Class>().map { it.shown }.filter { it.name.isNotEmpty() }
        if (stations.isEmpty() && classes.isEmpty()) return null
        // An activity saved while the app was still unsure of its line keeps the default; the flag is not stored.
        val line = sessionLine(stations, classes)
        // The session keeps the words about the workout. What was said about the body is kept apart, in the
        // private store, so nothing about the body is in a record that could ever be synced.
        val typed = said ?: words.trim()
        return revise?.copy(
            words = listOf(revise.words, typed).filter { it.isNotEmpty() }.joinToString(", "),
            line = line, stations = stations, classes = classes,
        ) ?: Session(
            id = UUID.randomUUID().toString(), at = now.toString(), words = typed, line = line,
            stations = stations, classes = classes,
            readBy = when {
                servedBy == Served.ON_DEVICE -> ReadBy.ON_DEVICE
                servedBy == Served.CLOUD -> ReadBy.CLOUD
                hadReading -> ReadBy.RULES
                else -> ReadBy.MANUAL
            },
        )
    }

    /** After a line that was only about the body was kept as a note. */
    fun clearAfterNote() {
        saved = null
        savedNote = true
        spoken = false
        words = ""
        edits.clear(); classEdits.clear(); added.clear(); line = null
        editing = null
    }

    fun clearAfterSave(session: Session, noted: Boolean = false) {
        saved = session
        savedNote = noted
        spoken = false
        words = ""
        edits.clear(); classEdits.clear(); added.clear(); line = null
        editing = null
    }
}

/** The model's answer and the text it was given, so an answer for words since changed is not shown. */
data class LineRead(val input: String, val state: ModelState)

/** A session being written for [day]: changed from [from], or typed from nothing when [from] is null. */
data class Draft(val from: Suggestion?, val day: java.time.LocalDate)

fun activeLine(items: List<SheetItem>): Line? {
    val stations = items.filterIsInstance<SheetItem.Lift>().map { it.shown }.filter { it.name.isNotEmpty() }
    val classes = items.filterIsInstance<SheetItem.Class>().map { it.shown }.filter { it.name.isNotEmpty() }
    return if (stations.isEmpty() && classes.isEmpty()) null else sessionLine(stations, classes)
}

/**
 * What a saved session holds, line by line: "2 lifts on the Strength line", or "1 lift on Strength and 1 activity on
 * Cardio" when it spans several. The same as savedLine in web/src/lib/saved.ts.
 */
fun savedSummary(s: Session): String {
    val parts = site.hammerlimbo.unhinged.core.Line.entries.mapNotNull { line ->
        val n = if (line == site.hammerlimbo.unhinged.core.Line.STRENGTH) s.stations.size else s.classes.count { it.line == line }
        if (n == 0) null
        else {
            val noun = if (line == site.hammerlimbo.unhinged.core.Line.STRENGTH) (if (n == 1) "lift" else "lifts") else if (n == 1) "activity" else "activities"
            "$n $noun" to line.label
        }
    }
    if (parts.size == 1) return "${parts[0].first} on the ${parts[0].second} line"
    val each = parts.map { "${it.first} on ${it.second}" }
    return if (each.size > 1) each.dropLast(1).joinToString(", ") + " and " + each.last() else ""
}
