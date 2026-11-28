package site.hammerlimbo.unhinged.core

import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** Kilograms or pounds. Kept in step with web/src/lib/units.test.ts. */
class UnitsTest {
    @After fun back() { Units.current = WeightUnit.KG }

    private fun kg(line: String) = (readLine(line).first() as Read.Lift).station.kg

    @Test fun `starts in pounds in the United States and Canada, in kilograms elsewhere`() {
        assertEquals(WeightUnit.LB, unitForRegion("US"))
        assertEquals(WeightUnit.LB, unitForRegion("CA"))
        assertEquals(WeightUnit.KG, unitForRegion("IN"))
        assertEquals(WeightUnit.KG, unitForRegion("GB"))
        assertEquals(WeightUnit.KG, unitForRegion(""))
        assertEquals(WeightUnit.KG, unitForRegion(null))
    }

    @Test fun `shows 135 lb as 135 lb again, and kilograms to a decimal place`() {
        assertEquals("135 lb", fmtWeightWithUnit(toKg(135.0, WeightUnit.LB), WeightUnit.LB))
        assertEquals("137.5", fmtWeight(toKg(137.5, WeightUnit.LB), WeightUnit.LB))
        assertEquals("132.5", fmtWeight(60.0, WeightUnit.LB))
        assertEquals("61.2", fmtWeight(toKg(135.0, WeightUnit.LB), WeightUnit.KG))
    }

    @Test fun `reads a number with no unit in the unit in use`() {
        Units.current = WeightUnit.LB
        assertEquals(61.235, kg("bench 4x8 @135"))
        assertEquals(61.235, kg("bench 135 4x8"))
        Units.current = WeightUnit.KG
        assertEquals(60.0, kg("bench 4x8 @60"))
    }

    @Test fun `takes a unit written with the number over the unit in use`() {
        Units.current = WeightUnit.LB
        assertEquals(60.0, kg("bench 4x8 @60kg"))
        Units.current = WeightUnit.KG
        assertEquals(61.235, kg("bench 4x8 @135 lbs"))
        assertEquals(61.235, kg("bench 4x8 @135 pounds"))
    }

    @Test fun `reads weights per set and for in the unit in use`() {
        Units.current = WeightUnit.LB
        assertEquals(listOf("135", "155"), readLine("bench 135x8, 155x6").map { fmtWeight((it as Read.Lift).station.kg!!, WeightUnit.LB) })
        assertEquals(toKg(225.0, WeightUnit.LB), kg("squat 225 for 5, 5, 4"))
    }

    @Test fun `does not trust a small model's kg for a number written with no unit`() {
        Units.current = WeightUnit.LB
        val json = Json.parseToJsonElement("""{"intent":"log","items":[{"kind":"lift","name":"Bench press","sets":4,"reps":8,"weight":135,"unit":"kg"}]}""")
        assertEquals(61.235, (readModelAnswer(json, "benched 135 for 4 sets of 8")!!.first() as Read.Lift).station.kg)
    }

    @Test fun `keeps the model's unit for each weight when a line has both`() {
        Units.current = WeightUnit.LB
        val json = Json.parseToJsonElement("""{"intent":"log","items":[{"kind":"lift","name":"Bench press","sets":4,"reps":8,"weight":60,"unit":"kg"},{"kind":"lift","name":"Biceps curl","sets":3,"reps":10,"weight":25,"unit":"lb"}]}""")
        val got = readModelAnswer(json, "bench 60kg 4x8 and curls 25 lbs 3x10")!!.map { (it as Read.Lift).station.kg }
        assertEquals(listOf(60.0, toKg(25.0, WeightUnit.LB)), got)
    }

    @Test
    fun `the SIM's country wins over an English (US) phone in India`() {
        assertEquals("IN", phoneRegion("in", "in", "US", "Asia/Kolkata"))
        assertEquals(WeightUnit.KG, unitForRegion(phoneRegion("in", null, "US", "Asia/Kolkata")))
        assertEquals("US", phoneRegion("us", null, "US", "America/Chicago"))
        assertEquals("IN", phoneRegion("", "in", "US", "Asia/Kolkata"))
    }

    @Test
    fun `with no SIM, the language's region counts only when the time zone agrees`() {
        assertEquals(null, phoneRegion(null, null, "US", "Asia/Kolkata"))
        assertEquals("US", phoneRegion(null, null, "US", "America/New_York"))
        assertEquals("CA", phoneRegion(null, null, "CA", "America/Toronto"))
        assertEquals("GB", phoneRegion(null, null, "GB", "Europe/London"))
        assertEquals("US", phoneRegion(null, null, "US", null))
    }
}
