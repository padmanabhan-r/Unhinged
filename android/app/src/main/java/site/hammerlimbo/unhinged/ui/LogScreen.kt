package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.ai.Served
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import site.hammerlimbo.unhinged.core.ClassBlock
import site.hammerlimbo.unhinged.core.CloudProblem
import site.hammerlimbo.unhinged.core.cloudProblemOf
import site.hammerlimbo.unhinged.core.Report
import site.hammerlimbo.unhinged.core.modelInput
import java.util.UUID
import site.hammerlimbo.unhinged.core.ClassEdit
import site.hammerlimbo.unhinged.core.Edit
import site.hammerlimbo.unhinged.core.Learned
import site.hammerlimbo.unhinged.core.Bounds
import site.hammerlimbo.unhinged.core.Limits
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.Question
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.Station
import site.hammerlimbo.unhinged.core.lastWeightFrom
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

/**
 * The Log screen: say what you did, watch it become a route of stations, fix a guess with a tap, save.
 * The route is the confirm sheet; there is no separate dialog.
 */
@Composable
fun LogScreen(
    state: LogState,
    sessions: List<Session>,
    today: LocalDate,
    zone: ZoneId,
    onSave: (Session) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    /** The lines the user has chosen for activities the app did not know. */
    learned: Learned = emptyMap(),
    /** Called when the user says which line an unknown activity rides on, so it is not asked again. */
    onLearn: (String, Line) -> Unit = { _, _ -> },
    /** The model for the parts the rules cannot read, or null with no Firebase. */
    reading: ReadingModel? = null,
    /** Stores a flag on something the model read: kind, reason, input, output, served. */
    onReport: ((Report) -> Unit)? = null,
    /** Keeps what was said about the body, on this phone only. The session id is null for a note saved alone. */
    onNote: ((String, String?) -> Unit)? = null,
    /** Whether the mic is offered: there is a cloud model to write the recording down. */
    voice: Boolean = reading?.available == true,
    /** Whether the person has agreed to recordings being sent to the cloud. Asked once. */
    micAgreed: Boolean = false,
    onMicAgree: () -> Unit = {},
    /** For rendering a state of the mic in a test. */
    micInitial: Mic = Mic.IDLE,
    /** Keeps a drafted session as the suggested session for its day. Used only while [LogState.draft] is set. */
    onDraft: (site.hammerlimbo.unhinged.core.Suggestion) -> Unit = {},
    /**
     * Asks a model for the app's line about a day off the rails just saved with the line written in code; it takes
     * that line's place when it arrives (AppState.refineQuip).
     */
    onQuip: (Session) -> Unit = {},
) {
    // Days said in the words are read against the day the screen is shown for.
    state.today = today
    val lastWeight = remember(sessions) { lastWeightFrom(sessions) }
    val parts = remember(state.words, today, lastWeight, learned) { state.parts(lastWeight, learned) }
    val scope = rememberCoroutineScope()
    val status = rememberReaderState(reading)

    // The whole line goes to the model once it is finished, in whatever words it was typed or said: on this phone
    // when it has a model, in the cloud when it does not. Finished means Done, the keyboard closed, the mic's words
    // written in, or typing stopped for a while. Until then the rules show what they can read as it is typed, and
    // the model's answer, in one fixed shape, replaces that. A line already read is not asked again.
    val input = state.input
    val keyboardUp = keyboardUp()
    LaunchedEffect(keyboardUp) { if (!keyboardUp) state.finished = true }
    LaunchedEffect(input, reading, status.modelCanRead, state.finished) {
        if (reading == null || !reading.available || !status.modelCanRead || input.isBlank()) return@LaunchedEffect
        val had = state.line?.takeIf { it.input == input }?.state
        if (had is ModelState.Done || had == ModelState.Pending) return@LaunchedEffect
        if (!state.finished) delay(MODEL_PAUSE_MS)
        // For words that cover several days, only the day on the sheet is read.
        val words = state.modelText.trim()
        state.line = LineRead(input, ModelState.Pending)
        // Not tied to this effect: the answer is kept even if the screen recomposes, and dropped if the words moved on.
        scope.launch {
            val answer = try {
                val r = reading.read(words, words, learned, lastWeight)
                ModelState.Done(r.read.orEmpty(), r.served, r.intent)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                ModelState.Failed(cloudProblemOf(e))
            }
            if (state.line?.input == input) state.line = LineRead(input, answer)
        }
    }

    val readWithServed = state.reading(parts)
    val read = readWithServed.map { it.first }
    val servedBy = readWithServed.firstNotNullOfOrNull { it.second }
    val answer = state.current
    val rulesRead = parts.any { it.read.isNotEmpty() }
    val hasWorkout = input.isNotBlank()
    val readingNow = hasWorkout && answer == ModelState.Pending
    // Why nothing is on the route for words that are there: the model could not be asked, or found nothing to log.
    val emptyWhy: String? = when {
        !hasWorkout || read.isNotEmpty() || readingNow -> null
        answer is ModelState.Failed -> when (answer.why) {
            CloudProblem.APP_CHECK -> "Reading in the cloud is paused for now, so this could not be read. Add it by hand below, or try again later."
            CloudProblem.NETWORK -> "Could not reach the cloud. Add it by hand below, or try again with a signal."
            CloudProblem.QUOTA -> "Cloud allowance used up for today. Add it by hand below."
            null -> "Could not read this. Add it by hand below."
        }
        answer is ModelState.Done -> when (answer.intent) {
            site.hammerlimbo.unhinged.core.Intent.QUESTION -> "That reads as a question. This screen logs what you did; Plan suggests what to do next."
            site.hammerlimbo.unhinged.core.Intent.NOTE -> "Nothing to log in that, only how you feel."
            site.hammerlimbo.unhinged.core.Intent.LOG -> "That reads as a workout, but there is nothing to count yet. Add the sets and reps, or the time: chest day 1 hr."
            else -> "No workout found in that. Try: bench 4x8 @60, or badminton 1 hr."
        }
        reading == null || !reading.available -> "No workout found in that. Try: bench 4x8 @60, or badminton 1 hr."
        !status.modelCanRead -> if (status.name.startsWith("OFFLINE")) "Read when there is a signal, or add it by hand below." else "Can not be read right now. Add it by hand below."
        else -> null
    }
    val items = state.itemsServed(readWithServed, learned)
    // Things that are not training ride apart, on a grey line of their own below the route, and are never counted.
    val rails = state.rails(read)
    // Each station is drawn on its own line: a lift on Strength, an activity on the line it rides. The route
    // starts in the colour of its first station, under that line's dial, and changes colour where the line does.
    fun lineOf(it: SheetItem): Line = if (it is SheetItem.Class) it.shown.line else Line.STRENGTH
    val line = items.firstOrNull()?.let(::lineOf)
    val ink = line?.ink ?: Ink.porcelain3
    // What follows the last station carries on in that station's colour.
    val tailInk = items.lastOrNull()?.let(::lineOf)?.ink ?: Ink.porcelain3
    // What still needs a glance: a weight on a lift, or the line of an activity the app does not know.
    fun isOpen(it: SheetItem) = (it is SheetItem.Lift && it.question != null) || (it is SheetItem.Class && it.asking)
    val open = items.count(::isOpen)
    val firstOpen = items.indexOfFirst(::isOpen)
    // What was said about the body: split off the line, shown apart, and kept on this phone only.
    val notes = parts.map { it.note }.filter { it.isNotEmpty() }
    val session = state.build(
        items, read.isNotEmpty(), servedBy = servedBy, said = if (notes.isEmpty()) null else parts.map { it.workout }.filter { it.isNotEmpty() }.joinToString(", "), zone = zone,
        rails = rails.map { it.item }, bodyNote = notes.isNotEmpty(),
    )
    // A line of only things off the rails: saved by itself, with "Save".
    val railsOnly = session != null && session.stations.isEmpty() && session.classes.isEmpty()
    val noteOnly = session == null && notes.isNotEmpty()
    val draft = state.draft
    val draftToday = draft != null && site.hammerlimbo.unhinged.core.daysAhead(draft.day, today) == 0L
    // Lifts on the sheet that beat everything logged before (a first time is not a best: there is nothing to beat).
    // A session being written for a coming day is a plan, not something done, so it has no bests.
    val liftsHere = items.filterIsInstance<SheetItem.Lift>().map { it.shown }.filter { it.name.isNotEmpty() }
    val bests = remember(liftsHere, sessions) {
        if (draft != null) emptySet()
        else site.hammerlimbo.unhinged.core.newBests(
            Session(state.revise?.id ?: "sheet", state.revise?.at ?: Instant.now().toString(), "", Line.STRENGTH, liftsHere),
            sessions,
        ).map { it.lowercase() }.toSet()
    }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val starting = state.revise != null || state.plan != null || draft != null

    // What was just typed lands at the end of the route. While words are going in, the end is kept in view, so
    // each station is seen arriving above the keyboard. Not while a station is open, which would move it away.
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue) {
        if (state.words.isNotBlank() && state.editing == null) scroll.animateScrollTo(scroll.maxValue)
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current

    Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(scroll)) {
            Dials(sessions, line, today, zone)

            if (items.isEmpty() && rails.isEmpty() && !starting) {
                RouteRow(ink, Stop.ORIGIN, minHeight = 150.dp) {
                    Column(Modifier.padding(start = 12.dp, top = 12.dp)) {
                        // Rest days kept by themselves, and what is still to be said about the days named.
                        if (state.saved == null) state.restNote?.let { note ->
                            SlideIn { BasicText(note, Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.bodyBright.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.W700)) }
                        }
                        state.savedMessage(zone)?.let { said ->
                            SlideIn { BasicText(said, Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.bodyBright.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.W700)) }
                        }
                        // The app's line about the day just saved: the one written in code, then a model's in its place.
                        state.quip?.takeIf { it.id == state.saved?.id }?.let { q -> SlideIn { Quip(q) } }
                        if (state.saved == null && state.savedNote) {
                            SlideIn { BasicText("Noted. It stays on this phone.", Modifier.padding(bottom = 10.dp), style = Type.bodyBright.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.W700)) }
                        }
                        BasicText("Type what you did, the way you would text it.", style = Type.body)
                        BasicText("bench 4x8 @60, ohp 3x10 @30", style = Type.words)
                        BasicText("badminton 1 hr, then a 20 min run", style = Type.words)
                    }
                }
            }

            state.revise?.let { r ->
                val day = Instant.parse(r.at).atZone(zone).toLocalDate().format(DATE)
                StartPlate(ink, "Changing $day", r.words.ifEmpty { null }, italic = true, onCancel)
            }
            if (state.plan != null) StartPlate(ink, "Suggested session", "Change anything that went differently, then save.", italic = false, onCancel)
            if (draft != null) StartPlate(
                ink, if (draftToday) "Today's session" else "Tomorrow's session",
                if (draft.from != null) "Change anything, then save." else "Type the session you want, or add lifts and activities below.",
                italic = false, onCancel,
            )

            if (parts.isNotEmpty()) {
                RouteRow(ink, if (starting) Stop.PASS else Stop.ORIGIN) {
                    Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().card().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                        Label(if (state.spoken) (if (LocalShowWhere.current) "You said, written down in the cloud" else "You said") else if (starting) "You added" else "You typed")
                        VSpace(3.dp)
                        BasicText(state.words.trim(), style = Type.words)
                    }
                }
                // Where the reading happens is said only when it limits what can be read, or when asked for.
                if (LocalShowWhere.current || status in LIMITED) RouteRow(ink, Stop.PASS) {
                    Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.phone, Ink.porcelain2, 16.dp, stroke = 2f)
                        HSpace(6.dp)
                        Label(status.text)
                    }
                }
            } else if (!starting && items.isNotEmpty()) {
                RouteRow(ink, Stop.ORIGIN) { Label("Entered by hand", Modifier.padding(start = 26.dp, top = 17.dp, bottom = 14.dp)) }
            }

            items.forEachIndexed { i, item ->
                val dashed = firstOpen != -1 && i >= firstOpen
                val isEditing = state.editing?.first == item.key
                key(item.key) {
                    when (item) {
                        is SheetItem.Lift -> LiftRow(item, Line.STRENGTH.ink, dashed, if (isEditing) state.editing?.second else null, state, onReport, best = !isEditing && item.shown.name.lowercase() in bests)
                        is SheetItem.Class -> ClassRow(item, item.shown.line.ink, dashed, isEditing, state, onLearn)
                    }
                }
            }

            if (notes.isNotEmpty()) {
                key("notes") {
                    RouteRow(tailInk, if (items.isEmpty() && !starting) Stop.NONE else Stop.PASS) {
                        SlideIn {
                            Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().dashedBorder(Ink.ruleLift, 14.dp, 1.dp).padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                                LockLabel(if (notes.size == 1) "Note about your body, kept on this phone" else "Notes about your body, kept on this phone")
                                VSpace(3.dp)
                                for (n in notes) BasicText(n, style = Type.words.copy(color = Ink.porcelain2))
                            }
                        }
                    }
                }
            }

            if (readingNow) {
                key("reading") {
                    RouteRow(tailInk, Stop.OPEN, dashed = true) {
                        Column(Modifier.padding(bottom = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                            Breathing { Label(if (rulesRead) "Checking the whole line" else "Reading", bright = true) }
                        }
                    }
                }
            }
            emptyWhy?.let { why ->
                key("why") {
                    RouteRow(tailInk, Stop.OPEN, dashed = true) {
                        Column(Modifier.padding(bottom = 18.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                            BasicText(why, style = Type.bodyBright)
                        }
                    }
                }
            }

            RouteRow(tailInk, if (items.isEmpty() && !starting) Stop.NONE else Stop.PASS, dashed = firstOpen != -1) {
                AddButtons(Modifier.padding(top = 4.dp, bottom = 18.dp), onLift = { state.addByHand(false) }, onClass = { state.addByHand(true) })
            }

            // Below the route's Add buttons, not inside the route, so the route's own line is never broken by it.
            if (rails.isNotEmpty()) key("rails") { OffRails(rails, onRemove = state::removeRail) }
        }

        Column(Modifier.fillMaxWidth().background(Ink.dock).topRule().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VoiceEntry(
                state, if (draft != null && draft.from == null) "Type the session you want" else if (starting) "Add to this session" else "Say what you did",
                reading = if (voice) reading else null,
                online = !status.name.startsWith("OFFLINE"),
                agreed = micAgreed, onAgree = onMicAgree, initial = micInitial,
            )
            // Which day the sheet is for: the day said and what follows it, or a picker for words that name no day.
            Column(Modifier.animateContentSize(androidx.compose.animation.core.tween(300, easing = Out))) {
                if (state.dayed && (state.multi || state.words.isNotBlank())) DayRow(state)
            }
            // Words that name only rest days, with nothing on the sheet: Save keeps the rest days.
            val restsOnly = draft == null && !noteOnly && state.restsOnly(session != null)
            SavePlate(
                (if (draft != null) (if (draftToday) "Save as today's session" else "Save as tomorrow's session") else if (state.revise != null) "Save changes" else if (noteOnly) "Save note" else state.saveWord(session != null, railsOnly) ?: "Save session") + if (open > 0) ", $open to check" else "",
                Modifier.fillMaxWidth(),
                enabled = if (draft != null) session != null else session != null || noteOnly || restsOnly,
            ) {
                // The keyboard drops away on a save, so the dials are seen taking the session in.
                keyboard?.hide()
                focus.clearFocus()
                // A new best is felt as well as seen.
                if (bests.isNotEmpty() && draft == null && session != null) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm)
                // A drafted session is kept as the one suggested for its day, not as something done. Notes about
                // the body typed with it are still kept, on this phone, with no session.
                if (draft != null) {
                    session?.let { s ->
                        site.hammerlimbo.unhinged.core.draftSuggestion(s.stations, s.classes, draft.day, draft.from)?.let { d ->
                            if (notes.isNotEmpty()) onNote?.invoke(notes.joinToString(", "), null)
                            onDraft(d)
                        }
                    }
                    return@SavePlate
                }
                // A line that is only about the body is kept as a note with no session.
                if (noteOnly) {
                    onNote?.invoke(notes.joinToString(", "), null)
                    state.clearAfterNote()
                }
                if (restsOnly) {
                    state.keepRests(sessions, zone, onSave)
                    return@SavePlate
                }
                // One log per day: a second save on a day that already has a session joins it. Everything after this,
                // the body note's link and the model's line among them, uses the joined session and its id.
                session?.let { state.intoDay(it, sessions, zone) }?.let {
                    onSave(it)
                    if (notes.isNotEmpty()) onNote?.invoke(notes.joinToString(", "), it.id)
                    // For words that cover several days, this also keeps their rest days and puts the next day's words back.
                    state.clearAfterSave(it, noted = notes.isNotEmpty(), sessions = sessions, zone = zone, onSave = onSave)
                    // The line written in code shows at once; a model is asked for one to take its place whenever
                    // the line is new.
                    if (state.asksForLine(it)) onQuip(it)
                }
            }
        }
    }
}

