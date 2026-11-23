package site.hammerlimbo.unhinged.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import site.hammerlimbo.unhinged.core.Line
import site.hammerlimbo.unhinged.core.MemoryTextStore
import site.hammerlimbo.unhinged.core.Question
import site.hammerlimbo.unhinged.core.ReadBy
import site.hammerlimbo.unhinged.core.ServedBy
import site.hammerlimbo.unhinged.core.localStorage
import site.hammerlimbo.unhinged.core.readShorthand
import site.hammerlimbo.unhinged.core.Session
import java.time.LocalDate
import java.time.ZoneId

class LogStateTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 11, 20)

    private fun LogState.sheet(last: Map<String, Double> = emptyMap()) = read({ last[it] }).let { it to items(it) }

    @Test
    fun turnsTypedWordsIntoASessionReadByTheRules() {
        val log = LogState().apply { words = "bench 4x8 @60, pilates 50 min" }
        val (read, items) = log.sheet()
        val s = log.build(items, read.isNotEmpty())!!
        assertEquals(listOf("Bench press"), s.stations.map { it.name })
        assertEquals(listOf("Pilates"), s.classes.map { it.name })
        assertEquals(ReadBy.RULES, s.readBy)
        // Fifty minutes of Pilates outweighs four sets, so the session rides the Mobility line.
        assertEquals(Line.MOBILITY, s.line)
        assertEquals(Line.MOBILITY, s.classes.single().line)
    }

    @Test
    fun theModelsReadingOfTheWholeLineReplacesTheRulesOnceItAnswers() {
        val log = LogState().apply { words = "did four sets of eight on bench at sixty, squats 5x5 @80" }
        val parts = log.parts({ null })
        // Before the model answers: what the rules read straight away.
        assertEquals(listOf("Squat"), log.reading(parts).map { (it.first as site.hammerlimbo.unhinged.core.Read.Lift).station.name })
        val bench = site.hammerlimbo.unhinged.core.Read.Lift(site.hammerlimbo.unhinged.core.Station(log.words, "Bench press", site.hammerlimbo.unhinged.core.Group.PUSH, 4, 8, null, 60.0))
        val squat = site.hammerlimbo.unhinged.core.Read.Lift(site.hammerlimbo.unhinged.core.Station(log.words, "Squat", site.hammerlimbo.unhinged.core.Group.LEGS, 5, 5, null, 80.0))
        log.line = LineRead(log.input, ModelState.Done(listOf(bench, squat), site.hammerlimbo.unhinged.ai.Served.CLOUD, site.hammerlimbo.unhinged.core.Intent.LOG))
        assertEquals(listOf("Bench press", "Squat"), log.reading(parts).map { (it.first as site.hammerlimbo.unhinged.core.Read.Lift).station.name })
        // An answer for words since changed is not shown.
        log.words += ", plank 3x60s"
        assertEquals(listOf("Squat", "Plank"), log.reading(log.parts({ null })).map { (it.first as site.hammerlimbo.unhinged.core.Read.Lift).station.name })
    }

    @Test
    fun hasNothingToSaveUntilSomethingIsOnTheSheet() {
        val log = LogState()
        assertNull(log.build(log.sheet().second, false))
    }

    @Test
    fun flagsAGuessedWeightUntilItIsConfirmed() {
        val log = LogState().apply { words = "laterals 3x15" }
        val item = log.sheet(mapOf("Lateral raise" to 8.0)).second.single() as SheetItem.Lift
        assertEquals(Question.KG_GUESS, item.question)
        log.patch(item.key) { it.copy(kgChecked = true) }
        assertNull((log.sheet(mapOf("Lateral raise" to 8.0)).second.single() as SheetItem.Lift).question)
    }

    @Test
    fun editsRemovesAndAddsByHand() {
        val log = LogState().apply { words = "bench 4x8 @60, ohp 3x10 @30" }
        val (bench, ohp) = log.sheet().second.map { it as SheetItem.Lift }
        log.patch(bench.key) { it.copy(sets = 5, kgSet = true, kg = 62.5) }
        log.patch(ohp.key) { it.copy(removed = true) }
        log.addByHand(isClass = false)
        val added = log.sheet().second.last() as SheetItem.Lift
        assertEquals(ByHand.ADDED, added.byHand)
        log.patch(added.key) { it.copy(name = "plank", workSet = true, seconds = 30) }
        log.closeLift(log.sheet().second.last() as SheetItem.Lift, "plank")

        val (read, items) = log.sheet()
        val s = log.build(items, read.isNotEmpty())!!
        assertEquals(listOf(Triple("Bench press", 5, 62.5), Triple("Plank", 3, null)), s.stations.map { Triple(it.name, it.sets, it.kg) })
        assertEquals(30, s.stations.last().seconds)
        assertEquals(ByHand.CHANGED, (items.first() as SheetItem.Lift).byHand)
    }

    @Test
    fun dropsAnAddedLiftThatWasNeverNamed() {
        val log = LogState()
        log.addByHand(isClass = false)
        log.closeLift(log.sheet().second.single() as SheetItem.Lift, "")
        assertTrue(log.sheet().second.isEmpty())
    }

    @Test
    fun aSessionEnteredOnlyByHandIsMarkedAsSuch() {
        val log = LogState()
        log.addByHand(isClass = true)
        val item = log.sheet().second.single() as SheetItem.Class
        log.patchClass(item.key) { it.copy(name = "yoga", minutes = 60) }
        val (read, items) = log.sheet()
        val s = log.build(items, read.isNotEmpty())!!
        assertEquals(ReadBy.MANUAL, s.readBy)
        assertEquals("Yoga" to 60, s.classes.single().let { it.name to it.minutes })
    }

    @Test
    fun changingASavedSessionKeepsItsIdAndAddsNewWords() {
        val saved = Session("s1", "2026-11-18T12:00:00Z", "bench 4x8 @60", Line.STRENGTH, readShorthand("bench 4x8 @60"))
        val log = LogState(revise = saved).apply { words = "dips 3x10" }
        val (read, items) = log.sheet()
        val s = log.build(items, read.isNotEmpty())!!
        assertEquals("s1" to "2026-11-18T12:00:00Z", s.id to s.at)
        assertEquals("bench 4x8 @60, dips 3x10", s.words)
        assertEquals(listOf("Bench press", "Dips"), s.stations.map { it.name })
    }

    @Test
    fun asksOnceWhichLineAnUnknownActivityIsOnAndRemembers() {
        val app = AppState(localStorage(MemoryTextStore()), welcomed = true)
        app.log.words = "aerial hoop 40 min"
        val first = app.log.items(app.log.read({ null }, app.learned), app.learned).single() as SheetItem.Class
        assertTrue(first.asking)
        app.log.patchClass(first.key) { it.copy(line = Line.MOBILITY) }
        app.learn(first.shown.name, Line.MOBILITY)
        val settled = app.log.items(app.log.read({ null }, app.learned), app.learned).single() as SheetItem.Class
        assertEquals(false to Line.MOBILITY, settled.asking to settled.shown.line)

        // The next time it is typed, it is not asked about.
        val next = LogState().apply { words = "aerial hoop 30 min" }
        val again = next.items(next.read({ null }, app.learned), app.learned).single() as SheetItem.Class
        assertEquals(false to Line.MOBILITY, again.asking to again.shown.line)
    }

    @Test
    fun theAppSavesRevisesStartsAPlanAndClearsSampleData() {
        val storage = localStorage(MemoryTextStore())
        val app = AppState(storage, welcomed = false)
        app.enter(withSample = true, today, zone)
        assertTrue(app.welcomed)
        assertEquals(Tab.HOME, app.tab)
        val n = storage.sessions.items.value.size
        assertTrue(n >= 30)

        // Start the sample suggestion and save it as done.
        val suggestion = storage.suggestions.items.value.single()
        app.start(suggestion)
        assertEquals(Tab.LOG, app.tab)
        val (read, items) = app.log.sheet()
        assertEquals(4, items.size)
        app.save(app.log.build(items, read.isNotEmpty())!!)
        assertEquals(n + 1, storage.sessions.items.value.size)
        assertNull(app.log.plan)

        // Change that session; it is replaced, not duplicated.
        val mine = storage.sessions.items.value.last()
        app.revise(mine)
        app.log.words = "curls 3x12 @12"
        val (r2, i2) = app.log.sheet()
        app.save(app.log.build(i2, r2.isNotEmpty())!!)
        assertEquals(n + 1, storage.sessions.items.value.size)
        assertEquals(5, storage.sessions.items.value.last().stations.size)
        assertEquals(Tab.HISTORY, app.tab)
        assertEquals("Changes saved.", app.status)

        // One tap removes every sample record and leaves the user's own.
        app.removeSample()
        assertEquals(listOf(mine.id), storage.sessions.items.value.map { it.id })
        assertTrue(storage.suggestions.items.value.none { it.servedBy == ServedBy.SAMPLE })
    }

    @Test
    fun aDraftedSessionReplacesThatDaysSuggestionAndGoesToPlan() {
        val storage = localStorage(MemoryTextStore())
        val app = AppState(storage, welcomed = true)
        assertEquals(Tab.HOME, app.tab)
        val written = site.hammerlimbo.unhinged.core.Suggestion(
            "w", "2026-11-21", "2026-11-20T10:00:00Z", ServedBy.CLOUD, Line.STRENGTH,
            listOf(site.hammerlimbo.unhinged.core.PlannedLift("Squat", site.hammerlimbo.unhinged.core.Group.LEGS, 5, 5, null, 80.0)),
            "Legs rested longest.",
            activities = listOf(site.hammerlimbo.unhinged.core.PlannedActivity("Run", 20, Line.CARDIO)),
        )
        storage.suggestions.put(written)
        storage.suggestions.put(written.copy(id = "other-day", forDay = "2026-11-22"))

        // Edit it: its lift and its activity start on the sheet, and more can be typed.
        app.draft(written, LocalDate.of(2026, 11, 21))
        assertEquals(Tab.LOG, app.tab)
        val (_, start) = app.log.sheet()
        assertEquals(listOf("Squat", "Run"), start.map { if (it is SheetItem.Lift) it.shown.name else (it as SheetItem.Class).shown.name })
        app.log.words = "bench 4x8 @60"
        val (read, items) = app.log.sheet()
        val s = app.log.build(items, read.isNotEmpty())!!
        val d = site.hammerlimbo.unhinged.core.draftSuggestion(s.stations, s.classes, app.log.draft!!.day, app.log.draft!!.from)!!
        app.keepDraft(d)
        assertEquals(Tab.PLAN, app.tab)
        assertNull(app.log.draft)
        val kept = storage.suggestions.items.value
        assertEquals(setOf(d.id, "other-day"), kept.map { it.id }.toSet())
        val mine = kept.first { it.id == d.id }
        assertEquals(ServedBy.YOU, mine.servedBy)
        assertEquals(listOf("Squat", "Bench press"), mine.lifts.map { it.name })
        assertEquals(listOf("Run"), mine.activities.map { it.name })
        assertEquals("Edited by you.", mine.why)

        // Typing one from nothing, then cancelling, goes back to Plan and keeps nothing more.
        app.draft(null, LocalDate.of(2026, 11, 21))
        assertTrue(app.log.sheet().second.isEmpty())
        app.cancel()
        assertEquals(Tab.PLAN, app.tab)
        assertNull(app.log.draft)
        assertEquals(2, storage.suggestions.items.value.size)
    }

    @Test
    fun answersDoNotSayWhereTheyWereMadeUnlessSwitchedOnAndTheSwitchIsRemembered() {
        val notes = MemoryTextStore()
        val app = AppState(localStorage(MemoryTextStore()), welcomed = true, notes = notes)
        assertEquals(false, app.showWhere)
        app.setShowWhereOn(true)
        assertEquals(true, app.showWhere)
        assertEquals(true, AppState(localStorage(MemoryTextStore()), welcomed = true, notes = notes).showWhere)
        app.setShowWhereOn(false)
        assertEquals(false, AppState(localStorage(MemoryTextStore()), welcomed = true, notes = notes).showWhere)
    }
}
