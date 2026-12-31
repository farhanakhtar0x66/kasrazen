package app.kasrazen.data

import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Profile
import app.kasrazen.feature.you.trendLine
import kotlinx.serialization.json.Json
import org.junit.Test
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeightTest {
    private fun log(vararg kg: Pair<Int, Float>) = kg.fold(emptyList<WeighIn>()) { l, (d, w) -> l.with(d.toLong(), w) }

    @Test fun `one weigh-in a day, in order`() {
        assertEquals(listOf(WeighIn(1, 70f), WeighIn(3, 69f)), log(3 to 71f, 1 to 70f, 3 to 69f))
    }

    @Test fun `one heavy day barely moves the trend`() {
        val l = log(*(0..27).map { it to 70f }.toTypedArray(), 28 to 72f)
        assertTrue(l.trend().last() < 70.4f)
        assertEquals("0.3 kg up in 4 weeks", trendLine(l, Locale.UK))
    }

    @Test fun `a real loss shows, weighing weekly`() {
        val l = log(0 to 80f, 7 to 79.5f, 14 to 79f, 21 to 78.5f, 28 to 78f)
        val (kg, days) = l.change()!!
        assertEquals(28, days); assertTrue(kg in -2f..-1f, "$kg")
        assertTrue(trendLine(l, Locale.UK).endsWith("kg down in 4 weeks"))
    }

    @Test fun `no trend is claimed before a week`() {
        assertNull(log(0 to 80f, 6 to 78f).change())
        assertNull(emptyList<WeighIn>().change())
    }

    @Test fun `the athlete and food targets move with it, if they had a weight`() {
        val s = Saved(profile = Profile(body = Body(weightKg = 70f, heightCm = 175f)), fuel = FuelSettings(weightKg = 70f)).weighed(5, 68.5f)
        assertEquals(68.5f, s.profile!!.body.weightKg); assertEquals(68.5f, s.fuel.weightKg); assertEquals(68.5f, s.weights.single().kg)
        val none = Saved(profile = Profile()).weighed(5, 68.5f)
        assertNull(none.profile!!.body.weightKg); assertNull(none.fuel.weightKg)
    }

    @Test fun `saves from before weigh-ins still open`() {
        assertEquals(emptyList(), Json.decodeFromString<Saved>("""{"onboarded":true}""").weights)
    }
}
