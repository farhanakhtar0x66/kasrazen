package app.kasrazen.engine.progress

import app.kasrazen.engine.Eligibility
import app.kasrazen.engine.model.Aggressiveness
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Change
import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.model.Effort
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Phase
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.ProgressPoint
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.model.SlotState
import app.kasrazen.engine.model.TrainingRecord
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Applies one exercise's logged sets to its slot. Only that slot changes:
 * a stalled or lagging slot never holds the others back.
 */
class Progression(private val catalog: Catalog, private val profile: Profile) {
    private val elig = Eligibility(catalog, profile)

    data class Outcome(val state: ProgramState, val changes: List<Change>)

    fun apply(program: ProgramState, r: ExerciseResult, day: Int): Outcome {
        val s0 = program.slots[r.slot] ?: return Outcome(program, emptyList())
        val out = mutableListOf<Change>()
        var achieved = program.achieved
        val sets = r.sets.ifEmpty { return Outcome(program, emptyList()) }

        var s = when {
            // Checked first: pain on a move that isn't the slot's own says nothing about the slot's exercise.
            r.exerciseId != s0.activeId && r.exerciseId != s0.exerciseId -> s0.also {
                // One left out part-way ("Can't do it here") has already changed the plan.
                if (r.exerciseId !in profile.excluded) out += Change(r.slot, ChangeKind.TARGET_REPEAT, "Logged ${name(r.exerciseId)} as a one-off. Your plan stays the same.")
            }
            sets.any { it.pain } -> if (s0.painCount + 1 >= 2) painResponse(s0, out) else easeOff(s0, out)
            else -> {
                val ex = catalog.ex(s0.activeId)
                when (ex.metric) {
                    Metric.REPS, Metric.REPS_PER_SIDE, Metric.HOLD, Metric.HOLD_PER_SIDE -> strength(s0, ex, sets, achieved, out)
                    Metric.SKILL_ATTEMPTS -> skill(s0, ex, sets, achieved, out)
                    Metric.ROUNDS -> rounds(s0, ex, sets, achieved, out)
                    Metric.DISTANCE_TIME -> endurance(s0, ex, sets, achieved, out)
                }
            }
        }
        if (s.exerciseId != s0.exerciseId && elig.stepIndex(s.chainId, s.exerciseId) > elig.stepIndex(s0.chainId, s0.exerciseId)) {
            achieved = achieved + s0.exerciseId
        }
        val index = ProgressIndex.of(s, catalog, elig)
        // One point a day: a swap mid-session logs two exercises for the same slot.
        s = s.copy(lastDay = day, history = (s.history.filter { it.day != day } + ProgressPoint(day, index)).takeLast(120))
        val records = (program.records + TrainingRecord(day, r.slot, r.exerciseId, sets.size)).filter { it.day > day - 28 }
        return Outcome(program.copy(slots = program.slots + (s.slot to s), achieved = achieved, records = records), out)
    }

    // ---------------------------------------------------------------- strength (reps & holds)

