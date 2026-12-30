package app.kasrazen.engine

import app.kasrazen.engine.assess.LadderSearch
import app.kasrazen.engine.assess.Placed
import app.kasrazen.engine.assess.Placement
import app.kasrazen.engine.balance.Balance
import app.kasrazen.engine.balance.BalanceReport
import app.kasrazen.engine.model.Benchmark
import app.kasrazen.engine.model.BenchmarkResult
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.personal.Rating
import app.kasrazen.engine.personal.Standards
import app.kasrazen.engine.model.Change
import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Phase
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.SlotState
import app.kasrazen.engine.progress.Progression
import app.kasrazen.engine.rpg.DisciplineWindow
import app.kasrazen.engine.rpg.RankGoal
import app.kasrazen.engine.rpg.Rpg
import app.kasrazen.engine.rpg.Status
import app.kasrazen.engine.rpg.XpGain
import app.kasrazen.engine.progress.ProgressIndex
import app.kasrazen.engine.progress.Ranges
import app.kasrazen.engine.schedule.Area
import app.kasrazen.engine.schedule.Readiness
import app.kasrazen.engine.schedule.Scheduler
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.engine.schedule.at
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

/** Starting point for a discipline that is placed by questions rather than a max test. */
@Serializable
data class DisciplineStart(val stepIndex: Int = 0, val capacity: Int? = null, val volume: Int? = null)

@Serializable
data class Eta(val exerciseId: String, val days: Int)

/** The engine's public face. Stateless: every call takes the program state and returns a new one. */
class Kasrazen(val catalog: Catalog, val profile: Profile) {
    private val elig = Eligibility(catalog, profile)
    private val placement = Placement(catalog, profile)
    private val progression = Progression(catalog, profile)
    private val balance = Balance(catalog, profile)
    private val scheduler = Scheduler(catalog, profile)

    /** Main patterns worth testing in onboarding, given the user's setup. */
    fun testSlots(): List<Slot> = listOf(Slot.H_PUSH, Slot.V_PULL, Slot.H_PULL, Slot.SQUAT, Slot.HINGE, Slot.CORE, Slot.DIP)
        .filter { it in profile.enabledSlots() && placement.chainFor(it) != null }

    fun placementTest(slot: Slot): LadderSearch? = placement.start(slot)

    /**
     * Placement by a tap instead of a max test: [exerciseId] is the hardest step the user says they can do for several
     * clean reps (or a short hold). Their "max" is taken as the middle of that step's usual range, so the first
     * sessions start comfortably and the plan corrects itself from what they actually log.
     */
    fun placeByPick(slot: Slot, exerciseId: String): Placed? {
        val chain = placement.chainFor(slot) ?: return null
        val r = app.kasrazen.engine.progress.Ranges.range(catalog.ex(exerciseId), profile)
        return Placed(slot, chain, exerciseId, ((r.lo + r.hi) / 2).coerceAtLeast(1))
    }

    /** Where placement would start for this user's experience: the default pick in the tap picker. */
    fun suggestedStart(slot: Slot): Exercise? = placement.start(slot)?.current

        /** The steps a discipline slot can start on (placed by a question, not a max test). */
    fun disciplineLadder(slot: Slot): List<Exercise> =
        placement.chainFor(slot)?.let { c -> elig.ladder(c).map { it.second } }.orEmpty()

    fun createProgram(placed: List<Placed>, disciplines: Map<Slot, DisciplineStart> = emptyMap()): ProgramState {
        val bySlot = placed.associateBy { it.slot }
        val achieved = mutableSetOf<String>()
        val slots = mutableMapOf<Slot, SlotState>()

        val testedLevels = placed.map { catalog.ex(it.exerciseId).level }
        val inferredLevel = if (testedLevels.isEmpty()) 0f else testedLevels.average().toFloat() - 1f
        val offsets = profile.personal.levelOffset
        val testedOffset = placed.map { offsets[it.slot] ?: 0f }.average().takeIf { !it.isNaN() }?.toFloat() ?: 0f
        // Untested slots: tested average, shifted by how this body's guesses differ between slots.
        fun inferredFor(slot: Slot) = inferredLevel + (offsets[slot] ?: 0f) - testedOffset

        for (slot in profile.enabledSlots()) {
            val p = bySlot[slot]
            val chainId = p?.chainId ?: placement.chainFor(slot) ?: continue
            val ladder = elig.ladder(chainId).map { it.second }
            if (ladder.isEmpty()) continue
            val ex: Exercise = when {
                p != null -> catalog.ex(p.exerciseId)
                !slot.strength -> ladder[(disciplines[slot]?.stepIndex ?: 0).coerceIn(0, ladder.lastIndex)]
                else -> ladder.filter { it.level <= inferredFor(slot) && it.prerequisites.all { r -> r in achieved } }.lastOrNull() ?: ladder.first()
            }
            ladder.takeWhile { it.id != ex.id }.forEach { achieved += it.id }
            slots[slot] = newSlot(slot, chainId, ex, disciplines[slot], p?.max)
        }
        return ProgramState(slots, achieved)
    }

