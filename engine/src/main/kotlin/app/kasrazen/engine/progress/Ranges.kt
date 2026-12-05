package app.kasrazen.engine.progress

import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Metric
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.RepRange
import kotlin.math.roundToInt

/** Default target ranges and rest by goal and metric. Users can override any of it per exercise. */
object Ranges {
    fun range(e: Exercise, p: Profile): RepRange {
        p.rangeOverrides[e.id]?.let { return it }
        e.range?.let { return it }
        return when (e.metric) {
            Metric.REPS, Metric.REPS_PER_SIDE -> when (p.goal) {
                Goal.STRENGTH, Goal.SKILLS -> RepRange(4, 8)
                Goal.MUSCLE -> RepRange(6, 12)
                Goal.GENERAL -> RepRange(5, 10)
                Goal.ENDURANCE -> RepRange(12, 25)
            }
            Metric.HOLD, Metric.HOLD_PER_SIDE -> if (p.goal == Goal.ENDURANCE) RepRange(15, 60) else RepRange(10, 30)
            Metric.ROUNDS -> RepRange(120, 180)
            Metric.SKILL_ATTEMPTS -> RepRange(4, 5)
            Metric.DISTANCE_TIME -> RepRange(1, 1)
        }
    }

    fun restSec(e: Exercise, p: Profile): Int {
        p.restOverrides[e.id]?.let { return it }
        val base = e.restSec ?: when (e.metric) {
            Metric.HOLD, Metric.HOLD_PER_SIDE, Metric.SKILL_ATTEMPTS -> 120
            Metric.ROUNDS -> 60
            Metric.DISTANCE_TIME -> 0
            else -> when (p.goal) {
                Goal.STRENGTH, Goal.SKILLS -> 150
                Goal.MUSCLE, Goal.GENERAL -> 90
                Goal.ENDURANCE -> 60
            }
        }
        return if (base == 0) 0 else (base * p.personal.restScale / 5f).roundToInt() * 5
    }

    /** How many sets: the catalog's fixed count, one set of reps for disciplines, else the user's choice. */
    fun sets(e: Exercise, p: Profile, slotIsStrength: Boolean): Int = e.sets ?: when {
        !slotIsStrength && e.metric in setOf(Metric.REPS, Metric.REPS_PER_SIDE, Metric.HOLD, Metric.HOLD_PER_SIDE) -> 1
        else -> p.setsPerExercise
    }

    /** Rough seconds of work per set, for time-budget fitting. */
    fun workSec(e: Exercise, target: Int): Int = e.repSec?.let { target * it * (if (e.metric == Metric.REPS_PER_SIDE) 2 else 1) + 5 } ?: when (e.metric) {
        Metric.REPS -> target * 3 + 5
        Metric.REPS_PER_SIDE -> target * 6 + 10
        Metric.HOLD -> target + 10
        Metric.HOLD_PER_SIDE -> target * 2 + 15
        Metric.ROUNDS -> target
        Metric.SKILL_ATTEMPTS -> 60
        Metric.DISTANCE_TIME -> if (e.family.name == "SWIM") target * 2 else target // metres ≈ 2 s each
    }

    /** Default goal for endurance steps without one: 20 min for the first, then longer. */
    fun enduranceGoal(e: Exercise): Int = e.goal ?: if (e.family.name == "SWIM") 100 * (e.step + 1) else 1200 * (e.step + 1)
}