/* ------------------------------------------------------ off the rails */

private val OFF_NAME = androidx.compose.ui.text.TextStyle(fontFamily = Sans, fontWeight = androidx.compose.ui.text.font.FontWeight.W700, fontSize = 18.sp, lineHeight = 24.sp, color = Ink.porcelain2)
private val OFF_COUNT = OFF_NAME.copy(fontFamily = Cond, fontWeight = androidx.compose.ui.text.font.FontWeight.W800, fontFeatureSettings = "tnum, lnum")

/**
 * Things done that are not training, on a grey dashed line of their own: one open station each ("Beer × 3"), never
 * counted, each with Remove. The label sits at the gutter, where the line begins.
 */
@Composable
private fun OffRails(rails: List<RailItem>, onRemove: (String) -> Unit) {
    Column(Modifier.padding(top = 6.dp)) {
        Label("Off the rails", Modifier.padding(start = Gutter, end = 16.dp, top = 10.dp, bottom = 2.dp).semantics { heading() })
        for (r in rails) key(r.key) { OffRailRow(r, onRemove) }
    }
}

@Composable
private fun OffRailRow(r: RailItem, onRemove: (String) -> Unit) {
    val said = r.item.count?.let { "${r.item.name}, $it" } ?: r.item.name
    RouteRow(Ink.porcelain3, Stop.OPEN, dashed = true) {
        SlideIn {
            // 48 dp tall, for Remove, and raised so the name sits level with its station.
            Row(Modifier.offset(y = (-7.5).dp).padding(bottom = 8.dp).heightIn(min = 48.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clearAndSetSemantics { contentDescription = said }, verticalAlignment = Alignment.CenterVertically) {
                    BasicText(r.item.name, Modifier.weight(1f, fill = false), style = OFF_NAME)
                    r.item.count?.let {
                        HSpace(10.dp)
                        BasicText("× $it", style = OFF_COUNT)
                    }
                }
                TextAction("Remove", Modifier.heightIn(min = 48.dp), label = "Take ${r.item.name} off") { onRemove(r.key) }
            }
        }
    }
}

