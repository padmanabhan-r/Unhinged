package site.hammerlimbo.unhinged.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import site.hammerlimbo.unhinged.core.shouldPlan
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import site.hammerlimbo.unhinged.ai.ReadingModel
import site.hammerlimbo.unhinged.core.BodyNote
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.PrivateStorage
import site.hammerlimbo.unhinged.core.noteFromRules
import site.hammerlimbo.unhinged.core.privateStorage
import site.hammerlimbo.unhinged.core.withModelReading
import site.hammerlimbo.unhinged.core.Session
import site.hammerlimbo.unhinged.core.TextStore
import site.hammerlimbo.unhinged.core.learn
import site.hammerlimbo.unhinged.core.loadLearned
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.sampleSessions
import site.hammerlimbo.unhinged.core.sampleSuggestion
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A page behind a number on Home: a line's, or a lift's (with the line it was opened from, to go back to). */
sealed interface Detail {
    data class OfLine(val line: Line) : Detail
    data class OfLift(val name: String, val line: Line?) : Detail
}

enum class Tab(val label: String, val icon: String) {
    HOME("Home", Icons.home), LOG("Log", Icons.log), PLAN("Plan", Icons.today), HISTORY("History", Icons.history),
}

private val SUMMARY_JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
private const val SUMMARY_KEY = "summary.v1"

