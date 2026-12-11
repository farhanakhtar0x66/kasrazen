package app.kasrazen.engine

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Profile
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A doorway bar takes pull-ups and hangs, not muscle-ups or levers; a fixed bar takes both. */
class EquipFitTest {
    private val catalog = Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText())
    private fun ex(name: String) = catalog.exercises.values.first { it.name == name }
    private fun profile(vararg gear: Equip) = Profile(goal = Goal.GENERAL, experience = Experience.SOME, equipment = gear.toSet(), daysPerWeek = 3, minutesPerSession = 45)

    private val doorwayOnly = listOf("Muscle-up", "Kipping Muscle-up", "Front Lever", "Tuck Front Lever", "Back Lever", "Tuck Skin the Cat",
        "German Hang", "Clap Pull-up", "Explosive Pull-up", "Human Flag", "360° Pull", "Pullover", "Hanging Windshield Wiper")
    private val doorwayFine = listOf("Pull-up", "Chin-up", "Dead Hang", "Hanging Leg Raise", "Toes to Bar", "Archer Pull-up", "One-Arm Pull-up", "L-Hang")

    @Test fun doorwayBarLeavesOutSwingsLeversAndMuscleUps() {
        val k = Kasrazen(catalog, profile(Equip.PULLUP_BAR))
        doorwayOnly.forEach { assertFalse(k.canDo(ex(it)), "$it should need a fixed bar") }
        doorwayFine.forEach { assertTrue(k.canDo(ex(it)), "$it should work on a doorway bar") }
    }

    @Test fun fixedBarTakesEverything() {
        val k = Kasrazen(catalog, profile(Equip.PULLUP_BAR, Equip.FIXED_BAR))
        (doorwayOnly - "Human Flag").forEach { assertTrue(k.canDo(ex(it)), "$it should work on a fixed bar") }
    }
}
