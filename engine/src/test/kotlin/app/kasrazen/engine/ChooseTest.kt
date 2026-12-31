package app.kasrazen.engine

import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import app.kasrazen.engine.schedule.Area
import app.kasrazen.engine.schedule.SessionPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Picking a run or swim instead of the planned workout. */
class ChooseTest {
    private val profile = Profile(equipment = Fixture.fullGym)
    private val k = Kasrazen(Fixture.catalog, profile)
    private fun all(plan: SessionPlan, day: Int) = SessionLog(day, plan.items.map { p -> ExerciseResult(p.slot, p.exerciseId, p.targets.map { SetResult(it) }) })
    private fun sets(st: ProgramState, day: Int, vararg slots: Slot) = k.log(st, SessionLog(day,
        slots.map { s -> ExerciseResult(s, st.slots.getValue(s).activeId, List(8) { SetResult(st.slots.getValue(s).lo) }) })).state

    @Test fun `a run works with the running path off, and never gets planned by itself`() {
        val st = k.createProgram(emptyList())
        val plan = assertNotNull(k.only(st, Slot.RUN, 0))
        assertEquals(listOf(Slot.RUN), plan.items.map { it.slot })
        val out = k.log(st, all(plan, 0)).state
        assertTrue(Slot.RUN !in out.slots && Slot.RUN in out.parked)
        assertEquals(st.slots, out.slots)
        assertTrue(out.xp > st.xp && out.questDays == listOf(0))
        assertTrue(k.nextSession(out, 1).items.none { it.slot == Slot.RUN })
        // It still progresses, and turning the path on picks it up from there.
        val volume = out.parked.getValue(Slot.RUN).volume
        assertTrue(volume > st.withSlot(out.parked.getValue(Slot.RUN)).let { plan.items[0].targets.sum() })
        val on = Kasrazen(Fixture.catalog, profile.copy(tracks = setOf(Track.STRENGTH, Track.RUN))).reconcile(out).first
        assertEquals(volume, on.slots.getValue(Slot.RUN).volume)
    }

    @Test fun `a path that is on is used as it is`() {
        val on = Kasrazen(Fixture.catalog, profile.copy(tracks = setOf(Track.STRENGTH, Track.RUN)))
        val st = on.createProgram(emptyList())
        val out = on.log(st, all(on.only(st, Slot.RUN, 0)!!, 0)).state
        assertTrue(Slot.RUN in out.slots && Slot.RUN !in out.parked)
    }

    @Test fun `no run when impact hurts, and no swim without one in the catalog`() {
        assertNull(Kasrazen(Fixture.catalog, profile.copy(limitations = setOf(Limitation.IMPACT))).let { it.only(it.createProgram(emptyList()), Slot.RUN, 0) })
        assertNull(k.only(k.createProgram(emptyList()), Slot.SWIM, 0))
    }

    @Test fun `a swim works for someone who never listed a pool`() {
        val real = Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText())
        val k = Kasrazen(real, Profile())
        val st = k.createProgram(emptyList())
        val plan = assertNotNull(k.only(st, Slot.SWIM, 0))
        assertEquals(Slot.SWIM, plan.items.single().slot)
        val out = k.log(st, all(plan, 0)).state
        assertTrue(Slot.SWIM in out.parked && Slot.SWIM !in out.slots)
        // The next one picks up from there.
        assertEquals(out.parked.getValue(Slot.SWIM).activeId, k.only(out, Slot.SWIM, 1)!!.items.single().exerciseId)
    }

    @Test fun `behind names the neglected part, and nothing in a fresh week`() {
        val st = k.createProgram(emptyList())
        assertNull(k.behind(st, 0))
        val upper = sets(st, 0, Slot.H_PUSH, Slot.H_PULL, Slot.V_PULL, Slot.DIP, Slot.CORE)
        assertEquals(Area.LEGS, k.behind(upper, 1))
        assertNull(k.behind(upper, 20))
        assertNull(k.behind(sets(upper, 1, Slot.SQUAT, Slot.HINGE), 2))
    }

    @Test fun `a run takes as long as its clock says, with no warm-up counted that isn't there`() {
        val st = k.createProgram(emptyList())
        val run = k.only(st, Slot.RUN, 0)!!
        val item = run.items.single()
        val clock = item.targets.sum() + 60 * (item.sets - 1)
        kotlin.test.assertTrue(run.warmup.isEmpty())
        kotlin.test.assertEquals((clock + 59) / 60, run.estMinutes)
    }
}
