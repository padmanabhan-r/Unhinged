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
import site.hammerlimbo.unhinged.core.OffRail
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
import site.hammerlimbo.unhinged.core.firstQuip
import site.hammerlimbo.unhinged.core.revisedQuip
import site.hammerlimbo.unhinged.core.changedByHand
import site.hammerlimbo.unhinged.core.classChangedByHand
import site.hammerlimbo.unhinged.core.openQuestion
import site.hammerlimbo.unhinged.core.readLine
import site.hammerlimbo.unhinged.core.sessionLine
import site.hammerlimbo.unhinged.core.toStation
import site.hammerlimbo.unhinged.core.DayPart
import site.hammerlimbo.unhinged.core.DaySplit
import site.hammerlimbo.unhinged.core.atOn
import site.hammerlimbo.unhinged.core.day
import site.hammerlimbo.unhinged.core.dayKey
import site.hammerlimbo.unhinged.core.phraseFor
import site.hammerlimbo.unhinged.core.splitDays
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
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

/** Something that is not training on the sheet ("Beer × 3"), with the key it is taken off by. */
data class RailItem(val key: String, val item: OffRail)

/** The app's line about the session just saved, and where it was made: [served] is null for the line written in code. */
data class ShownQuip(val id: String, val text: String, val served: Served?)

