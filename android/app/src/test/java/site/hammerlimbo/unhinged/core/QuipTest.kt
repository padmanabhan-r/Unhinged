package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as web/src/lib/quip.test.ts, and the lines the web writes for the same sessions. */
class QuipTest {
    private val pushups = Station("10 push-ups", "Push-ups", Group.PUSH, 1, 10, null, null)
    private val ride = ClassBlock("bike 20 min", "Cycling", 20, Line.CARDIO)
    private val beers = OffRail("Beer", 3)
    private val pizza = OffRail("Pizza", null)

    /* ---------------------------------------------------- the facts the line is written from */

    @Test
    fun namesEachThingAndWhatWasTrainedWithOneRatioWorkedOutInCode() {
        assertEquals("Off the rails: Beer ×3. Trained: Push-ups 10 reps. That is 3.3 reps per beer.", quipFacts(listOf(pushups), emptyList(), listOf(beers)))
    }

    @Test
    fun saysWhenNothingWasTrained() {
        assertEquals("Off the rails: Beer ×3. Trained: nothing.", quipFacts(emptyList(), emptyList(), listOf(beers)))
    }

    @Test
    fun givesNoRatioWithoutOneCountedThingAndSomeReps() {
        assertEquals("Off the rails: Pizza. Trained: Cycling 20 min.", quipFacts(emptyList(), listOf(ride), listOf(pizza)))
    }

    /* ---------------------------------------------------- what the line never jokes about */

    @Test
    fun turnsItOffForIllnessInjuryGriefDietsAndTheLike() {
        for (w in listOf("hospital", "Funeral", "sick", "DIET", "weight", "pain", "injury", "medicine", "therapy", "rehab")) {
            assertTrue(w, touchy("went to the $w then 2 coffees"))
        }
    }

    @Test
    fun leavesOrdinaryDaysAlone() {
        for (w in listOf("3 beers", "pizza", "a late night", "weightlifting", "grilled cheese")) assertFalse(w, touchy(w))
    }

    /* ---------------------------------------------------- the line written in code */

    @Test
    fun isTheSameForTheSameSessionNeverEmptyAndNamesTheThing() {
        val a = fallbackQuip(listOf(pushups), emptyList(), listOf(beers), "id-1")
        assertEquals(a, fallbackQuip(listOf(pushups), emptyList(), listOf(beers), "id-1"))
        assertTrue(a.length > 10)
        assertTrue(a, Regex("beers", RegexOption.IGNORE_CASE).containsMatchIn(a))
    }

    @Test
    fun hasALineForADayWithNoTrainingToo() {
        for (seed in listOf("a", "b", "c", "d")) assertTrue(Regex("pizza", RegexOption.IGNORE_CASE).containsMatchIn(fallbackQuip(emptyList(), emptyList(), listOf(pizza), seed)))
    }