    private fun strength(s: SlotState, ex: Exercise, sets: List<SetResult>, achieved: Set<String>, out: MutableList<Change>): SlotState {
        val done = sets.map { it.effective }
        val hold = ex.metric == Metric.HOLD || ex.metric == Metric.HOLD_PER_SIDE
        val unit = if (hold) "s" else ""
        val asym = sets.any { it.doneOther != null && max(it.done, it.doneOther) > 0 && abs(it.done - it.doneOther).toFloat() / max(it.done, it.doneOther) > 0.2f }
        var st = s.copy(asymmetry = asym)
        if (asym && !s.asymmetry) out += Change(s.slot, ChangeKind.ASYMMETRY, "${ex.name}: one side is lagging. It gets an extra set until they match.")

        return when (s.phase) {
            Phase.CALIBRATE -> calibrate(st, ex, done, sets, achieved, out, unit)
            Phase.TRANSITION -> {
                if (cutShort(done, s.targets)) return held(s, ex, out)
                // A transition that never improves would otherwise go on forever: after 4 sessions
                // without a new best, build base on the easier exercise for a while, then come back.
                val total = done.sum()
                st = if (total > st.bestTotal) st.copy(bestTotal = total, sessionsSinceBest = 0) else st.copy(sessionsSinceBest = st.sessionsSinceBest + 1)
                val easier = st.easierId?.let { catalog.exercises[it] }
                if (st.sessionsSinceBest >= 4 && easier != null) {
                    val r = Ranges.range(easier, profile)
                    out += Change(s.slot, ChangeKind.REGRESS, "${ex.name} isn't moving yet. Six sessions of ${easier.name} with more reps first, then another go.")
                    return st.copy(phase = Phase.REGRESS, standInId = easier.id, standInSessionsLeft = 6, standInTargets = List(st.targets.size) { max(r.lo, r.hi - 2) }, sessionsSinceBest = 0, bestTotal = 0, plateauStep = 2)
                }
                val hit = hitAll(done, st.targets) && sets.none { it.effort == Effort.MAX }
                if (hit) {
                    val t = addToLowest(st.targets, 1, 1, st.lo)
                    if (t.min() >= st.lo) {
                        out += Change(s.slot, ChangeKind.TARGET_UP, "${ex.name}: full sets now. No more finishing with ${name(st.easierId)}.")
                        st.copy(phase = Phase.BUILD, targets = t, easierId = null, missStreak = 0)
                    } else {
                        out += Change(s.slot, ChangeKind.TARGET_UP, "${ex.name}: ${t.joinToString("/")}$unit next, then finish each set with ${name(st.easierId)}.")
                        st.copy(targets = t, missStreak = 0)
                    }
                } else missed(st, ex, out, unit, floor = 1)
            }
            Phase.DELOAD -> {
                out += Change(s.slot, ChangeKind.RETURN, "${ex.name}: light session done. Back to full targets.")
                st.copy(phase = Phase.BUILD, plateauStep = 1, sessionsSinceBest = 0, bestTotal = 0)
            }
            Phase.VARIATION, Phase.REGRESS -> standIn(st, ex, done, sets, out, unit)
            Phase.BUILD -> build(st, ex, done, sets, achieved, out, unit, hold)
        }
    }

    private fun calibrate(s: SlotState, ex: Exercise, done: List<Int>, sets: List<SetResult>, achieved: Set<String>, out: MutableList<Change>, unit: String): SlotState {
        val minDone = done.min()
        val maxEffort = sets.any { it.effort == Effort.MAX }
        if (minDone >= s.hi && !maxEffort) {
            out += Change(s.slot, ChangeKind.CALIBRATED, "${ex.name} is already easy for you.")
            return advance(s.copy(phase = Phase.BUILD, targets = List(s.targets.size) { s.hi }), ex, achieved, out)
        }
        if (minDone < s.lo) {
            val easier = s.easierId?.let { catalog.exercises[it] } ?: elig.previousStep(s.chainId, s.exerciseId)
            if (easier != null) {
                val hard = done.map { max(1, it) }
                out += Change(s.slot, ChangeKind.TRANSITION, "${ex.name}: do ${hard.joinToString("/")}$unit, then finish each set with ${easier.name}.")
                return s.copy(phase = Phase.TRANSITION, easierId = easier.id, targets = hard.sortedDescending())
            }
        }
        // One target per usual set, whether today had fewer (sore) or more (fresh).
        val best = done.map { it.coerceIn(1, s.hi) }.sortedDescending()
        val t = List(s.targets.size.coerceAtLeast(1)) { best.getOrElse(it) { best.last() } }
        out += Change(s.slot, ChangeKind.CALIBRATED, "${ex.name}: targets set from today, ${t.joinToString("/")}$unit.")
        return s.copy(phase = Phase.BUILD, targets = t, bestTotal = done.sum(), sessionsSinceBest = 0, easierId = null)
    }