    /** A fresh slot on [ex]; [max] is a tested max (targets start at about 65% of it). */
    private fun newSlot(slot: Slot, chainId: String, ex: Exercise, d: DisciplineStart?, max: Int?): SlotState {
        val r = Ranges.range(ex, profile)
        val n = Ranges.sets(ex, profile, slot.strength)
        val state = SlotState(slot = slot, chainId = chainId, exerciseId = ex.id, targets = List(n) { r.lo }, lo = r.lo, hi = r.hi)
        return when (ex.metric) {
            Metric.DISTANCE_TIME -> {
                val swim = slot == Slot.SWIM
                val c = d?.capacity ?: if (swim) 25 else profile.personal.runStart.first
                val v = d?.volume ?: if (swim) 100 else profile.personal.runStart.second
                val bouts = ((v + c - 1) / c).coerceIn(1, 12)
                state.copy(capacity = c, volume = v, targets = List(bouts) { c }, phase = Phase.BUILD)
            }
            Metric.ROUNDS -> state.copy(targets = List(3) { r.lo }, phase = Phase.BUILD)
            Metric.SKILL_ATTEMPTS -> state.copy(targets = List(3) { 5 }, phase = Phase.BUILD)
            else -> if (max != null) {
                val t = max(1, (max * 0.65).roundToInt()).coerceAtMost(r.hi)
                state.copy(targets = List(n) { t })
            } else state
        }
    }