    /** The lines web/src/lib/quip.ts wrote for these sessions and ids: the same session gets the same line on both platforms. */
    @Test
    fun writesTheSameLineAsTheWebForTheSameSession() {
        fun st(name: String, sets: Int, reps: Int?, seconds: Int? = null) = Station("", name, null, sets, reps, seconds, null)
        fun cl(name: String, minutes: Int) = ClassBlock("", name, minutes, Line.CARDIO)
        val seeds = listOf("s1", "id-1", "a", "b", "c", "d", "3f2b9c1e-8a47-4d2b-9e61-0c5d7a1b2e34", "e9a0c3d4-1b2f-4a6e-8c7d-5f4e3a2b1c0d", "")
        val beer = listOf(
            "3 beers, 10 reps. The beers are winning.", "3 beers, 10 reps. The beers are winning.", "3 beers against 10 reps. Bold strategy.",
            "3 beers, 10 reps. The beers are winning.", "10 reps and 3 beers. Balance, of a kind.", "3 beers against 10 reps. Bold strategy.",
            "3 beers against 10 reps. Bold strategy.", "10 reps and 3 beers. Balance, of a kind.", "10 reps and 3 beers. Balance, of a kind.",
        )
        assertEquals(beer, seeds.map { fallbackQuip(listOf(st("Push-ups", 1, 10)), emptyList(), listOf(beers), it) })

        val mixed = Triple(listOf(st("Bench press", 4, 8), st("Plank", 3, null, 45)), listOf(cl("Run", 20)), listOf(OffRail("Beer", 2), pizza))
        assertEquals("Off the rails: Beer ×2, Pizza. Trained: Bench press 32 reps, Plank 135 s, Run 20 min. That is 16 reps per beer.", quipFacts(mixed.first, mixed.second, mixed.third))
        assertEquals(
            listOf(
                "2 beers and pizza, 32 reps, 135 seconds of holding still and 20 minutes of running. The beers are winning.",
                "2 beers and pizza against 32 reps, 135 seconds of holding still and 20 minutes of running. Bold strategy.",
                "32 reps, 135 seconds of holding still and 20 minutes of running and 2 beers and pizza. Balance, of a kind.",
            ),
            listOf("s1", "a", "c").map { fallbackQuip(mixed.first, mixed.second, mixed.third, it) },
        )

        val moving = listOf(cl("Yoga", 30), cl("Run", 20))
        assertEquals("Off the rails: Donuts ×4. Trained: Yoga 30 min, Run 20 min.", quipFacts(emptyList(), moving, listOf(OffRail("Donuts", 4))))
        assertEquals("50 minutes moving and 4 donuts. Balance, of a kind.", fallbackQuip(emptyList(), moving, listOf(OffRail("Donuts", 4)), "c"))

        val idle = listOf(OffRail("Wine", 1), OffRail("Chips", null), OffRail("Glass", 5))
        assertEquals("Off the rails: Wine ×1, Chips, Glass ×5. Trained: nothing.", quipFacts(emptyList(), emptyList(), idle))
        assertEquals(
            listOf(
                "Wine, chips and 5 glasses. A rest day with extra steps.", "Wine, chips and 5 glasses logged. No training to report. The rails are officially off.",
                "Wine, chips and 5 glasses logged. No training to report. The rails are officially off.", "Wine, chips and 5 glasses. A rest day with extra steps.",
                "Wine, chips and 5 glasses logged. No training to report. The rails are officially off.", "Wine, chips and 5 glasses. A rest day with extra steps.",
                "Wine, chips and 5 glasses logged. No training to report. The rails are officially off.", "Wine, chips and 5 glasses. A rest day with extra steps.",
                "Wine, chips and 5 glasses. A rest day with extra steps.",
            ),
            seeds.map { fallbackQuip(emptyList(), emptyList(), idle, it) },
        )
        assertEquals("Off the rails: Coffee ×7. Trained: Squat 25 reps. That is 3.6 reps per coffee.", quipFacts(listOf(st("Squat", 5, 5)), emptyList(), listOf(OffRail("Coffee", 7))))
    }

    /* ---------------------------------------------------- the model's line, tidied */

    @Test
    fun dropsQuotesAndKeepsTwoSentencesAtMost() {
        assertEquals("Three beers. Ten push-ups.", tidyQuip("\"Three beers. Ten push-ups. The beers win. Cheers.\""))
        // As the web tidies them: curly quotes, emoji and markdown stars go, and the line is one paragraph.
        assertEquals("Beer o’clock.", tidyQuip("  “Beer o’clock.”  🍺 "))
        assertEquals("One. Two!", tidyQuip("One. Two! Three? Four."))
        assertEquals("Bold", tidyQuip("**Bold**"))
        assertEquals("Line one. Line two.", tidyQuip("Line one.\n\nLine two."))
        assertEquals("A b c.", tidyQuip("A b c."))
    }

