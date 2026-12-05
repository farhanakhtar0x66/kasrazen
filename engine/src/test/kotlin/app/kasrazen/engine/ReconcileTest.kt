package app.kasrazen.engine

import app.kasrazen.engine.assess.Placed
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReconcileTest {
    private val real by lazy { Catalog.parse(java.io.File("../app/src/main/assets/catalog.json").readText()) }
    private val bare = Profile(experience = Experience.SOME)

    private fun start(p: Profile) = Kasrazen(real, p).let { k ->
        val placed = k.testSlots().map { s -> k.placementTest(s)!!.let { t -> t.record(8); t.result() } }
        k.createProgram(placed)
    }

    @Test fun `nothing changes when the settings don't`() {
        val s = start(bare)
        val (out, changes) = Kasrazen(real, bare).reconcile(s)
        assertEquals(s.slots, out.slots)
        assertTrue(changes.isEmpty())
    }

    @Test fun `a new pull-up bar moves pulling onto the bar ladder and keeps the rest`() {
        val s = start(bare)
        val withBar = bare.copy(equipment = setOf(Equip.PULLUP_BAR))
        val (out, _) = Kasrazen(real, withBar).reconcile(s)
        val pull = out.slots[Slot.V_PULL]!!
        assertTrue(real.ex(pull.exerciseId).equipment.contains(Equip.PULLUP_BAR) || pull.chainId != s.slots[Slot.V_PULL]!!.chainId, pull.exerciseId)
        assertEquals(s.slots[Slot.SQUAT], out.slots[Slot.SQUAT])
        // Every slot can actually be done with the new setup.
        val elig = Eligibility(real, withBar)
        out.slots.values.forEach { assertTrue(elig.canDo(real.ex(it.exerciseId)), it.exerciseId) }
    }

    @Test fun `a new limitation swaps out what it rules out`() {
        val s = start(bare)
        val p = bare.copy(limitations = setOf(Limitation.WRIST, Limitation.KNEE))
        val (out, changes) = Kasrazen(real, p).reconcile(s)
        val elig = Eligibility(real, p)
        out.slots.values.forEach { assertTrue(elig.canDo(real.ex(it.activeId)), it.activeId) }
        assertTrue(changes.isNotEmpty())
    }

    @Test fun `a new goal moves rep ranges and keeps targets inside them`() {
        val s = start(bare)
        val p = bare.copy(goal = app.kasrazen.engine.model.Goal.ENDURANCE)
        val (out, changes) = Kasrazen(real, p).reconcile(s)
        val push = out.slots[Slot.H_PUSH]!!
        assertEquals(12, push.lo)
        assertTrue(push.targets.all { it in push.lo..push.hi })
        assertEquals(s.slots[Slot.H_PUSH]!!.exerciseId, push.exerciseId)
        assertTrue(changes.isNotEmpty())
    }

    @Test fun `tracks turned off are parked and come back as they were`() {
        val withSwim = bare.copy(tracks = setOf(Track.STRENGTH, Track.SWIM), equipment = setOf(Equip.POOL))
        val s0 = Kasrazen(real, bare).reconcile(start(bare)).first
        val (on, _) = Kasrazen(real, withSwim).reconcile(s0, mapOf(Slot.SWIM to DisciplineStart(stepIndex = 3)))
        val swim = on.slots[Slot.SWIM]!!
        assertEquals(Eligibility(real, withSwim).ladder(swim.chainId)[3].second.id, swim.exerciseId)
        val (off, _) = Kasrazen(real, bare).reconcile(on)
        assertTrue(Slot.SWIM !in off.slots && Slot.SWIM in off.parked)
        val (back, _) = Kasrazen(real, withSwim).reconcile(off)
        assertEquals(swim, back.slots[Slot.SWIM])
    }
}