    private fun build(s: SlotState, ex: Exercise, done: List<Int>, sets: List<SetResult>, achieved: Set<String>, out: MutableList<Change>, unit: String, hold: Boolean): SlotState {
        if (cutShort(done, s.targets)) return held(s, ex, out)
        val total = done.sum()
        var st = if (total > s.bestTotal) s.copy(bestTotal = total, sessionsSinceBest = 0, plateauStep = if (s.bestTotal > 0) 0 else s.plateauStep)
        else s.copy(sessionsSinceBest = s.sessionsSinceBest + 1)

        val maxEffort = sets.any { it.effort == Effort.MAX }
        val allEasy = sets.all { it.effort == Effort.EASY }
        val hit = hitAll(done, st.targets)

        if (hit && done.size >= st.targets.size && done.all { it >= st.hi } && !maxEffort) {
            return advance(st.copy(missStreak = 0), ex, achieved, out)
        }
        st = when {
            hit && !maxEffort -> {
                val easyStreak = if (allEasy) st.easyStreak + 1 else 0
                val hitStreak = st.hitStreak + 1
                if (profile.personal.aggressiveness == Aggressiveness.CONSERVATIVE && hitStreak < 2) {
                    out += Change(s.slot, ChangeKind.TARGET_REPEAT, "${ex.name}: hit. One more clean session before going up.")
                    st.copy(hitStreak = hitStreak, easyStreak = easyStreak, missStreak = 0)
                } else {
                    val times = when {
                        profile.personal.aggressiveness == Aggressiveness.AGGRESSIVE && allEasy -> 2
                        easyStreak >= 2 -> 2 // 2-for-2 rule
                        else -> 1
                    }
                    val by = if (hold) holdStep(st.targets.min()) else 1
                    val t = addToLowest(st.targets, times, by, st.hi)
                    out += Change(s.slot, ChangeKind.TARGET_UP, "${ex.name}: ${t.joinToString("/")}$unit next time.")
                    st.copy(targets = t, easyStreak = if (times == 2) 0 else easyStreak, hitStreak = 0, missStreak = 0)
                }
            }
            hit -> {
                out += Change(s.slot, ChangeKind.TARGET_REPEAT, "${ex.name}: hit, but at your limit. Same targets next time.")
                st.copy(easyStreak = 0, missStreak = 0)
            }
            else -> missed(st, ex, out, unit, floor = 1)
        }
        if (st.sessionsSinceBest >= 3) st = plateau(st, ex, out)
        return st
    }

    /**
     * Fewer sets than usual, each one on target: a sore day, or a workout stopped at the day's goal. It says nothing
     * about strength, so it's neither a hit nor a miss.
     */
    private fun cutShort(done: List<Int>, targets: List<Int>) = done.size < targets.size && done.indices.all { done[it] >= targets[it] }

    private fun held(s: SlotState, ex: Exercise, out: MutableList<Change>): SlotState {
        out += Change(s.slot, ChangeKind.TARGET_REPEAT, "${ex.name}: a shorter day. Same targets next time.")
        return s
    }

    private fun missed(s: SlotState, ex: Exercise, out: MutableList<Change>, unit: String, floor: Int): SlotState {
        val miss = s.missStreak + 1
        return if (miss >= 2) {
            val hold = ex.metric == Metric.HOLD || ex.metric == Metric.HOLD_PER_SIDE
            val t = s.targets.map { max(floor, it - if (hold) 2 else 1) }
            out += Change(s.slot, ChangeKind.TARGET_DOWN, "${ex.name}: two misses in a row, so ${t.joinToString("/")}$unit for now.")
            s.copy(targets = t, missStreak = 0, hitStreak = 0, easyStreak = 0)
        } else {
            out += Change(s.slot, ChangeKind.TARGET_REPEAT, "${ex.name}: same targets next time.")
            s.copy(missStreak = miss, hitStreak = 0, easyStreak = 0)
        }
    }

    /** No new best for 3 sessions: deload, then a sideways variation, then one step back. */
    private fun plateau(s: SlotState, ex: Exercise, out: MutableList<Change>): SlotState {
        val step = s.plateauStep % 3
        if (step == 1) {
            val v = elig.variationFor(ex)
            if (v != null) {
                out += Change(s.slot, ChangeKind.VARIATION, "${ex.name} has stalled. Switching to ${v.name} for a few sessions, then back.")
                val r = Ranges.range(v, profile)
                return s.copy(phase = Phase.VARIATION, standInId = v.id, standInSessionsLeft = 6, standInTargets = List(s.targets.size) { r.lo }, sessionsSinceBest = 0)
            }
        }
        if (step >= 1) {
            val prev = elig.previousStep(s.chainId, s.exerciseId)
            if (prev != null) {
                val r = Ranges.range(prev, profile)
                out += Change(s.slot, ChangeKind.REGRESS, "${ex.name} is still stuck. A few high-rep sessions of ${prev.name} to rebuild, then back.")
                return s.copy(phase = Phase.REGRESS, standInId = prev.id, standInSessionsLeft = 4, standInTargets = List(s.targets.size) { max(r.lo, r.hi - 2) }, sessionsSinceBest = 0, plateauStep = 2)
            }
        }
        out += Change(s.slot, ChangeKind.DELOAD, "${ex.name}: no new best in 3 sessions, so next time is a lighter one to recover.")
        return s.copy(phase = Phase.DELOAD, sessionsSinceBest = 0)
    }

