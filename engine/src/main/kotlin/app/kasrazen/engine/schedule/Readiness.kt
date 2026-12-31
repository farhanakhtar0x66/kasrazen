package app.kasrazen.engine.schedule

import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Slot
import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** The user's own answer to "how do you feel?". It changes how much today's 100% is, never the targets per set. */
@Serializable
enum class Readiness { SORE, OK, FRESH }

/**
 * The plan at this readiness: about half the sets when sore, one more each when fresh. [lighter] slots are in a
 * planned light week and never get extra. A run or swim of a few long bouts doesn't grow either: one more would be too much.
 */
fun SessionPlan.at(r: Readiness, lighter: Set<Slot> = emptySet()): SessionPlan {
    if (r == Readiness.OK || items.isEmpty()) return this
    // Superset partners have the same number of sets, so they grow only together.
    fun grows(p: Planned) = p.slot !in lighter && !(p.metric == Metric.DISTANCE_TIME && p.sets < 3)
    val changed = items.map { p ->
        val partner = p.supersetWith?.let { s -> items.firstOrNull { it.slot == s } }
        val sets = when {
            r == Readiness.SORE -> max(1, p.sets / 2)
            grows(p) && (partner == null || grows(partner)) -> p.sets + 1
            else -> p.sets
        }
        p.copy(sets = sets, targets = List(sets) { p.targets.getOrElse(it) { p.targets.last() } }, estSec = secondsFor(p, sets))
    }
    val warm = warmupSec
    return copy(items = changed, estMinutes = (warm + changed.sumOf { it.estSec } + 59) / 60)
}

/** Seconds of the estimate that aren't in any exercise: the warm-up. */
private val SessionPlan.warmupSec: Int get() = (estMinutes * 60 - items.sumOf { it.estSec }).coerceAtLeast(0)

private fun secondsFor(p: Planned, sets: Int): Int {
    val setup = Scheduler.setupSec(p.metric).coerceAtMost(p.estSec)
    return setup + ((p.estSec - setup) * sets.toFloat() / p.sets.coerceAtLeast(1)).roundToInt()
}

/** Minutes left when [left] sets of each item are still to do. The warm-up counts until the first set is logged. */
fun SessionPlan.minutesLeft(left: List<Int>): Int {
    val fresh = items.indices.all { left[it] >= items[it].sets }
    val work = items.indices.sumOf { i -> if (left[i] <= 0) 0 else secondsFor(items[i], left[i]) }
    return if (fresh) estMinutes else ((work + 59) / 60).coerceAtLeast(if (work > 0) 1 else 0)
}

/** Sets done today against the day's full amount. The goal is the first whole set at or past 80%; the rest is extra. */
data class DayRing(val done: Int, val total: Int) {
    val goal: Int get() = ceil(total * GOAL - 1e-6).toInt()
    val progress: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    /** Where the goal sits on the ring. Null when the goal is everything, as in a workout of four sets or fewer. */
    val mark: Float? get() = if (goal in 1 until total) goal.toFloat() / total else null
    val goalMet: Boolean get() = total > 0 && done >= goal
    val full: Boolean get() = total > 0 && done >= total

    companion object { const val GOAL = 0.8 }
}