    @Test
    fun isRefusedWhenItBringsInANumberTheFactsDoNotHave() {
        val facts = "Off the rails: Donuts ×2. Trained: Bench press 24 reps. That is 12 reps per donut."
        assertNull(tidyQuip("Trained: Lifts 50kg. Rest: Naps 10 hours.", facts))
        assertEquals("24 reps against 2 donuts. The donuts are ahead.", tidyQuip("24 reps against 2 donuts. The donuts are ahead.", facts))
        assertEquals("Twelve reps a donut. Bold.", tidyQuip("Twelve reps a donut. Bold.", facts))
        assertEquals("Ten reps. 3.3 a beer.", tidyQuip("Ten reps. 3.3 a beer.", "Off the rails: Beer ×3. Trained: Push-ups 10 reps. That is 3.3 reps per beer."))
    }

    @Test
    fun isRefusedWhenTooLongEmptyOrTouchy() {
        assertNull(tidyQuip("x".repeat(161)))
        assertNull(tidyQuip("   "))
        assertNull(tidyQuip("Beer is basically medicine."))
    }

    /* ---------------------------------------------------- the prompt */

    @Test
    fun carriesTheFactsAndTheRulesAboutThePerson() {
        val p = quipPrompt("Off the rails: Beer ×3. Trained: nothing.")
        assertTrue(p.contains("Off the rails: Beer ×3. Trained: nothing."))
        assertTrue(p.contains("never about the person"))
        assertTrue(p.contains("15 words at most"))
        // Word for word as web/src/lib/quip.ts.
        assertEquals(
            "You are Unhinged, a workout tracker with a dry, deadpan sense of humour. React to this day in one or two short sentences, 15 words at most, in plain words, using the numbers given. " +
                "Be funny about the ratio of training to the rest, never about the person, their body or their weight. No health numbers, no advice, no emojis. " +
                "For example, for \"Off the rails: Pizza ×2. Trained: Running 30 min.\" you might say: Thirty minutes of running, two pizzas. The pizzas won on points.\nF",
            quipPrompt("F"),
        )
    }

    /* ---------------------------------------------------- whether a day gets a line */

    @Test
    fun getsTheLineWrittenInCodeAtOnceWhenSomethingWentOffTheRails() {
        assertEquals(fallbackQuip(listOf(pushups), emptyList(), listOf(beers), "s1"), firstQuip(listOf(pushups), emptyList(), listOf(beers), "3 beers then 10 push-ups", "s1"))
    }

    @Test
    fun getsNoneWithNothingOffTheRailsOrWhenTheWordsOrAThingAreTouchy() {
        assertNull(firstQuip(listOf(pushups), emptyList(), emptyList(), "10 push-ups", "s1"))
        assertNull(firstQuip(emptyList(), emptyList(), listOf(OffRail("Coffee", 2)), "visited dad in hospital, 2 coffees", "s1"))
        assertNull(firstQuip(emptyList(), emptyList(), listOf(OffRail("Painkillers", 2)), "took 2", "s1"))
    }

    @Test
    fun getsNoneWhenANoteAboutTheBodyCameWithIt() {
        assertNull(firstQuip(emptyList(), emptyList(), listOf(beers), "3 beers", "s1", bodyNote = true))
    }

    /* ---------------------------------------------------- a model line that arrives late */

    private val saved = Session("s1", "2026-11-25T04:00:00.000Z", "3 beers", Line.MOBILITY, readBy = ReadBy.CLOUD, offRails = listOf(beers), quip = "code line")

    @Test
    fun landsOnTheSessionAsItIsNowKeepingAnyChangeMadeMeanwhile() {
        assertEquals(saved.copy(words = "3 beers, changed", quip = "model line"), lateQuip(saved.copy(words = "3 beers, changed"), "code line", "model line"))
    }

    @Test
    fun isDroppedWhenTheSessionWasDeletedOrItsLineChanged() {
        assertNull(lateQuip(null, "code line", "model line"))
        assertNull(lateQuip(saved.copy(quip = "another line"), "code line", "model line"))
    }

    /* ---------------------------------------------------- more days that are not a joke */

    @Test
    fun coversIllnessHospitalsLossAndMedicineInEverydayWords() {
        for (line in listOf(
            "had the flu, 2 teas", "visited mum in the ICU, 2 coffees", "physiotherapy then 2 beers", "migraine all day, pizza", "took 2 ibuprofen",
            "grandad passed away, 3 whiskies", "covid, netflix", "fever, 2 soups", "headache, chips", "A&E at midnight", "paracetamol and tea", "antibiotics, wine",
        )) assertTrue(line, touchy(line))
    }