/** What the model made of the whole line. */
sealed interface ModelState {
    data object Pending : ModelState
    /** [intent] is what the model judged the line was for; [read] may be empty when it found nothing to log. */
    data class Done(val read: List<Read>, val served: Served, val intent: site.hammerlimbo.unhinged.core.Intent? = null) : ModelState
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
    /** The day it is, for days said in words. The Log screen sets it to the day it is shown for. */
    var today: LocalDate = LocalDate.now(),
) {
    var words by mutableStateOf("")
    var editing by mutableStateOf<Pair<String, Field>?>(null)
    var saved by mutableStateOf<Session?>(null)
    /** Whether the last save joined a session already logged that day. */
    var joined by mutableStateOf(false)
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
    /** Things off the rails taken off the sheet, by key. */
    private val railsGone = mutableStateListOf<String>()
    /** The app's line about the day just saved: the one written in code at once, a model's when it arrives. */
    var quip by mutableStateOf<ShownQuip?>(null)
    private var nextId = 0

    /* ---------------------------------------------------------- days */

    // A line can name earlier days and rest days ("rested Monday, Saturday bench 4x8 @60, Sunday 5k"): it is split
    // into days, and the sheet holds one day at a time, the oldest first. Not while changing a session or a plan.

    /** Whether days said in the words are read: only for a normal log. */
    val dayed: Boolean get() = revise == null && plan == null && draft == null

    private var splitFor: Pair<String, LocalDate>? = null
    private var splitDone: DaySplit? = null

    /** The words split into days, or null while changing a session, starting a plan or drafting a day's session. */
    val split: DaySplit?
        get() {
            if (!dayed) return null
            val key = words to today
            if (key != splitFor) {
                splitDone = splitDays(words, today)
                splitFor = key
            }
            return splitDone
        }

    /** Whether the words name a day: the sheet is then for the oldest day named. */
    val multi: Boolean get() = split?.named == true

    /** The day on the sheet, for words that name days; null when they name only rest days, or none. */
    val active: DayPart? get() = if (multi) split?.parts?.firstOrNull() else null

    /** What the rules read and the session keeps: the oldest named day's words without the day, or the words as they are. */
    val readText: String get() = if (multi) active?.text.orEmpty() else words

    /** What the model reads: a line about one day exactly as typed, else the oldest named day's words. */
    val modelText: String get() = site.hammerlimbo.unhinged.core.readingText(split, words)

    /** A day picked by hand for a line that names none, as YYYY-MM-DD; null for today. Reset after a save. */
    var dayPick by mutableStateOf<String?>(null)

    /** The day the session is kept on, as YYYY-MM-DD, or null for now. */
    val forDay: String? get() = active?.day ?: if (dayed) dayPick else null

    /** What the last save kept beyond the session: rest days, and the days still to be said. */
    var restNote by mutableStateOf<String?>(null)

    /** The day saved just before the next day's words were put back in the box, as YYYY-MM-DD. */
    var lastDay by mutableStateOf<String?>(null)

    /** Whether Save keeps only rest days: the words name rest days and there is nothing on the sheet. */
    fun restsOnly(hasSession: Boolean): Boolean = !hasSession && multi && split?.rests.orEmpty().isNotEmpty()

    /**
     * What Save says for a normal log: the rest days it keeps, just "Save" for a day of only things off the rails
     * ([railsOnly]), or the earlier day it saves on; null for the usual words.
     */
    fun saveWord(hasSession: Boolean, railsOnly: Boolean = false): String? {
        val day = forDay
        val earlier = day != null && day != dayKey(today)
        return when {
            restsOnly(hasSession) -> split!!.rests.size.let { if (it == 1) "Save the rest day" else "Save $it rest days" }
            railsOnly && !earlier -> "Save"
            earlier -> "Save ${weekdayOf(day)}"
            else -> null
        }
    }

    /** The line above Save for words that name days: which day is on the sheet, what follows, and the rest days. */
    val dayLine: DayLine?
        get() {
            val s = split?.takeIf { it.named } ?: return null
            val rest = buildString {
                if (s.parts.size > 1) append(" · then ${s.parts.drop(1).joinToString(", ") { shortDay(it.day) }}")
                if (s.rests.isNotEmpty()) append(" · Rest: ${s.rests.joinToString(", ", transform = ::shortDay)}")
                if (s.empty.isNotEmpty()) append(" · Nothing to log yet for ${s.empty.joinToString(", ", transform = ::shortDay)}")
            }
            return DayLine(lastDay?.let { "${longDay(it)} saved. " }, active?.let { longDay(it.day) } ?: "Rest days", rest)
        }

    /** The days a line that names none can be kept on: today and the six before it, newest first, with their names. */
    fun pickable(): List<Pair<String, String>> = (0L until 7L).map { i ->
        val d = dayKey(today.minusDays(i))
        d to when (i) { 0L -> "Today"; 1L -> "Yesterday"; else -> longDay(d) }
    }

    /**
     * Keeps a rest record for each of [days] not already kept as rest; returns the days kept as rest. A day that
     * already has training logged is not a rest day ("skipped the gym" said on a day with a run already saved).
     */
    private fun saveRests(days: List<String>, sessions: List<Session>, zone: ZoneId, now: Instant, onSave: (Session) -> Unit): List<String> {
        val kept = sessions.filter { it.rest }.map { dayKey(it.day(zone)) }.toSet()
        val trained = sessions.filter { !it.rest && (it.stations.isNotEmpty() || it.classes.isNotEmpty()) }.map { dayKey(it.day(zone)) }.toSet()
        val restDays = days.filter { it !in trained }
        for (d in restDays.filter { it !in kept }) {
            onSave(Session(UUID.randomUUID().toString(), atOn(d, today, zone, now, hour = 12), "Rest day", Line.MOBILITY, readBy = ReadBy.MANUAL, rest = true))
        }
        return restDays
    }

    /** Words that name rest days and nothing to log: keeps the rest days, through [onSave]. [sessions] is what is kept already. */
    fun keepRests(sessions: List<Session>, zone: ZoneId, onSave: (Session) -> Unit, now: Instant = Instant.now()) {
        val s = split ?: return
        restNote = restSummary(saveRests(s.rests, sessions, zone, now, onSave), s.empty)
        saved = null
        joined = false
        savedNote = false
        lastDay = null
        reset()
    }

    /** What is said once a session is saved: the day, when it was not today, what it holds, and any rest days kept. */
    fun savedMessage(zone: ZoneId): String? = saved?.let { s ->
        val day = s.day(zone)
        val done = if (joined) "Added to ${if (day == today) "today’s session" else "the session for ${longDay(dayKey(day))}"}"
        else "Saved${if (day == today) "" else " for ${longDay(dayKey(day))}"}"
        "$done. ${savedSummary(s).ifEmpty { "Kept off the rails" }}." +
            (if (savedNote) " Your note stays on this phone." else "") + (restNote?.let { " $it" } ?: "")
    }

    fun read(lastWeight: LastWeight, learned: Learned = emptyMap()): List<Read> = readLine(readText, lastWeight, learned)

    /** What the model made of the line, and the exact text it was given (the line with any body note removed). */
    var line by mutableStateOf<LineRead?>(null)

    /** What is sent to the model for the words as they stand: never a body note. */
    val input: String get() = site.hammerlimbo.unhinged.core.modelInput(modelText.trim())

    /** The model's answer for the words as they stand, or null while there is none. */
    val current: ModelState? get() = line?.takeIf { it.input == input }?.state

    fun parts(lastWeight: LastWeight, learned: Learned = emptyMap()): List<Part> = readParts(readText, lastWeight, learned)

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
                // Not a station: it rides apart, on a line of its own (rails).
                is Read.Other -> {}
            }
        }
        for ((key, isClass) in added) if (isClass) cls(key, blankClass(), true) else lift(key, blankStation(), true)
        return out
    }

    /**
     * Things that are not training: kept on the session, ridden apart on a grey line of their own and never counted;
     * each can be taken off. Those of a saved session being changed come first. A session being written for a coming
     * day has none; one being started from a suggestion keeps what was said with it.
     */
    fun rails(read: List<Read>): List<RailItem> {
        if (draft != null) return emptyList()
        val all = revise?.offRails.orEmpty().mapIndexed { i, r -> RailItem("saved-rail#$i", r) } +
            read.mapIndexedNotNull { i, r -> (r as? Read.Other)?.let { RailItem("${it.item.name}#$i", it.item) } }
        return all.filter { it.key !in railsGone }
    }

    fun removeRail(key: String) { railsGone += key }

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
        /** For keeping the session on an earlier day, at this time of day. */
        zone: ZoneId = ZoneId.systemDefault(),
        /** What is on the sheet that is not training ([rails]): kept on the session, never counted. */
        rails: List<OffRail> = emptyList(),
        /** Whether a note about the body is kept with it: then the app makes no joke beside it. */
        bodyNote: Boolean = false,
    ): Session? {
        val stations = items.filterIsInstance<SheetItem.Lift>().map { it.shown }.filter { it.name.isNotEmpty() }
        val classes = items.filterIsInstance<SheetItem.Class>().map { it.shown }.filter { it.name.isNotEmpty() }
        if (stations.isEmpty() && classes.isEmpty() && rails.isEmpty()) return null
        // An activity saved while the app was still unsure of its line keeps the default; the flag is not stored.
        val line = if (stations.isEmpty() && classes.isEmpty()) null else sessionLine(stations, classes)
        // The session keeps the words about the workout. What was said about the body is kept apart, in the
        // private store, so nothing about the body is in a record that could ever be synced.
        val typed = said ?: readText.trim()
        val base = revise?.copy(
            words = listOf(revise.words, typed).filter { it.isNotEmpty() }.joinToString(", "),
            line = line ?: revise.line, stations = stations, classes = classes,
        ) ?: Session(
            id = UUID.randomUUID().toString(), at = forDay?.let { atOn(it, today, zone, now) } ?: now.toString(), words = typed,
            // A day of only things off the rails rides no line of its own; it is never counted.
            line = line ?: Line.MOBILITY,
            stations = stations, classes = classes,
            readBy = when {
                servedBy == Served.ON_DEVICE -> ReadBy.ON_DEVICE
                servedBy == Served.CLOUD -> ReadBy.CLOUD
                hadReading -> ReadBy.RULES
                else -> ReadBy.MANUAL
            },
        )
        // The app's line about the day: the one written in code at once, a model's when it arrives (never on a
        // touchy day). A saved session being changed keeps its line while the same things are off the rails.
        val first = if (revise != null) revisedQuip(revise, stations, classes, rails, readText, bodyNote) else firstQuip(stations, classes, rails, readText, base.id, bodyNote)
        return base.copy(offRails = rails, quip = if (rails.isNotEmpty()) first else null)
    }

    /**
     * Whether a model is asked for a line to take the place of [session]'s: whenever its line is new, on a new
     * session or a changed one whose things changed.
     */
    fun asksForLine(session: Session): Boolean = session.quip != null && session.quip != revise?.quip

    /**
     * One log per day: [made], about to be saved, joins a session already logged that day in [sessions] (see
     * [site.hammerlimbo.unhinged.core.joinDay]); returns the session to keep and sets [joined]. Not while changing a
     * saved session or writing one for a coming day.
     */
    fun intoDay(made: Session, sessions: List<Session>, zone: ZoneId): Session {
        val j = if (revise != null || draft != null) null else site.hammerlimbo.unhinged.core.joinDay(sessions, made, zone)
        joined = j?.joined == true
        return j?.session ?: made
    }

    private fun reset() {
        spoken = false
        words = ""
        dayPick = null
        edits.clear(); classEdits.clear(); added.clear(); railsGone.clear(); line = null
        editing = null
    }

    /** After a line that was only about the body was kept as a note. */
    fun clearAfterNote() {
        saved = null
        joined = false
        savedNote = true
        restNote = null
        lastDay = null
        reset()
    }

    /**
     * After [session] was saved. The first save of words that cover several days also keeps their rest days, through
     * [onSave], skipping days kept as rest already in [sessions]; then the next day's words go back in the box, already
     * read, and so on until every day is saved.
     */
    fun clearAfterSave(
        session: Session,
        noted: Boolean = false,
        sessions: List<Session> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
        onSave: (Session) -> Unit = {},
        now: Instant = Instant.now(),
    ) {
        val s = split?.takeIf { it.named }
        val later = s?.parts?.drop(1).orEmpty()
        restNote = if (s != null && s.rests.isNotEmpty()) restSummary(saveRests(s.rests, sessions, zone, now, onSave), if (later.isEmpty()) s.empty else emptyList()) else null
        lastDay = if (later.isNotEmpty()) dayKey(session.day(zone)) else null
        saved = session
        quip = session.quip?.let { ShownQuip(session.id, it, null) }
        savedNote = noted
        reset()
        if (later.isNotEmpty()) {
            words = later.joinToString(", ") { "${phraseFor(it.day, today)} ${it.text}" }
            finished = true
        }
    }
}