/** Where the app is and what it is in the middle of. Survives rotation in the view model. */
class AppState(
    val storage: Storage,
    welcomed: Boolean,
    private val onWelcomed: () -> Unit = {},
    tab: Tab = Tab.HOME,
    /** Where the lines chosen for unknown activities are remembered. */
    private val notes: TextStore = MemoryTextStore(),
    /** The model behind Firebase AI Logic, or null in tests and builds with no Firebase. */
    val reading: ReadingModel? = null,
    /** Notes about the body. Their own store, on this phone only: nothing here is synced or sent anywhere. */
    val private: PrivateStorage = privateStorage(MemoryTextStore()),
    /** The cloud copy of sessions and suggested sessions, off until the person turns it on. Null in tests. */
    val backup: site.hammerlimbo.unhinged.sync.Backup? = null,
    /** The phone's region ("US"), for the weight unit before one is chosen. Null in tests: kilograms. */
    region: String? = null,
) {
    /** Keeps a flag on something a model wrote, and sends it to us so it can be looked at. */
    fun report(r: site.hammerlimbo.unhinged.core.Report) {
        storage.reports.put(r)
        backup?.report(r)
    }

    /**
     * Keeps what was said about the body: saved at once as typed, read by plain code. Call [refineNote] after
     * it to let the on-device model add what it finds.
     */
    fun keepNote(words: String, sessionId: String?): BodyNote {
        val note = noteFromRules(words, java.time.Instant.now(), java.util.UUID.randomUUID().toString(), sessionId)
        private.bodyNotes.put(note)
        return note
    }

    /** When this phone has the on-device model it reads the note too; with no such model nothing is asked. */
    suspend fun refineNote(note: BodyNote) {
        val json = reading?.readNote(note.words) ?: return
        if (private.bodyNotes.items.value.any { it.id == note.id }) private.bodyNotes.put(withModelReading(note, json))
    }

    /** The person says a remembered note no longer bothers them. */
    fun eased(noteId: String) {
        private.bodyNotes.items.value.firstOrNull { it.id == noteId }?.let { private.bodyNotes.put(it.copy(easedAt = java.time.Instant.now().toString())) }
    }

    // Deleting a session deletes its notes; undoing the delete brings them back.
    private val removedNotes = mutableMapOf<String, List<BodyNote>>()

    fun deleteSession(s: Session) {
        val its = private.bodyNotes.items.value.filter { it.sessionId == s.id }
        removedNotes[s.id] = its
        its.forEach { private.bodyNotes.remove(it.id) }
        storage.sessions.remove(s.id)
    }

    /**
     * One log per day for days saved twice before a second save joined the first: the later sessions fold into
     * the first, their notes about the body move with them, and the removed ones go from the cloud copy too.
     */
    fun foldDays(zone: ZoneId) {
        val f = site.hammerlimbo.unhinged.core.foldDays(storage.sessions.items.value, zone)
        if (f.remove.isEmpty()) return
        private.bodyNotes.items.value.filter { it.sessionId in f.into }.forEach { private.bodyNotes.put(it.copy(sessionId = f.into.getValue(it.sessionId!!))) }
        f.put.forEach(storage.sessions::put)
        f.remove.forEach(storage.sessions::remove)
    }

    fun restoreSession(s: Session) {
        removedNotes.remove(s.id)?.forEach(private.bodyNotes::put)
        storage.sessions.put(s)
    }

    /** Whether Settings is open over the current screen. */
    var aiOpen by mutableStateOf(false)

    /** A model's phrasing of the line at the top of Home, kept until the facts behind it change. */
    var summary by mutableStateOf(runCatching { notes.read(SUMMARY_KEY)?.let { SUMMARY_JSON.decodeFromString(site.hammerlimbo.unhinged.core.KeptSummary.serializer(), it) } }.getOrNull())
        private set
    private var askingFor: String? = null

    /**
     * Asks a model to phrase the line at the top of Home from the facts counted in code, when the facts have
     * changed since it last did. With no model to ask, or no answer that fits, the line written by code stays.
     */
    suspend fun refreshSummary(p: site.hammerlimbo.unhinged.core.Progress) {
        val model = reading ?: return
        if (p.empty || !model.available) return
        val facts = site.hammerlimbo.unhinged.core.progressFacts(p)
        val key = site.hammerlimbo.unhinged.core.summaryKey(facts)
        if (summary?.key == key || askingFor == key) return
        askingFor = key
        try {
            val a = model.summarize(facts) ?: return
            val kept = site.hammerlimbo.unhinged.core.KeptSummary(key, a.text, if (a.served == site.hammerlimbo.unhinged.ai.Served.ON_DEVICE) "on-device" else "cloud", java.time.Instant.now().toString())
            notes.write(SUMMARY_KEY, SUMMARY_JSON.encodeToString(site.hammerlimbo.unhinged.core.KeptSummary.serializer(), kept))
            summary = kept
        } finally {
            askingFor = null
        }
    }

    /**
     * Asks a model for the app's line about a day off the rails just saved, written from facts made in code, never the
     * words as typed. The line written in code was saved with it; the model's takes its place when it arrives, but only
     * on the session as it is now, and only while that still holds the line written in code: a session deleted or
     * changed meanwhile stays as the person left it. Launched in the app's scope, so leaving Log does not lose it.
     */
    suspend fun refineQuip(
        s: Session,
        write: suspend (facts: String) -> site.hammerlimbo.unhinged.ai.Answer? = { facts -> reading?.quip(facts) },
    ) {
        val codeLine = s.quip ?: return
        val a = write(site.hammerlimbo.unhinged.core.quipFacts(s.stations, s.classes, s.offRails)) ?: return
        site.hammerlimbo.unhinged.core.lateQuip(storage.sessions.items.value.firstOrNull { it.id == s.id }, codeLine, a.text)?.let(storage.sessions::put)
        log.quip?.takeIf { it.id == s.id }?.let { log.quip = it.copy(text = a.text, served = a.served) }
    }

    /** Shows the plan import with no cloud model, for rendering it in a test. */
    var showPlanImport = false

    /** One plan is in use at a time: a new one, imported or from the coach, takes the place of the old. */
    fun usePlan(p: site.hammerlimbo.unhinged.core.Plan) {
        storage.plans.items.value.forEach { storage.plans.remove(it.id) }
        storage.plans.put(p)
    }

    /**
     * A day of the imported plan set by the person as the session for [forDay]: one session per day, so it takes the
     * place of any other for that day, and the daily writer leaves it alone.
     */
    fun setPlanDay(day: Int, forDay: String) {
        val plan = site.hammerlimbo.unhinged.core.currentPlan(storage.plans.items.value) ?: return
        val s = site.hammerlimbo.unhinged.core.fromPlanDay(plan, day, storage.sessions.items.value, forDay, java.time.Instant.now(), java.util.UUID.randomUUID().toString())
        storage.suggestions.items.value.filter { it.forDay == forDay }.forEach { storage.suggestions.remove(it.id) }
        storage.suggestions.put(s)
    }

    /** The conversation with the coach, kept on this phone. */
    val coach = CoachState(notes)

    /** Whether the coach is open, in place of Plan. Done closes it; it stays open while other tabs are visited. */
    var coaching by mutableStateOf(false)

    /** Shows the coach with no cloud model, for rendering it in a test. */
    var showCoach = false

    /**
     * Asks the coach. It is told the plan in use, the counts of the last four weeks (as the planner is) and only the
     * limits the person shares, made in code from the notes on this phone; never the words of a note.
     */
    suspend fun talk(words: String, online: Boolean, today: LocalDate, zone: ZoneId) {
        val sessions = storage.sessions.items.value
        val plan = site.hammerlimbo.unhinged.core.currentPlan(storage.plans.items.value)
        coach.send(
            words, online, plan,
            context = {
                val own = sessions.filter { !it.sample }
                val offered = site.hammerlimbo.unhinged.core.limitsFrom(site.hammerlimbo.unhinged.core.activeNiggles(private.bodyNotes.items.value, java.time.Instant.now()))
                site.hammerlimbo.unhinged.core.coachContext(plan, site.hammerlimbo.unhinged.core.digest(own.ifEmpty { sessions }, today, zone), offered.filter { it.id in coach.shared }, today)
            },
            ask = { turns, context -> (reading ?: error("Firebase is not configured in this build")).askCoach(turns, context).json },
        )
    }

    /** Applies the plan the coach proposed in turn [index]: it replaces the plan in use, as saving an imported plan does. */
    fun applyCoach(index: Int) = coach.apply(index, ::usePlan)

    /** Opens Settings with the developer details showing, for rendering them in a test. */
    var devOpen = false

    var learned by mutableStateOf(loadLearned(notes))
        private set

    /** Whether the person has agreed to voice recordings being sent to the cloud to be written down. Asked once. */
    /** Whether answers say where they were made. Off unless switched on under Developer details. */
    var showWhere by mutableStateOf(notes.read("showWhere.v1") == "yes")
        private set

    /** Kilograms or pounds: kept from before, else from the phone's region. Every weight is stored in kilograms. */
    var weightUnit by mutableStateOf(
        (notes.read("unit.v1")?.let { k -> site.hammerlimbo.unhinged.core.WeightUnit.entries.firstOrNull { it.label == k } }
            ?: site.hammerlimbo.unhinged.core.unitForRegion(region)).also { site.hammerlimbo.unhinged.core.Units.current = it },
    )
        private set

    fun chooseWeightUnit(unit: site.hammerlimbo.unhinged.core.WeightUnit) {
        notes.write("unit.v1", unit.label)
        site.hammerlimbo.unhinged.core.Units.current = unit
        weightUnit = unit
    }

    fun setShowWhereOn(on: Boolean) {
        notes.write("showWhere.v1", if (on) "yes" else "")
        showWhere = on
    }

    var micAgreed by mutableStateOf(notes.read("mic.v1") == "yes")
        private set

    fun agreeToMic() {
        notes.write("mic.v1", "yes")
        micAgreed = true
    }

    var planning by mutableStateOf(false)
        private set
    var planError by mutableStateOf<String?>(null)
        private set

    /**
     * Writes tomorrow's session in the cloud and stores it, so Plan reads it with no signal. When the cloud cannot
     * write it, or writes one that fails our checks, it is written in code from the person's own log.
     */
    suspend fun writeTomorrow(today: LocalDate, zone: ZoneId, auto: Boolean) {
        val model = reading ?: return
        if (planning || !model.available) return
        val sessions = storage.sessions.items.value
        if (sessions.isEmpty()) {
            if (!auto) planError = "Log a session first: tomorrow’s is written from what you do."
            return
        }
        val fromLog = { site.hammerlimbo.unhinged.core.fallbackSuggestion(sessions, today.plusDays(1), java.time.Instant.now()) }
        planning = true
        planError = null
        try {
            val s = model.planTomorrow(sessions, today, zone, site.hammerlimbo.unhinged.core.currentPlan(storage.plans.items.value)) ?: fromLog()
            if (s != null) storage.suggestions.put(s)
            else if (!auto) planError = "That did not come back in a usable shape. Try again in a moment."
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val s = fromLog()
            if (s != null) storage.suggestions.put(s)
            else if (!auto) planError = when (site.hammerlimbo.unhinged.core.cloudProblemOf(e)) {
                site.hammerlimbo.unhinged.core.CloudProblem.QUOTA -> "The free cloud allowance is used up for now. It resets daily."
                site.hammerlimbo.unhinged.core.CloudProblem.APP_CHECK -> "The cloud turned this request down just now. Try again later."
                else -> "Could not reach the cloud. It will try again later, while you are online."
            }
        } finally {
            planning = false
        }
    }

    /** Remembers which line an activity rides on, so it is asked only once. */
    fun learn(name: String, line: Line) {
        learned = learn(notes, learned, name, line)
    }

    var welcomed by mutableStateOf(welcomed || storage.sessions.items.value.isNotEmpty())
        private set
    var tab by mutableStateOf(tab)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    var log by mutableStateOf(LogState())
        private set

    fun go(to: Tab) {
        detail = null
        aiOpen = false
        if (log.revise != null || log.plan != null || log.draft != null) log = LogState()
        status = null
        tab = to
    }

    fun enter(withSample: Boolean, today: LocalDate, zone: ZoneId) {
        onWelcomed()
        if (withSample) {
            sampleSessions(today, zone).forEach(storage.sessions::put)
            storage.suggestions.put(sampleSuggestion(today, zone))
        }
        tab = Tab.HOME
        welcomed = true
    }

    /** A line's page or a lift's page, opened from Home over it; null for Home itself. */
    var detail by mutableStateOf<Detail?>(null)
        private set

    /** Opens a line's page from its dial. */
    fun openLine(line: Line) {
        aiOpen = false
        detail = Detail.OfLine(line)
    }

    /** Opens a lift's page; back returns to the line it was opened from. */
    fun openLift(name: String) {
        detail = Detail.OfLift(name, (detail as? Detail.OfLine)?.line ?: (detail as? Detail.OfLift)?.line)
    }

    /** Back from a page: a lift's goes to its line, a line's to Home. */
    fun detailBack() {
        detail = (detail as? Detail.OfLift)?.line?.let { Detail.OfLine(it) }
    }

    /** A day to open History at, from the week's stations on Home. Cleared once History has scrolled to it. */
    var historyDay by mutableStateOf<LocalDate?>(null)

    fun openDay(day: LocalDate) {
        go(Tab.HISTORY)
        historyDay = day
    }

    /** Whether Home counts its dials up now: only the first time it is shown each day. */
    fun countToday(today: LocalDate): Boolean {
        if (notes.read("counted.v1") == today.toString()) return false
        notes.write("counted.v1", today.toString())
        return true
    }

    /** Whether the tour is open again, from Settings, over the screen the person was on. Nothing is cleared by it. */
    var tourOpen by mutableStateOf(false)
        private set

    fun showTour() {
        tourOpen = true
    }

    /** The tour's Skip: the first time, the person is welcomed and Home opens; opened again, back to where they were. */
    fun skipTour(today: LocalDate, zone: ZoneId) {
        if (tourOpen) tourOpen = false else enter(false, today, zone)
    }

    /** The tour's last page: Log, ready to type. */
    fun tourLog(today: LocalDate, zone: ZoneId) {
        if (!welcomed) enter(false, today, zone)
        tourOpen = false
        logNow()
    }

    /** The tour's page on signing in: Google's sheet, then the tour ends as Skip does. Closing the sheet changes nothing. */
    fun tourSignIn(activity: android.content.Context, today: LocalDate, zone: ZoneId) {
        backup?.signIn(activity) { skipTour(today, zone) }
    }

    /** Opens the confirm step for deleting the account, for rendering it in a test. */
    var deleteOpen = false

    /** Opens Log ready to type: the cursor in the field and the keyboard up. */
    fun logNow() {
        go(Tab.LOG)
        log.focus = true
    }

    /** Opens Log with [words] typed, read at once as if Done had been pressed. */
    fun tryWords(words: String) {
        go(Tab.LOG)
        log = LogState().also {
            it.words = words
            it.finished = true
        }
    }

    /** Opens the Log screen to write the session for [day]: changed from [from], or typed from nothing. */
    fun draft(from: Suggestion?, day: LocalDate) {
        log = LogState(draft = Draft(from, day))
        status = null
        tab = Tab.LOG
    }

    /** Keeps a session the person wrote as the one suggested for its day, in place of any other, and shows it on Plan. */
    fun keepDraft(s: Suggestion) {
        storage.suggestions.items.value.filter { it.forDay == s.forDay && it.id != s.id }.forEach { storage.suggestions.remove(it.id) }
        storage.suggestions.put(s)
        log = LogState()
        tab = Tab.PLAN
    }

    fun removeSample() {
        val sample = storage.sessions.items.value.filter { it.sample }.map { it.id }.toSet()
        private.bodyNotes.items.value.filter { it.sessionId in sample }.forEach { private.bodyNotes.remove(it.id) }
        storage.sessions.items.value.filter { it.sample }.forEach { storage.sessions.remove(it.id) }
        storage.suggestions.items.value.filter { it.servedBy == ServedBy.SAMPLE }.forEach { storage.suggestions.remove(it.id) }
        if (log.plan?.servedBy == ServedBy.SAMPLE || log.revise?.sample == true) log = LogState()
    }

    fun revise(s: Session) {
        log = LogState(revise = s)
        status = null
        tab = Tab.LOG
    }

    fun start(s: Suggestion) {
        log = LogState(plan = s)
        tab = Tab.LOG
    }

    fun save(s: Session) {
        val wasRevision = log.revise != null
        val wasPlan = log.plan != null
        storage.sessions.put(s)
        if (wasRevision) {
            log = LogState()
            status = "Changes saved."
            tab = Tab.HISTORY
        } else if (wasPlan) {
            // The next composition starts a fresh sheet, carrying the "Saved" line.
            log = LogState().also { it.saved = s; it.joined = log.joined }
        }
    }

    fun cancel() = go(if (log.plan != null || log.draft != null) Tab.PLAN else Tab.HISTORY)
}

