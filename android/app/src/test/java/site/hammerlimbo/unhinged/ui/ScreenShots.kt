package site.hammerlimbo.unhinged.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import site.hammerlimbo.unhinged.core.Edit
import site.hammerlimbo.unhinged.core.Group
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.PlannedActivity
import site.hammerlimbo.unhinged.core.PlannedLift
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.Suggestion
import site.hammerlimbo.unhinged.core.day
import site.hammerlimbo.unhinged.core.noteFromRules
import site.hammerlimbo.unhinged.core.privateStorage
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.Storage
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.sampleSessions
import site.hammerlimbo.unhinged.core.sampleSuggestion
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.ui.unit.dp

/**
 * Renders each screen to a PNG on the JVM, with no phone attached, so the look can be checked and
 * compared with the web app. Images are written to app/build/shots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp-420dpi")
class ScreenShots {
    @get:Rule
    val compose = createComposeRule()

    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)

    private fun seeded(): Storage = localStorage(MemoryTextStore()).also { s ->
        sampleSessions(today, zone).forEach { s.sessions.put(it.copy(sample = false)) }
    }

    private fun shoot(name: String, state: AppState, scrolledUp: Boolean = false) {
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.mainClock.advanceTimeBy(2000)
        // The route follows what is typed; scrolled back up, as a person would, the dials show in full.
        if (scrolledUp) {
            compose.onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown() }
            compose.mainClock.advanceTimeBy(1000)
        }
        compose.onRoot().captureRoboImage("build/shots/$name.png")
    }

    /** The first-run tour, moved on to [page] (1 to 4) with Next as a person would. */
    private fun shootTour(name: String, page: Int, state: AppState = AppState(localStorage(MemoryTextStore()), welcomed = false)) {
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.mainClock.advanceTimeBy(1000)
        repeat(page - 1) {
            compose.onNodeWithText("NEXT").performClick()
            compose.mainClock.advanceTimeBy(1000)
        }
        compose.mainClock.advanceTimeBy(2000)
        compose.onRoot().captureRoboImage("build/shots/$name.png")
    }

    @Test
    fun tour1() = shootTour("tour-1", 1)

    @Test
    fun tour2() = shootTour("tour-2", 2)

    @Test
    fun tour3() = shootTour("tour-3", 3)

    @Test
    fun tour4() = shootTour("tour-4", 4, withAccount(localStorage(MemoryTextStore()), welcomed = false))

    /** The last page, on signing in, offered while signing in is possible and nobody is signed in. */
    @Test
    fun tour5() = shootTour("tour-5", 5, withAccount(localStorage(MemoryTextStore()), welcomed = false))

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun tour5LargeFont() = shootTour("tour-5-font130", 5, withAccount(localStorage(MemoryTextStore()), welcomed = false))

    /** A phone with Firebase and Google's sheet stood in for, so the account can be shown. */
    private fun withAccount(storage: Storage, signedIn: Boolean = false, welcomed: Boolean = true): AppState {
        val cloud = site.hammerlimbo.unhinged.sync.FakeCloud(signedIn = if (signedIn) site.hammerlimbo.unhinged.sync.SAM else null)
        val backup = site.hammerlimbo.unhinged.sync.Backup(
            storage, MemoryTextStore(), cloud,
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined),
            google = site.hammerlimbo.unhinged.sync.FakeGoogle(),
        )
        backup.start()
        return AppState(storage, welcomed = welcomed, backup = backup)
    }

    @Test
    fun settingsSignedOut() = shoot("settings-signed-out", withAccount(seeded()).also { it.aiOpen = true })

    @Test
    fun settingsSignedIn() = shoot("settings-signed-in", withAccount(seeded(), signedIn = true).also { it.aiOpen = true })

    @Test
    fun deleteConfirm() = shoot("delete-confirm", withAccount(seeded(), signedIn = true).also { it.aiOpen = true; it.deleteOpen = true })

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun deleteConfirmLargeFont() = shoot("delete-confirm-font130", withAccount(seeded(), signedIn = true).also { it.aiOpen = true; it.deleteOpen = true })

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun tourLargeFont() = shootTour("tour-1-font130", 1)

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun tourLastLargeFont() = shootTour("tour-4-font130", 4)

    /** A small phone: the pictures are taller than the room left, so the page scrolls rather than squeezing them. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-420dpi")
    fun tourSmall() = shootTour("tour-3-small", 3)

    @Test
    fun logTyped() = shoot("log", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "badminton 1 hr, curls 3x12 @12, aerial hoop 40 min"
    })

    @Test
    fun logEmpty() = shoot("log-empty", AppState(seeded(), welcomed = true, tab = Tab.LOG))

    /** Words that cover several days: the sheet holds the oldest, and the day line says what follows and which were rest. */
    @Test
    fun logDays() = shoot("log-days", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "rested monday and tuesday, saturday bench 4x8 @60, sunday 5k run in 28 min"
    })

    /** Saturday saved: Sunday's words are back in the box, already read. */
    @Test
    fun logDaysNext() = shoot("log-days-next", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "Sunday 5k run in 28 min"
        it.log.lastDay = "2026-11-14"
    })

    /** Only rest days, and two days named with nothing said about them yet. */
    @Test
    fun logRestDays() = shoot("log-rest-days", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "I took a break on Tuesday and Monday, but I worked out on Saturday and Sunday"
    })

    /** Words that name no day: the day picker, opened, with an earlier day picked. */
    @Test
    fun logDayPicker() {
        val state = AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
            it.log.words = "bench 4x8 @60, badminton 1 hr"
            it.log.dayPick = "2026-11-18"
        }
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.mainClock.advanceTimeBy(2000)
        compose.onNodeWithContentDescription("Day to log for: Wednesday 18 Nov. Pick another day").performClick()
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/shots/log-day-picker.png")
    }

    @Test
    fun logEditor() = shoot("log-editor", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "bench 4x8 @60, zercher carry 3x20 @40"
        it.log.editing = "bench 4x8 @60#0" to Field.SETS
    })

    @Test
    fun history() = shoot("history", AppState(seeded(), welcomed = true, tab = Tab.HISTORY))

    /** Rest days logged on the two days with nothing else: a short muted card each, with only Delete. */
    @Test
    fun historyRest() = shoot("history-rest", AppState(seeded().also { s ->
        for ((id, day) in listOf("rest-mon" to 16, "rest-fri" to 13)) {
            s.sessions.put(site.hammerlimbo.unhinged.core.Session(id, LocalDate.of(2026, 11, day).atTime(12, 0).atZone(zone).toInstant().toString(), "Rest day", Line.MOBILITY, readBy = site.hammerlimbo.unhinged.core.ReadBy.MANUAL, rest = true))
        }
    }, welcomed = true, tab = Tab.HISTORY).also { it.historyDay = LocalDate.of(2026, 11, 17) })

    /* ---------------------------------------------- off the rails */

    private val beerWords = "I drank a beer, then another, then another one, then 10 push-ups"
    private val pushups = site.hammerlimbo.unhinged.core.Station("10 push-ups", "Push-ups", Group.PUSH, 1, 10, null, null)
    private val beers = site.hammerlimbo.unhinged.core.OffRail("Beer", 3)

    /** The beer line as the model read it: the push-ups on the route, Beer × 3 on the grey line below the Add buttons. */
    @Test
    fun logOffRails() = shoot("log-off-rails", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = beerWords
        it.log.line = LineRead(it.log.input, ModelState.Done(listOf(site.hammerlimbo.unhinged.core.Read.Other(beers), site.hammerlimbo.unhinged.core.Read.Lift(pushups)), site.hammerlimbo.unhinged.ai.Served.ON_DEVICE, site.hammerlimbo.unhinged.core.Intent.LOG))
    })

    /* ---------------------------------------------- a narrow phone (Galaxy S25: 384dp at 108% text) */

    /** Read on the phone, with "where it was read" shown: the tag and Report wrap, and Change keeps its width. */
    @Test
    @Config(qualifiers = "w384dp-h832dp-xxhdpi", fontScale = 1.08f)
    fun logNarrowRead() = shoot("log-narrow-read", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.setShowWhereOn(true)
        it.log.words = "squats 3x10 @20kg, 15 min walk"
        it.log.line = LineRead(
            it.log.input,
            ModelState.Done(
                listOf(site.hammerlimbo.unhinged.core.Read.Lift(site.hammerlimbo.unhinged.core.Station("squats 3x10 @20kg", "Squat", Group.LEGS, sets = 3, reps = 10, kg = 20.0))),
                site.hammerlimbo.unhinged.ai.Served.ON_DEVICE, site.hammerlimbo.unhinged.core.Intent.LOG,
            ),
        )
    })

    /** Nothing typed yet: both Add buttons show, the second on its own line when the first leaves no room. */
    @Test
    @Config(qualifiers = "w384dp-h832dp-xxhdpi", fontScale = 1.08f)
    fun logNarrowEmpty() = shoot("log-narrow-empty", AppState(seeded(), welcomed = true, tab = Tab.LOG))

    /* ---------------------------------------------- named but not counted */

    private val amountWords = "a pull up session, 20x1 pullups, then glute bridges"

    /** A lift named with no numbers, as the model read it: logged as done, "Amount not known", and no weight asked about. */
    @Test
    fun logAmountNotKnown() = shoot("log-amount-not-known", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = amountWords
        it.log.line = LineRead(
            it.log.input,
            ModelState.Done(
                listOf(
                    site.hammerlimbo.unhinged.core.Read.Lift(site.hammerlimbo.unhinged.core.Station("20x1 pullups", "Pull-ups", Group.PULL, 20, 1, null, null)),
                    site.hammerlimbo.unhinged.core.Read.Lift(site.hammerlimbo.unhinged.core.Station("glute bridges", "Glute bridge", Group.LEGS, 0, null, null, null)),
                ),
                site.hammerlimbo.unhinged.ai.Served.ON_DEVICE, site.hammerlimbo.unhinged.core.Intent.LOG,
            ),
        )
    })

    /** An activity named with no time: logged as done, "Time not known" in place of the minutes. */
    @Test
    fun logTimeNotKnown() = shoot("log-time-not-known", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "a 5k run"
        it.log.line = LineRead(
            it.log.input,
            ModelState.Done(
                listOf(site.hammerlimbo.unhinged.core.Read.Class(site.hammerlimbo.unhinged.core.ClassBlock("a 5k run", "Run", 0, Line.CARDIO))),
                site.hammerlimbo.unhinged.ai.Served.ON_DEVICE, site.hammerlimbo.unhinged.core.Intent.LOG,
            ),
        )
    })

    /** Saved: the saved message, and the app's line under it. */
    private fun savedQuip(where: Boolean): AppState {
        val at = today.atTime(21, 30).atZone(zone).toInstant().toString()
        val s = site.hammerlimbo.unhinged.core.Session("beers", at, beerWords, Line.STRENGTH, listOf(pushups), readBy = site.hammerlimbo.unhinged.core.ReadBy.ON_DEVICE, offRails = listOf(beers), quip = "Three beers, ten push-ups. The beers are winning.")
        return AppState(seeded().also { it.sessions.put(s) }, welcomed = true, tab = Tab.LOG).also {
            if (where) it.setShowWhereOn(true)
            it.log.clearAfterSave(s, zone = zone)
            it.log.quip = ShownQuip(s.id, s.quip!!, if (where) site.hammerlimbo.unhinged.ai.Served.ON_DEVICE else null)
        }
    }

    @Test
    fun logSavedQuip() = shoot("log-saved-quip", savedQuip(where = false))

    /** The same, with Developer details' switch on: the line says where it was made. */
    @Test
    fun logSavedQuipWhere() = shoot("log-saved-quip-where", savedQuip(where = true))

    /** A session with things off the rails under its lifts, and a day of only things off the rails, muted. */
    @Test
    fun historyOffRails() = shoot("history-off-rails", AppState(seeded().also { s ->
        val day = LocalDate.of(2026, 11, 17)
        fun at(h: Int) = day.atTime(h, 0).atZone(zone).toInstant().toString()
        s.sessions.put(
            site.hammerlimbo.unhinged.core.Session(
                "pizza", at(19), "bench 4x8 @60, 2 beers and a pizza", Line.STRENGTH,
                listOf(site.hammerlimbo.unhinged.core.Station("bench 4x8 @60", "Bench press", Group.PUSH, 4, 8, null, 60.0)),
                readBy = site.hammerlimbo.unhinged.core.ReadBy.CLOUD,
                offRails = listOf(site.hammerlimbo.unhinged.core.OffRail("Beer", 2), site.hammerlimbo.unhinged.core.OffRail("Pizza", null)),
                quip = "2 beers and pizza, 32 reps. The beers are winning.",
            ),
        )
        s.sessions.put(
            site.hammerlimbo.unhinged.core.Session(
                "beers-only", at(22), "a beer, another, another one", Line.MOBILITY, readBy = site.hammerlimbo.unhinged.core.ReadBy.ON_DEVICE,
                offRails = listOf(beers), quip = "3 beers logged. No training to report. The rails are officially off.",
            ),
        )
    }, welcomed = true, tab = Tab.HISTORY).also { it.historyDay = LocalDate.of(2026, 11, 17) })

    /** Yesterday's bench beat everything before it: its New best plate stays on the History card. */
    @Test
    fun historyNewBest() = shoot("history-new-best", AppState(seeded(), welcomed = true, tab = Tab.HISTORY).also { it.historyDay = today.minusDays(1) })

    @Test
    fun home() = shoot("home", AppState(seeded(), welcomed = true))

    @Test
    fun homeEmpty() = shoot("home-empty", AppState(localStorage(MemoryTextStore()), welcomed = true))

    /** All of the empty Home on a tall screen, down to what it will say once something is logged. */
    @Test
    @Config(qualifiers = "w412dp-h1900dp-420dpi")
    fun homeEmptyFull() = shoot("home-empty-full", AppState(localStorage(MemoryTextStore()), welcomed = true))

    /** A narrow phone with the font set large: the two cards stack. */
    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun homeEmptyLargeFont() = shoot("home-empty-font130", AppState(localStorage(MemoryTextStore()), welcomed = true))

    /** First launch with the sample data: Home opens, with the sample labelled. */
    @Test
    fun homeSample() = shoot("home-sample", AppState(localStorage(MemoryTextStore()), welcomed = false).also { it.enter(true, today, zone) })

    /** The sample, with a line's page opened from its dial (and a lift's from the line's). */
    private fun sampleAt(prepare: (AppState) -> Unit = {}) = AppState(localStorage(MemoryTextStore()), welcomed = false).also {
        it.enter(true, today, zone)
        prepare(it)
    }

    @Test
    fun lineStrength() = shoot("line-strength", sampleAt { it.openLine(Line.STRENGTH) })

    @Test
    fun lineStrengthScrolled() {
        val state = sampleAt { it.openLine(Line.STRENGTH) }
        compose.mainClock.autoAdvance = true
        compose.setContent { App(state, today, zone) }
        compose.mainClock.advanceTimeBy(2000)
        // Down past the hero and the parts of the body, to push and pull and the weeks.
        compose.onAllNodes(hasScrollAction())[0].performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f, durationMillis = 600) }
        compose.mainClock.advanceTimeBy(2000)
        compose.onRoot().captureRoboImage("build/shots/line-strength-scrolled.png")
    }

    @Test
    fun lineSportLastWeek() = shoot("line-sport-lastweek", sampleAt { it.openLine(Line.SPORT) })

    @Test
    fun liftBench() = shoot("lift-bench", sampleAt { it.openLine(Line.STRENGTH); it.openLift("Bench press") })

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun lineStrengthLargeFont() = shoot("line-strength-font130", sampleAt { it.openLine(Line.STRENGTH) })

    /** A lift that beats everything before it: the New best plate on its station. */
    @Test
    fun logNewBest() = shoot("log-new-best", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "bench 5x5 @65, rows 4x10 @50"
    })

    /** Plan with the sample's session and the ways to change it. */
    @Test
    fun plan() = shoot("plan", AppState(localStorage(MemoryTextStore()), welcomed = false).also {
        it.enter(true, today, zone)
        it.showPlanImport = true
        it.go(Tab.PLAN)
    })

    /** The whole of Plan on a tall screen, down to the ways to change it, the coach first. */
    @Test
    @Config(qualifiers = "w412dp-h1900dp-420dpi")
    fun planFull() = shoot("plan-full", AppState(localStorage(MemoryTextStore()), welcomed = false).also {
        it.enter(true, today, zone)
        it.showPlanImport = true
        it.showCoach = true
        it.go(Tab.PLAN)
    })

    /** A week heavy on one side: what Home flags. */
    @Test
    fun homeNeedsAttention() = shoot("home-attention", AppState(localStorage(MemoryTextStore()).also { s ->
        for (d in 16..19) {
            val at = LocalDate.of(2026, 11, d).atTime(10, 0).atZone(zone).toInstant().toString()
            s.sessions.put(site.hammerlimbo.unhinged.core.Session("b$d", at, "bench 4x8 @60", Line.STRENGTH, site.hammerlimbo.unhinged.core.readShorthand("bench 4x8 @60")))
        }
    }, welcomed = true))

    /** The sample's session opened to be changed: its lifts on the sheet, saved as the session for its day. */
    @Test
    fun planDraft() = shoot("plan-draft", AppState(localStorage(MemoryTextStore()), welcomed = false).also {
        it.enter(true, today, zone)
        val s = it.storage.suggestions.items.value.single()
        it.draft(s, LocalDate.parse(s.forDay))
    })

    @Test
    fun settings() = shoot("settings", AppState(seeded(), welcomed = true).also { it.aiOpen = true })

    @Test
    fun settingsDeveloper() = shoot("settings-dev", AppState(seeded(), welcomed = true).also { it.aiOpen = true; it.devOpen = true })

    /** A narrow phone with the font set large, as on the Galaxy S25 where the old settings broke. */
    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun settingsLargeFont() = shoot("settings-font130", AppState(seeded(), welcomed = true).also { it.aiOpen = true })

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun settingsDeveloperLargeFont() = shoot("settings-dev-font130", AppState(seeded(), welcomed = true).also { it.aiOpen = true; it.devOpen = true })

    @Test
    @Config(qualifiers = "w360dp-h780dp-420dpi", fontScale = 1.3f)
    fun homeLargeFont() = shoot("home-font130", AppState(seeded(), welcomed = true))

    @Test
    fun logWithNote() = shoot("log-note", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "squat 5x5 @80 left knee felt twingy on the way down, bench 4x8 @60 felt heavy, weighed 72.4"
    })

    /** A session written for tomorrow, with a note about a knee from yesterday: two lifts and the run are marked. */
    private fun withKnee(tab: Tab): AppState {
        val storage = seeded()
        val private = privateStorage(MemoryTextStore())
        val at = today.minusDays(1).atTime(19, 0).atZone(zone).toInstant()
        val session = storage.sessions.items.value.maxBy { it.at }
        private.bodyNotes.put(noteFromRules("left knee felt twingy on the way down, weighed 72.4", at, "n1", session.id))
        storage.suggestions.put(
            Suggestion(
                id = "sg", forDay = today.toString(), at = at.toString(), servedBy = ServedBy.CLOUD, line = Line.STRENGTH,
                lifts = listOf(PlannedLift("Squat", Group.LEGS, 4, 6, null, 80.0), PlannedLift("Overhead press", Group.PUSH, 3, 8, null, 30.0)),
                why = "Legs and shoulders have rested longest.",
                activities = listOf(PlannedActivity("Run", 20, Line.CARDIO)),
            ),
        )
        // Nothing logged today, so Today shows the session written for today.
        storage.sessions.items.value.filter { it.day(zone) == today }.forEach { storage.sessions.remove(it.id) }
        return AppState(storage, welcomed = true, tab = tab, private = private)
    }

    @Test
    fun todayMarked() = shoot("today-note", withKnee(Tab.PLAN))

    @Test
    fun historyWithNote() = shoot("history-note", withKnee(Tab.HISTORY))

    /** The Log screen by itself with the mic offered, which the app only does when there is a cloud model. */
    private fun shootLog(name: String, mic: Mic, prepare: (LogState) -> Unit = {}) {
        val storage = seeded()
        val state = LogState().also(prepare)
        compose.mainClock.autoAdvance = true
        compose.setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(Ink.ground)) {
                LogScreen(
                    state, storage.sessions.items.value, today, zone, onSave = {}, onCancel = {},
                    reading = site.hammerlimbo.unhinged.ai.ReadingModel(androidx.compose.ui.platform.LocalContext.current),
                    voice = true, micAgreed = mic != Mic.ASK, micInitial = mic,
                )
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        compose.onRoot().captureRoboImage("build/shots/$name.png")
    }

    @Test
    fun micAsksOnce() = shootLog("log-mic-ask", Mic.ASK)

    @Test
    fun micSpoken() = shootLog("log-mic-said", Mic.IDLE) {
        it.words = "bench 4x8 @60, then squats 5x5 @80"
        it.spoken = true
    }

    @Test
    fun todayWithPlan() = shoot("today-plan", AppState(localStorage(MemoryTextStore()), welcomed = true, tab = Tab.PLAN).also {
        it.showPlanImport = true
        it.storage.plans.put(
            site.hammerlimbo.unhinged.core.Plan(
                "p1", "2026-11-20T10:00:00Z", "Upper / Lower, 4 days", "photo",
                listOf(
                    site.hammerlimbo.unhinged.core.PlanDay("Day 1: Upper A", listOf(PlannedLift("Bench press", Group.PUSH, 4, 8), PlannedLift("Barbell row", Group.PULL, 4, 8), PlannedLift("Overhead press", Group.PUSH, 3, 10))),
                    site.hammerlimbo.unhinged.core.PlanDay("Day 2: Lower A", listOf(PlannedLift("Squat", Group.LEGS, 5, 5), PlannedLift("Plank", Group.CORE, 3, null, 60))),
                ),
            ),
        )
    })

    /** For the README and the banner: one session touching two lines, with a weight filled from last time. */
    @Test
    fun logMixed() = shoot("log-mixed", AppState(seeded(), welcomed = true, tab = Tab.LOG).also {
        it.log.words = "bench 4x8 @60, laterals 3x15, badminton 1 hr"
    }, scrolledUp = true)

    /** The three-day plan of a real answer (shared/plan-import-ranges.json), reps the top of each range. */
    private fun rangedPlan(): site.hammerlimbo.unhinged.core.Plan {
        val file = listOf("../../shared", "../shared", "shared").map { java.io.File(it, "plan-import-ranges.json") }.first { it.exists() }
        val answer = kotlinx.serialization.json.Json.parseToJsonElement(file.readText()).let { (it as kotlinx.serialization.json.JsonObject)["answer"] }
        return site.hammerlimbo.unhinged.core.toPlan(answer, "pdf", java.time.Instant.parse("2026-11-24T10:00:00Z"), "r1")!!
    }

    /** PlanBox by itself on the ground, as it sits under "Change the plan". */
    private fun shootPlanBox(name: String, review: site.hammerlimbo.unhinged.core.Plan? = null, plan: site.hammerlimbo.unhinged.core.Plan? = null, next: List<PlannedLift>? = null, dayPick: PlanPick? = null) {
        compose.mainClock.autoAdvance = true
        compose.setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(Ink.ground).padding(16.dp)) {
                PlanBox(plan, reading = null, online = true, onSave = {}, onRemove = {}, onReport = null, review = review, inline = true, next = next, dayPick = dayPick)
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/shots/$name.png")
    }

    /** The plan in use, a day at a time: only Thursday Pull, the day tomorrow's session follows, is open. */
    @Test
    fun planDays() = shootPlanBox("plan-days", plan = rangedPlan(), next = listOf("Face pull", "EZ-bar curl", "Hammer curl").map { PlannedLift(it, null, 3, 12) })

    /** The plan in use with a day to pick: Pull is open, with "Do this tomorrow" under its lifts. */
    @Test
    fun planDaysPick() = shootPlanBox(
        "plan-days-pick", plan = rangedPlan(), next = listOf("Face pull", "EZ-bar curl", "Hammer curl").map { PlannedLift(it, null, 3, 12) },
        dayPick = PlanPick("Do this tomorrow", "Set for tomorrow", set = -1) {},
    )

    /** With nothing planned and a plan in use, Home offers the plan's next day for tomorrow. */
    @Test
    @Config(qualifiers = "w412dp-h1900dp-420dpi")
    fun homePlanNext() = shoot("home-plan-next", AppState(seeded().also { it.plans.put(rangedPlan()) }, welcomed = true))

    /** A plan just read from a PDF: every day open, to be checked against the page. */
    @Test
    @Config(qualifiers = "w412dp-h2400dp-420dpi")
    fun planDaysReview() = shootPlanBox("plan-days-review", review = rangedPlan())

    /**
     * A PDF being read: the card that comes into view the moment it is picked, drawn still at half as with animations
     * off (in a test the moving station would be held at its start, off the line). Read out as a live region.
     */
    @Test
    fun planReading() {
        compose.mainClock.autoAdvance = true
        compose.setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(Ink.ground).padding(16.dp)) {
                ReadingCard(pdf = true, name = "Push Pull Legs, 4 days.pdf", still = true)
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNode(
            androidx.compose.ui.test.hasText("Reading your plan") and
                androidx.compose.ui.test.hasText("A PDF takes about ten seconds.") and
                androidx.compose.ui.test.SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion, androidx.compose.ui.semantics.LiveRegionMode.Polite),
        ).assertExists()
        compose.onRoot().captureRoboImage("build/shots/plan-reading.png")
    }

    /**
     * The coach open in place of Plan, as if there were a cloud model, with notes about a knee and the lower back
     * written an hour ago (so they are remembered whatever the day), and [turns] already said.
     */
    private fun coachState(turns: List<site.hammerlimbo.unhinged.core.CoachTurn> = emptyList(), shared: List<String> = emptyList(), plan: site.hammerlimbo.unhinged.core.Plan? = null): AppState {
        val notes = MemoryTextStore()
        site.hammerlimbo.unhinged.core.keepCoach(notes, turns)
        site.hammerlimbo.unhinged.core.keepShared(notes, shared)
        val private = privateStorage(MemoryTextStore())
        val at = java.time.Instant.now().minusSeconds(3600)
        private.bodyNotes.put(noteFromRules("left knee felt twingy on the way down", at, "n1"))
        private.bodyNotes.put(noteFromRules("lower back stiff after deadlifts", at.minusSeconds(60), "n2"))
        val storage = seeded().also { s -> plan?.let(s.plans::put) }
        return AppState(storage, welcomed = true, tab = Tab.PLAN, notes = notes, private = private).also {
            it.showCoach = true
            it.coaching = true
        }
    }

    /** The coach before anything is said: what it sees, the two limits it may be told (one shared), and four ways in. */
    @Test
    fun coachEmpty() = shoot("coach-empty", coachState(shared = listOf("|lower back")))

    /** A conversation: a change applied, then another proposed, each card saying exactly what changes. */
    @Test
    fun coachConversation() {
        fun plan(id: String, vararg lifts: PlannedLift) = site.hammerlimbo.unhinged.core.Plan(
            id, "2026-11-20T10:00:00Z", "Push Pull Legs", "coach",
            listOf(
                site.hammerlimbo.unhinged.core.PlanDay("Thursday Pull", listOf(PlannedLift("Barbell row", Group.PULL, 4, 8), PlannedLift("Lat pulldown", Group.PULL, 3, 10))),
                site.hammerlimbo.unhinged.core.PlanDay("Saturday Legs", lifts.toList()),
            ),
        )
        val first = plan("p1", PlannedLift("Goblet squat", Group.LEGS, 3, 15), PlannedLift("Romanian deadlift", Group.LEGS, 3, 12), PlannedLift("Leg curl", Group.LEGS, 3, 12))
        val harder = plan("p2", PlannedLift("Leg press", Group.LEGS, 4, 10), PlannedLift("Romanian deadlift", Group.LEGS, 4, 10), PlannedLift("Leg curl", Group.LEGS, 3, 12))
        val core = plan("p3", PlannedLift("Leg press", Group.LEGS, 4, 10), PlannedLift("Romanian deadlift", Group.LEGS, 4, 10), PlannedLift("Leg curl", Group.LEGS, 3, 12), PlannedLift("Plank", Group.CORE, 3, null, 45))
        val u = site.hammerlimbo.unhinged.core.Speaker.USER
        val c = site.hammerlimbo.unhinged.core.Speaker.COACH
        val turns = listOf(
            site.hammerlimbo.unhinged.core.CoachTurn(u, "I want my legs day to be harder"),
            site.hammerlimbo.unhinged.core.CoachTurn(
                c, "Swap the goblet squat for the leg press, which takes more load, and add a set to the Romanian deadlift. Legs have had two sessions in four weeks, so there is room for more.",
                site.hammerlimbo.unhinged.core.Proposal(harder, site.hammerlimbo.unhinged.core.planDiff(first, harder)), applied = true,
            ),
            site.hammerlimbo.unhinged.core.CoachTurn(u, "And my core? I never get to it."),
            site.hammerlimbo.unhinged.core.CoachTurn(
                c, "Finish Saturday Legs with a plank: three holds of 45 seconds, once your legs are done.",
                site.hammerlimbo.unhinged.core.Proposal(core, site.hammerlimbo.unhinged.core.planDiff(harder, core)),
            ),
        )
        shoot("coach-conversation", coachState(turns, shared = listOf("|lower back"), plan = harder))
    }

    /**
     * The opening [at] milliseconds after the app takes it over from the system's, with the mark where the
     * system puts it on this screen.
     */
    private fun shootOpening(name: String, at: Long) {
        compose.mainClock.autoAdvance = true
        compose.setContent { OpeningScene(null, { at }) }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("build/shots/$name.png")
    }

    /** The whole name in under the mark, as it is just before it lifts. */
    @Test
    fun opening() = shootOpening("opening", OpeningTimes.LETTERS)

    /** Part way: the first letters in or rising, the last ones not yet there. */
    @Test
    fun openingLetters() = shootOpening("opening-letters", 150)

    /** On a small phone. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-320dpi")
    fun openingSmall() = shootOpening("opening-small", OpeningTimes.LETTERS)

    @Suppress("unused")
    private val keep = Edit()
}
