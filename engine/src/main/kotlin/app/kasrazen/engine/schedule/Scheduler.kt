package app.kasrazen.engine.schedule

import app.kasrazen.engine.balance.Focus
import app.kasrazen.engine.Eligibility
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Change
import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.model.Experience
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Phase
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.ProgramState
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.SlotState
import app.kasrazen.engine.progress.Ranges
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.roundToInt

@Serializable
data class Planned(
    val slot: Slot,
    val exerciseId: String,
    val metric: Metric,
    val sets: Int,
    val targets: List<Int>,
    val restSec: Int,
    /** TRANSITION: finish each set with this easier exercise. */
    val easierId: String? = null,
    /** Antagonist done back-to-back with this one. */
    val supersetWith: Slot? = null,
    val focus: Boolean = false,
    val estSec: Int,
)

@Serializable
data class SessionPlan(
    val day: Int,
    val warmup: List<String>,
    val items: List<Planned>,
    val estMinutes: Int,
    val notes: List<Change>,
)

/** The body in three parts, as a person would name them. */
enum class Area(val slots: Set<Slot>) {
    UPPER(setOf(Slot.H_PUSH, Slot.V_PUSH, Slot.DIP, Slot.H_PULL, Slot.V_PULL)), LEGS(setOf(Slot.SQUAT, Slot.HINGE)), CORE(setOf(Slot.CORE, Slot.CORE_LATERAL, Slot.BACK)),
}

/**
 * Builds the next workout on demand: slots furthest behind their weekly set target first,
 * lagging slots first of all, fitted to the user's time and exercise limits. There is no fixed
 * calendar, so a missed day simply raises those slots' priority next time.
 */
class Scheduler(private val catalog: Catalog, private val profile: Profile) {
    private val elig = Eligibility(catalog, profile)

    fun weeklyTarget(slot: Slot): Int = when {
        !slot.strength -> profile.sessionsPerWeek(slot)
        slot in setOf(Slot.CORE, Slot.CORE_LATERAL, Slot.GRIP) -> 6
        else -> when (profile.experience) {
            Experience.NEW -> 6
            Experience.SOME -> 8
            Experience.REGULAR -> 10
            Experience.EXPERIENCED -> 12
        }
    }

    private fun doneThisWeek(state: ProgramState, slot: Slot, day: Int): Int {
        val recent = state.records.filter { it.slot == slot && it.day > day - 7 && it.day <= day }
        return if (slot.strength) recent.sumOf { it.sets } else recent.map { it.day }.distinct().size
    }

    fun next(state: ProgramState, day: Int, focus: List<Focus> = emptyList()): SessionPlan {
        val notes = mutableListOf<Change>()
        val focusBySlot = focus.associateBy { it.slot }
        focus.forEach { notes += Change(it.slot, ChangeKind.FOCUS, it.reason) }

        data class Cand(val s: SlotState, val priority: Float, val roomLeft: Boolean)
        val cands = state.slots.values
            .filter { it.slot != Slot.WARMUP && it.slot in profile.enabledSlots() }
            .filter { it.lastDay == null || day - it.lastDay >= it.slot.minRestDays + (profile.personal.extraRestDays[it.slot] ?: 0) }
            .map { s ->
                val target = weeklyTarget(s.slot) + (focusBySlot[s.slot]?.extraSets ?: 0)
                val done = doneThisWeek(state, s.slot, day)
                val bonus = (if (s.slot in focusBySlot) 1f else 0f) + (if (s.slot == Slot.SKILL || s.slot == Slot.ACRO) 0.2f else 0f)
                // Slots past their weekly target may still fill spare time, up to 150% of it.
                Cand(s, (target - done).toFloat() / target + bonus, done < target * 1.5f)
            }
            .filter { it.roomLeft }
        // Slots that still need work this week first; then the least recently trained fill any spare time.
        val ordered = cands.filter { it.priority > 0f }.sortedByDescending { it.priority } +
            cands.filter { it.priority <= 0f }.sortedBy { it.s.lastDay ?: Int.MIN_VALUE }

        // Sprint and swim sessions carry their own longer warm-up with drills.
        val warmSec = if (!profile.warmup) 0 else WARMUP_SEC + cands.map { it.s.slot }.distinct().sumOf { DISCIPLINE_WARMUP_SEC[it] ?: 0 }.coerceAtMost(900)
        val budget = profile.minutesPerSession * 60 - warmSec
        val chosen = mutableListOf<Planned>()
        var used = 0
        for (c in ordered) {
            if (chosen.size >= profile.maxExercises) break
            val p = plan(c.s, day, c.s.slot in focusBySlot, notes) ?: continue
            // Like the Recommended Routine: pair with an antagonist already in the session whenever
            // possible (one shared rest per round), which leaves room for more of the body.
            if (profile.supersets) {
                val idx = chosen.indexOfFirst { it.supersetWith == null && antagonists(it.slot, p.slot) }
                val pair = if (idx >= 0) pairUp(chosen[idx], p) else null
                if (pair != null) {
                    val (x, y) = pair
                    val delta = x.estSec + y.estSec - chosen[idx].estSec
                    if (delta <= budget - used) { chosen[idx] = x; chosen += y; used += delta; continue }
                }
            }
            val alone = fit(p, budget - used) ?: continue
            chosen += alone; used += alone.estSec
        }
        var items: List<Planned> = chosen
        items = order(items, focusBySlot.keys)
        val warmup = if (profile.warmup) warmupFor(items, state) else emptyList()
        val usedWarm = if (warmup.isEmpty()) 0 else WARMUP_SEC + items.map { it.slot }.distinct().sumOf { DISCIPLINE_WARMUP_SEC[it] ?: 0 }
        val total = used + usedWarm
        return SessionPlan(day, warmup, items, (total + 59) / 60, notes.distinct())
    }

