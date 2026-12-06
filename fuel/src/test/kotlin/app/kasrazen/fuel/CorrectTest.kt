package app.kasrazen.fuel

import kotlin.test.Test
import kotlin.test.assertEquals

class CorrectTest {
    private val plate = listOf("Dal tadka", "Rice", "Papad")

    @Test fun `it's rajma not dal replaces the dal`() {
        assertEquals(listOf(Edit.Replace("dal", "rajma")), Correct.parse("It's rajma not dal", plate))
        assertEquals(listOf(Edit.Replace("dal", "rajma")), Correct.parse("not dal but rajma", plate))
        assertEquals(listOf(Edit.Replace("pulao", "rajma chawal")), Correct.parse("rajma chawal instead of pulao", listOf("Veg pulao")))
    }

    @Test fun `counts, grams and katoris, on the plate or added`() {
        assertEquals(listOf(Edit.Add("roti", Amount(count = 2.0))), Correct.parse("2 rotis", plate))
        assertEquals(listOf(Edit.SetAmount("rice", Amount(grams = 200.0))), Correct.parse("200g rice", plate))
        assertEquals(listOf(Edit.SetAmount("rice", Amount(grams = 250.0))), Correct.parse("rice 250 g", plate))
        assertEquals(listOf(Edit.Add("dahi", Amount(katori = 1.0))), Correct.parse("one katori dahi", plate))
        assertEquals(listOf(Edit.Add("idli", Amount(count = 3.0))), Correct.parse("idli x3", plate))
    }

    @Test fun `several fixes in one sentence`() {
        val e = Correct.parse("it's rajma not dal, add curd and 2 rotis, no papad", plate)
        assertEquals(listOf(Edit.Replace("dal", "rajma"), Edit.Add("curd"), Edit.Add("roti", Amount(count = 2.0)), Edit.Remove("papad")), e)
    }

    @Test fun `a bare name on a one-food plate means that food instead`() {
        assertEquals(listOf(Edit.Replace("Veg pulao", "rajma chawal")), Correct.parse("rajma chawal", listOf("Veg pulao")))
        assertEquals(listOf(Edit.Add("banana")), Correct.parse("banana", plate))
        assertEquals(emptyList(), Correct.parse("rice", plate))   // already there
    }

    @Test fun `plurals and filler`() {
        assertEquals("samosa", Correct.food("some samosas"))
        assertEquals("french fries", Correct.food("the french fries"))
        assertEquals("chaas", Correct.food("chaas"))
        assertEquals(1, Correct.match("the rice", plate))
        assertEquals(null, Correct.match("banana", plate))
    }

    @Test fun `grams from the food's own portions`() {
        val roti = Food(1, "Roti / chapati", Nutrients(297.0, 9.8, 46.0, 7.5, 9.0), portions = listOf(Portion("1 roti", 40.0, main = true), Portion("1 katori", 120.0)))
        val dal = Food(2, "Dal tadka", Nutrients(120.0, 6.0, 15.0, 4.0, 3.0), portions = listOf(Portion("1 katori", 150.0, main = true)))
        assertEquals(80.0, Correct.grams(Amount(count = 2.0), roti))
        assertEquals(150.0, Correct.grams(Amount(katori = 1.0), dal))
        assertEquals(180.0, Correct.grams(Amount(katori = 1.0), dal, katoriMl = 180))
        assertEquals(200.0, Correct.grams(Amount(grams = 200.0), dal))
        assertEquals(300.0, Correct.grams(Amount(count = 2.0), dal))   // no piece portion: the main portion
    }
}
