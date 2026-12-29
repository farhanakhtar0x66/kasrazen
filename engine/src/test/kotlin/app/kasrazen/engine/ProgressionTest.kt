package app.kasrazen.engine

import app.kasrazen.engine.model.Aggressiveness
import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Phase
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProgressionTest {
    private val cat = Fixture.catalog
    private fun engine(p: Profile = Profile(goal = Goal.GENERAL, equipment = Fixture.fullGym)) = Kasrazen(cat, p)

    /** A program with H_PUSH on push-ups in BUILD at [targets]. */
    private fun program(k: Kasrazen, targets: List<Int> = listOf(5, 5, 5), ex: String = "pushup"): ProgramState {
        var st = k.createProgram(emptyList())
        st = k.setExercise(st, Slot.H_PUSH, ex)
        val s = st.slots.getValue(Slot.H_PUSH)
        return st.withSlot(s.copy(phase = Phase.BUILD, targets = targets))
    }

    private fun sets(vararg reps: Int, effort: Effort = Effort.SOLID) = reps.map { SetResult(it, effort) }
    private fun log(k: Kasrazen, st: ProgramState, day: Int, slot: Slot, vararg s: SetResult) =
        k.log(st, SessionLog(day, listOf(ExerciseResult(slot, st.slots.getValue(slot).activeId, s.toList()))))

    @Test fun `catalog fixture is valid`() = assertEquals(emptyList(), cat.problems())

    @Test fun `hitting targets adds one rep to the lowest set`() {
        val k = engine(); val st = program(k)
        val o = log(k, st, 1, Slot.H_PUSH, *sets(5, 5, 5).toTypedArray())
        assertEquals(listOf(6, 5, 5), o.state.slots.getValue(Slot.H_PUSH).targets)
        assertTrue(o.changes.any { it.kind == ChangeKind.TARGET_UP })
    }

    @Test fun `easy twice in a row adds two`() {
        val k = engine(); var st = program(k)
        st = log(k, st, 1, Slot.H_PUSH, *sets(5, 5, 5, effort = Effort.EASY).toTypedArray()).state
        assertEquals(listOf(6, 5, 5), st.slots.getValue(Slot.H_PUSH).targets)
        st = log(k, st, 3, Slot.H_PUSH, *sets(6, 5, 5, effort = Effort.EASY).toTypedArray()).state
        assertEquals(listOf(6, 6, 6), st.slots.getValue(Slot.H_PUSH).targets)
    }

    @Test fun `conservative needs two clean sessions`() {
        val k = engine(Profile(equipment = Fixture.fullGym, aggressiveness = Aggressiveness.CONSERVATIVE)); var st = program(k)
        st = log(k, st, 1, Slot.H_PUSH, *sets(5, 5, 5).toTypedArray()).state
        assertEquals(listOf(5, 5, 5), st.slots.getValue(Slot.H_PUSH).targets)
        st = log(k, st, 3, Slot.H_PUSH, *sets(5, 5, 5).toTypedArray()).state
        assertEquals(listOf(6, 5, 5), st.slots.getValue(Slot.H_PUSH).targets)
    }

    @Test fun `top of range advances and an under-range first try becomes transition sets`() {
        val k = engine(); var st = program(k, listOf(10, 10, 10))
        val o = log(k, st, 1, Slot.H_PUSH, *sets(10, 10, 10).toTypedArray())
        st = o.state
        val s = st.slots.getValue(Slot.H_PUSH)
        assertEquals("diamond_pushup", s.exerciseId)
        assertEquals(Phase.CALIBRATE, s.phase)
        assertTrue("pushup" in st.achieved)
        assertTrue(o.changes.any { it.kind == ChangeKind.ADVANCE })

        st = log(k, st, 3, Slot.H_PUSH, *sets(3, 2, 2).toTypedArray()).state
        val t = st.slots.getValue(Slot.H_PUSH)
        assertEquals(Phase.TRANSITION, t.phase)
        assertEquals("pushup", t.easierId)
        assertEquals(listOf(3, 2, 2), t.targets)
    }

    @Test fun `two misses lower the targets`() {
        val k = engine(); var st = program(k, listOf(8, 8, 8))
        st = log(k, st, 1, Slot.H_PUSH, *sets(8, 7, 6).toTypedArray()).state
        assertEquals(listOf(8, 8, 8), st.slots.getValue(Slot.H_PUSH).targets)
        st = log(k, st, 3, Slot.H_PUSH, *sets(8, 7, 6).toTypedArray()).state
        assertEquals(listOf(7, 7, 7), st.slots.getValue(Slot.H_PUSH).targets)
    }

    @Test fun `plateau escalates deload then variation`() {
        val k = engine(); var st = program(k, listOf(8, 8, 8))
        st = st.withSlot(st.slots.getValue(Slot.H_PUSH).copy(bestTotal = 30))
        var day = 1
        repeat(3) { st = log(k, st, day, Slot.H_PUSH, *sets(8, 7, 6).toTypedArray()).state; day += 2 }
        assertEquals(Phase.DELOAD, st.slots.getValue(Slot.H_PUSH).phase)
        assertEquals(2, k.prescribe(st, Slot.H_PUSH, day)!!.sets) // 60% of 3
        st = log(k, st, day, Slot.H_PUSH, *sets(8, 8).toTypedArray()).state; day += 2
        assertEquals(Phase.BUILD, st.slots.getValue(Slot.H_PUSH).phase)
        repeat(4) { st = log(k, st, day, Slot.H_PUSH, *sets(5, 5, 5).toTypedArray()).state; day += 2 }
        val s = st.slots.getValue(Slot.H_PUSH)
        assertEquals(Phase.VARIATION, s.phase)
        assertEquals("knuckle_pushup", s.standInId)
    }

    @Test fun `a stalled slot does not hold others back`() {
        val k = engine(); var st = program(k, listOf(8, 8, 8))
        st = k.setExercise(st, Slot.SQUAT, "squat").let { it.withSlot(it.slots.getValue(Slot.SQUAT).copy(phase = Phase.BUILD, targets = listOf(6, 6, 6))) }
        var day = 1
        repeat(4) {
            st = k.log(st, SessionLog(day, listOf(
                ExerciseResult(Slot.H_PUSH, "pushup", sets(6, 6, 6)),
                ExerciseResult(Slot.SQUAT, "squat", sets(*st.slots.getValue(Slot.SQUAT).targets.toIntArray())),
            ))).state
            day += 2
        }
        assertTrue(st.slots.getValue(Slot.SQUAT).targets.sum() > 18, "squat kept progressing")
        assertTrue(st.slots.getValue(Slot.H_PUSH).targets.sum() <= 24)
    }

    @Test fun `ask-first mode waits for confirmation`() {
        val k = engine(Profile(equipment = Fixture.fullGym, autoAdvance = false)); var st = program(k, listOf(10, 10, 10))
        val o = log(k, st, 1, Slot.H_PUSH, *sets(10, 10, 10).toTypedArray())
        st = o.state
        assertEquals("pushup", st.slots.getValue(Slot.H_PUSH).exerciseId)
        assertTrue(st.slots.getValue(Slot.H_PUSH).advanceReady)
        st = k.confirmAdvance(st, Slot.H_PUSH)
        assertEquals("diamond_pushup", st.slots.getValue(Slot.H_PUSH).exerciseId)
    }

    @Test fun `pinned exercise never advances`() {
        val k = engine(Profile(equipment = Fixture.fullGym, pinned = setOf("pushup"))); var st = program(k, listOf(10, 10, 10))
        st = log(k, st, 1, Slot.H_PUSH, *sets(10, 10, 10).toTypedArray()).state
        assertEquals("pushup", st.slots.getValue(Slot.H_PUSH).exerciseId)
    }

    @Test fun `pain twice moves to a safer alternative`() {
        val k = engine(); var st = program(k)
        val pain = SetResult(5, Effort.SOLID, pain = true)
        st = log(k, st, 1, Slot.H_PUSH, pain, pain, pain).state
        val o = log(k, st, 3, Slot.H_PUSH, pain, pain, pain)
        assertEquals("knuckle_pushup", o.state.slots.getValue(Slot.H_PUSH).exerciseId)
        assertTrue(o.changes.any { it.kind == ChangeKind.PAIN })
    }

    @Test fun `one painful set stops the target from rising`() {
        val k = engine(); val st = program(k, listOf(5, 5, 5))
        val o = log(k, st, 1, Slot.H_PUSH, SetResult(8), SetResult(8), SetResult(8, pain = true))
        val s = o.state.slots.getValue(Slot.H_PUSH)
        assertEquals("pushup", s.exerciseId)
        assertEquals(listOf(4, 4, 4), s.targets)
        assertEquals(1, s.painCount)
        assertFalse(s.advanceReady)
        assertEquals(listOf(ChangeKind.PAIN), o.changes.map { it.kind })
    }

    @Test fun `pain at the top of the range never moves up`() {
        val k = engine(); val st = program(k, listOf(10, 10, 10))
        val o = log(k, st, 1, Slot.H_PUSH, SetResult(12, Effort.EASY, pain = true), SetResult(12), SetResult(12))
        assertEquals("pushup", o.state.slots.getValue(Slot.H_PUSH).exerciseId)
        assertTrue(o.changes.none { it.kind == ChangeKind.ADVANCE })
    }

    @Test fun `pain on a one-off leaves the slot alone`() {
        val k = engine(); val st = program(k).let { it.withSlot(it.slots.getValue(Slot.H_PUSH).copy(painCount = 1)) }
        val o = k.log(st, SessionLog(1, listOf(ExerciseResult(Slot.H_PUSH, "incline_pushup", listOf(SetResult(5, pain = true))))))
        assertEquals("pushup", o.state.slots.getValue(Slot.H_PUSH).exerciseId)
        assertEquals(listOf(5, 5, 5), o.state.slots.getValue(Slot.H_PUSH).targets)
    }

    @Test fun `holds grow by seconds`() {
        val k = engine(); var st = k.createProgram(emptyList())
        st = k.setExercise(st, Slot.CORE, "plank")
        st = st.withSlot(st.slots.getValue(Slot.CORE).copy(phase = Phase.BUILD, targets = listOf(10, 10, 10)))
        st = log(k, st, 1, Slot.CORE, *sets(10, 10, 10).toTypedArray()).state
        assertEquals(listOf(12, 10, 10), st.slots.getValue(Slot.CORE).targets)
    }

    @Test fun `per-side asymmetry is flagged and gets an extra set`() {
        val k = engine(); var st = k.createProgram(emptyList())
        st = k.setExercise(st, Slot.SQUAT, "split_squat")
        st = st.withSlot(st.slots.getValue(Slot.SQUAT).copy(phase = Phase.BUILD, targets = listOf(6, 6, 6)))
        val o = log(k, st, 1, Slot.SQUAT, SetResult(8, doneOther = 6), SetResult(8, doneOther = 6), SetResult(8, doneOther = 6))
        assertTrue(o.state.slots.getValue(Slot.SQUAT).asymmetry)
        assertEquals(4, k.prescribe(o.state, Slot.SQUAT, 3)!!.sets)
    }

    @Test fun `acrobatics stay locked until prerequisites are done`() {
        val k = engine(Profile(equipment = Fixture.fullGym, tracks = setOf(Track.STRENGTH, Track.ACRO))); var st = k.createProgram(emptyList())
        st = k.setExercise(st, Slot.ACRO, "cartwheel").let { it.copy(achieved = it.achieved - "pushup") }
        st = st.withSlot(st.slots.getValue(Slot.ACRO).copy(phase = Phase.BUILD))
        repeat(2) { st = log(k, st, 1 + it * 2, Slot.ACRO, SetResult(5), SetResult(5), SetResult(4)).state }
        assertEquals("cartwheel", st.slots.getValue(Slot.ACRO).exerciseId, "handspring needs push-ups too")
        st = st.copy(achieved = st.achieved + "pushup")
        repeat(2) { st = log(k, st, 5 + it * 2, Slot.ACRO, SetResult(5), SetResult(5), SetResult(4)).state }
        assertEquals("handspring", st.slots.getValue(Slot.ACRO).exerciseId)
    }

    @Test fun `running bouts lengthen and finish the step at its goal`() {
        val k = engine(Profile(equipment = Fixture.fullGym, tracks = setOf(Track.STRENGTH, Track.RUN)))
        var st = k.createProgram(emptyList(), mapOf(Slot.RUN to DisciplineStart(0, 60, 480)))
        var day = 1
        var steps = 0
        while (st.slots.getValue(Slot.RUN).exerciseId == "jogging" && steps < 60) {
            val t = st.slots.getValue(Slot.RUN).targets
            st = log(k, st, day, Slot.RUN, *t.map { SetResult(it) }.toTypedArray()).state
            day += 3; steps++
        }
        assertEquals("run_5k", st.slots.getValue(Slot.RUN).exerciseId)
        assertTrue(st.slots.getValue(Slot.RUN).capacity >= 1200)
        assertTrue(steps in 10..40, "took $steps sessions")
    }

    @Test fun `ladder placement climbs on easy results`() {
        val k = engine(Profile(goal = Goal.GENERAL, equipment = Fixture.fullGym, experience = app.kasrazen.engine.model.Experience.SOME))
        val t = k.placementTest(Slot.H_PUSH)!!
        assertEquals("pushup", t.current.id)
        assertEquals("diamond_pushup", t.record(20)?.id)
        assertNull(t.record(6))
        val p = t.result()
        assertEquals("diamond_pushup", p.exerciseId)
        val st = k.createProgram(listOf(p))
        assertEquals(listOf(4, 4, 4), st.slots.getValue(Slot.H_PUSH).targets)
        assertTrue("pushup" in st.achieved)
    }

    @Test fun `placement steps down when the start is too hard`() {
        val k = engine(Profile(equipment = Fixture.fullGym, experience = app.kasrazen.engine.model.Experience.SOME))
        val t = k.placementTest(Slot.H_PUSH)!!
        assertEquals("incline_pushup", t.record(2)?.id)
        assertNull(t.record(12))
        assertEquals("incline_pushup", t.result().exerciseId)
    }

    @Test fun `no equipment and sore wrists only get safe floor exercises`() {
        val p = Profile(equipment = emptySet(), limitations = setOf(Limitation.WRIST))
        val k = engine(p)
        val st = k.createProgram(emptyList())
        val plan = k.nextSession(st, 1)
        val all = st.slots.values.map { cat.ex(it.activeId) } + plan.items.map { cat.ex(it.exerciseId) }
        all.forEach { e ->
            assertTrue(e.equipment.all { it in Equip.ALWAYS }, "${e.id} needs ${e.equipment}")
            assertFalse(Limitation.WRIST in e.contraindications, "${e.id} is hard on wrists")
        }
        assertNotNull(st.slots[Slot.V_PULL], "pulling still possible with a towel")
        assertNull(st.slots[Slot.DIP], "no way to dip without furniture")
    }
}