    /** A workout of [slot] and nothing else, with its own warm-up. */
    fun only(slot: Slot, state: ProgramState, day: Int): SessionPlan? {
        val item = plan(state.slots[slot] ?: return null, day, isFocus = false) ?: return null
        // An easy run has no warm-up moves: it walks and jogs itself warm.
        val moves = if (profile.warmup) warmupFor(listOf(item), state) else emptyList()
        val warm = if (moves.isEmpty()) 0 else WARMUP_SEC + (DISCIPLINE_WARMUP_SEC[slot] ?: 0)
        return SessionPlan(day, moves, listOf(item), (item.estSec + warm + 59) / 60, emptyList())
    }

    /**
     * The part of the body furthest from its weekly sets, when one clearly is: at least a fifth behind another.
     * Null before any training this week, since then nothing is behind yet.
     */
    fun behind(state: ProgramState, day: Int): Area? {
        val share = Area.entries.mapNotNull { a ->
            val slots = state.slots.keys.filter { it in a.slots && it in profile.enabledSlots() }
            if (slots.isEmpty()) null else a to slots.sumOf { doneThisWeek(state, it, day).coerceAtMost(weeklyTarget(it)) }.toFloat() / slots.sumOf { weeklyTarget(it) }
        }
        val low = share.minByOrNull { it.second } ?: return null
        return low.first.takeIf { share.maxOf { it.second } - low.second >= .2f }
    }

    /**
     * General warm-up when strength work is planned (minus moves that load a sore spot), plus each discipline's own warm-up chain and the
     * drill steps that match the athlete's current level (the last four they have unlocked).
     */
    fun warmupFor(items: List<Planned>, state: ProgramState): List<String> {
        val out = mutableListOf<String>()
        val slots = items.map { it.slot }.distinct()
        if (slots.any { it.strength }) out += catalog.data.chains.filter { it.id == "warmup" }.flatMap { it.steps }
            .mapNotNull { catalog.exercises[it] }.filter(elig::canDo).map { it.id }.take(4)
        for (slot in slots) {
            val level = state.slots[slot]?.let { catalog.exercises[it.exerciseId]?.level } ?: continue
            for (c in catalog.data.chains.filter { it.warmupFor == slot }) {
                val steps = c.steps.mapNotNull { catalog.exercises[it] }.filter { it.equipment.all(profile::has) && it.contraindications.none { l -> l in profile.limitations } }
                // Warm-up chains run in full; drill chains give the last four drills the athlete has unlocked.
                out += if (c.family == Family.WARMUP) steps.map { it.id }
                else steps.filter { it.level <= level + 0.5f }.takeLast(4).ifEmpty { steps.take(1) }.map { it.id }
            }
        }
        return out.distinct()
    }

    /** Today's prescription for one slot. */
    fun plan(s: SlotState, day: Int, isFocus: Boolean, notes: MutableList<Change>? = null): Planned? {
        val ex = catalog.exercises[s.activeId] ?: return null
        var sets = when (ex.metric) {
            Metric.DISTANCE_TIME, Metric.ROUNDS -> s.targets.size
            Metric.SKILL_ATTEMPTS -> max(1, s.targets.size)
            else -> Ranges.sets(ex, profile, s.slot.strength) + (if (isFocus && s.slot.strength) 1 else 0) + (if (s.asymmetry) 1 else 0)
        }
        if (s.phase == Phase.DELOAD) sets = max(1, (sets * 0.6).roundToInt())
        var targets = (if (s.standInId != null) s.standInTargets else s.targets).ifEmpty { listOf(Ranges.range(ex, profile).lo) }
        targets = List(sets) { targets.getOrElse(it) { targets.last() } }
        if (s.lastDay != null && day - s.lastDay > 10 && ex.metric != Metric.SKILL_ATTEMPTS) {
            targets = targets.map { max(1, (it * 0.85).roundToInt()) }
            notes?.add(Change(s.slot, ChangeKind.DETRAINED, "${ex.name}: ${day - s.lastDay} days off, so a little easier today."))
        }
        // Between bouts of a run you walk: it counts towards how long this takes.
        val rest = if (ex.metric == Metric.DISTANCE_TIME && sets > 1) max(WALK_SEC, Ranges.restSec(ex, profile)) else Ranges.restSec(ex, profile)
        return Planned(
            slot = s.slot, exerciseId = ex.id, metric = ex.metric, sets = sets, targets = targets, restSec = rest,
            easierId = if (s.phase == Phase.TRANSITION) s.easierId else null, focus = isFocus,
            estSec = estimate(ex.id, targets, rest),
        )
    }