    /* ---------------------------------------------------- the line written in code reads naturally */

    private val run = ClassBlock("run 20 min", "Run", 20, Line.CARDIO)
    private val sixSeeds = listOf("a", "b", "c", "d", "e", "f")

    @Test
    fun saysARunAsRunning() {
        for (seed in sixSeeds) {
            val line = fallbackQuip(emptyList(), listOf(run), listOf(beers), seed)
            assertTrue(line, line.contains("20 minutes of running"))
        }
    }

    @Test
    fun makesPluralsTheUsualWay() {
        fun say(r: OffRail) = sixSeeds.joinToString(" ") { fallbackQuip(emptyList(), emptyList(), listOf(r), it) }
        for ((r, words) in listOf(
            OffRail("Glass", 5) to "5 glasses", OffRail("Whisky", 3) to "3 whiskies", OffRail("Glass of wine", 2) to "2 glasses of wine",
            OffRail("Beers", 3) to "3 beers", OffRail("Sandwich", 2) to "2 sandwiches",
        )) assertTrue(words, say(r).contains(words))
    }

    /** The lines web/src/lib/quip.ts wrote for these: its plurals, and an activity said as the doing of it. */
    @Test
    fun writesTheSameWordsAsTheWebForPluralsAndActivities() {
        assertEquals(
            listOf(
                "3 whiskies. A rest day with extra steps.", "2 glasses of wine. A rest day with extra steps.", "2 sandwiches. A rest day with extra steps.",
                "3 beers. A rest day with extra steps.", "2 boxes. A rest day with extra steps.", "2 days. A rest day with extra steps.",
                "4 pints of guinness. A rest day with extra steps.", "Glass. A rest day with extra steps.",
            ),
            listOf(
                OffRail("Whisky", 3), OffRail("Glass of wine", 2), OffRail("Sandwich", 2), OffRail("Beers", 3), OffRail("Box", 2), OffRail("Day", 2),
                OffRail("Pint of Guinness", 4), OffRail("Glass", 1),
            ).map { fallbackQuip(emptyList(), emptyList(), listOf(it), "s1") },
        )
        val wine = listOf(OffRail("Glass of wine", 2))
        val lifted = listOf(Station("", "Push-ups", null, 1, 10, null, null))
        assertEquals(
            listOf("running", "swimming", "stretching", "boxing", "yoga", "cycling").map { "2 glasses of wine, 10 reps and 25 minutes of $it. The glasses of wine are winning." },
            listOf("Run", "Swim", "Stretch", "Box", "Yoga", "Cycling").map { fallbackQuip(lifted, listOf(ClassBlock("", it, 25, Line.CARDIO)), wine, "s1") },
        )
        assertEquals(
            listOf("2 glasses of wine against 10 reps and 25 minutes of running. Bold strategy.", "10 reps and 25 minutes of running and 2 glasses of wine. Balance, of a kind."),
            listOf("a", "c").map { fallbackQuip(lifted, listOf(ClassBlock("", "Run", 25, Line.CARDIO)), wine, it) },
        )
    }

    /* ---------------------------------------------------- the line of a session that was changed */

    private val was = Session("s1", "2026-11-25T04:00:00.000Z", "3 beers", Line.MOBILITY, readBy = ReadBy.CLOUD, offRails = listOf(beers), quip = "the old line")

    @Test
    fun isKeptWhenTheSameThingsAreStillOffTheRails() {
        assertEquals("the old line", revisedQuip(was, emptyList(), emptyList(), listOf(beers), "3 beers, then 10 push-ups", false))
    }