/** The app's line about the day just saved, under the saved message; where it was made, when asked for. */
@Composable
private fun Quip(q: ShownQuip) {
    Column(Modifier.padding(bottom = 10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
        // The model's line takes the place of the one written in code without a jump.
        androidx.compose.animation.Crossfade(q.text, animationSpec = androidx.compose.animation.core.tween(300, easing = Out), label = "quip") { text ->
            BasicText(text, style = Type.body.copy(color = Ink.porcelain))
        }
        if (LocalShowWhere.current) {
            Label(
                when (q.served) {
                    Served.ON_DEVICE -> "Written on this phone"
                    Served.CLOUD -> "Written in the cloud"
                    null -> "Written by the app"
                },
                Modifier.padding(top = 2.dp),
            )
        }
    }
}

/* ------------------------------------------------------------- days */

private val DAY_LINE = androidx.compose.ui.text.TextStyle(fontFamily = Cond, fontWeight = androidx.compose.ui.text.font.FontWeight.W700, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.04.em, color = Ink.porcelain2, fontFeatureSettings = "tnum, lnum")
private val DAY_PICK = DAY_LINE.copy(fontSize = 14.sp, letterSpacing = 0.02.em, color = Ink.porcelain)

/** Which day the sheet is for: the day said, what follows it and the rest days; or, for words naming none, a picker. */
@Composable
private fun DayRow(state: LogState) {
    val line = state.dayLine
    if (line == null) {
        DayPicker(state)
        return
    }
    BasicText(
        buildAnnotatedString {
            line.done?.let { withStyle(SpanStyle(color = Ink.mobility)) { append(it) } }
            withStyle(SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.W800, letterSpacing = 0.08.em, color = Ink.porcelain)) { append(caps(line.now)) }
            append(line.rest)
        },
        Modifier.fillMaxWidth().padding(top = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
        style = DAY_LINE,
    )
}

/** For words that name no day: the day they are kept on, today unless another of the last seven is picked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayPicker(state: LogState) {
    var open by remember { mutableStateOf(false) }
    val options = state.pickable()
    val chosen = state.dayPick ?: options.first().first
    val name = options.firstOrNull { it.first == chosen }?.second ?: options.first().second
    val turn by turnTo(if (open) -90f else 90f)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("For")
            HSpace(4.dp)
            Box(Modifier.press(label = "Day to log for: $name. " + if (open) "Close the days" else "Pick another day", sink = 0.95f) { open = !open }.heightIn(min = 48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                Row(
                    Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(Ink.card).border(1.dp, Ink.ruleLift, RoundedCornerShape(16.dp)).padding(start = 12.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(name, style = DAY_PICK)
                    HSpace(4.dp)
                    Icon(Icons.right, Ink.porcelain2, 14.dp, stroke = 2.6f, modifier = Modifier.graphicsLayer { rotationZ = turn })
                }
            }
        }
        if (open) {
            SlideIn {
                FlowRow(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((day, label) in options) {
                        val on = day == chosen
                        Box(
                            Modifier.press(label = label, role = androidx.compose.ui.semantics.Role.RadioButton, sink = 0.95f) {
                                state.dayPick = if (day == options.first().first) null else day
                                open = false
                            }
                                .semantics { selected = on }
                                .height(48.dp)
                                .clip(ControlShape)
                                .then(if (on) Modifier.background(Ink.porcelain) else Modifier.border(1.dp, Ink.ruleLift, ControlShape))
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(label, style = DAY_PICK.copy(color = if (on) Ink.ground else Ink.porcelain))
                        }
                    }
                }
            }
        }
    }
}

/** A quick turn between two angles. */
@Composable
private fun turnTo(target: Float): androidx.compose.runtime.State<Float> =
    androidx.compose.animation.core.animateFloatAsState(target, androidx.compose.animation.core.tween(200, easing = Out), label = "turn")

@Composable
private fun StartPlate(ink: Color, label: String, text: String?, italic: Boolean, onCancel: () -> Unit) {
    RouteRow(ink, Stop.ORIGIN) {
        Row(Modifier.padding(bottom = 12.dp).fillMaxWidth().card().padding(start = 14.dp, top = 6.dp, bottom = 10.dp, end = 4.dp)) {
            Column(Modifier.weight(1f).padding(top = 6.dp)) {
                Label(label)
                if (text != null) {
                    VSpace(3.dp)
                    BasicText(text, style = if (italic) Type.words else Type.bodyBright.copy(lineHeight = Type.words.lineHeight))
                }
            }
            TextAction("Cancel", onClick = onCancel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddButtons(modifier: Modifier, onLift: () -> Unit, onClass: () -> Unit) {
    WrapRow(modifier) {
        for ((text, action) in listOf("Add a lift" to onLift, "Add an activity" to onClass)) {
            Row(
                Modifier.press(onClick = action).height(48.dp).dashedBorder(Ink.ruleLift, 12.dp).padding(start = 12.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.plus, Ink.porcelain2, 18.dp, stroke = 3.2f, cap = androidx.compose.ui.graphics.StrokeCap.Square)
                HSpace(8.dp)
                BasicText(caps(text), style = Type.button.copy(color = Ink.porcelain2))
            }
        }
    }
}

/* ------------------------------------------------------------ one lift */

@Composable
private fun LiftRow(item: SheetItem.Lift, ink: Color, dashed: Boolean, editing: Field?, state: LogState, onReport: ((Report) -> Unit)?, best: Boolean = false) {
    val s = item.shown
    val q = if (editing != null) null else item.question
    val kgOpen = q == Question.KG_GUESS || q == Question.KG_MISSING
    // The plate stands above the name; the station moves down with the name, so the two stay level.
    val plate = if (best && editing == null) with(androidx.compose.ui.platform.LocalDensity.current) { 16.sp.toDp() } + 7.dp else 0.dp
    RouteRow(ink, if (q != null || s.name.isEmpty()) Stop.OPEN else Stop.STATION, dashed = dashed, ticks = if (s.name.isEmpty()) 0 else s.sets, pulse = best && q == null, lower = plate) {
        if (editing != null) {
            LiftEditor(s, editing, onPatch = { state.patch(item.key, it) }, onDone = { state.closeLift(item, it) }, onRemove = {
                state.patch(item.key) { it.copy(removed = true) }
                state.editing = null
            })
            return@RouteRow
        }
        SlideIn {
            Column(Modifier.padding(bottom = 18.dp)) {
                if (best) BestPlate(Modifier.padding(bottom = 4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(s.name, Modifier.weight(1f).press(label = "${s.name}, change the lift", sink = 0.99f) { state.editing = item.key to Field.NAME }, style = Type.name)
                    Row(
                        Modifier.press(label = if (s.kg == null) "No weight, set one" else "${fmtKg(s.kg)} ${site.hammerlimbo.unhinged.core.weightUnit().word}, change the weight") { state.editing = item.key to Field.KG },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (q == Question.KG_GUESS) { Label("Guess"); HSpace(8.dp) }
                        if (s.kg == null) Label(if (kgOpen) "No weight" else "Bodyweight")
                        else Weight(s.kg, guessed = q == Question.KG_GUESS)
                    }
                }
                // At least 30dp; on a narrow phone the "where it was read" tag and Report wrap under each other, and
                // Change keeps its full width at the end (it is measured before the weighted middle).
                Row(Modifier.heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(fmtWork(s.sets, s.reps, s.seconds), Modifier.press(label = "${fmtWork(s.sets, s.reps, s.seconds)}, change sets and reps") { state.editing = item.key to Field.SETS }, style = Type.work)
                    HSpace(8.dp)
                    if (item.byHand == null && item.served != null) {
                        WrapRow(Modifier.weight(1f), lineGap = 0.dp) {
                            ServedTag(item.served)
                            if (onReport != null) ReportControl({ reason ->
                                onReport(Report(UUID.randomUUID().toString(), Instant.now().toString(), "reading", reason, modelInput(s.source),
                                    "${s.name} ${fmtWork(s.sets, s.reps, s.seconds)}${s.kg?.let { " ${fmtKg(it)} ${unitLabel()}" } ?: ""}",
                                    if (item.served == Served.ON_DEVICE) "on-device" else "cloud"))
                            })
                        }
                    } else if (item.byHand == null && (s.sets == 0 || (s.reps == null && s.seconds == null))) {
                        // No sets × reps to label: the amount, or the reps, were not said.
                        Box(Modifier.weight(1f))
                    } else Label(item.byHand?.label ?: if (s.seconds != null) "Sets × hold" else "Sets × reps", Modifier.weight(1f))
                    TextAction("Change", Modifier.padding(end = 0.dp)) { state.editing = item.key to Field.NAME }
                }
                if (kgOpen) {
                    WeightNotice(
                        s.kg,
                        onYes = { state.patch(item.key) { it.copy(kgChecked = true) } },
                        onChange = { state.editing = item.key to Field.KG },
                        onNone = { state.patch(item.key) { it.copy(kgSet = true, kg = null, kgChecked = true) } },
                    )
                }
            }
        }
    }
}

/** A name board on a station: this lift beats everything logged before it. It pops on as the station does. */
@Composable
fun BestPlate(modifier: Modifier = Modifier) {
    val pop = remember { androidx.compose.animation.core.Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, androidx.compose.animation.core.tween(350, easing = Out)) }
    BasicText(
        caps("New best"),
        modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = (pop.value - 0.6f) / 0.4f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
            .clip(RoundedCornerShape(4.dp)).background(Ink.porcelain).padding(start = 7.dp, end = 7.dp, top = 2.dp, bottom = 1.dp),
        style = Type.label.copy(fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.16.em, fontWeight = androidx.compose.ui.text.font.FontWeight.W800, color = Ink.ground),
    )
}

@Composable
private fun Weight(kg: Double, guessed: Boolean) {
    val text = buildAnnotatedString {
        append(fmtKg(kg))
        withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(" " + unitLabel().uppercase()) }
    }
    BasicText(text, if (guessed) Modifier.dashedBorder(Ink.porcelain, 8.dp).padding(start = 8.dp, end = 8.dp, top = 2.dp) else Modifier, style = Type.kg)
}

/** A raised notice on the route: a question, and the buttons that answer it. */
@Composable
private fun Notice(content: @Composable () -> Unit) {
    SlideIn(delayMs = 80, modifier = Modifier.padding(top = 12.dp)) {
        Box(Modifier.fillMaxWidth().card(Ink.lift, Ink.ruleLift).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) { content() }
    }
}

@Composable
private fun WeightNotice(kg: Double?, onYes: () -> Unit, onChange: () -> Unit, onNone: () -> Unit) {
    Notice {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (kg == null) {
                BasicText("No weight typed.", Modifier.weight(1f), style = Type.bodyBright.copy(fontSize = Type.small.fontSize * 1.07f, lineHeight = Type.small.lineHeight))
                Btn("None", onClick = onNone)
                HSpace(8.dp)
                Btn("Set", filled = true, onClick = onChange)
            } else {
                Column(Modifier.weight(1f)) {
                    BasicText(buildAnnotatedString {
                        append(fmtKg(kg))
                        withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(" " + unitLabel().uppercase() + ",") }
                    }, style = Type.work)
                    BasicText("like last time?", style = Type.bodyBright.copy(fontSize = Type.small.fontSize * 1.07f, lineHeight = Type.small.lineHeight))
                }
                Btn("Yes", filled = true, onClick = onYes)
                HSpace(8.dp)
                Btn("Change", onClick = onChange)
            }
        }
    }
}

@Composable
private fun LinePicker(value: Line?, onPick: (Line) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (line in Line.entries) {
            val on = line == value
            Column(
                Modifier.weight(1f).press(label = "${line.label} line") { onPick(line) }.height(48.dp).clip(ControlShape)
                    .background(if (on) Ink.lift else Ink.well)
                    .border(if (on) 2.dp else 1.dp, if (on) Ink.porcelain else Ink.ruleLift, ControlShape)
                    .padding(start = 6.dp, end = 4.dp, top = 9.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(line.ink))
                VSpace(5.dp)
                BasicText(line.label, maxLines = 1, softWrap = false, style = Type.row.copy(fontSize = Type.small.fontSize * 0.93f, lineHeight = Type.small.lineHeight))
            }
        }
    }
}

/* -------------------------------------------------------------- editor */

@Composable
private fun EditorPlate(content: @Composable () -> Unit) {
    SlideIn(Modifier.padding(bottom = 18.dp)) {
        Column(Modifier.fillMaxWidth().card(Ink.lift, Ink.ruleLift).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun SlideIn(modifier: Modifier, content: @Composable () -> Unit) = SlideIn(0, modifier, content)

@Composable
private fun NameField(label: String, value: String, placeholder: String, focus: Boolean, onChange: (String) -> Unit, onDone: () -> Unit) {
    val requester = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(label)
        BasicTextField(
            value, onChange,
            Modifier.fillMaxWidth().focusRequester(requester).height(48.dp).clip(ControlShape).background(Ink.well).border(1.dp, Ink.ruleLift, ControlShape),
            textStyle = Type.nameField, singleLine = true, cursorBrush = SolidColor(Ink.strength),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            decorationBox = { inner ->
                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) BasicText(placeholder, style = Type.nameField.copy(color = Ink.porcelain2, fontWeight = androidx.compose.ui.text.font.FontWeight.W600))
                    inner()
                }
            },
        )
    }
}

@Composable
private fun EditorRow(label: @Composable () -> Unit, control: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { label() }
        control()
    }
}

