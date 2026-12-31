package app.kasrazen.fuel

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FuelTest {
    private val syn = mapOf("rajmah" to "rajma", "chawal" to "rice", "curd" to "dahi", "yogurt" to "dahi", "chapati" to "roti")

    private fun food(id: Long, name: String, kcal: Double, p: Double, c: Double, f: Double, vararg portions: Portion) =
        Food(id, name, Nutrients(kcal, p, c, f), portions.toList())

    @Test fun `calories come from the database row and the grams`() {
        val rice = food(1, "Rice", 130.0, 2.7, 28.2, 0.3)
        val n = Item(rice, 200.0).nutrients
        assertEquals(260.0, n.kcal, 1e-9)
        assertEquals(56.4, n.carbs, 1e-9)
    }

    @Test fun `rajma chawal with dahi adds up per item`() {
        val rajma = food(1, "Rajma", 143.7, 5.95, 16.41, 5.78, Portion("1 katori", 150.0, true))
        val rice = food(2, "Rice", 130.0, 2.69, 28.17, 0.28, Portion("1 plate", 200.0, true))
        val dahi = food(3, "Dahi", 61.0, 3.47, 4.66, 3.25, Portion("1 katori", 150.0, true))
        val plate = listOf(Item(rajma, 150.0), Item(rice, 200.0), Item(dahi, 150.0))
        val total = Nutrients.sum(plate.map { it.nutrients })
        assertEquals(567.1, total.kcal, 0.1)
        assertEquals(19.5, total.protein, 0.1)
        assertEquals(87.9, total.carbs, 0.1)
        assertEquals(14.1, total.fat, 0.1)
        // Half a katori more rajma and a tsp of ghee on top.
        val more = plate.toMutableList().apply { this[0] = this[0].scaled(1.5).copy(addons = listOf(Addon.GHEE)) }
        assertEquals(567.1 + 143.7 * 0.75 + 45, Nutrients.sum(more.map { it.nutrients }).kcal, 0.1)
        assertEquals("1.5 × katori", more[0].amountText())
        assertEquals("1 katori", plate[2].amountText())
    }

    @Test fun `text folds hinglish to one spelling`() {
        assertEquals("rajma rice dahi", Text.fold("Rajmah-Chawal + Curd!", syn))
    }

    @Test fun `match query ANDs words and prefixes the last`() {
        assertEquals("\"rajma\" \"rice\" \"da\"*", Search.matchQuery("rajmah chawal da", syn))
        assertEquals("\"rajma\"* OR \"dahi\"*", Search.matchQuery("rajma curd", syn, any = true))
        assertNull(Search.matchQuery("  ", syn))
        // A name the vision model gave: whole words, singular or plural, so "tomato" finds "Tomatoes, raw" but "roti" never "rotisserie".
        assertEquals("(\"tomato\" OR \"tomatos\" OR \"tomatoes\")", Search.wholeWords("Tomato", syn))
        assertEquals("(\"rajma\" OR \"rajmas\" OR \"rajmaes\") AND (\"onions\")", Search.wholeWords("rajmah onions", syn))
    }

    @Test fun `plate splits a query no single food covers`() {
        val hits = listOf(
            Search.Hit(1, -9.0, "rajma kidney bean curry rajma masala", 120.0, 2),
            Search.Hit(2, -6.0, "rice plain boiled rice", 106.0, 2),
            Search.Hit(3, -7.0, "dahi dahi whole milk", 106.0, 2),
            Search.Hit(4, -8.0, "dahi rice", 80.0, 2),
        )
        val plate = Search.plate("roti dahi rajma", syn, hits + Search.Hit(5, -5.0, "roti chapati", 120.0, 1))
        assertEquals(listOf(5L, 3L, 1L), plate.map { it.id })
        // A combo already covering every word means no plate is offered.
        assertTrue(Search.plate("rajma chawal", syn, hits + Search.Hit(-1, -20.0, "rajma rice", 0.0, 2, isCombo = true)).isEmpty())
    }

    @Test fun `a niche dish naming two words does not swallow plain staples`() {
        // Real scores from the database for "roti dal paneer".
        val hits = listOf(
            Search.Hit(13089, -13.23, "sweet split chickpea roti sweet chana dal roti puranpoli", 20.0, 2),
            Search.Hit(63, -9.86, "roti roti plain no ghee chapati", 100.0, 1),
            Search.Hit(75, -9.26, "dal tadka toor arhar dal", 100.0, 1),
            Search.Hit(70, -9.0, "paneer matar paneer", 90.0, 1),
        )
        assertEquals(listOf(63L, 75L, 70L), Search.plate("roti dal paneer", syn, hits).map { it.id })
    }

    @Test
    fun aCutIsOnlyForAdultsWithWeightToLose() {
        fun rest(b: Targets.Body, aim: Aim) = Targets.day(b, aim, 3, training = false)
        val teen = Targets.Body(80.0, 170.0, 17, true)
        val thin = Targets.Body(50.0, 175.0, 30, false)
        for (b in listOf(teen, thin)) {
            assertEquals(false, Targets.canCut(b))
            assertEquals(rest(b, Aim.MAINTAIN), rest(b, Aim.CUT))
        }
        assertEquals(true, Targets.canCut(teen.copy(age = 18)))
        assertEquals(450.0, (rest(Targets.Body(80.0, 175.0, 30, true), Aim.MAINTAIN).kcal - rest(Targets.Body(80.0, 175.0, 30, true), Aim.CUT).kcal).toDouble(), 10.0)
        // Small and older: a flat 450 less would leave under 1000 kcal.
        assertEquals(1200, rest(Targets.Body(48.0, 150.0, 70, false), Aim.CUT).kcal)
    }

    @Test fun `targets go up on training days, protein holds`() {
        val b = Targets.Body(70.0, 175.0, 25, true)
        val rest = Targets.day(b, Aim.MAINTAIN, 3, training = false)
        val train = Targets.day(b, Aim.MAINTAIN, 3, training = true)
        assertTrue(train.kcal > rest.kcal)
        assertEquals(rest.protein, train.protein)
        assertTrue(train.carbs > rest.carbs)
        assertEquals(1674.0, Targets.bmr(b), 1.0)
        assertTrue(abs(rest.kcal - 1674 * Targets.activity(3)) < 10)
    }

    @Test fun `reads an FSSAI style label`() {
        val text = """
            NUTRITIONAL INFORMATION
            Serving size 30 g
            Per 100 g   Per serving
            Energy 520 kcal  156 kcal
            Protein 6.5 g  2.0 g
            Total Carbohydrate 58.0 g 17.4 g
            Total Sugars 4.0 g
            Added Sugars 2.0 g
            Total Fat 29.0 g 8.7 g
            Saturated Fat 13.0 g
            Trans Fat 0.1 g
        """.trimIndent()
        val r = assertNotNull(Label.parse(text))
        assertEquals(520.0, r.per100.kcal)
        assertEquals(6.5, r.per100.protein)
        assertEquals(58.0, r.per100.carbs)
        assertEquals(29.0, r.per100.fat)
        assertEquals(30.0, r.servingG)
    }

    @Test fun `a per-serving label with its serving weight cut off is flagged, not passed off as per 100 g`() {
        val text = "Serving size 2/\nAmount per serving\nCalories\nTotal Fat 8g\nSaturated Fat 1g\nTrans Fat Og\nSodium 160mg\n" +
            "Total Carbohydrate 37\nDietary Fiber 4g\nTotal Sugars 12g\nProtein 3g\nIron 8mg"
        val r = Label.parse(text)!!
        assertTrue(r.perServing)
        assertEquals(null, r.servingG)
        assertEquals(37.0, r.per100.carbs, 0.01)
        assertFalse(Label.parse("Nutrition per 100 g\nEnergy 450 kcal\nProtein 6 g\nCarbohydrate 70 g\nTotal Fat 16 g")!!.perServing)
    }

    @Test fun `reads a US label as ML Kit splits it, per serving to per 100 g`() {
        // ML Kit's real text for the FDA 2016 sample label: big "230" lands far from "Calories", "(55g)" far from "Serving size".
        val text = listOf("Nutrition Facts", "8 servings per container", "Serving size", "Amount per serving", "Calories", "Total Fat 8g",
            "Saturated Fat 1g", "Trans Fat Og", "Cholesterol 0mg", "Sodium 160mg", "Dietary Fiber 4g", "Total Carbohydrate 37g", "Total Sugars 12g",
            "Protein 3g", "VitaminD 2mcg", "2/3 cup (55g)", "Includes 10g Added Sugars", "Calcium 260mg", "Iron 8mg", "Potassium 235mg", "230",
            "% Daily Value*", "10%", "5%").joinToString("\n")
        val r = assertNotNull(Label.parse(text))
        assertEquals(55.0, r.servingG)
        assertEquals(230 * 100 / 55.0, r.per100.kcal, 0.5)
        assertEquals(37 * 100 / 55.0, r.per100.carbs, 0.1)
        assertEquals(8 * 100 / 55.0, r.per100.fat, 0.1)
        assertEquals(3 * 100 / 55.0, r.per100.protein, 0.1)
    }

    @Test fun `label with kilojoules only converts`() {
        val r = assertNotNull(Label.parse("Energy 2176 kJ\nProtein 6.5g\nCarbohydrate 58g\nFat 29g"))
        assertEquals(520.0, r.per100.kcal, 0.5)
    }

    @Test fun `memory matches the same plate in any order`() {
        assertEquals(Memory.signature(listOf(3, 1, 2)), Memory.signature(listOf(2, 3, 1)))
        assertEquals(2.0 / 3, Memory.likeness(listOf(1, 2), listOf(1, 2, 3)), 1e-9)
    }
}