    private fun estimate(exerciseId: String, targets: List<Int>, rest: Int): Int {
        val ex = catalog.ex(exerciseId)
        return targets.sumOf { Ranges.workSec(ex, it) } + rest * (targets.size - 1).coerceAtLeast(0) + setupSec(ex.metric)
    }

    /** Fits [p] into [left] seconds, dropping sets down to 2 if needed. */
    private fun fit(p: Planned, left: Int): Planned? {
        if (p.estSec <= left) return p
        if (p.metric == Metric.DISTANCE_TIME || p.metric == Metric.ROUNDS) return null
        for (n in p.sets - 1 downTo 2) {
            val t = p.targets.take(n)
            val est = estimate(p.exerciseId, t, p.restSec)
            if (est <= left) return p.copy(sets = n, targets = t, estSec = est)
        }
        return null
    }

    private fun antagonists(a: Slot, b: Slot): Boolean = PAIRS.any { (x, y) -> (a == x && b == y) || (a == y && b == x) }

    /** Two exercises done back-to-back: one shared rest per round instead of one each. */
    private fun pairUp(x: Planned, y: Planned): Pair<Planned, Planned>? {
        if (x.metric == Metric.DISTANCE_TIME || y.metric == Metric.DISTANCE_TIME) return null
        val n = minOf(x.sets, y.sets).coerceAtLeast(2)
        if (x.targets.size < n || y.targets.size < n) return null
        val ex = catalog.ex(x.exerciseId); val ey = catalog.ex(y.exerciseId)
        val rest = max(x.restSec, y.restSec)
        val total = (0 until n).sumOf { Ranges.workSec(ex, x.targets[it]) + Ranges.workSec(ey, y.targets[it]) + 15 } + rest * (n - 1) + SETUP_SEC * 2
        return x.copy(sets = n, targets = x.targets.take(n), supersetWith = y.slot, estSec = total / 2) to
            y.copy(sets = n, targets = y.targets.take(n), supersetWith = x.slot, estSec = total - total / 2)
    }

    /** Skills while fresh, then lagging slots, then the rest, core/grip, conditioning last. */
    private fun order(items: List<Planned>, focus: Set<Slot>): List<Planned> {
        fun rank(p: Planned) = when {
            p.slot == Slot.SKILL || p.slot == Slot.ACRO || p.slot == Slot.SPRINT -> 0
            p.slot == Slot.MARTIAL -> 1
            p.slot in focus -> 2
            p.slot in setOf(Slot.CORE, Slot.CORE_LATERAL, Slot.GRIP) -> 4
            p.slot == Slot.RUN || p.slot == Slot.SWIM -> 5
            else -> 3
        }
        val sorted = items.sortedBy { rank(it) }.toMutableList()
        // Keep superset partners adjacent.
        val out = mutableListOf<Planned>()
        while (sorted.isNotEmpty()) {
            val head = sorted.removeAt(0)
            out += head
            head.supersetWith?.let { partner -> sorted.indexOfFirst { it.slot == partner }.takeIf { it >= 0 }?.let { out += sorted.removeAt(it) } }
        }
        return out
    }

    companion object {
        val PAIRS = listOf(Slot.H_PUSH to Slot.H_PULL, Slot.V_PUSH to Slot.V_PULL, Slot.DIP to Slot.V_PULL, Slot.DIP to Slot.H_PULL, Slot.SQUAT to Slot.HINGE, Slot.SQUAT to Slot.V_PULL)
        const val WARMUP_SEC = 300
        /** Extra warm-up and drill time on days with these disciplines. */
        val DISCIPLINE_WARMUP_SEC = mapOf(Slot.SPRINT to 600, Slot.SWIM to 300)
        const val SETUP_SEC = 45
        /** Getting into place for an exercise. A run just starts. */
        fun setupSec(metric: Metric): Int = if (metric == Metric.DISTANCE_TIME) 0 else SETUP_SEC
        const val WALK_SEC = 60
    }
}
