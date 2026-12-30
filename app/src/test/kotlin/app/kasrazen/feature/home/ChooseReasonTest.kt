package app.kasrazen.feature.home

import app.kasrazen.engine.schedule.Area
import org.junit.Test
import kotlin.test.assertEquals

class ChooseReasonTest {
    private val whole = Area.entries.toSet()

    @Test fun saysWhyInAFewWords() {
        assertEquals("Finds your starting level", reason(Area.LEGS, whole, isNew = true, doneThisWeek = 0, perWeek = 3))
        assertEquals("Legs are behind this week", reason(Area.LEGS, whole, isNew = false, doneThisWeek = 1, perWeek = 3))
        assertEquals("Day 2 of 3 this week", reason(null, whole, isNew = false, doneThisWeek = 1, perWeek = 3))
        assertEquals("Extra this week", reason(null, whole, isNew = false, doneThisWeek = 3, perWeek = 3))
    }

    /** Never gives a reason the workout doesn't answer. */
    @Test fun leavesOutWhatTheWorkoutDoesNotTrain() =
        assertEquals("Day 2 of 3 this week", reason(Area.LEGS, setOf(Area.UPPER), isNew = false, doneThisWeek = 1, perWeek = 3))
}