private val DATE = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(state: AppState, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()) {
    val sessions by state.storage.sessions.items.collectAsState()
    val suggestions by state.storage.suggestions.items.collectAsState()
    val bodyNotes by state.private.bodyNotes.items.collectAsState()
    val plans by state.storage.plans.items.collectAsState()
    val hasSample = sessions.any { it.sample } || suggestions.any { it.servedBy == ServedBy.SAMPLE }
    val scope = rememberCoroutineScope()

    // One log per day, for days saved twice before that was the rule (or brought in from another device).
    LaunchedEffect(sessions) { state.foldDays(zone) }

    // From 5 pm, with something logged: write tomorrow's session without being asked, and again when something is
    // logged after the one the app wrote.
    LaunchedEffect(sessions.size, site.hammerlimbo.unhinged.core.lastLogged(sessions)) {
        if (shouldPlan(suggestions, sessions, java.time.LocalDateTime.now(zone))) state.writeTomorrow(today, zone, auto = true)
    }

    // Whether answers say where they were made, for every screen below. Every weight is shown in the unit in use, so
    // choosing another in Settings draws the screens again.
    androidx.compose.runtime.CompositionLocalProvider(LocalShowWhere provides state.showWhere) {
    androidx.compose.runtime.key(state.weightUnit) {
    // On a tablet the phone layout is kept at a readable width and centred, rather than stretched edge to edge.
    Box(
        Modifier.fillMaxSize()
            .background(Ink.ground)
            .background(Brush.radialGradient(listOf(Ink.bloom, Ink.bloom.copy(alpha = 0f)), center = Offset(120f, 0f), radius = 900f)),
        contentAlignment = Alignment.TopCenter,
    ) {
    Column(
        Modifier.fillMaxHeight().widthIn(max = 600.dp).fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        // First launch, or opened again from Settings: the tour, over everything else.
        if (!state.welcomed || state.tourOpen) {
            // Registered before the tour's own, so the back gesture steps back a page first and leaves the tour last.
            BackHandler(enabled = state.tourOpen) { state.skipTour(today, zone) }
            SlideIn(modifier = Modifier.weight(1f)) {
                val backup = state.backup
                val activity = androidx.compose.ui.platform.LocalContext.current
                TourScreen(
                    onSkip = { state.skipTour(today, zone) },
                    onLog = { state.tourLog(today, zone) },
                    // Offered while signing in is possible and nobody is signed in.
                    account = if (backup != null && backup.canSignIn && backup.account == null) {
                        TourAccount(backup.signingIn, backup.error, onSignIn = { state.tourSignIn(activity, today, zone) })
                    } else null,
                    replay = state.tourOpen,
                    modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars),
                )
            }
            return@Column
        }

        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
            BasicText("Unhinged", Modifier.weight(1f).semantics { heading() }, style = Type.wordmark)
            Label(today.format(DATE), Modifier.padding(bottom = 9.dp))
            Box(
                Modifier.padding(start = 6.dp).press(label = "Settings", sink = 0.92f) { state.aiOpen = !state.aiOpen }
                    .size(40.dp).clip(ControlShape).background(if (state.aiOpen) Ink.porcelain.copy(alpha = 0.08f) else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.gear, if (state.aiOpen) Ink.porcelain else Ink.porcelain2, 22.dp, stroke = 2f) }
        }

        if (hasSample) {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp).fillMaxWidth().heightIn(min = 40.dp).dashedBorder(Ink.porcelain3, 12.dp).padding(start = 12.dp, end = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label("Sample data, not yours", Modifier.weight(1f))
                TextAction("Remove", bright = true, onClick = state::removeSample)
            }
        }

        // The keyboard is allowed for once, by the bottom area below, not by each screen.
        val screen = Modifier.weight(1f)
        if (state.aiOpen) {
            val activity = androidx.compose.ui.platform.LocalContext.current
            SettingsScreen(
                state.reading, onClose = { state.aiOpen = false }, modifier = screen, backup = state.backup, devOpen = state.devOpen,
                onShowWhere = state::setShowWhereOn, onTour = state::showTour, confirmOpen = state.deleteOpen,
                onSignIn = { state.backup?.signIn(activity) },
                onSignOut = { state.backup?.signOut() },
                onDelete = { state.backup?.deleteAccount(activity) },
                sessions = sessions,
                pounds = state.weightUnit == site.hammerlimbo.unhinged.core.WeightUnit.LB,
                onPounds = { state.chooseWeightUnit(if (it) site.hammerlimbo.unhinged.core.WeightUnit.LB else site.hammerlimbo.unhinged.core.WeightUnit.KG) },
            )
            Bottom(state.tab, state::go)
            return@Column
        }
        when (state.tab) {
            Tab.HOME -> {
                val progress = remember(sessions, today) { site.hammerlimbo.unhinged.core.progress(sessions, today, zone) }
                val key = remember(progress) { site.hammerlimbo.unhinged.core.summaryKey(site.hammerlimbo.unhinged.core.progressFacts(progress)) }
                // The line at the top is phrased again only when the facts behind it change, and only while Home is shown.
                LaunchedEffect(key) { state.refreshSummary(progress) }
                // The phone's back gesture leaves a page the way its back arrow does.
                BackHandler(enabled = state.detail != null) { state.detailBack() }
                // Home and the pages behind its numbers. A dial grows into its line's dial and back (shared bounds,
                // 320 ms); everything else cross-fades in 220 ms. With animations off, both are immediate.
                SharedTransitionLayout(screen) {
                    AnimatedContent(
                        state.detail,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
                        label = "detail",
                    ) { d ->
                        CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalShown provides this) {
                            when (d) {
                                null -> {
                                    // The dials count up the first time Home is shown each day, and are drawn still after that.
                                    val count = remember { state.countToday(today) }
                                    HomeScreen(
                                        sessions, suggestions, today, zone, progress,
                                        summary = state.summary?.takeIf { it.key == key },
                                        onLog = { state.go(Tab.LOG) }, onPlan = { state.go(Tab.PLAN) }, modifier = Modifier.fillMaxSize(),
                                        onLogNow = state::logNow, onTry = state::tryWords, onSample = { state.enter(true, today, zone) },
                                        onLine = state::openLine, onDay = state::openDay, count = count,
                                        plan = site.hammerlimbo.unhinged.core.currentPlan(plans),
                                        onPlanDay = { day -> state.setPlanDay(day, today.plusDays(1).toString()) },
                                    )
                                }
                                is Detail.OfLine -> LinePage(d.line, sessions, today, zone, onBack = state::detailBack, onLift = state::openLift, modifier = Modifier.fillMaxSize())
                                is Detail.OfLift -> LiftPage(d.name, sessions, zone, onBack = state::detailBack, modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
            Tab.LOG -> key(state.log) { LogScreen(state.log, sessions, today, zone, onSave = state::save, onCancel = state::cancel, modifier = screen, learned = state.learned, onLearn = state::learn, reading = state.reading, onReport = state::report, onNote = { words, id -> val n = state.keepNote(words, id); scope.launch { state.refineNote(n) } }, micAgreed = state.micAgreed, onMicAgree = state::agreeToMic, onDraft = state::keepDraft, onQuip = { s -> scope.launch { state.refineQuip(s) } }) }
            Tab.PLAN -> {
                val context = androidx.compose.ui.platform.LocalContext.current
                val cloud = state.reading?.available == true
                // The phone's back gesture closes the coach, as Done does.
                BackHandler(enabled = state.coaching) { state.coaching = false }
                // Plan and the coach cross-fade in 220 ms, as Home and the pages behind its numbers do.
                AnimatedContent(state.coaching, screen, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) }, label = "coach") { coaching ->
                    if (coaching) CoachScreen(
                        state.coach, site.hammerlimbo.unhinged.core.currentPlan(plans), bodyNotes, configured = cloud || state.showCoach,
                        onSend = { words -> scope.launch { state.talk(words, isOnline(context), today, zone) } },
                        onApply = state::applyCoach, onClose = { state.coaching = false }, modifier = Modifier.fillMaxSize(),
                    )
                    else TodayScreen(
                        suggestions, sessions, today, zone, onStart = state::start, onLog = { state.go(Tab.LOG) }, modifier = Modifier.fillMaxSize(),
                        onPlan = if (state.reading?.available == true) ({ scope.launch { state.writeTomorrow(today, zone, auto = false) } }) else null,
                        planning = state.planning, planError = state.planError, onReport = state::report,
                        notes = bodyNotes, onAdjust = state.storage.suggestions::put, onEased = state::eased,
                        planBox = if (state.reading?.available == true || state.showPlanImport) ({ m, shown ->
                            val plan = site.hammerlimbo.unhinged.core.currentPlan(plans)
                            // A plan day picked here is for the day of the session shown, else for tomorrow.
                            val forDay = shown?.forDay ?: today.plusDays(1).toString()
                            val whenSaid = if (forDay == today.toString()) "today" else "tomorrow"
                            PlanBox(
                                plan, state.reading, online = true,
                                onSave = state::usePlan,
                                onRemove = { state.storage.plans.remove(it.id) },
                                onReport = state::report, modifier = m, inline = true, next = shown?.lifts,
                                dayPick = plan?.let { p ->
                                    PlanPick("Do this $whenSaid", "Set for $whenSaid", shown?.let { site.hammerlimbo.unhinged.core.setFromDay(p, it) } ?: -1) { day -> state.setPlanDay(day, forDay) }
                                },
                            )
                        }) else null,
                        onEdit = { s -> state.draft(s, LocalDate.parse(s.forDay)) },
                        onType = { day -> state.draft(null, day) },
                        onCoach = if (cloud || state.showCoach) ({ state.coaching = true }) else null,
                    )
                }
            }
            Tab.HISTORY -> HistoryScreen(sessions, today, zone, state.status, onEdit = state::revise, onDelete = state::deleteSession, onRestore = state::restoreSession, modifier = screen, notes = bodyNotes, onDeleteNote = { state.private.bodyNotes.remove(it.id) }, focusDay = state.historyDay, onFocused = { state.historyDay = null })
        }

        Bottom(state.tab, state::go)
    }
    }
    }
    }
}