/** The line above Save for words that name days. */
data class DayLine(
    /** "Saturday 21 Nov saved. ", once the day before this one was saved. */
    val done: String?,
    /** The day on the sheet, "Saturday 21 Nov", or "Rest days" when only rest days are named. */
    val now: String,
    /** What follows: " · then Sun 22 · Rest: Mon 23, Tue 24". */
    val rest: String,
)

private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMM", Locale.UK)
private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE d", Locale.UK)
private val WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.UK)

/** "Saturday 21 Nov", for a day as YYYY-MM-DD. */
fun longDay(day: String): String = LocalDate.parse(day).format(LONG_DAY)

/** "Sat 21". */
fun shortDay(day: String): String = LocalDate.parse(day).format(SHORT_DAY)

/** "Saturday". */
fun weekdayOf(day: String): String = LocalDate.parse(day).format(WEEKDAY)

/** What was kept as rest, and what is still to say. */
fun restSummary(rests: List<String>, empty: List<String>): String? {
    val kept = when {
        rests.isEmpty() -> ""
        rests.size == 1 -> "${longDay(rests[0])} kept as a rest day."
        else -> "Rest days kept: ${rests.joinToString(", ", transform = ::shortDay)}."
    }
    val next = if (empty.isNotEmpty()) "Now say what you did on ${empty.joinToString(" and ", transform = ::longDay)}." else ""
    return listOf(kept, next).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { null }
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
