package app.kasrazen.feature.session

import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Family
import app.kasrazen.engine.model.Metric

/** Targets in a glance: "3 × 8", "8 · 8 · 7", "3 × 20 s", "4 × 25 m". */
fun targetsText(e: Exercise, targets: List<Int>): String {
    if (targets.isEmpty()) return ""
    val suffix = when (e.metric) {
        Metric.HOLD, Metric.HOLD_PER_SIDE, Metric.ROUNDS -> " s"
        Metric.DISTANCE_TIME -> if (e.family == Family.SWIM) " m" else " s"
        Metric.SKILL_ATTEMPTS -> "/5"
        else -> ""
    }
    val side = if (e.metric == Metric.REPS_PER_SIDE || e.metric == Metric.HOLD_PER_SIDE) "/side" else ""
    return if (targets.distinct().size == 1) "${targets.size} × ${targets[0]}$suffix$side"
    else targets.joinToString(" · ") + suffix + side
}

/** 75 → "1:15"; under a minute stays plain seconds. */
fun clock(sec: Int): String = if (sec < 60) "$sec" else "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

/** Strength progress index to one decimal place (locale-safe for compact comparisons). */
fun fmtIndex(v: Float): String = String.format(java.util.Locale.US, "%.1f", v)

/** Target unit suffix for a compact goal line (" reps", " s", " m", "/5"). */
fun unitSuffix(e: Exercise): String = when (e.metric) {
    Metric.HOLD, Metric.HOLD_PER_SIDE, Metric.ROUNDS -> " s"
    Metric.DISTANCE_TIME -> if (e.family == Family.SWIM) " m" else " s"
    Metric.SKILL_ATTEMPTS -> "/5"
    else -> " reps"
}
