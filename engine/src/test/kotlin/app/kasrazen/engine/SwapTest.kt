package app.kasrazen.engine

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Profile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** "Can't do it here" never swaps in a much harder move. */
class SwapTest {
    @Test fun swapStaysNearTheLevel() {
        val catalog = Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText())
        val gear = setOf(Equip.TABLE, Equip.PULLUP_BAR, Equip.CHAIR_BENCH)
        val base = Profile(goal = Goal.MUSCLE, experience = Experience.NEW, equipment = gear, daysPerWeek = 3, minutesPerSession = 30)
        for (name in listOf("Towel Door Row", "Incline Row", "Wall Push-up", "Assisted Squat", "Chin-up")) {
            val e = catalog.exercises.values.first { it.name == name }
            val k = Kasrazen(catalog, base.copy(excluded = setOf(e.id)))
            val to = assertNotNull(k.swapFor(e.id), "no swap for $name")
            assertTrue(to.id != e.id, "$name swapped to itself")
            assertTrue(to.level <= e.level + 1.5f, "$name (${e.level}) swapped up to ${to.name} (${to.level})")
        }
    }

    /** Every strength move, over the common setups: harder only when the slot holds nothing as easy, and then by a level at most. */
    @Test fun swapIsNoHarderWhenAnythingEasierFits() {
        val catalog = Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText())
        for (gear in listOf(emptySet(), setOf(Equip.PULLUP_BAR), setOf(Equip.TABLE, Equip.CHAIR_BENCH, Equip.FIXED_BAR, Equip.PARALLEL_BARS))) {
            val base = Kasrazen(catalog, Profile(equipment = gear))
            for (e in catalog.exercises.values.filter { catalog.slotOf(it).strength && base.canDo(it) }) {
                val k = Kasrazen(catalog, Profile(equipment = gear, excluded = setOf(e.id)))
                val to = k.swapFor(e.id) ?: continue
                val easier = catalog.chainsBySlot.getValue(catalog.slotOf(e)).flatMap { it.steps }.map(catalog::ex)
                    .any { it.id != e.id && it.level <= e.level && k.canDo(it) }
                assertTrue(to.level <= if (easier) e.level else e.level + 1f, "${e.name} (${e.level}) -> ${to.name} (${to.level})")
            }
        }
    }

    @Test fun warmUpSkipsMovesThatLoadASoreSpot() {
        val catalog = Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText())
        fun warmup(vararg sore: Limitation) = Kasrazen(catalog, Profile(limitations = sore.toSet())).let { it.nextSession(it.createProgram(emptyList()), 0).warmup }
        assertEquals(listOf("shoulder_band_work", "squat_sky_reach", "wrist_prep", "bodyline_drills"), warmup())
        assertEquals(listOf("shoulder_band_work", "squat_sky_reach"), warmup(Limitation.WRIST))
        assertEquals(listOf("squat_sky_reach", "wrist_prep", "bodyline_drills"), warmup(Limitation.SHOULDER))
    }
}