    /**
     * Fits a running program to changed settings (equipment, limitations, tracks) without starting over.
     * Slots that still work stay exactly as they are. A slot whose exercise is no longer possible, or
     * that can now use a better ladder (say, a pull-up bar arrived), moves to the nearest step at or
     * just under the level it had reached, and recalibrates. Slots that are turned off are parked and
     * come back as they were. New ones start from [starts] (disciplines) or from the levels reached
     * elsewhere (strength), a level lower to be safe.
     */
    fun reconcile(state: ProgramState, starts: Map<Slot, DisciplineStart> = emptyMap()): Pair<ProgramState, List<Change>> {
        val changes = mutableListOf<Change>()
        val enabled = profile.enabledSlots()
        val slots = mutableMapOf<Slot, SlotState>()
        val parked = state.parked.toMutableMap()
        var achieved = state.achieved
        val strengthLevels = state.slots.values.filter { it.slot.strength }.mapNotNull { catalog.exercises[it.exerciseId]?.level }
        val reached = if (strengthLevels.isEmpty()) 0f else strengthLevels.average().toFloat() - 1f
        fun doable(chainId: String) = catalog.chains[chainId]?.steps?.count { id -> elig.canDo(catalog.ex(id)) } ?: 0

        for ((slot, s) in state.slots) if (slot !in enabled) {
            parked[slot] = s
            changes += Change(slot, ChangeKind.SETUP, "${catalog.chains[s.chainId]?.name ?: "That path"} is off. Its progress is kept if you turn it back on.")
        }
        for (slot in enabled) {
            val old = state.slots[slot] ?: parked.remove(slot)
            val best = placement.chainFor(slot) ?: continue
            if (old == null) {
                val ladder = elig.ladder(best).map { it.second }
                if (ladder.isEmpty()) continue
                val ex = if (!slot.strength) ladder[(starts[slot]?.stepIndex ?: 0).coerceIn(0, ladder.lastIndex)]
                    else ladder.filter { it.level <= reached && elig.prerequisitesMet(it, achieved) }.lastOrNull() ?: ladder.first()
                achieved = achieved + ladder.takeWhile { it.id != ex.id }.map { it.id }
                slots[slot] = newSlot(slot, best, ex, starts[slot], null)
                changes += Change(slot, ChangeKind.SETUP, "Added: ${ex.name}.")
                continue
            }
            val home = catalog.exercises[old.exerciseId]
            val stillFine = home != null && elig.canDo(home) && elig.ladder(old.chainId).any { it.second.id == home.id }
            val better = best != old.chainId && doable(best) > doable(old.chainId)
            if (stillFine && !better) {
                // The stand-in (variation/regression) may have become impossible; drop it if so.
                val standIn = old.standInId?.let { catalog.exercises[it] }
                val kept = if (standIn != null && !elig.canDo(standIn)) old.copy(standInId = null, standInTargets = emptyList(), standInSessionsLeft = 0) else old
                slots[slot] = refit(kept, home, changes)
                continue
            }
            // Same step via an alternative first (keeps the slot's numbers meaningful), then the nearest step on the best ladder.
            val sameLevel = home?.let { elig.resolve(it.id) }?.takeIf { !better && elig.ladder(old.chainId).any { l -> l.second.id == it.id } }
            val level = home?.level ?: reached
            val chainId = if (sameLevel != null) old.chainId else best
            val ladder = elig.ladder(chainId).map { it.second }
            val to = sameLevel
                ?: ladder.filter { it.level <= level + 0.25f && elig.prerequisitesMet(it, achieved + old.exerciseId) }.lastOrNull()
                ?: ladder.firstOrNull() ?: continue
            achieved = achieved + ladder.takeWhile { it.id != to.id }.map { it.id }
            slots[slot] = progression.moveTo(old, to).copy(chainId = chainId, history = old.history, lastDay = old.lastDay)
            changes += Change(slot, ChangeKind.SETUP, "${home?.name ?: "Old exercise"} → ${to.name}. First session sets the new numbers.")
        }
        return state.copy(slots = slots, parked = parked, achieved = achieved) to changes
    }

    /** A new goal changes the rep range; targets are pulled into it so the next session makes sense. */
    private fun refit(s: SlotState, ex: Exercise, changes: MutableList<Change>): SlotState {
        if (ex.metric !in setOf(Metric.REPS, Metric.REPS_PER_SIDE, Metric.HOLD, Metric.HOLD_PER_SIDE)) return s
        val r = Ranges.range(ex, profile)
        if (r.lo == s.lo && r.hi == s.hi) return s
        val hold = ex.metric == Metric.HOLD || ex.metric == Metric.HOLD_PER_SIDE
        changes += Change(s.slot, ChangeKind.SETUP, "${ex.name}: now ${r.lo}–${r.hi}${if (hold) " s" else " reps"} a set.")
        return s.copy(lo = r.lo, hi = r.hi, targets = s.targets.map { it.coerceIn(r.lo, r.hi) })
    }

    /** The next workout, sized to how the user feels today. */
    fun nextSession(state: ProgramState, day: Int, readiness: Readiness = Readiness.OK): SessionPlan =
        scheduler.next(state, day, balance.report(state, day).focus)
            .at(readiness, lighter = state.slots.values.filter { it.phase == Phase.DELOAD }.map { it.slot }.toSet())

    /**
     * A workout of only [slot], for a day the user would rather run or swim. It works without that path being on: the
     * slot then waits in [ProgramState.parked], so it progresses but is never planned by itself. Null when the user can't do it.
     */
    fun only(state: ProgramState, slot: Slot, day: Int, readiness: Readiness = Readiness.OK): SessionPlan? {
        val k = host(slot)
        val s = k.side(state, slot) ?: return null
        return k.scheduler.only(slot, state.withSlot(s), day)?.at(readiness)
    }

    /** Someone who picks a swim has a pool today, whether or not they listed one as their gear. */
    private fun host(slot: Slot): Kasrazen = if (slot == Slot.SWIM && !profile.has(Equip.POOL)) poolside else this
    private val poolside by lazy { Kasrazen(catalog, profile.copy(equipment = profile.equipment + Equip.POOL)) }

