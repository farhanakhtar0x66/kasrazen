package app.kasrazen.engine

import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Phase
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.schedule.DayRing
import app.kasrazen.engine.schedule.Planned
import app.kasrazen.engine.schedule.Readiness
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.engine.schedule.at
import app.kasrazen.engine.schedule.minutesLeft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReadinessTest {
    private val k = Kasrazen(Fixture.catalog, Profile(equipment = Fixture.fullGym))
    private fun planned(slot: Slot, sets: Int, metric: Metric = Metric.REPS, pair: Slot? = null) =
        Planned(slot, "pushup", metric, sets, List(sets) { 8 - it }, restSec = 90, supersetWith = pair, estSec = 345)
    private fun plan(vararg p: Planned) = SessionPlan(0, emptyList(), p.toList(), (300 + p.sumOf { it.estSec }) / 60, emptyList())

    /** H_PUSH on push-ups with settled targets of three sets. */
    private fun program(phase: Phase = Phase.BUILD): ProgramState {
        val st = k.setExercise(k.createProgram(emptyList()), Slot.H_PUSH, "pushup")
        return st.withSlot(st.slots.getValue(Slot.H_PUSH).copy(phase = phase, targets = listOf(6, 6, 6)))
    }
    private fun log(st: ProgramState, day: Int, vararg reps: Int, effort: Effort = Effort.SOLID) =
        k.log(st, SessionLog(day, listOf(ExerciseResult(Slot.H_PUSH, "pushup", reps.map { SetResult(it, effort) })))).state
    private val ProgramState.push get() = slots.getValue(Slot.H_PUSH)

    @Test fun `sore halves the sets and fresh adds one, with the same reps`() {
        val p = plan(planned(Slot.H_PUSH, 3), planned(Slot.SQUAT, 4))
        assertEquals(listOf(1, 2), p.at(Readiness.SORE).items.map { it.sets })
        assertEquals(listOf(4, 5), p.at(Readiness.FRESH).items.map { it.sets })
        assertEquals(listOf(8, 7, 6, 6), p.at(Readiness.FRESH).items[0].targets)
        assertEquals(p, p.at(Readiness.OK))
        assertTrue(p.at(Readiness.SORE).estMinutes < p.estMinutes && p.estMinutes < p.at(Readiness.FRESH).estMinutes)
    }

    @Test fun `superset partners keep the same number of sets`() {
        val p = plan(planned(Slot.H_PUSH, 3, pair = Slot.H_PULL), planned(Slot.H_PULL, 3, pair = Slot.H_PUSH))
        for (r in Readiness.entries) assertEquals(1, p.at(r, lighter = setOf(Slot.H_PULL)).items.map { it.sets }.distinct().size, "$r")
    }

    @Test fun `fresh never adds to a light week or a long run`() {
        val p = plan(planned(Slot.H_PUSH, 2), planned(Slot.RUN, 1, Metric.DISTANCE_TIME), planned(Slot.SWIM, 4, Metric.DISTANCE_TIME))
        assertEquals(listOf(2, 1, 5), p.at(Readiness.FRESH, lighter = setOf(Slot.H_PUSH)).items.map { it.sets })
    }

    @Test fun `the goal is the first whole set past 80 percent`() {
        assertEquals(8, DayRing(0, 10).goal)
        assertEquals(15, DayRing(0, 18).goal)
        assertEquals(5, DayRing(0, 6).goal)
        assertNull(DayRing(0, 4).mark)
        assertTrue(DayRing(8, 10).goalMet); assertFalse(DayRing(7, 10).goalMet)
        assertFalse(DayRing(8, 10).full); assertTrue(DayRing(10, 10).full)
        assertFalse(DayRing(0, 0).goalMet)
    }

    @Test fun `minutes left falls to nothing`() {
        val p = plan(planned(Slot.H_PUSH, 3), planned(Slot.SQUAT, 3))
        assertEquals(p.estMinutes, p.minutesLeft(listOf(3, 3)))
        assertTrue(p.minutesLeft(listOf(0, 3)) in 1 until p.estMinutes)
        assertEquals(0, p.minutesLeft(listOf(0, 0)))
    }

    @Test fun `short days on target are not misses`() {
        var st = program()
        repeat(6) { st = log(st, it * 2, 6) }
        assertEquals(listOf(6, 6, 6), st.push.targets)
        assertEquals(Phase.BUILD, st.push.phase)
        assertEquals(0, st.push.missStreak)
        // A full day still goes up from there.
        assertEquals(listOf(7, 6, 6), log(st, 14, 6, 6, 6).push.targets)
    }

    @Test fun `a short day under target is still a miss`() = assertEquals(1, log(program(), 1, 4).push.missStreak)

    @Test fun `an extra set doesn't change how many are planned`() {
        val st = log(program(Phase.CALIBRATE), 1, 7, 7, 6, 6)
        assertEquals(3, st.push.targets.size)
        assertEquals(3, log(program(Phase.CALIBRATE), 1, 7).push.targets.size)
    }

    @Test fun `risen counts moves that got harder this month`() {
        val st = program()
        assertEquals(0, k.risen(st, 0).first)
        val up = log(log(st, 1, 6, 6, 6), 3, 7, 6, 6)
        assertEquals(1, k.risen(up, 3).first)
        assertEquals(0, k.risen(up, 60).first)
    }
}
