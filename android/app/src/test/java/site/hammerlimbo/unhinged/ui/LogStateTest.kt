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
import site.hammerlimbo.unhinged.core.day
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

    /* ---------------------------------------------- earlier days and rest days, as on the web */

    // Wednesday 25 November 2026, morning.
    private val wed = LocalDate.of(2026, 11, 25)
    private val nine = wed.atTime(9, 0).atZone(zone).toInstant()
    private fun timeOf(s: Session) = java.time.Instant.parse(s.at).atZone(zone).toLocalTime()

    @Test
    fun aLineCoveringSeveralDaysSavesTheFirstDayAtItsDateThenPutsTheNextDaysWordsInTheBox() {
        val log = LogState(today = wed).apply { words = "rested monday and tuesday, saturday bench 4x8 @60, sunday 5k run in 28 min" }
        // Only the oldest day's words are read; the sheet is for that day.
        assertEquals("bench 4x8 @60", log.readText)
        assertEquals("2026-11-21", log.forDay)
        assertEquals(DayLine(done = null, now = "Saturday 21 Nov", rest = " · then Sun 22 · Rest: Mon 23, Tue 24"), log.dayLine)
        assertEquals("Save Saturday", log.saveWord(hasSession = true))
        val (read, items) = log.sheet()
        val sat = log.build(items, read.isNotEmpty(), now = nine, zone = zone)!!
        assertEquals(listOf("Bench press"), sat.stations.map { it.name })
        assertEquals("bench 4x8 @60", sat.words)
        // On that day, at this time of day.
        assertEquals(LocalDate.of(2026, 11, 21) to java.time.LocalTime.of(9, 0), sat.day(zone) to timeOf(sat))

        // Saving it also keeps the rest days; then Sunday's words go back in the box, already read.
        val kept = mutableListOf(sat)
        log.clearAfterSave(sat, sessions = emptyList(), zone = zone, onSave = { kept += it }, now = nine)
        assertEquals(listOf("2026-11-21", "2026-11-23", "2026-11-24"), kept.map { it.day(zone).toString() })
        assertTrue(kept.drop(1).all { it.rest && it.stations.isEmpty() && it.classes.isEmpty() && it.words == "Rest day" && it.line == Line.MOBILITY && it.readBy == ReadBy.MANUAL })
        assertEquals(java.time.LocalTime.NOON, timeOf(kept[1]))
        assertEquals("Sunday 5k run in 28 min", log.words)
        assertTrue(log.finished)
        assertEquals("Rest days kept: Mon 23, Tue 24.", log.restNote)
        assertEquals(DayLine(done = "Saturday 21 Nov saved. ", now = "Sunday 22 Nov", rest = ""), log.dayLine)

        // The last day saves on its date, and the box is empty again.
        val (r2, i2) = log.sheet()
        val sun = log.build(i2, r2.isNotEmpty(), now = nine, zone = zone)!!
        assertEquals(listOf("Run" to 28), sun.classes.map { it.name to it.minutes })
        assertEquals(LocalDate.of(2026, 11, 22), sun.day(zone))
        log.clearAfterSave(sun, sessions = kept, zone = zone, onSave = { kept += it }, now = nine)
        // No rest day is kept a second time.
        assertEquals(3, kept.size)
        assertEquals("", log.words)
        assertNull(log.dayLine)
        assertEquals("Saved for Sunday 22 Nov. 1 activity on the Cardio line.", log.savedMessage(zone))
    }

    @Test
    fun aLineNamingOnlyRestDaysSavesRestSessions() {
        val log = LogState(today = wed).apply { words = "I took a break on Tuesday and Monday, but I worked out on Saturday and Sunday" }
        val (read, items) = log.sheet()
        assertTrue(items.isEmpty())
        assertNull(log.build(items, read.isNotEmpty(), now = nine, zone = zone))
        assertTrue(log.restsOnly(hasSession = false))
        assertEquals("Save 2 rest days", log.saveWord(hasSession = false))
        assertEquals(DayLine(null, "Rest days", " · Rest: Mon 23, Tue 24 · Nothing to log yet for Sat 21, Sun 22"), log.dayLine)

        // Tuesday was kept as rest already, so only Monday is added.
        val tuesday = Session("tue", LocalDate.of(2026, 11, 24).atTime(12, 0).atZone(zone).toInstant().toString(), "Rest day", Line.MOBILITY, readBy = ReadBy.MANUAL, rest = true)
        val kept = mutableListOf<Session>()
        log.keepRests(listOf(tuesday), zone, { kept += it }, now = nine)
        assertEquals(listOf(LocalDate.of(2026, 11, 23)), kept.map { it.day(zone) })
        assertTrue(kept.single().rest)
        assertEquals("Rest days kept: Mon 23, Tue 24. Now say what you did on Saturday 21 Nov and Sunday 22 Nov.", log.restNote)
        assertEquals("", log.words)
        assertNull(log.saved)
        assertEquals("Save the rest day", LogState(today = wed).apply { words = "rested yesterday" }.saveWord(hasSession = false))
    }

    @Test
    fun aDayPickedForALineThatNamesNoneSavesOnThatDay() {
        val log = LogState(today = wed).apply { words = "bench 4x8 @60" }
        assertNull(log.dayLine)
        assertNull(log.forDay)
        assertEquals(null, log.saveWord(hasSession = true))
        assertEquals(
            listOf("Today", "Yesterday", "Monday 23 Nov", "Sunday 22 Nov", "Saturday 21 Nov", "Friday 20 Nov", "Thursday 19 Nov"),
            log.pickable().map { it.second },
        )
        log.dayPick = "2026-11-24"
        assertEquals("Save Tuesday", log.saveWord(hasSession = true))
        val (read, items) = log.sheet()
        val s = log.build(items, read.isNotEmpty(), now = nine, zone = zone)!!
        assertEquals(LocalDate.of(2026, 11, 24), s.day(zone))
        log.clearAfterSave(s, zone = zone, now = nine)
        assertNull(log.dayPick)
        assertEquals("Saved for Tuesday 24 Nov. 1 lift on the Strength line.", log.savedMessage(zone))

        // Today stays now; and days are only read for a normal log, not while changing a saved session.
        val today = LogState(today = wed).apply { words = "bench 4x8 @60" }.let { l -> l.sheet().let { (r, i) -> l.build(i, r.isNotEmpty(), now = nine, zone = zone)!! } }
        assertEquals(nine.toString(), today.at)
        val saved = Session("s1", "2026-11-18T12:00:00Z", "bench 4x8 @60", Line.STRENGTH, readShorthand("bench 4x8 @60"))
        val revising = LogState(revise = saved, today = wed).apply { words = "yesterday dips 3x10" }
        assertEquals("yesterday dips 3x10", revising.readText)
        assertNull(revising.forDay)
        assertNull(revising.dayLine)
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