    /** [slot] as it stands, on or parked, or a fresh start on its first step. */
    private fun side(state: ProgramState, slot: Slot): SlotState? {
        (state.slots[slot] ?: state.parked[slot])?.takeIf { s -> catalog.exercises[s.activeId]?.let(elig::canDo) == true }?.let { return it }
        val chain = placement.chainFor(slot) ?: return null
        return elig.ladder(chain).firstOrNull()?.let { newSlot(slot, chain, it.second, null, null) }
    }

    /** What's furthest behind this week, if anything clearly is. */
    fun behind(state: ProgramState, day: Int): Area? = scheduler.behind(state, day)

    /** Today's prescription for one slot, regardless of whether the scheduler would pick it. */
    fun prescribe(state: ProgramState, slot: Slot, day: Int) =
        state.slots[slot]?.let { scheduler.plan(it, day, isFocus = false) }

    data class LogOutcome(val state: ProgramState, val changes: List<Change>, val xp: XpGain? = null)

    fun log(state: ProgramState, session: SessionLog): LogOutcome {
        var s = state
        val changes = mutableListOf<Change>()
        for (r in session.results) {
            // A run or swim done with that path off counts for its parked slot.
            val away = r.slot !in s.slots && !r.slot.strength
            val k = if (away) host(r.slot) else this
            val o = k.progression.apply(if (away) k.side(s, r.slot)?.let(s::withSlot) ?: s else s, r, session.day)
            s = o.state; changes += o.changes
            if (away) s.slots[r.slot]?.let { s = s.copy(slots = s.slots - r.slot, parked = s.parked + (r.slot to it)) }
        }
        val gain = Rpg.gain(catalog, state, s, session, changes, ::progressIndex)
        val cleared = session.results.any { r -> r.sets.any { it.done > 0 } }
        s = s.copy(
            xp = state.xp + gain.total,
            questDays = if (cleared && session.day !in s.questDays) (s.questDays + session.day).takeLast(400) else s.questDays,
        )
        return LogOutcome(s, changes, gain)
    }

    /** Level, rank and stats for the home screen. */
    fun status(state: ProgramState, day: Int): Status = Rpg.status(catalog, profile, state, day, ::progressIndex)

    /** Next strength rank target and the lowest-scoring slot pulling the average down. */
    fun rankGoal(state: ProgramState): RankGoal? = Rpg.rankGoal(state, ::progressIndex)

    /** Rolling 28-day session count backing the Discipline score. */
    fun disciplineWindow(state: ProgramState, day: Int): DisciplineWindow = Rpg.disciplineWindow(profile, state, day)

    /** Strength moves that got harder in the last 28 days, out of all that count toward rank. */
    fun risen(state: ProgramState, day: Int): Pair<Int, Int> = Rpg.risen(state, day)

    fun balance(state: ProgramState, day: Int): BalanceReport = balance.report(state, day)

    fun progressIndex(s: SlotState): Float = ProgressIndex.of(s, catalog, elig)

    /** Estimated days until the next milestone in the slot's chain, from the last 3 weeks' slope. */
    fun eta(state: ProgramState, slot: Slot, day: Int): Eta? {
        val s = state.slots[slot] ?: return null
        val h = s.history.filter { it.day > day - 21 }
        if (h.size < 2) return null
        val slope = (h.last().index - h.first().index) / (h.last().day - h.first().day).coerceAtLeast(1)
        if (slope <= 0f) return null
        val idx = elig.stepIndex(s.chainId, s.exerciseId)
        val target = elig.ladder(s.chainId).map { it }.firstOrNull { it.first > idx && it.second.milestone }?.second
            ?: elig.nextStep(s.chainId, s.exerciseId) ?: return null
        val days = ((target.level - progressIndex(s)) / slope).roundToInt().coerceAtLeast(1)
        return Eta(target.id, days)
    }

    enum class Node { DONE, CURRENT, NEXT, LOCKED }

    /** A slot's ladder as the user can do it, each step marked done, current, next or locked. */
    fun path(state: ProgramState, slot: Slot): List<Pair<Exercise, Node>> {
        val s = state.slots[slot] ?: return emptyList()
        val ladder = elig.ladder(s.chainId).map { it.second }
        val cur = ladder.indexOfFirst { it.id == s.exerciseId }
        return ladder.mapIndexed { i, e ->
            e to when {
                cur < 0 -> if (e.id in state.achieved) Node.DONE else Node.LOCKED
                i < cur -> Node.DONE
                i == cur -> Node.CURRENT
                i == cur + 1 -> Node.NEXT
                else -> Node.LOCKED
            }
        }
    }

