package site.hammerlimbo.unhinged.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import site.hammerlimbo.unhinged.core.Group
import site.hammerlimbo.unhinged.core.Intent
import site.hammerlimbo.unhinged.core.OffRail
import site.hammerlimbo.unhinged.core.Read
import site.hammerlimbo.unhinged.core.Station
import site.hammerlimbo.unhinged.core.fallbackQuip
import site.hammerlimbo.unhinged.core.quipFacts
import site.hammerlimbo.unhinged.ai.Answer
import site.hammerlimbo.unhinged.ai.Served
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

    /* ---------------------------------------------- off the rails, as on the web */

    /** The model's reading of [words]: what it found, as it answered. */
    private fun LogState.answered(words: String, vararg read: Read, served: Served = Served.ON_DEVICE) {
        this.words = words
        line = LineRead(input, ModelState.Done(read.toList(), served, Intent.LOG))
    }

    private fun LogState.sheetNow(): Pair<List<Read>, List<SheetItem>> = reading(parts({ null })).let { r -> r.map { it.first } to itemsServed(r) }

    @Test
    fun thingsOffTheRailsRideApartAreSavedOnTheSessionAndGetTheAppsLine() {
        val log = LogState(today = wed)
        log.answered("I drank a beer, then another, then another one, then 10 push-ups", Read.Other(OffRail("Beer", 3)), Read.Lift(Station("10 push-ups", "Push-ups", Group.PUSH, 1, 10, null, null)))
        val (read, items) = log.sheetNow()
        // The beers are not a station: only the push-ups are on the route, and the beers on a line of their own.
        assertEquals(listOf("Push-ups"), items.map { (it as SheetItem.Lift).shown.name })
        val rails = log.rails(read)
        assertEquals(listOf(OffRail("Beer", 3)), rails.map { it.item })
        val s = log.build(items, read.isNotEmpty(), now = nine, servedBy = Served.ON_DEVICE, zone = zone, rails = rails.map { it.item })!!
        assertEquals(listOf(OffRail("Beer", 3)), s.offRails)
        assertEquals(Line.STRENGTH, s.line)
        // The line written in code at once, the same as the web's for this session.
        assertEquals(fallbackQuip(s.stations, s.classes, s.offRails, s.id), s.quip)
        log.clearAfterSave(s, zone = zone, now = nine)
        assertEquals("Saved. 1 lift on the Strength line.", log.savedMessage(zone))
        assertEquals(ShownQuip(s.id, s.quip!!, null), log.quip)
    }

    @Test
    fun aLineOfOnlyThingsOffTheRailsSavesByItselfAndEachCanBeTakenOff() {
        val log = LogState(today = wed)
        log.answered("4 beers and a pizza", Read.Other(OffRail("Beer", 4)), Read.Other(OffRail("Pizza", null)), served = Served.CLOUD)
        val (read, items) = log.sheetNow()
        assertTrue(items.isEmpty())
        val rails = log.rails(read)
        assertEquals(listOf("Beer", "Pizza"), rails.map { it.item.name })
        log.removeRail(rails[1].key)
        val left = log.rails(read)
        assertEquals(listOf(OffRail("Beer", 4)), left.map { it.item })
        assertEquals("Save", log.saveWord(hasSession = true, railsOnly = true))
        val s = log.build(items, read.isNotEmpty(), now = nine, servedBy = Served.CLOUD, zone = zone, rails = left.map { it.item })!!
        // It rides no line of its own and is never counted.
        assertEquals(Line.MOBILITY, s.line)
        assertTrue(s.stations.isEmpty() && s.classes.isEmpty())
        assertEquals(ReadBy.CLOUD, s.readBy)
        assertEquals(listOf(OffRail("Beer", 4)), s.offRails)
        log.clearAfterSave(s, zone = zone, now = nine)
        assertEquals("Saved. Kept off the rails.", log.savedMessage(zone))
        // The sheet starts clean: nothing taken off is remembered for the next line.
        log.answered("4 beers and a pizza", Read.Other(OffRail("Beer", 4)), Read.Other(OffRail("Pizza", null)))
        assertEquals(2, log.rails(log.sheetNow().first).size)
        // Taken off one by one, there is nothing left to save.
        log.rails(log.sheetNow().first).forEach { log.removeRail(it.key) }
        assertNull(log.build(log.sheetNow().second, true, rails = log.rails(log.sheetNow().first).map { it.item }))
        // On an earlier day, Save names the day, as for any line.
        val monday = LogState(today = wed).apply { dayPick = "2026-11-23" }
        assertEquals("Save Monday", monday.saveWord(hasSession = true, railsOnly = true))
    }

    @Test
    fun noLineWhenANoteAboutTheBodyOrSomethingTouchyCameWithIt() {
        val sore = LogState(today = wed)
        sore.answered("3 beers, knee sore", Read.Other(OffRail("Beer", 3)))
        val (read, items) = sore.sheetNow()
        val s = sore.build(items, read.isNotEmpty(), now = nine, zone = zone, rails = sore.rails(read).map { it.item }, bodyNote = true)!!
        assertEquals(listOf(OffRail("Beer", 3)) to null, s.offRails to s.quip)

        val visit = LogState(today = wed)
        visit.answered("visited dad in hospital, 2 coffees", Read.Other(OffRail("Coffee", 2)))
        val (r2, i2) = visit.sheetNow()
        assertNull(visit.build(i2, r2.isNotEmpty(), now = nine, zone = zone, rails = visit.rails(r2).map { it.item })!!.quip)
        visit.clearAfterSave(visit.build(i2, r2.isNotEmpty(), now = nine, zone = zone, rails = visit.rails(r2).map { it.item })!!, zone = zone, now = nine)
        assertNull(visit.quip)
    }

    @Test
    fun aChangedSessionKeepsItsThingsAndItsLine() {
        val saved = Session(
            "s1", "2026-11-18T12:00:00Z", "bench 4x8 @60, 3 beers", Line.STRENGTH, readShorthand("bench 4x8 @60"),
            offRails = listOf(OffRail("Beer", 3)), quip = "3 beers, 32 reps. The beers are winning.",
        )
        val log = LogState(revise = saved).apply { words = "dips 3x10" }
        val (read, items) = log.sheet()
        assertEquals(listOf("saved-rail#0"), log.rails(read).map { it.key })
        val s = log.build(items, read.isNotEmpty(), rails = log.rails(read).map { it.item })!!
        assertEquals(saved.offRails to saved.quip, s.offRails to s.quip)
        // All of them taken off: neither is kept.
        log.removeRail("saved-rail#0")
        val bare = log.build(items, read.isNotEmpty(), rails = log.rails(read).map { it.item })!!
        assertEquals(emptyList<OffRail>() to null, bare.offRails to bare.quip)
    }

    @Test
    fun aSuggestedSessionBeingStartedKeepsWhatWasSaidOffTheRailsAndOnePlannedAheadHasNone() {
        val plan = site.hammerlimbo.unhinged.core.Suggestion("p", "2026-11-25", "2026-11-24T20:00:00Z", ServedBy.CLOUD, Line.STRENGTH, emptyList(), "Rest.")
        val log = LogState(plan = plan, today = wed)
        log.answered("10 push-ups, then 2 beers", Read.Lift(Station("10 push-ups", "Push-ups", Group.PUSH, 1, 10, null, null)), Read.Other(OffRail("Beer", 2)))
        val (read, items) = log.sheetNow()
        val rails = log.rails(read)
        assertEquals(listOf(OffRail("Beer", 2)), rails.map { it.item })
        val s = log.build(items, read.isNotEmpty(), now = nine, servedBy = Served.ON_DEVICE, zone = zone, rails = rails.map { it.item })!!
        assertEquals(listOf(OffRail("Beer", 2)), s.offRails)
        assertEquals(fallbackQuip(s.stations, s.classes, s.offRails, s.id), s.quip)
        // A session being written for a coming day has nothing off the rails.
        assertTrue(LogState(draft = Draft(null, wed)).rails(listOf(Read.Other(OffRail("Beer", 3)))).isEmpty())
    }

    private val beered = Session("s1", "2026-11-18T12:00:00Z", "3 beers", Line.MOBILITY, offRails = listOf(OffRail("Beer", 3)), quip = "the old line")

    @Test
    fun aChangedSessionGetsAFreshLineWhenItsThingsChangedAndNoneWhenTheDayTurnedTouchy() {
        // A pizza said as well: the things changed, so the line is written again, for this session.
        val more = LogState(revise = beered).apply { answered("a pizza", Read.Other(OffRail("Pizza", null))) }
        val (r1, i1) = more.sheetNow()
        val s1 = more.build(i1, r1.isNotEmpty(), rails = more.rails(r1).map { it.item })!!
        assertEquals(listOf(OffRail("Beer", 3), OffRail("Pizza", null)), s1.offRails)
        assertEquals(fallbackQuip(emptyList(), emptyList(), s1.offRails, "s1"), s1.quip)
        // The same things, and words that are not a joke: no line at all.
        val visit = LogState(revise = beered).apply { words = "then the hospital" }
        val (r2, i2) = visit.sheet()
        val s2 = visit.build(i2, r2.isNotEmpty(), rails = visit.rails(r2).map { it.item })!!
        assertEquals(listOf(OffRail("Beer", 3)) to null, s2.offRails to s2.quip)
        // The same things, with a note about the body: none either.
        val sore = LogState(revise = beered).apply { words = "dips 3x10" }
        val (r3, i3) = sore.sheet()
        assertNull(sore.build(i3, r3.isNotEmpty(), rails = sore.rails(r3).map { it.item }, bodyNote = true)!!.quip)
    }

    @Test
    fun aModelIsAskedForALineWheneverTheSavedLineIsNew() {
        // A new session with a line.
        val fresh = LogState(today = wed).apply { answered("3 beers", Read.Other(OffRail("Beer", 3))) }
        val (r0, i0) = fresh.sheetNow()
        assertTrue(fresh.asksForLine(fresh.build(i0, r0.isNotEmpty(), now = nine, zone = zone, rails = fresh.rails(r0).map { it.item })!!))
        // A changed session that keeps its line: not asked again.
        val same = LogState(revise = beered).apply { words = "dips 3x10" }
        val (r1, i1) = same.sheet()
        val kept = same.build(i1, r1.isNotEmpty(), rails = same.rails(r1).map { it.item })!!
        assertEquals("the old line", kept.quip)
        assertFalse(same.asksForLine(kept))
        // A changed session whose things changed: its new line is asked for.
        val more = LogState(revise = beered).apply { answered("a pizza", Read.Other(OffRail("Pizza", null))) }
        val (r2, i2) = more.sheetNow()
        assertTrue(more.asksForLine(more.build(i2, r2.isNotEmpty(), rails = more.rails(r2).map { it.item })!!))
        // No line at all: nothing is asked.
        val visit = LogState(revise = beered).apply { words = "then the hospital" }
        val (r3, i3) = visit.sheet()
        assertFalse(visit.asksForLine(visit.build(i3, r3.isNotEmpty(), rails = visit.rails(r3).map { it.item })!!))
    }

    @Test
    fun twoSavesOnOneDayMakeOneSessionAndTheSecondSaysItWasAdded() {
        val storage = localStorage(MemoryTextStore())
        val app = AppState(storage, welcomed = true)
        fun saveWords(words: String, at: java.time.Instant): Session {
            val log = app.log
            log.today = wed
            log.words = words
            val (read, items) = log.sheet()
            val s = log.intoDay(log.build(items, read.isNotEmpty(), now = at, zone = zone)!!, storage.sessions.items.value, zone)
            app.save(s)
            log.clearAfterSave(s, sessions = storage.sessions.items.value, zone = zone, now = at)
            return s
        }
        val first = saveWords("bench 4x8 @60", nine)
        assertEquals("Saved. 1 lift on the Strength line.", app.log.savedMessage(zone))
        val second = saveWords("dips 3x12", nine.plusSeconds(4 * 3600))
        // One session for the day: the first id and time, both lifts, both lots of words.
        val kept = storage.sessions.items.value.single()
        assertEquals(first.id, second.id)
        assertEquals(first.id to first.at, kept.id to kept.at)
        assertEquals(listOf("Bench press", "Dips"), kept.stations.map { it.name })
        assertEquals("bench 4x8 @60, dips 3x12", kept.words)
        assertEquals("Added to today’s session. 2 lifts on the Strength line.", app.log.savedMessage(zone))

        // Changing a saved session does not join anything; a day already logged on an earlier day says which.
        val earlier = LogState(today = wed).apply { words = "squat 5x5 @80"; dayPick = "2026-11-24" }
        val tue = Session("t1", "2026-11-24T06:30:00Z", "bench 4x8", Line.STRENGTH, readShorthand("bench 4x8"))
        val made = earlier.sheet().let { (r, i) -> earlier.build(i, r.isNotEmpty(), now = nine, zone = zone)!! }
        val joined = earlier.intoDay(made, listOf(tue), zone)
        assertEquals("t1", joined.id)
        earlier.clearAfterSave(joined, zone = zone, now = nine)
        assertEquals("Added to the session for Tuesday 24 Nov. 2 lifts on the Strength line.", earlier.savedMessage(zone))
        val revising = LogState(revise = tue, today = wed).apply { words = "dips 3x10" }
        val changed = revising.sheet().let { (r, i) -> revising.build(i, r.isNotEmpty(), now = nine, zone = zone)!! }
        assertEquals(changed, revising.intoDay(changed, listOf(tue, tue.copy(id = "t2", at = "2026-11-24T10:00:00Z")), zone))
        assertFalse(revising.joined)
    }

    @Test
    fun aDaySavedTwiceBeforeIsFoldedIntoOneAndItsNoteMovesWithIt() {
        val storage = localStorage(MemoryTextStore())
        val private = site.hammerlimbo.unhinged.core.privateStorage(MemoryTextStore())
        val app = AppState(storage, welcomed = true, private = private)
        val bench = Station("bench 4x8", "Bench press", Group.PUSH, 4, 8, null, null)
        val first = Session("s1", "2026-11-25T04:00:00Z", "bench 4x8", Line.STRENGTH, listOf(bench), readBy = ReadBy.CLOUD)
        val second = first.copy(id = "s2", at = "2026-11-25T08:00:00Z", words = "dips 3x12", stations = listOf(bench.copy(name = "Dips")))
        storage.sessions.put(first); storage.sessions.put(second)
        private.bodyNotes.put(site.hammerlimbo.unhinged.core.BodyNote("n1", second.at, "knee sore", sessionId = "s2"))
        app.foldDays(zone)
        val left = storage.sessions.items.value.single()
        assertEquals("s1" to "bench 4x8, dips 3x12", left.id to left.words)
        assertEquals("s1", private.bodyNotes.items.value.single().sessionId)
        app.foldDays(zone)
        assertEquals(1, storage.sessions.items.value.size)
    }

    @Test
    fun aModelsLineThatArrivesLateLandsOnlyOnTheSessionAsItIsNow() = kotlinx.coroutines.test.runTest {
        val storage = localStorage(MemoryTextStore())
        val app = AppState(storage, welcomed = true)
        val s = Session("b1", nine.toString(), "3 beers", Line.MOBILITY, readBy = ReadBy.CLOUD, offRails = listOf(OffRail("Beer", 3)), quip = "code line")
        app.save(s)
        app.log.clearAfterSave(s, zone = zone, now = nine)
        var asked: String? = null
        app.refineQuip(s) { facts -> asked = facts; Answer("Three beers. No reps. Bold.", Served.ON_DEVICE, 10) }
        // Written from facts made in code, never the words as typed.
        assertEquals(quipFacts(emptyList(), emptyList(), s.offRails), asked)
        assertEquals("Three beers. No reps. Bold.", storage.sessions.items.value.single().quip)
        assertEquals(ShownQuip("b1", "Three beers. No reps. Bold.", Served.ON_DEVICE), app.log.quip)

        // Deleted before the line arrived: it is not brought back.
        val gone = s.copy(id = "b2")
        app.save(gone)
        app.deleteSession(gone)
        app.refineQuip(gone) { Answer("Late.", Served.CLOUD, 10) }
        assertTrue(storage.sessions.items.value.none { it.id == "b2" })
        // Changed meanwhile: the change stands, and the line joins it.
        val changed = s.copy(id = "b3")
        app.save(changed)
        storage.sessions.put(changed.copy(words = "3 beers, changed"))
        app.refineQuip(changed) { Answer("Model line.", Served.CLOUD, 10) }
        assertEquals("3 beers, changed" to "Model line.", storage.sessions.items.value.first { it.id == "b3" }.let { it.words to it.quip })
        // Its things taken off meanwhile, and with them its line: left as it is.
        val bare = s.copy(id = "b4")
        app.save(bare)
        storage.sessions.put(bare.copy(offRails = emptyList(), quip = null))
        app.refineQuip(bare) { Answer("Model line.", Served.CLOUD, 10) }
        assertNull(storage.sessions.items.value.first { it.id == "b4" }.quip)
        // No answer that fits: the line written in code stays.
        val kept = s.copy(id = "b5")
        app.save(kept)
        app.refineQuip(kept) { null }
        assertEquals("code line", storage.sessions.items.value.first { it.id == "b5" }.quip)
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