    private fun standIn(s: SlotState, home: Exercise, done: List<Int>, sets: List<SetResult>, out: MutableList<Change>, unit: String): SlotState {
        val v = catalog.ex(s.standInId ?: return s.copy(phase = Phase.BUILD))
        val r = Ranges.range(v, profile)
        val hit = hitAll(done, s.standInTargets) && sets.none { it.effort == Effort.MAX }
        val t = if (hit) addToLowest(s.standInTargets, 1, 1, r.hi) else s.standInTargets
        val left = s.standInSessionsLeft - 1
        return if (left <= 0) {
            out += Change(s.slot, ChangeKind.RETURN, "Back to ${home.name}.")
            s.copy(phase = Phase.BUILD, standInId = null, standInTargets = emptyList(), standInSessionsLeft = 0,
                plateauStep = if (s.phase == Phase.VARIATION) 2 else 3, sessionsSinceBest = 0, bestTotal = 0)
        } else s.copy(standInTargets = t, standInSessionsLeft = left)
    }

    // ---------------------------------------------------------------- disciplines

    private fun skill(s: SlotState, ex: Exercise, sets: List<SetResult>, achieved: Set<String>, out: MutableList<Change>): SlotState {
        val attempts = sets.size * 5
        val clean = sets.sumOf { it.done.coerceIn(0, 5) }
        val ok = attempts > 0 && clean.toFloat() / attempts >= 0.8f
        val streak = if (ok) s.skillStreak + 1 else 0
        val st = s.copy(skillStreak = streak, phase = Phase.BUILD)
        return if (streak >= 2) advance(st.copy(skillStreak = 0), ex, achieved, out)
        else {
            out += Change(s.slot, ChangeKind.TARGET_REPEAT, "${ex.name}: $clean/$attempts clean. ${if (ok) "One more session like that to move on." else "Keep at it. 4 of 5 clean, twice, moves you on."}")
            st
        }
    }

    private fun rounds(s: SlotState, ex: Exercise, sets: List<SetResult>, achieved: Set<String>, out: MutableList<Change>): SlotState {
        val done = sets.map { it.done }
        val hit = hitAll(done, s.targets) && sets.none { it.effort == Effort.MAX }
        val st = s.copy(phase = Phase.BUILD)
        if (cutShort(done, s.targets)) return held(st, ex, out)
        if (!hit) return missed(st, ex, out, "s", floor = 30).let { if (it.targets.size > 2 && it.missStreak == 0) it.copy(targets = it.targets.dropLast(1)) else it }
        val per = st.targets.max()
        return when {
            st.targets.size < 5 -> st.copy(targets = st.targets + per).also { out += Change(s.slot, ChangeKind.TARGET_UP, "${ex.name}: ${it.targets.size} rounds next time.") }
            per < st.hi -> { val n = minOf(st.hi, per + 30); st.copy(targets = List(st.targets.size) { n }).also { out += Change(s.slot, ChangeKind.TARGET_UP, "${ex.name}: ${n}s rounds next time.") } }
            else -> advance(st, ex, achieved, out)
        }
    }

