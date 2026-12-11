package app.kasrazen.engine

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Profile
import kotlin.test.Test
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
}
