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
import app.kasrazen.engine.schedule.Planned
import app.kasrazen.engine.schedule.SessionPlan

/**
 * One workout in progress: the plan flattened into set-by-set steps, what has been logged so far,
 * and whether we are working, resting or warming up. Lives in the ViewModel, so it survives rotation.
 */
class SessionRun(val plan: SessionPlan, private val catalog: Catalog, val profile: Profile) {

    /** One set of one exercise. [partner] = done back-to-back with the next step (superset). */
    data class Step(val item: Int, val set: Int, val partner: Boolean)

    enum class Phase { WARMUP, WORK, REST, DONE }

    /** The session's exercises; "Can't do it here" swaps one in place ([swap]). */
    val items: MutableList<Planned> = androidx.compose.runtime.mutableStateListOf<Planned>().apply { addAll(plan.items) }
    /** Item index → the exercise it replaced, so the session can show "Swapped" instead of hiding the change. */
    val swapped = androidx.compose.runtime.mutableStateMapOf<Int, String>()
    val steps: List<Step> = buildSteps(items)

    var phase by mutableStateOf(if (plan.warmup.isNotEmpty() && profile.warmup) Phase.WARMUP else Phase.WORK)
        private set
    var index by mutableIntStateOf(0)
        private set
    /** Rest end, on the monotonic clock, so a long rest survives the app going to the background. */
    var restEnd by mutableLongStateOf(0L)
        private set
    var restTotal by mutableIntStateOf(0)
        private set
    /** Warm-up moves done (not skipped), and the one on screen. */
    val warmDone = mutableStateListOf<String>()
    var warmIndex by mutableIntStateOf(0)
        private set
    val warmup: List<String> get() = plan.warmup

    private val logged: List<MutableList<SetResult>> = items.map { mutableListOf() }
    private val started = SystemClock.elapsedRealtime()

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
    private val skipped = mutableSetOf<Int>()

    fun warmupDone() { phase = Phase.WORK }

    /** Finish (or skip) the warm-up move on screen and show the next; after the last, the workout. */
    fun warmNext(done: Boolean) {
        warmup.getOrNull(warmIndex)?.let { if (done && it !in warmDone) warmDone += it }
        if (warmIndex >= warmup.lastIndex) phase = Phase.WORK else warmIndex++
    }

    /** Log the current set, then rest (or finish). */
    fun log(result: SetResult) {
        logged[step.item] += result
        val rest = restAfter(step)
        if (!moveOn()) { phase = Phase.DONE; return }
        if (rest <= 0) { phase = Phase.WORK; return }
        restTotal = rest
        restEnd = SystemClock.elapsedRealtime() + rest * 1000L
        phase = Phase.REST
    }

    fun addRest(sec: Int) { restEnd += sec * 1000L; restTotal += sec }
    fun endRest() { phase = Phase.WORK }

    /** Skip the rest of the current exercise (all its remaining sets). */
    /** Replaces the exercise on screen with [exerciseId] for the rest of this session, keeping sets already logged. */
    fun swap(exerciseId: String, targets: List<Int>) {
        val i = step.item
        val old = items[i]
        if (i !in swapped) swapped[i] = old.exerciseId
        items[i] = old.copy(exerciseId = exerciseId, metric = catalog.ex(exerciseId).metric, targets = targets.ifEmpty { old.targets }, easierId = null)
    }

    fun skipExercise() {
        skipped += step.item
        phase = if (moveOn()) Phase.WORK else Phase.DONE
    }

    /** Next step that is not skipped; false when there is none. */
    private fun moveOn(): Boolean {
        var i = index + 1
        while (i <= steps.lastIndex && steps[i].item in skipped) i++
        if (i > steps.lastIndex) return false
        index = i
        return true
    }

    fun endEarly() { phase = Phase.DONE }

    fun minutes(): Int = ((SystemClock.elapsedRealtime() - started) / 60_000L).toInt().coerceAtLeast(1)

    fun results(): List<ExerciseResult> = items.mapIndexedNotNull { i, p ->
        if (logged[i].isEmpty()) null else ExerciseResult(p.slot, p.exerciseId, logged[i].toList())
    }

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

        /** What the big number means, in mono caps. */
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