    private fun endurance(s: SlotState, ex: Exercise, sets: List<SetResult>, achieved: Set<String>, out: MutableList<Change>): SlotState {
        val swim = ex.family == Family.SWIM
        val unitStep = if (swim) 25 else 15
        val done = sets.map { it.done }
        if (s.phase == Phase.CALIBRATE || s.capacity <= 0) {
            val c = roundTo(done.max(), unitStep).coerceAtLeast(unitStep)
            val v = max(c, roundTo(done.sum(), unitStep))
            out += Change(s.slot, ChangeKind.CALIBRATED, "${ex.name}: starting from ${fmt(c, swim)} bouts, ${fmt(v, swim)} total.")
            return s.copy(phase = Phase.BUILD, capacity = c, volume = v, targets = bouts(c, v, unitStep))
        }
        if (cutShort(done, s.targets)) return held(s, ex, out)
        val hit = hitAll(done, s.targets) && sets.none { it.effort == Effort.MAX }
        if (!hit) {
            val miss = s.missStreak + 1
            return if (miss >= 2) {
                val c = roundTo((s.capacity * 0.9).roundToInt(), unitStep).coerceAtLeast(unitStep)
                out += Change(s.slot, ChangeKind.TARGET_DOWN, "${ex.name}: shorter bouts (${fmt(c, swim)}) for now.")
                s.copy(capacity = c, targets = bouts(c, s.volume, unitStep), missStreak = 0)
            } else {
                out += Change(s.slot, ChangeKind.TARGET_REPEAT, "${ex.name}: same plan next time.")
                s.copy(missStreak = miss)
            }
        }
        // Volume grows ~10% per week whatever the frequency; bouts get longer faster.
        val perSession = 1.0 + profile.personal.enduranceGrowth / max(1, profile.sessionsPerWeek(s.slot))
        val v = roundTo(ceil(s.volume * perSession).toInt(), unitStep).coerceAtLeast(s.volume + unitStep)
        val c = minOf(v, roundTo((s.capacity * 1.2).roundToInt(), unitStep).coerceAtLeast(s.capacity + unitStep))
        val st = s.copy(capacity = c, volume = v, targets = bouts(c, v, unitStep), missStreak = 0)
        val goal = Ranges.enduranceGoal(ex)
        if (c >= goal) {
            out += Change(s.slot, ChangeKind.TARGET_UP, "${ex.name}: you can go ${fmt(goal, swim)} without stopping.")
            return advance(st, ex, achieved, out)
        }
        out += Change(s.slot, ChangeKind.TARGET_UP, "${ex.name}: ${st.targets.size} × ${fmt(c, swim)} next time.")
        return st
    }

    private fun bouts(capacity: Int, volume: Int, unitStep: Int): List<Int> {
        val n = ceil(volume.toDouble() / capacity).toInt().coerceIn(1, 12)
        val each = roundTo(ceil(volume.toDouble() / n).toInt(), unitStep)
        return List(n) { minOf(each, capacity) }
    }

    // ---------------------------------------------------------------- advancing & pain

    private fun advance(s: SlotState, ex: Exercise, achieved: Set<String>, out: MutableList<Change>): SlotState {
        val home = catalog.ex(s.exerciseId)
        if (home.id in profile.pinned) {
            out += Change(s.slot, ChangeKind.TARGET_REPEAT, "${home.name} is pinned, so you stay here at the top of the range.")
            return s
        }
        val inChain = elig.nextStep(s.chainId, s.exerciseId)
        val hop = if (inChain == null) elig.nextInSlot(home, s.chainId, achieved + home.id) else null
        val next = inChain ?: hop?.second
        if (next == null) {
            if (!s.chainComplete) out += Change(s.slot, ChangeKind.CHAIN_COMPLETE, "${home.name} is the last step you can do with your setup. Top of this ladder.")
            return s.copy(chainComplete = true)
        }
        if (!elig.prerequisitesMet(next, achieved + home.id)) {
            val missing = next.prerequisites.filterNot { it in achieved || it == home.id }.joinToString { name(it) }
            out += Change(s.slot, ChangeKind.LOCKED, "${next.name} unlocks after: $missing.")
            return s
        }
        if (!profile.autoAdvance) {
            if (!s.advanceReady) out += Change(s.slot, ChangeKind.ADVANCE_READY, "Ready for ${next.name} whenever you are.")
            return s.copy(advanceReady = true)
        }
        if (hop != null) {
            out += Change(s.slot, ChangeKind.ADVANCE, "${home.name} is the top of its ladder with your setup. Moving on to ${next.name}.")
            return moveTo(s, next, easier = home).copy(chainId = hop.first)
        }
        out += Change(s.slot, ChangeKind.ADVANCE, "New exercise: ${home.name} → ${next.name}.")
        return moveTo(s, next, easier = home)
    }