@Composable
private fun LiftEditor(s: Station, focus: Field, onPatch: ((Edit) -> Edit) -> Unit, onDone: (String) -> Unit, onRemove: () -> Unit) {
    var name by remember { mutableStateOf(s.name) }
    val timed = s.seconds != null
    fun commit() {
        val typed = name.trim()
        if (typed.isNotEmpty() && !typed.equals(s.name, ignoreCase = true)) onPatch { it.copy(name = typed) }
    }
    EditorPlate {
        NameField("Lift", name, "Which lift?", focus == Field.NAME && s.name.isEmpty(), { name = it }) { commit(); onDone(name.trim()) }
        EditorRow({ Label("Sets") }) { Stepper("sets", s.sets.toDouble(), Bounds.sets) { n -> onPatch { it.copy(sets = (n ?: 1.0).toInt()) } } }
        EditorRow({
            UnitPick(timed, onReps = { onPatch { it.copy(workSet = true, seconds = null, reps = s.reps ?: 10) } }, onTime = { onPatch { it.copy(workSet = true, seconds = s.seconds ?: 30, reps = null) } })
        }) {
            if (timed) Stepper("seconds", s.seconds!!.toDouble(), Bounds.seconds) { n -> onPatch { it.copy(workSet = true, seconds = (n ?: 30.0).toInt(), reps = null) } }
            else Stepper("reps", (s.reps ?: 1).toDouble(), Bounds.reps) { n -> onPatch { it.copy(workSet = true, reps = (n ?: 1.0).toInt(), seconds = null) } }
        }
        val unit = site.hammerlimbo.unhinged.core.weightUnit()
        EditorRow({ Label("Weight ${unit.label}") }) {
            Stepper("weight in ${unit.word}", s.kg?.let { site.hammerlimbo.unhinged.core.weightValue(it) }, if (unit == site.hammerlimbo.unhinged.core.WeightUnit.LB) Bounds.lb else Bounds.kg, empty = "none", decimal = true) { n ->
                onPatch { it.copy(kgSet = true, kg = n?.let { v -> site.hammerlimbo.unhinged.core.toKg(v) }) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Btn("Remove", onClick = onRemove)
            Btn("Done", filled = true, minWidth = 112.dp) { commit(); onDone(name.trim()) }
        }
    }
}

@Composable
private fun UnitPick(timed: Boolean, onReps: () -> Unit, onTime: () -> Unit) {
    Row(Modifier.clip(ControlShape).background(Ink.well).border(1.dp, Ink.ruleLift, ControlShape).padding(2.dp)) {
        for ((text, on, action) in listOf(Triple("Reps", !timed, onReps), Triple("Time", timed, onTime))) {
            Box(
                Modifier.press(label = "Count $text") { action() }.height(32.dp).clip(RoundedCornerShape(9.dp)).background(if (on) Ink.porcelain else Color.Transparent).padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText(caps(text), style = Type.label.copy(color = if (on) Ink.ground else Ink.porcelain2)) }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Double?, limits: Limits, empty: String? = null, decimal: Boolean = false, onSet: (Double?) -> Unit) {
    var text by remember { mutableStateOf<String?>(null) }
    // The value is already in the field's own unit (sets, reps, seconds, or a weight in kg or lb): shown as it is.
    val shown = text ?: value?.let(::fmtNumber) ?: ""
    fun nudge(dir: Int) {
        text = null
        onSet(limits.clamp((value ?: 0.0) + dir * limits.step))
    }
    Row(Modifier.height(48.dp).clip(ControlShape).background(Ink.well).border(1.dp, Ink.ruleLift, ControlShape)) {
        Box(Modifier.press(enabled = value != null && value > limits.min, label = "Less $label") { nudge(-1) }.width(46.dp).height(48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.minus, Ink.porcelain, 18.dp, stroke = 3.2f, cap = androidx.compose.ui.graphics.StrokeCap.Square)
        }
        Box(Modifier.width(1.dp).height(48.dp).background(Ink.ruleLift))
        BasicTextField(
            shown,
            { raw ->
                val t = raw.replace(',', '.').filter { it.isDigit() || it == '.' }.take(6)
                text = t
                if (t.isBlank()) { if (empty != null) onSet(null) }
                else t.toDoubleOrNull()?.let { n -> onSet(limits.clamp(if (decimal) n else Math.round(n).toDouble())) }
            },
            Modifier.width(60.dp).height(48.dp).semantics { contentDescription = label },
            textStyle = Type.stepper.copy(textAlign = TextAlign.Center), singleLine = true, cursorBrush = SolidColor(Ink.strength),
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number, imeAction = ImeAction.Done),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    if (shown.isEmpty() && empty != null) BasicText(caps(empty), style = Type.label)
                    inner()
                }
            },
        )
        Box(Modifier.width(1.dp).height(48.dp).background(Ink.ruleLift))
        Box(Modifier.press(enabled = value == null || value < limits.max, label = "More $label") { nudge(1) }.width(46.dp).height(48.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.plus, Ink.porcelain, 18.dp, stroke = 3.2f, cap = androidx.compose.ui.graphics.StrokeCap.Square)
        }
    }
}

/* ------------------------------------------------------------ one class */

@Composable
private fun ClassRow(item: SheetItem.Class, ink: Color, dashed: Boolean, editing: Boolean, state: LogState, onLearn: (String, Line) -> Unit) {
    val c = item.shown
    val asking = item.asking && !editing
    RouteRow(ink, if (c.name.isEmpty() || asking) Stop.OPEN else Stop.CLASS, dashed = dashed) {
        if (editing) {
            ClassEditor(c, onPatch = { state.patchClass(item.key, it) }, onDone = { state.closeClass(item, it) }, onRemove = {
                state.patchClass(item.key) { it.copy(removed = true) }
                state.editing = null
            })
            return@RouteRow
        }
        SlideIn {
            Column(Modifier.padding(bottom = 18.dp).heightIn(min = 56.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicText(c.name, Modifier.weight(1f).press(label = "${c.name}, change the activity", sink = 0.99f) { state.editing = item.key to Field.NAME }, style = Type.name)
                    if (c.minutes == 0) {
                        Label(fmtClassTime(c.minutes), Modifier.press(label = "Time not known, add the time") { state.editing = item.key to Field.NAME })
                    } else {
                        BasicText(buildAnnotatedString {
                            append("${c.minutes}")
                            withStyle(SpanStyle(fontSize = Type.label.fontSize, letterSpacing = Type.label.letterSpacing, fontWeight = Type.label.fontWeight, color = Ink.porcelain2)) { append(" MIN") }
                        }, Modifier.press(label = "${c.minutes} minutes, change the time") { state.editing = item.key to Field.NAME }, style = Type.kg)
                    }
                }
                Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (item.byHand == null && item.served != null && !asking) ServedTag(item.served, Modifier.weight(1f))
                    else Label(item.byHand?.label ?: if (asking) "New to the app" else "${c.line.label} line", Modifier.weight(1f))
                    TextAction("Change") { state.editing = item.key to Field.NAME }
                }
                if (asking) {
                    Notice {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            BasicText(buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.W800)) { append(c.name) }
                                append(" is new to the app. Which line is it on?")
                            }, style = Type.bodyBright.copy(fontSize = Type.small.fontSize * 1.07f, lineHeight = Type.small.lineHeight))
                            LinePicker(null) { line ->
                                state.patchClass(item.key) { it.copy(line = line) }
                                onLearn(c.name, line)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassEditor(c: ClassBlock, onPatch: ((ClassEdit) -> ClassEdit) -> Unit, onDone: (String) -> Unit, onRemove: () -> Unit) {
    var name by remember { mutableStateOf(c.name) }
    fun commit() {
        val typed = name.trim()
        if (typed.isNotEmpty() && !typed.equals(c.name, ignoreCase = true)) onPatch { it.copy(name = typed) }
    }
    EditorPlate {
        NameField("Activity", name, "What did you do?", c.name.isEmpty(), { name = it }) { commit(); onDone(name.trim()) }
        EditorRow({ Label("Minutes") }) { Stepper("minutes", c.minutes.toDouble(), Bounds.minutes) { n -> onPatch { it.copy(minutes = (n ?: 45.0).toInt()) } } }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("Line")
            LinePicker(c.line) { line -> onPatch { it.copy(line = line) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Btn("Remove", onClick = onRemove)
            Btn("Done", filled = true, minWidth = 112.dp) { commit(); onDone(name.trim()) }
        }
    }
}

/* ----------------------------------------------------------------- dock */

@Composable
fun WordsField(
    value: String,
    placeholder: String,
    onDone: () -> Unit = {},
    /** Puts the cursor here, keyboard up, as the field appears; [onFocused] is called once it has. */
    focus: Boolean = false,
    onFocused: () -> Unit = {},
    onChange: (String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val requester = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) {
        runCatching { requester.requestFocus() }
        keyboard?.show()
        onFocused()
    }
    BasicTextField(
        value, onChange,
        Modifier.fillMaxWidth().heightIn(min = 56.dp, max = 120.dp).focusRequester(requester).clip(CardShape).background(Ink.well).border(1.dp, Ink.ruleLift, CardShape),
        textStyle = Type.field, cursorBrush = SolidColor(Ink.strength),
        // A workout is one line: the keyboard's Done closes it, leaving the route and the save button in view.
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); onDone() }),
        decorationBox = { inner ->
            Box(Modifier.padding(16.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) BasicText(placeholder, style = Type.field.copy(color = Ink.porcelain2))
                inner()
            }
        },
    )
}

/** Whether the on-screen keyboard is showing. Closing it finishes the line being typed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun keyboardUp(): Boolean = WindowInsets.isImeVisible

/** A hairline along the top edge, separating the dock and the navigation from the screen. */
fun Modifier.topRule(): Modifier = this.drawBehind { drawRect(Ink.rule, size = Size(size.width, 1.dp.toPx())) }

/** Reader states that stop a line being read: said whether or not answers show where they were made. */
private val LIMITED = setOf(site.hammerlimbo.unhinged.core.ReaderState.OFFLINE_RULES, site.hammerlimbo.unhinged.core.ReaderState.QUOTA_RULES, site.hammerlimbo.unhinged.core.ReaderState.BLOCKED)

/**
 * How long typing must pause before an unfinished line is sent to the model. Long enough that a pause mid-sentence
 * does not send half a line; a line finished with Done, by closing the keyboard or by the mic goes at once.
 */
private const val MODEL_PAUSE_MS = 2000L

/** Which path read a station the rules could not: shown on the station itself. */
@Composable
private fun ServedTag(served: Served, modifier: Modifier = Modifier) {
    // Hidden unless asked for under Developer details; the space it takes in its row is kept.
    if (!LocalShowWhere.current) {
        Box(modifier)
        return
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (served == Served.ON_DEVICE) Ink.mobility else Ink.cardio))
        HSpace(6.dp)
        Label(if (served == Served.ON_DEVICE) "Read on this phone" else "Read in the cloud")
    }
}

/** Fades its content in and out while something is in progress. */
@Composable
internal fun Breathing(content: @Composable () -> Unit) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "breathe")
    val a by t.animateFloat(1f, 0.45f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(600), androidx.compose.animation.core.RepeatMode.Reverse), label = "alpha")
    Box(Modifier.graphicsLayer { alpha = a }) { content() }
}

