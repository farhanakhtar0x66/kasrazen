package app.kasrazen.engine

import app.kasrazen.engine.model.Aggressiveness
import app.kasrazen.engine.model.Benchmark
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Tier
import app.kasrazen.engine.model.Track
import app.kasrazen.engine.personal.Standards
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PersonalTest {
    private val real by lazy { Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText()) }
    private val base = Profile(experience = Experience.SOME, equipment = setOf(Equip.PULLUP_BAR, Equip.TABLE, Equip.BACKPACK), tracks = setOf(Track.STRENGTH, Track.RUN, Track.SPRINT, Track.SWIM))

    @Test fun `no body details means no adjustments`() {
        val p = base.personal
        assertTrue(p.levelOffset.isEmpty() && p.restScale == 1f && !p.softImpact && p.notes.isEmpty())
        assertEquals(Aggressiveness.STANDARD, p.aggressiveness)
    }

    @Test fun `body fat is estimated from BMI with the Deurenberg formula`() {
        val b = Body(age = 30, sex = Sex.MALE, heightCm = 180f, weightKg = 81f)
        assertTrue(abs(b.bmi!! - 25f) < 0.01f)
        assertTrue(abs(b.bodyFat!! - 20.7f) < 0.05f, "${b.bodyFat}")
        assertTrue(b.bodyFatIsEstimate)
        assertNull(Body(age = 15, sex = Sex.MALE, heightCm = 170f, weightKg = 60f).bodyFat, "no adult formula for teens")
    }

    @Test fun `older heavier athlete starts easier, rests longer and skips impact but keeps running`() {
        val p = base.copy(body = Body(age = 68, sex = Sex.FEMALE, heightCm = 160f, weightKg = 95f))
        val me = p.personal
        assertTrue(me.softImpact && me.restScale > 1f && me.enduranceGrowth < 0.10f)
        assertEquals(Aggressiveness.CONSERVATIVE, me.aggressiveness)
        assertEquals(1, me.extraRestDays[Slot.SQUAT])
        assertTrue((me.levelOffset[Slot.H_PUSH] ?: 0f) < -2f)

        val k0 = Kasrazen(real, base); val k1 = Kasrazen(real, p)
        val start0 = k0.placementTest(Slot.H_PUSH)!!.current.level
        val start1 = k1.placementTest(Slot.H_PUSH)!!.current.level
        assertTrue(start1 < start0, "$start1 !< $start0")

        val elig = Eligibility(real, p)
        assertFalse(real.exercises.values.filter { real.slotOf(it) == Slot.SPRINT }.any { elig.canDo(it) }, "sprints should wait")
        assertTrue(elig.ladder("run").isNotEmpty(), "running stays available")
        assertTrue(k1.personalNotes().size >= 3)
    }

    @Test fun `under 16 never gets added weight`() {
        val elig = Eligibility(real, base.copy(body = Body(age = 14)))
        assertTrue(real.exercises.values.filter { Equip.BACKPACK in it.equipment }.none { elig.canDo(it) })
        assertTrue(Eligibility(real, base).let { e -> real.exercises.values.any { Equip.BACKPACK in it.equipment && e.canDo(it) } })
    }

    @Test fun `switching body adjustments off restores the defaults`() {
        val p = base.copy(body = Body(age = 70, sex = Sex.FEMALE, heightCm = 150f, weightKg = 100f), bodyAdjust = false)
        assertTrue(p.personal.levelOffset.isEmpty() && !p.personal.softImpact)
    }

    @Test fun `benchmarks are graded by sex and age`() {
        val b = Benchmark("sprint_100m", "100 m", Slot.SPRINT, male = listOf(15.5f, 13.5f, 12.2f, 11.2f), female = listOf(18f, 15.8f, 14.2f, 12.8f))
        assertEquals(Tier.ADVANCED, Standards.rate(b, 12.0f, Body(age = 25, sex = Sex.MALE)).tier)
        assertEquals(Tier.ELITE, Standards.rate(b, 12.0f, Body(age = 25, sex = Sex.FEMALE)).tier)
        assertEquals(Tier.ELITE, Standards.rate(b, 12.0f, Body(age = 60, sex = Sex.MALE)).tier)
        assertNull(Standards.rate(b, 17f, Body(age = 25, sex = Sex.MALE)).tier)
        assertEquals(11.2f, Standards.rate(b, 12.0f, Body(age = 25, sex = Sex.MALE)).nextTarget)
    }

    @Test fun `shipped benchmarks exist for sprint and swim`() {
        val ids = real.data.benchmarks.map { it.id }.toSet()
        assertTrue(real.data.benchmarks.any { it.slot == Slot.SPRINT } && real.data.benchmarks.any { it.slot == Slot.SWIM }, "$ids")
        real.data.benchmarks.forEach { b ->
            assertTrue(b.male.zipWithNext().all { (a, c) -> a > c } && b.female.zipWithNext().all { (a, c) -> a > c }, "${b.id} thresholds must get faster")
        }
    }
}