    /** Puts the slot on [target] (used for advancing and manual changes). */
    fun moveTo(s: SlotState, target: Exercise, easier: Exercise? = null): SlotState {
        val r = Ranges.range(target, profile)
        val n = s.targets.size.coerceAtLeast(1)
        val start = when (target.metric) {
            Metric.SKILL_ATTEMPTS -> List(n) { 5 }
            Metric.ROUNDS -> List(3) { r.lo }
            // Back to distance after a repeats step: rebuild the bouts from the stored capacity and volume.
            Metric.DISTANCE_TIME -> if (s.capacity > 0) bouts(s.capacity, s.volume, if (target.family == Family.SWIM) 25 else 15) else s.targets
            else -> List(Ranges.sets(target, profile, s.slot.strength)) { r.lo }
        }
        return s.copy(
            exerciseId = target.id, chainId = target.chainId.takeIf { it in catalog.chains } ?: s.chainId,
            lo = r.lo, hi = r.hi, targets = start,
            phase = if (target.metric == Metric.DISTANCE_TIME && s.capacity > 0) Phase.BUILD else Phase.CALIBRATE,
            easierId = easier?.id, standInId = null, standInTargets = emptyList(), standInSessionsLeft = 0,
            missStreak = 0, easyStreak = 0, hitStreak = 0, bestTotal = 0, sessionsSinceBest = 0, plateauStep = 0,
            advanceReady = false, chainComplete = false, skillStreak = 0, painCount = 0,
        )
    }

    /** The first pain report: whatever was logged, nothing goes up and the next session is lighter. */
    private fun easeOff(s: SlotState, out: MutableList<Change>): SlotState {
        out += Change(s.slot, ChangeKind.PAIN, "Pain logged on ${name(s.activeId)}. Lighter targets next time; if it hurts again, it gets swapped.")
        return s.copy(
            targets = if (catalog.ex(s.exerciseId).metric == Metric.SKILL_ATTEMPTS) s.targets else lighter(s.targets), // always 5 tries
            standInTargets = lighter(s.standInTargets), painCount = s.painCount + 1,
            advanceReady = false, hitStreak = 0, easyStreak = 0, skillStreak = 0,
        )
    }

    private fun lighter(targets: List<Int>) = targets.map { max(1, (it * 0.7f).roundToInt()) }

    /** The second: a gentler exercise when there is one, never a harder one. */
    private fun painResponse(s: SlotState, out: MutableList<Change>): SlotState {
        val ex = catalog.ex(s.activeId)
        val alt = ex.alternatives.mapNotNull { catalog.exercises[it] }
            .firstOrNull { elig.canDo(it) && it.contraindications.isEmpty() && it.level <= ex.level }
        val prev = elig.previousStep(s.chainId, s.exerciseId)
        val to = alt ?: prev
        return if (to != null) {
            out += Change(s.slot, ChangeKind.PAIN, "Pain logged twice on ${ex.name}. Switching to ${to.name}. If it keeps hurting, see a professional.")
            moveTo(s, to)
        } else {
            out += Change(s.slot, ChangeKind.PAIN, "Pain logged twice on ${ex.name}. Targets lowered; skip it if it still hurts.")
            s.copy(targets = lighter(s.targets), standInTargets = lighter(s.standInTargets), painCount = 0, advanceReady = false)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun hitAll(done: List<Int>, targets: List<Int>): Boolean =
        done.size >= targets.size && targets.indices.all { done[it] >= targets[it] }

    /** 5/5/5 -> 6/5/5 -> 6/6/5: each step adds [by] to the lowest set, capped at [cap]. */
    private fun addToLowest(targets: List<Int>, times: Int, by: Int, cap: Int): List<Int> {
        val t = targets.toMutableList()
        repeat(times) {
            val i = t.indices.minByOrNull { t[it] } ?: return t
            t[i] = minOf(cap, t[i] + by)
        }
        return t.sortedDescending()
    }

    private fun holdStep(current: Int): Int = when {
        current < 15 -> 2
        profile.personal.aggressiveness == Aggressiveness.AGGRESSIVE -> 5
        profile.personal.aggressiveness == Aggressiveness.CONSERVATIVE -> 3
        else -> 4
    }

    private fun roundTo(v: Int, step: Int) = ((v + step / 2) / step) * step
    private fun fmt(v: Int, swim: Boolean) = if (swim) "${v} m" else if (v >= 60) "${v / 60}:${"%02d".format(v % 60)}" else "${v}s"
    private fun name(id: String?) = id?.let { catalog.exercises[it]?.name } ?: "the easier version"
}