/**
 * The navigation, with the keyboard sliding up over it. The screen above ends where the taller of the two
 * begins, so the words field sits directly on the keyboard with nothing left empty between them.
 */
@Composable
private fun Bottom(current: Tab, onTab: (Tab) -> Unit) {
    val keyboard = WindowInsets.ime
    Box(
        Modifier.fillMaxWidth().layout { measurable, constraints ->
            val bar = measurable.measure(constraints)
            val height = maxOf(bar.height, keyboard.getBottom(this))
            layout(bar.width, height) { bar.place(0, height - bar.height) }
        },
    ) { NavBar(current, onTab) }
}

@Composable
private fun NavBar(current: Tab, onTab: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Ink.dock).topRule().windowInsetsPadding(WindowInsets.navigationBars).height(72.dp)) {
        for (tab in Tab.entries) {
            val on = tab == current
            val tint = if (on) Ink.porcelain else Ink.porcelain3
            Column(
                Modifier.weight(1f).height(72.dp).press(role = Role.Tab, sink = 0.94f) { onTab(tab) }.semantics { selected = on },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(tab.icon, tint, 24.dp)
                VSpace(6.dp)
                BasicText(caps(tab.label), style = Type.nav.copy(color = tint, fontWeight = if (on) FontWeight.W800 else FontWeight.W700))
            }
        }
    }
}
