package app.kasrazen.feature.session

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.ExerciseResult
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SetResult
import app.kasrazen.engine.schedule.DayRing
import app.kasrazen.engine.schedule.Planned
import app.kasrazen.engine.schedule.SessionPlan
import kotlinx.serialization.Serializable

/** A logged set and the exercise it was actually done on, which a later swap must not change. */
@Serializable
data class LoggedSet(val exerciseId: String, val result: SetResult)

/** A workout in progress as saved after every change, so a killed app picks up at the same set. Times are wall-clock millis. */
@Serializable
data class SessionDraft(
    val plan: SessionPlan,
    val items: List<Planned>,
    val phase: SessionRun.Phase,
    val index: Int,
    val logged: List<List<LoggedSet>>,
    val skipped: Set<Int> = emptySet(),
    val warmIndex: Int = 0,
    val restEndsAt: Long = 0,
    val restTotal: Int = 0,
    /** Time spent so far, not counting time the app was closed. */
    val activeMs: Long = 0,
    val savedAt: Long = 0,
    /** Goes on with a workout that was stopped earlier the same day. */
    val continued: Boolean = false,
    /** Distance covered, when this is a measured run. */
    val metres: Int? = null,
) {
    /** Sets still to do, per exercise. Skipped ones have none. */
    val left: List<Int> get() = items.indices.map { if (it in skipped) 0 else (items[it].sets - logged[it].size).coerceAtLeast(0) }
    val pending: Boolean get() = left.any { it > 0 }
    val ring: DayRing get() = DayRing(
        done = items.indices.sumOf { i -> logged[i].count { it.result.done > 0 }.coerceAtMost(items[i].sets) },
        total = items.sumOf { it.sets },
    )

    /** The same workout, open again at its next set. */
    fun reopened() = copy(phase = SessionRun.Phase.WORK, restEndsAt = 0, continued = true)

    /** False when an app update changed the catalog under it, or it can't be a real run. */
    fun fits(catalog: Catalog): Boolean = items.isNotEmpty() && logged.size == items.size && items.size == plan.items.size &&
        index in SessionRun.buildSteps(items).indices && warmIndex <= plan.warmup.size &&
        (items.map { it.exerciseId } + plan.warmup + logged.flatten().map { it.exerciseId }).all { it in catalog.exercises }

    fun results(): List<ExerciseResult> = items.flatMapIndexed { i, p ->
        // One result per exercise done in this slot: usually one, two when it was swapped part-way.
        logged[i].groupBy { it.exerciseId }.map { (id, sets) -> ExerciseResult(p.slot, id, sets.map { it.result }) }
    }
}

/**
 * One workout in progress: the plan flattened into set-by-set steps, what has been logged so far,
 * and whether we are working, resting or warming up. Lives in the ViewModel, so it survives rotation;
 * [onChange] saves a [draft] after every step, so it survives the process too.
 */