    /** The slot whose ladder holds [exerciseId], if it is part of the program. */
    fun slotFor(state: ProgramState, exerciseId: String): Slot? =
        state.slots.values.firstOrNull { s -> elig.ladder(s.chainId).any { it.second.id == exerciseId } }?.slot

    fun canDo(e: Exercise): Boolean = elig.canDo(e)

    // ------------------------------------------------------------ manual controls

    fun confirmAdvance(state: ProgramState, slot: Slot): ProgramState {
        val s = state.slots[slot] ?: return state
        if (!s.advanceReady) return state
        val home = catalog.ex(s.exerciseId)
        val inChain = elig.nextStep(s.chainId, s.exerciseId)
        val hop = if (inChain == null) elig.nextInSlot(home, s.chainId, state.achieved + home.id) else null
        val next = inChain ?: hop?.second ?: return state
        val moved = progression.moveTo(s, next, home).let { if (hop != null) it.copy(chainId = hop.first) else it }
        return state.copy(slots = state.slots + (slot to moved), achieved = state.achieved + s.exerciseId)
    }

    /**
     * "Can't do it here": what to do instead of [exerciseId] with this profile (which already leaves it out). The
     * closest move in the slot that is no harder: a listed alternative, another chain's variation or the step below.
     * Only when nothing that easy fits, the smallest step up, at most a level. A setup problem isn't a reason to train harder.
     */
    fun swapFor(exerciseId: String): Exercise? {
        val e = catalog.ex(exerciseId)
        val doable = catalog.chainsBySlot[catalog.slotOf(e)].orEmpty()
            .flatMap { c -> elig.ladder(c.id).map { it.second } }
            .filter { it.id != e.id }
        val listed = e.alternatives.mapNotNull { catalog.exercises[it] }.filter { it.id != e.id && elig.canDo(it) }
        return listed.filter { it.level <= e.level && it.level >= e.level - 1.5f }.maxByOrNull { it.level }
            ?: doable.filter { it.level <= e.level }.maxByOrNull { it.level }
            ?: (listed + doable).filter { it.level <= e.level + 1f }.minByOrNull { it.level }
    }

    fun setExercise(state: ProgramState, slot: Slot, exerciseId: String): ProgramState {
        val s = state.slots[slot] ?: return state
        val target = elig.resolve(exerciseId) ?: return state
        return state.withSlot(progression.moveTo(s, target))
    }

    fun stepUp(state: ProgramState, slot: Slot): ProgramState =
        state.slots[slot]?.let { s -> elig.nextStep(s.chainId, s.exerciseId)?.let { setExercise(state, slot, it.id) } } ?: state

    fun stepDown(state: ProgramState, slot: Slot): ProgramState =
        state.slots[slot]?.let { s -> elig.previousStep(s.chainId, s.exerciseId)?.let { setExercise(state, slot, it.id) } } ?: state

    // ------------------------------------------------------------ body & benchmarks

    /** Why the program looks the way it does for this body, in plain words. */
    fun personalNotes(): List<String> = profile.personal.notes

    fun benchmarks(): List<Benchmark> = catalog.data.benchmarks.filter { it.slot in profile.enabledSlots() }

    fun logBenchmark(state: ProgramState, day: Int, benchmarkId: String, seconds: Float): ProgramState =
        state.copy(benchmarks = state.benchmarks + BenchmarkResult(day, benchmarkId, seconds))

    /** Rating of the best time so far for [benchmarkId], graded for the user's age and sex. */
    fun benchmarkRating(state: ProgramState, benchmarkId: String): Rating? {
        val b = catalog.data.benchmarks.firstOrNull { it.id == benchmarkId } ?: return null
        val best = state.benchmarks.filter { it.benchmarkId == benchmarkId }.minOfOrNull { it.seconds } ?: return null
        return Standards.rate(b, best, profile.body)
    }

    fun alternativesFor(exerciseId: String): List<Exercise> =
        catalog.ex(exerciseId).alternatives.mapNotNull { catalog.exercises[it] }.filter { elig.canDo(it) }
}
