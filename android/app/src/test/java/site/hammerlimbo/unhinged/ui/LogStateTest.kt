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

    private fun LogState.sheet(last: Map<String, Double> = emptyMap()) = read { last[it] }.let { it to items(it) }

    @Test
    fun turnsTypedWordsIntoASessionReadByTheRules() {
        val log = LogState().apply { words = "bench 4x8 @60, pilates 50 min" }
        val (read, items) = log.sheet()
        val s = log.build(items, read.isNotEmpty())!!
        assertEquals(listOf("Bench press"), s.stations.map { it.name })
        assertEquals(listOf("Pilates"), s.classes.map { it.name })
        assertEquals(ReadBy.RULES, s.readBy)
        assertEquals(Line.PUSH, s.line)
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
        val saved = Session("s1", "2026-11-18T12:00:00Z", "bench 4x8 @60", Line.PUSH, readShorthand("bench 4x8 @60"))
        val log = LogState(revise = saved).apply { words = "dips 3x10" }
        val (read, items) = log.sheet()
        val s = log.build(items, read.isNotEmpty())!!
        assertEquals("s1" to "2026-11-18T12:00:00Z", s.id to s.at)
        assertEquals("bench 4x8 @60, dips 3x10", s.words)
        assertEquals(listOf("Bench press", "Dips"), s.stations.map { it.name })
    }

    @Test
    fun theAppSavesRevisesStartsAPlanAndClearsSampleData() {
        val storage = localStorage(MemoryTextStore())
        val app = AppState(storage, welcomed = false)
        app.enter(withSample = true, today, zone)
        assertTrue(app.welcomed)
        assertEquals(Tab.TODAY, app.tab)
        assertEquals(8, storage.sessions.items.value.size)

        // Start the sample suggestion and save it as done.
        val suggestion = storage.suggestions.items.value.single()
        app.start(suggestion)
        assertEquals(Tab.LOG, app.tab)
        val (read, items) = app.log.sheet()
        assertEquals(4, items.size)
        app.save(app.log.build(items, read.isNotEmpty())!!)
        assertEquals(9, storage.sessions.items.value.size)
        assertNull(app.log.plan)

        // Change that session; it is replaced, not duplicated.
        val mine = storage.sessions.items.value.last()
        app.revise(mine)
        app.log.words = "curls 3x12 @12"
        val (r2, i2) = app.log.sheet()
        app.save(app.log.build(i2, r2.isNotEmpty())!!)
        assertEquals(9, storage.sessions.items.value.size)
        assertEquals(5, storage.sessions.items.value.last().stations.size)
        assertEquals(Tab.HISTORY, app.tab)
        assertEquals("Changes saved.", app.status)

        // One tap removes every sample record and leaves the user's own.
        app.removeSample()
        assertEquals(listOf(mine.id), storage.sessions.items.value.map { it.id })
        assertTrue(storage.suggestions.items.value.none { it.servedBy == ServedBy.SAMPLE })
    }
}
