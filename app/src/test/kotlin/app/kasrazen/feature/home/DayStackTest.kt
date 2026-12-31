package app.kasrazen.feature.home

import app.kasrazen.engine.model.Slot
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DayStackTest {
    @Test fun theCardInFrontSitsStillAndSharp() = Place(0f).run {
        assertEquals(0f, below); assertEquals(0f, sunk); assertTrue(visible)
    }

    @Test fun laterDaysComeFromBelowAndEarlierOnesSinkBack() {
        Place(.25f).run { assertEquals(.25f, below); assertEquals(0f, sunk) }
        Place(-.25f).run { assertEquals(0f, below); assertEquals(.25f, sunk) }
    }

    @Test fun cardsOutOfTheWayAreNotDrawn() {
        // A sunk card looks exactly like the edge of the pile it lands on, so hiding it there doesn't show.
        assertFalse(Place(1f).visible); assertFalse(Place(-1f).visible)
    }

    @Test fun workoutsAreNamedByWhatTheyTrain() {
        assertEquals("Full body", workoutName(listOf(Slot.H_PUSH, Slot.SQUAT, Slot.CORE)))
        assertEquals("Upper body", workoutName(listOf(Slot.V_PULL, Slot.CORE)))
        assertEquals("Legs", workoutName(listOf(Slot.HINGE)))
        assertEquals("Run", workoutName(listOf(Slot.RUN)))
    }
}