    @Test
    fun isWrittenAgainWhenTheThingsChangedAndDroppedWhenTheDayTurnedTouchy() {
        assertEquals(firstQuip(emptyList(), emptyList(), listOf(pizza), "pizza", "s1"), revisedQuip(was, emptyList(), emptyList(), listOf(pizza), "pizza", false))
        assertNull(revisedQuip(was, emptyList(), emptyList(), listOf(beers), "3 beers, then the hospital", false))
        // As the web writes them for the same session.
        assertEquals("Pizza. A rest day with extra steps.", revisedQuip(was, emptyList(), emptyList(), listOf(pizza), "pizza", false))
        assertEquals("4 beers. A rest day with extra steps.", revisedQuip(was, emptyList(), emptyList(), listOf(OffRail("Beer", 4)), "4 beers", false))
        assertEquals("3 beers. A rest day with extra steps.", revisedQuip(was.copy(quip = null), emptyList(), emptyList(), listOf(beers), "3 beers", false))
        assertNull(revisedQuip(was, emptyList(), emptyList(), listOf(beers), "3 beers", true))
    }

    /* ---------------------------------------------------- a lift whose amount was not said, in the line */

    private val bridges = Station("glute bridges", "Glute bridge", Group.LEGS, 0, null, null, null)

    @Test
    fun aLiftWhoseAmountWasNotSaidIsNamedInTheFactsWithNoNumber() {
        assertEquals("Off the rails: Beer ×3. Trained: Glute bridge.", quipFacts(listOf(bridges), emptyList(), listOf(beers)))
    }

    @Test
    fun aLiftWhoseAmountWasNotSaidCountsAsTrainingInTheLineWrittenInCode() {
        for (seed in listOf("a", "b", "c")) {
            val line = fallbackQuip(listOf(bridges), emptyList(), listOf(beers), seed)
            assertTrue(line, Regex("glute bridge", RegexOption.IGNORE_CASE).containsMatchIn(line))
        }
    }

    /** The lines web/src/lib/quip.ts wrote for these sessions and ids, with lifts and an activity whose amounts were not said. */
    @Test
    fun writesTheSameLineAsTheWebWhenNoAmountWasSaid() {
        val seeds = listOf("s1", "id-1", "a", "b", "c", "d", "3f2b9c1e-8a47-4d2b-9e61-0c5d7a1b2e34", "e9a0c3d4-1b2f-4a6e-8c7d-5f4e3a2b1c0d", "")
        assertEquals(
            listOf(
                "3 beers, some glute bridges. The beers are winning.", "3 beers, some glute bridges. The beers are winning.", "3 beers against some glute bridges. Bold strategy.",
                "3 beers, some glute bridges. The beers are winning.", "Some glute bridges and 3 beers. Balance, of a kind.", "3 beers against some glute bridges. Bold strategy.",
                "3 beers against some glute bridges. Bold strategy.", "Some glute bridges and 3 beers. Balance, of a kind.", "Some glute bridges and 3 beers. Balance, of a kind.",
            ),
            seeds.map { fallbackQuip(listOf(bridges), emptyList(), listOf(beers), it) },
        )
        val planks = Station("3 sets of planks", "Plank", Group.CORE, 3, null, null, null)
        val run = ClassBlock("5k run", "Run", 0, Line.CARDIO)
        assertEquals("Off the rails: Beer ×3, Pizza. Trained: Glute bridge, Plank 3 sets, Run.", quipFacts(listOf(bridges, planks), listOf(run), listOf(beers, pizza)))
        assertEquals(
            listOf(
                "3 beers and pizza, some glute bridges, planks and run. The beers are winning.",
                "3 beers and pizza against some glute bridges, planks and run. Bold strategy.",
                "Some glute bridges, planks and run and 3 beers and pizza. Balance, of a kind.",
            ),
            listOf("s1", "a", "c").map { fallbackQuip(listOf(bridges, planks), listOf(run), listOf(beers, pizza), it) },
        )
    }

    @Test
    fun `a ratio said as a whole number is not taken for a made-up number`() {
        val facts = "Off the rails: Beer ×3. Trained: 40 reps and 15 minutes of walking. That is 13.3 reps per beer."
        assertEquals("13 reps per beer. Bold.", tidyQuip("13 reps per beer. Bold.", facts))
        assertEquals(null, tidyQuip("14 reps per beer.", facts))
    }
}