class SessionRun(
    val plan: SessionPlan,
    private val catalog: Catalog,
    val profile: Profile,
    from: SessionDraft? = null,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val wall: () -> Long = System::currentTimeMillis,
    private val onChange: (SessionDraft) -> Unit = {},
) {

    /** One set of one exercise. [partner] = done back-to-back with the next step (superset). */
    data class Step(val item: Int, val set: Int, val partner: Boolean)

    @Serializable
    enum class Phase { WARMUP, WORK, REST, DONE }

    /** The session's exercises; "Can't do it here" swaps one in place ([swap]). */
    val items: MutableList<Planned> = mutableStateListOf<Planned>().apply { addAll(from?.items ?: plan.items) }
    val steps: List<Step> = buildSteps(items)

    var phase by mutableStateOf(from?.phase ?: if (plan.warmup.isNotEmpty() && profile.warmup) Phase.WARMUP else Phase.WORK)
        private set
    var index by mutableIntStateOf(from?.index ?: 0)
        private set
    /** Rest end, on the monotonic clock, so a long rest survives the app going to the background. */
    var restEnd by mutableLongStateOf(0L)
        private set
    var restTotal by mutableIntStateOf(from?.restTotal ?: 0)
        private set
    /** The warm-up move on screen. */
    var warmIndex by mutableIntStateOf(from?.warmIndex ?: 0)
        private set
    val warmup: List<String> get() = plan.warmup
    val muscleNames = catalog.data.muscles.associate { it.id to it.name }

    private val logged: List<MutableList<LoggedSet>> = items.indices.map { from?.logged?.get(it).orEmpty().toMutableList() }
    /** True when this goes on with a workout stopped earlier today. */
    val continued: Boolean = from?.continued ?: false
    /** Distance covered so far, when this is a measured run. */
    var metres: Int? = from?.metres
    private val skipped = from?.skipped.orEmpty().toMutableSet()
    /** On the [elapsed] clock, moved back by the time already spent before a restart. */
    private val started = elapsed() - (from?.activeMs ?: 0L)

    init {
        // A rest carries on where the clock really is; one that ran out while the app was gone is over.
        if (from != null && phase == Phase.REST) {
            val left = (from.restEndsAt - wall()).coerceAtMost(from.restTotal * 1000L)
            if (left > 0) restEnd = elapsed() + left else phase = Phase.WORK
        }
    }

    fun draft() = SessionDraft(
        plan, items.toList(), phase, index, logged.map { it.toList() }, skipped.toSet(), warmIndex,
        restEndsAt = if (phase == Phase.REST) wall() + restEnd - elapsed() else 0L, restTotal = restTotal,
        activeMs = elapsed() - started, savedAt = wall(), continued = continued, metres = metres,
    )

    private fun changed() = onChange(draft())

    val step: Step get() = steps[index.coerceAtMost(steps.lastIndex)]
    val item: Planned get() = items[step.item]
    val exercise: Exercise get() = catalog.ex(item.exerciseId)
    val target: Int get() = item.targets.getOrElse(step.set) { item.targets.lastOrNull() ?: 0 }
    val easier: Exercise? get() = item.easierId?.let { catalog.exercises[it] }
    val next: Step? get() = steps.drop(index + 1).firstOrNull { it.item !in skipped }

    fun itemOf(s: Step): Planned = items[s.item]
    fun exerciseOf(s: Step): Exercise = catalog.ex(items[s.item].exerciseId)
    fun ex(id: String): Exercise? = catalog.exercises[id]
    fun setsDone(item: Int): Int = logged[item].size
    /** Exercises in the order they first appear. */
    val order: List<Int> = steps.map { it.item }.distinct()
    val exerciseNumber: Int get() = order.indexOf(step.item) + 1
    fun isSkipped(item: Int): Boolean = item in skipped

    fun warmupDone() { phase = Phase.WORK; changed() }

    /** Show the next warm-up move; after the last, the workout. */
    fun warmNext() {
        if (warmIndex >= warmup.lastIndex) phase = Phase.WORK else warmIndex++
        changed()
    }

    /** Log the current set, then rest (or finish). */
    fun log(result: SetResult) {
        logged[step.item] += LoggedSet(item.exerciseId, result)
        lastLogged = index
        val rest = restAfter(step)
        when {
            !moveOn() -> phase = Phase.DONE
            rest <= 0 -> phase = Phase.WORK
            else -> {
                restTotal = rest
                restEnd = elapsed() + rest * 1000L
                phase = Phase.REST
            }
        }
        changed()
    }

    /** The step of the set logged last, while it can still be taken back. */
    private var lastLogged by mutableIntStateOf(-1)
    val canUndo: Boolean get() = lastLogged >= 0

    /** Takes back the last logged set and returns to it. */
    fun undo() {
        val i = lastLogged.takeIf { it >= 0 } ?: return
        logged[steps[i].item].removeAt(logged[steps[i].item].lastIndex)
        index = i
        lastLogged = -1
        phase = Phase.WORK
        changed()
    }

    fun addRest(sec: Int) { restEnd += sec * 1000L; restTotal += sec; changed() }
    fun endRest() { phase = Phase.WORK; changed() }

    /**
     * Replaces the exercise on screen with [exerciseId] for the rest of this session. Sets already logged stay with the
     * exercise they were done on. Returns what puts the old one back.
     */
    fun swap(exerciseId: String, targets: List<Int>): () -> Unit {
        val i = step.item
        val old = items[i]
        lastLogged = -1
        items[i] = old.copy(exerciseId = exerciseId, metric = catalog.ex(exerciseId).metric, targets = targets.ifEmpty { old.targets }, easierId = null)
        changed()
        return { items[i] = old; changed() }
    }

    /** Skip the rest of the current exercise (all its remaining sets). */
    fun skipExercise() {
        skipped += step.item
        lastLogged = -1
        phase = if (moveOn()) Phase.WORK else Phase.DONE
        changed()
    }

    /** Next step that is not skipped; false when there is none. */
    private fun moveOn(): Boolean {
        var i = index + 1
        while (i <= steps.lastIndex && steps[i].item in skipped) i++
        if (i > steps.lastIndex) return false
        index = i
        return true
    }

    fun endEarly() { phase = Phase.DONE; changed() }

    fun minutes(): Int = ((elapsed() - started) / 60_000L).toInt().coerceAtLeast(1)

    fun results(): List<ExerciseResult> = draft().results()

    /** Seconds of rest after [s]: short between superset partners, the exercise's rest otherwise. */
    private fun restAfter(s: Step): Int {
        val p = items[s.item]
        if (s.partner) return 20
        return when {
            p.restSec > 0 -> p.restSec
            p.metric == Metric.DISTANCE_TIME && p.sets > 1 -> 60 // walk / easy swim between bouts
            else -> 0
        }
    }

    companion object {
        /** Supersets interleave set by set (A1 B1 A2 B2…); everything else runs set after set. */
        fun buildSteps(items: List<Planned>): List<Step> {
            val out = mutableListOf<Step>()
            val used = BooleanArray(items.size)
            for (i in items.indices) {
                if (used[i]) continue
                used[i] = true
                val p = items[i]
                val j = p.supersetWith?.let { partner -> items.indices.firstOrNull { !used[it] && items[it].slot == partner && items[it].supersetWith == p.slot } }
                if (j != null) {
                    used[j] = true
                    val n = maxOf(p.sets, items[j].sets)
                    for (k in 0 until n) {
                        if (k < p.sets) out += Step(i, k, partner = k < items[j].sets)
                        if (k < items[j].sets) out += Step(j, k, partner = false)
                    }
                } else for (k in 0 until p.sets) out += Step(i, k, partner = false)
            }
            return out
        }

        /** What the big number counts. */
        fun unit(e: Exercise): String = when (e.metric) {
            Metric.REPS -> "reps"
            Metric.REPS_PER_SIDE -> "reps / side"
            Metric.HOLD -> "sec"
            Metric.HOLD_PER_SIDE -> "sec / side"
            Metric.DISTANCE_TIME -> if (e.family == Family.SWIM) "metres" else "sec"
            Metric.ROUNDS -> "sec round"
            Metric.SKILL_ATTEMPTS -> "clean of 5"
        }

        /** Metrics where the app runs a clock while you work. */
        fun timed(e: Exercise): Boolean = e.metric == Metric.HOLD || e.metric == Metric.HOLD_PER_SIDE || e.metric == Metric.ROUNDS ||
            (e.metric == Metric.DISTANCE_TIME && e.family != Family.SWIM)

        /** How much of a warm-up move: its catalog dose, or a gentle default. */
        fun warmTarget(e: Exercise): Int = e.range?.hi ?: when (e.metric) {
            Metric.HOLD, Metric.HOLD_PER_SIDE -> 30
            Metric.REPS_PER_SIDE -> 8
            Metric.DISTANCE_TIME, Metric.ROUNDS -> 60
            else -> 10
        }

        fun perSide(e: Exercise): Boolean = e.metric == Metric.REPS_PER_SIDE || e.metric == Metric.HOLD_PER_SIDE
    }
}
