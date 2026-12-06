package app.kasrazen.fuel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FatTest {
    private fun food(name: String, prep: String? = null) = Food(1, name, Nutrients(100.0, 5.0, 10.0, 4.0, 1.0), prep = prep)
    private val dal = Item(food("Dal tadka (toor / arhar)"), 150.0)
    private val rice = Item(food("Rice, plain (boiled chawal)", "boiled"), 200.0)
    private val roti = Item(food("Roti / chapati (plain, no ghee)"), 80.0)
    private val paneer = Item(food("Paneer butter masala", "curry"), 150.0)

    @Test fun `cooked means curries, dals and fried things, not plain rice, roti, dahi or fruit`() {
        assertTrue(Fat.cooked(dal.food)); assertTrue(Fat.cooked(paneer.food)); assertTrue(Fat.cooked(food("Aloo paratha")))
        assertFalse(Fat.cooked(rice.food)); assertFalse(Fat.cooked(roti.food))
        assertFalse(Fat.cooked(food("Dahi (curd, whole milk)"))); assertFalse(Fat.cooked(food("Banana")))
    }

    @Test fun `home changes nothing, restaurant adds and light removes oil by weight`() {
        assertNull(Fat.addon(dal, OilLevel.HOME))
        val rich = Fat.addon(dal, OilLevel.RICH)!!
        assertEquals(7.2, rich.add.fat, 0.01)                 // 4 g/100 g × 1.5 × 1.2
        assertEquals(63.6, rich.add.kcal, 0.1)
        assertEquals(-3.0, Fat.addon(dal, OilLevel.LIGHT)!!.add.fat, 0.01)
        assertNull(Fat.addon(rice, OilLevel.RICH))
    }

    @Test fun `applying a level replaces the previous one and keeps other extras`() {
        val withGhee = dal.copy(addons = listOf(Addon.GHEE))
        val once = Fat.apply(listOf(withGhee, rice), OilLevel.RICH)
        val twice = Fat.apply(once, OilLevel.LIGHT)
        assertEquals(2, twice[0].addons.size)
        assertTrue(twice[0].addons.any { it == Addon.GHEE })
        assertEquals(-3.0, twice[0].addons.first { it.label.startsWith("Oil:") }.add.fat, 0.01)
        assertEquals(1, Fat.apply(twice, OilLevel.HOME)[0].addons.size)
        assertTrue(twice[1].addons.isEmpty())
    }

    @Test fun `the pills start where the photo reader pointed`() {
        assertEquals(OilLevel.RICH, Fat.guess(listOf(true, true, false)))
        assertEquals(OilLevel.HOME, Fat.guess(listOf(false, null, true)))
        assertEquals(OilLevel.HOME, Fat.guess(emptyList()))
    }
}
