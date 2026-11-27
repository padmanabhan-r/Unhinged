package site.hammerlimbo.unhinged.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelReaderTest {
    private fun lift(name: String, sets: Int?, reps: Int?, weight: Double?, unit: String? = if (weight == null) null else "kg", seconds: Int? = null) =
        """{"kind":"lift","name":"$name","sets":$sets,"reps":$reps,"seconds":$seconds,"weight":$weight,"unit":${unit?.let { "\"$it\"" }},"minutes":null}"""

    private fun read(vararg items: String, source: String = "x") = fromModel(parseModelText("""{"items":[${items.joinToString(",")}]}"""), source)

    @Test
    fun turnsALiftIntoAStationUnderTheAppsOwnName() {
        val r = read(lift("bench", 4, 8, 60.0), source = "four sets of eight on bench at sixty")!!.single() as Read.Lift
        assertEquals(Station("four sets of eight on bench at sixty", "Bench press", Group.PUSH, 4, 8, null, 60.0), r.station)
    }

    @Test
    fun convertsPoundsAndKeepsBodyweightAndHolds() {
        assertEquals(61.235, (read(lift("Bench press", 4, 8, 135.0, "lb"), source = "bench 4x8 135 lb")!!.single() as Read.Lift).station.kg)
        val r = read(lift("push ups", 3, 20, null, "none"), lift("plank", 3, null, null, null, 45))!!.map { (it as Read.Lift).station }
        assertEquals(listOf(Triple("Push-ups", 20, null), Triple("Plank", null, 45)), r.map { Triple(it.name, it.reps, it.seconds) })
    }

    @Test
    fun mergesIdenticalSetsInARow() {
        val r = read(lift("Squat", 1, 5, 100.0), lift("Squat", 1, 5, 100.0), lift("Squat", 1, 4, 100.0))!!.map { (it as Read.Lift).station }
        assertEquals(listOf(2 to 5, 1 to 4), r.map { it.sets to it.reps })
    }

    @Test
    fun readsAnActivityOntoItsLine() {
        val r = read("""{"kind":"activity","name":"badminton","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":60}""")!!.single() as Read.Class
        assertEquals(ClassBlock("x", "Badminton", 60, Line.SPORT), r.block)
    }

    @Test
    fun dropsWhatDoesNotFit() {
        assertNull(read(lift("Bench press", 4, 0, 60.0), lift("Squat", 99, 5, 80.0)))
        assertNull(read(lift("Deadlift", 3, 5, 900.0)))
        assertNull(fromModel(parseModelText("not json"), "x"))
        assertNull(fromModel(parseModelText("{}"), "x"))
        assertTrue(fromModel(parseModelText("```json\n{\"items\":[${lift("dips", 3, 10, 10.0)}]}\n```"), "x")!!.isNotEmpty())
    }

    @Test
    fun neverSendsABodyNote() {
        assertEquals("bench 4x8 @60", scrubForCloud("bench 4x8 @60 felt heavy, shoulder twingy"))
        assertEquals("deadlift 3x5 @120", modelInput("deadlift 3x5 @120 back was sore after"))
        assertTrue(readingPrompt("dedlift 3x5 @110").endsWith("Entry: dedlift 3x5 @110"))
    }

    @Test
    fun aBodyPartOnItsOwnIsAWorkoutNotANote() {
        assertEquals(Split("chest day", "felt great"), splitNote("chest day felt great"))
        assertEquals(Split("back and biceps 45 min", ""), splitNote("back and biceps 45 min"))
        assertEquals(Split("weighted pull ups 3x8 @10", ""), splitNote("weighted pull ups 3x8 @10"))
        assertEquals(Split("", "left knee"), splitNote("left knee"))
        assertEquals(Split("", "my lower back was sore"), splitNote("my lower back was sore"))
        assertEquals(Split("squats", "hurt my knee"), splitNote("squats hurt my knee"))
        assertEquals(Split("", "shoulder twingy"), splitNote("shoulder twingy"))
    }

    @Test
    fun readsWhatTheLineIsFor() {
        assertEquals(Intent.LOG, intentOf(parseModelText("""{"intent":"log","items":[]}""")))
        assertEquals(Intent.QUESTION, intentOf(parseModelText("""{"intent":"Question","items":[]}""")))
        assertNull(intentOf(parseModelText("""{"items":[]}""")))
        assertTrue(readingPrompt("x").contains("\"intent\""))
    }

    @Test
    fun anActivityTheAppDoesNotKnowRidesTheLineTheModelGave() {
        val r = read("""{"kind":"activity","name":"chest workout","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":60,"line":"strength"}""")!!.single() as Read.Class
        assertEquals(ClassBlock("x", "Chest workout", 60, Line.STRENGTH), r.block)
        // Without a line from the model, the app asks.
        val asked = read("""{"kind":"activity","name":"chest workout","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":60}""")!!.single() as Read.Class
        assertTrue(asked.block.unsure)
    }

    @Test
    fun aLiftWithNoWeightSaidTakesLastTimesAsAGuess() {
        val last: LastWeight = { if (it == "Lateral raise") 8.0 else null }
        val r = fromModel(parseModelText("{\"items\":[${lift("laterals", 3, 15, null)}, ${lift("push ups", 3, 20, null, "none")}]}"), "x", lastWeight = last)!!.map { (it as Read.Lift).station }
        assertEquals(8.0, r[0].kg)
        assertEquals(listOf(Guess.KG), r[0].guess)
        // Said to be bodyweight: no guess.
        assertNull(r[1].kg)
    }

    @Test
    fun aNumberIsAWeightWhateverUnitCameWithItAndAnActivityWithNoTimeIsLoggedAsTimeNotKnown() {
        assertEquals(80.0, (read(lift("Squat", 5, 5, 80.0, "none"))!!.single() as Read.Lift).station.kg)
        val json = parseModelText("""{"intent":"log","items":[{"kind":"activity","name":"5k run","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":null,"line":"cardio"}]}""")
        assertEquals(0, (fromModel(json, "x")!!.single() as Read.Class).block.minutes)
    }

    private val noNumbers = """"sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":null,"line":null"""

    @Test
    fun logsALiftNamedWithNoNumbersTheAmountNotKnown() {
        val bridges = (read("""{"kind":"lift","name":"glute bridges",$noNumbers}""")!!.single() as Read.Lift).station
        assertEquals(Station("x", "Glute bridge", Group.LEGS, 0, null, null, null), bridges)
        // Asked about no weight either: nothing is guessed from last time.
        val guessed = fromModel(parseModelText("""{"items":[{"kind":"lift","name":"glute bridges",$noNumbers}]}"""), "x", lastWeight = { 20.0 })!!.single() as Read.Lift
        assertEquals(Pair(null, emptyList<Guess>()), Pair(guessed.station.kg, guessed.station.guess))
        // Sets said and nothing else ("3 sets of planks"): the sets are kept, the reps not known.
        val planks = (read("""{"kind":"lift","name":"plank","sets":3,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":null,"line":null}""")!!.single() as Read.Lift).station
        assertEquals(listOf("Plank", 3, null, null), listOf(planks.name, planks.sets, planks.reps, planks.seconds))
    }

    @Test
    fun dropsAMentionWithNoNumbersOfALiftOrActivityCountedElsewhereInTheLine() {
        val r = read(
            """{"kind":"lift","name":"pull ups",$noNumbers}""", """{"kind":"activity","name":"run",$noNumbers}""",
            lift("pull-ups", 20, 1, null, "none"), """{"kind":"activity","name":"run","sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":20,"line":null}""",
        )!!
        assertEquals(listOf("Pull-ups 20", "Run 20"), r.map { if (it is Read.Lift) "${it.station.name} ${it.station.sets}" else if (it is Read.Class) "${it.block.name} ${it.block.minutes}" else "" })
        // Said twice with no numbers either time: logged once.
        assertEquals(1, read("""{"kind":"lift","name":"bird dog",$noNumbers}""", """{"kind":"activity","name":"yoga",$noNumbers}""", """{"kind":"lift","name":"bird dogs",$noNumbers}""")!!.count { it is Read.Lift })
    }

    @Test
    fun marksThePartsTheRulesCannotRead() {
        val parts = readParts("four sets of eight on bench at sixty, ohp 3x10 @30 felt heavy, bench 60x8, 65x6, 70x4")
        assertEquals(listOf(true, false, false), parts.map { it.unread })
        assertEquals("felt heavy", parts[1].note)
        assertEquals(3, parts[2].read.size)
    }

    /* ------------------------------------------------ things that are not training (as web/src/lib/modelReader.test.ts) */

    private val none = """"sets":null,"reps":null,"seconds":null,"weight":null,"unit":null,"minutes":null,"line":null"""
    private fun other(name: String, count: Any?) = """{"kind":"other","name":"$name","count":$count,$none}"""
    private fun logged(vararg items: String) = fromModel(parseModelText("""{"intent":"log","items":[${items.joinToString(",")}]}"""), "x")

    @Test
    fun readsThingsThatAreNotTrainingApartFromLiftsAndActivities() {
        val got = logged(other("beer", 3), """{"kind":"lift","name":"push-ups","sets":1,"reps":10,"seconds":null,"weight":null,"unit":"none","minutes":null,"line":null,"count":null}""")!!
        assertTrue(Read.Other(OffRail("Beer", 3)) in got)
        assertTrue(got.any { it is Read.Lift })
    }

    @Test
    fun addsUpTheSameThingSaidTwice() {
        assertEquals(listOf(Read.Other(OffRail("Beer", 2))), logged(other("beer", 1), other("Beer", 1)))
    }

    @Test
    fun keepsALiftTheModelFiledAsSomethingElseAsALiftToCheck() {
        val st = (logged(other("push-ups", 10))!!.single() as Read.Lift).station
        assertEquals(Triple("Push-ups", 1, 10), Triple(st.name, st.sets, st.reps))
    }

    @Test
    fun takesAThingAndItsPluralAsTheSameThing() {
        assertEquals(listOf(Read.Other(OffRail("Beer", 2))), logged(other("beer", 1), other("Beers", 2)))
    }

    @Test
    fun logsAnActivityTheModelFiledAsSomethingElseTheTimeNotKnown() {
        val block = (logged(other("run", 1))!!.single() as Read.Class).block
        assertEquals("Run" to 0, block.name to block.minutes)
    }

    @Test
    fun takesALiftTheModelFiledAsSomethingElseWithNoCountAsOneSet() {
        // As the web: the lift goes on with one set, its reps not known.
        val st = (logged(other("push-ups", null))!!.single() as Read.Lift).station
        assertEquals(Triple("Push-ups", 1, null), Triple(st.name, st.sets, st.reps))
    }

    @Test
    fun countsEachMentionWhenNoneHasANumber() {
        assertEquals(listOf(Read.Other(OffRail("Beer", 3))), logged(other("beer", null), other("beer", null), other("beer", null)))
    }

    @Test
    fun takesATotalSaidAgainMentionByMentionOnceNotTwice() {
        assertEquals(listOf(Read.Other(OffRail("Beer", 3))), logged(other("beer", 3), other("beer", 1), other("beer", 1)))
        assertEquals(listOf(Read.Other(OffRail("Beer", 3))), logged(other("beer", 1), other("beer", 1), other("beer", 1)))
    }

    @Test
    fun dropsACountThatIsNotASensibleWholeNumber() {
        for (n in listOf("0", "1000", "2.5")) assertEquals(n, listOf(Read.Other(OffRail("Beer", null))), logged(other("beer", n)))
    }

    @Test
    fun neverShowsExerciseAsOffTheRailsAndKeepsEverythingElse() {
        for (ex in listOf("push-ups", "Push ups", "run", "yoga", "bench press", "badminton")) assertFalse(ex, logged(other(ex, 1))?.any { it is Read.Other } ?: false)
        for (thing in listOf("beer", "beers", "pizza", "donuts", "coffees", "watching netflix", "late night", "wine", "chips", "nap")) {
            assertTrue(thing, logged(other(thing, 1))?.first() is Read.Other)
        }
    }

    @Test
    fun cutsALongNameAtAWord() {
        val name = (logged(other("an extremely long and winding description of a very late night out", null))?.first() as? Read.Other)?.item?.name.orEmpty()
        assertTrue(name.length <= 40)
        assertEquals("An extremely long and winding", name)
    }

    @Test
    fun tellsTheReaderAboutThemInTheRulesKeptInCode() {
        assertTrue(readingPrompt("3 beers").contains("kind \"other\""))
        // The on-device model has no schema to follow on Android, only the shape in the prompt: it asks for a count too.
        assertTrue(readingPrompt("3 beers").contains("{\"kind\":\"other\",\"name\":\"\",\"count\":0}"))
    }

    // Sharmila's line on the S25 (25 Nov): in the old shape, every key on every item, its answer was about 315 tokens
    // against the phone's 256, was cut off, did not parse, and only the rules' "Cardio seconds 5 min" was left.
    private val sharmila = "I did: - 4 sets of squats, 5 reps each, with progressive weights: 8 kg (1 set), 10 kg (1 set), 12 kg (1 set), " +
        "16 kg (1 set), 2 sets of one-arm lateral press with an 8 kg kettlebell, Cardio for 5 minutes 37 seconds"

    @Test
    fun asksTheSmallModelForShortAnswersWithNoNullKeys() {
        val p = readingPrompt(sharmila)
        assertTrue(p.contains("a key whose value is null is left out"))
        val shape = p.lines().single { it.startsWith("Answer with JSON only") }
        assertFalse(shape, shape.contains(":null"))
    }

    @Test
    fun readsAShortAnswerWithTheNullKeysLeftOut() {
        val answer = """{"intent":"log","items":[""" +
            listOf(8, 10, 12, 16).joinToString(",") { """{"kind":"lift","name":"Squat","sets":1,"reps":5,"weight":$it,"unit":"kg"}""" } +
            "," + """{"kind":"lift","name":"One-arm lateral press","sets":2,"weight":8,"unit":"kg"}""" +
            "," + """{"kind":"activity","name":"Cardio","minutes":6,"line":"cardio"}]}"""
        // Well under the phone's 256 tokens at about three characters a token.
        assertTrue(answer.length / 3 < 200)
        val r = fromModel(parseModelText(answer), sharmila)!!
        assertEquals(listOf(8.0, 10.0, 12.0, 16.0), r.take(4).map { (it as Read.Lift).station.kg })
        assertEquals(2, (r[4] as Read.Lift).station.sets)
        assertEquals(ClassBlock(sharmila, "Cardio", 6, Line.CARDIO, unsure = false), (r[5] as Read.Class).block.copy(unsure = false))
    }

    @Test
    fun anOnDeviceAnswerThatIsCutOffGoesToTheCloudOnce() {
        val cut = parseModelText("""{"intent":"log","items":[{"kind":"lift","name":"Squat","sets":1,"reps":5,"wei""")
        assertNull(cut)
        assertTrue(askCloudAfter(onDevice = true, json = cut, mode = Mode.PREFER_ON_DEVICE, cloudCallsLeft = 5))
        // Not when it came from the cloud already, when the phone must answer alone, or when today's share is spent.
        assertFalse(askCloudAfter(onDevice = false, json = cut, mode = Mode.PREFER_ON_DEVICE, cloudCallsLeft = 5))
        assertFalse(askCloudAfter(onDevice = true, json = cut, mode = Mode.ONLY_ON_DEVICE, cloudCallsLeft = 5))
        assertFalse(askCloudAfter(onDevice = true, json = cut, mode = Mode.PREFER_ON_DEVICE, cloudCallsLeft = 0))
        // Not when the phone's answer was whole.
        assertFalse(askCloudAfter(onDevice = true, json = parseModelText("""{"intent":"note","items":[]}"""), mode = Mode.PREFER_ON_DEVICE, cloudCallsLeft = 5))
    }

    @Test
    fun asksForOneItemPerSeparateThingAndNeverAnAddedOne() {
        val p = readingPrompt("4 beers and a pizza")
        assertTrue(p.contains("one item for each separate thing"))
        assertTrue(p.contains("never add an item"))
        assertFalse(p.contains("late night"))
        assertTrue(p.contains("Exercise is never \"other\""))
    }

    @Test
    fun asksForEveryExerciseNamedEvenOneWithNoNumbers() {
        assertTrue(readingPrompt("glute bridges, bird dog, planks").contains("even one with no numbers"))
    }

    @Test
    fun theRulesTellSetsFromAWeight() {
        val p = readingPrompt("20x1 pullups")
        assertTrue(p.contains("\"4x8\" is 4 sets of 8"))
        assertTrue(p.contains("bodyweight lift"))
    }
}
