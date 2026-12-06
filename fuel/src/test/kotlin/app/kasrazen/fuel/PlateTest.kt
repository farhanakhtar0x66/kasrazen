package app.kasrazen.fuel

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlateTest {
    private val meta = DishMeta(
        size = 256, tile = 0.6, threshold = 0.8, also = 0.5,
        classes = listOf(
            DishClass("rajma_chawal", "combo:Rajma chawal", 400.0, parts = listOf("rajma", "rice")),
            DishClass("rajma", "Rajma (kidney bean curry)", 150.0),
            DishClass("rice", "Rice, plain (boiled chawal)", 180.0),
            DishClass("dahi", "Dahi (curd, whole milk)", 100.0),
            DishClass("roti", "Roti / chapati (plain, no ghee)", 40.0, count = true),
        ),
    )

    private fun probs(vararg p: Float) = p

    @Test fun `rajma rice and dahi on one plate become three foods with typical grams`() {
        val r = Plate.read(probs(0.1f, 0.9f, 0.85f, 0.7f, 0.05f), meta)
        assertTrue(r.sure)
        assertEquals(listOf("Rajma (kidney bean curry)", "Rice, plain (boiled chawal)", "Dahi (curd, whole milk)"), r.items.map { it.term })
        assertEquals(listOf(150.0, 180.0, 100.0), r.items.map { it.grams })
        assertEquals(listOf("Rajma", "Rice", "Dahi"), r.items.map { it.displayName })
    }

    @Test fun `a whole plate hides its own parts and keeps the extras, with the combo's own portions`() {
        val r = Plate.read(probs(0.95f, 0.6f, 0.7f, 0.8f, 0.1f), meta)
        assertEquals(listOf("Rajma chawal", "Dahi (curd, whole milk)"), r.items.map { it.term })
        assertEquals(0.0, r.items[0].grams)   // 0 = the database combo's usual grams
    }

    @Test fun `nothing over the threshold gives one guess and says it isn't sure`() {
        val r = Plate.read(probs(0.1f, 0.35f, 0.3f, 0.1f, 0.1f), meta)
        assertFalse(r.sure)
        assertEquals(listOf("Rajma (kidney bean curry)"), r.items.map { it.term })
        assertTrue(Plate.read(probs(0.1f, 0.1f, 0.1f, 0.1f, 0.1f), meta).items.isEmpty())
    }

    @Test fun `once one dish is certain, a second dish above the lower bar joins it`() {
        // masala-dosa-style: one 0.85, the side at 0.68: both; a 0.4 stays out
        val r = Plate.read(probs(0.1f, 0.85f, 0.68f, 0.4f, 0.1f), meta)
        assertEquals(listOf("Rajma (kidney bean curry)", "Rice, plain (boiled chawal)"), r.items.map { it.term })
        // nothing certain: the 0.68 alone doesn't count as sure
        assertFalse(Plate.read(probs(0.1f, 0.3f, 0.68f, 0.1f, 0.1f), meta).sure)
    }

    @Test fun `katori and glass dishes scale to the user's own sizes`() {
        val m = DishMeta(256, 0.6, 0.5, also = 0.5, classes = listOf(
            DishClass("dal", "Dal tadka (toor / arhar)", 150.0, type = "katori"),
            DishClass("lassi", "Lassi, sweet", 250.0, type = "glass"),
            DishClass("roti", "Roti / chapati (plain, no ghee)", 40.0, count = true)))
        val r = Plate.read(floatArrayOf(0.9f, 0.8f, 0.7f), m, Dishware(plateCm = 28, katoriMl = 200, glassMl = 300))
        assertEquals(listOf(200.0, 300.0, 40.0), r.items.map { it.grams })
    }

    @Test fun `at most six foods`() {
        val many = DishMeta(256, 0.6, 0.5, also = 0.5, classes = (0 until 10).map { DishClass("c$it", "Food $it", 100.0) })
        assertEquals(Plate.MAX_ITEMS, Plate.read(FloatArray(10) { 0.9f - it * 0.01f }, many).items.size)
    }

    @Test fun `the shipped classes file parses and every part names a class`() {
        val f = File("../app/src/main/assets/dish/classes.json")
        if (!f.exists()) return   // the recognizer isn't installed in this checkout
        val m = DishMeta.parse(f.readText())
        val keys = m.classes.map { it.key }.toSet()
        assertTrue(m.classes.size >= 50 && m.threshold in 0.1..0.95 && m.tile in 0.3..1.0)
        assertTrue(m.classes.all { c -> c.parts.all { it in keys } && c.grams > 0 })
    }
}
