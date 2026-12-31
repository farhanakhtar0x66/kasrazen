package app.kasrazen.fuel

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** What the user is eating for. Picked on the Fuel sheet; defaults from the training goal. */
@Serializable
enum class Aim { CUT, MAINTAIN, LEAN_GAIN, GAIN }

/** A day's targets. Training days get more carbs and energy; protein stays put. */
@Serializable
data class DayTargets(val kcal: Int, val protein: Int, val carbs: Int, val fat: Int, val fiber: Int, val training: Boolean)

object Targets {
    data class Body(val weightKg: Double, val heightCm: Double, val age: Int, val male: Boolean?)

    /** Mifflin-St Jeor. With sex unknown, the midpoint of the two formulas. */
    fun bmr(b: Body): Double {
        val base = 10 * b.weightKg + 6.25 * b.heightCm - 5 * b.age
        return base + when (b.male) { true -> 5.0; false -> -161.0; null -> -78.0 }
    }

    /** Daily movement outside training, plus the week's sessions spread over seven days. */
    fun activity(sessionsPerWeek: Int): Double = 1.35 + 0.035 * sessionsPerWeek.coerceIn(0, 7)

    fun aimDelta(aim: Aim): Int = when (aim) { Aim.CUT -> -450; Aim.MAINTAIN -> 0; Aim.LEAN_GAIN -> 200; Aim.GAIN -> 400 }

    fun proteinPerKg(aim: Aim): Double = when (aim) { Aim.CUT -> 2.0; Aim.MAINTAIN -> 1.6; Aim.LEAN_GAIN, Aim.GAIN -> 1.8 }

    /** Losing fat isn't offered under 18 or to anyone already underweight (BMI under 18.5). */
    fun canCut(b: Body): Boolean = b.age >= 18 && b.weightKg / (b.heightCm / 100).let { it * it } >= 18.5

    /** The aim used for [b]: a saved cut that no longer fits becomes maintenance. */
    fun safe(b: Body, aim: Aim): Aim = if (aim == Aim.CUT && !canCut(b)) Aim.MAINTAIN else aim

    /** Rest-day energy. A cut never goes under resting needs or 1200 kcal, or over maintenance. */
    private fun rest(b: Body, aim: Aim, sessionsPerWeek: Int): Double {
        val keep = bmr(b) * activity(sessionsPerWeek)
        return if (aim == Aim.CUT) maxOf(keep + aimDelta(aim), minOf(keep, maxOf(bmr(b), 1200.0))) else keep + aimDelta(aim)
    }

    /**
     * Rest day: maintenance ± the aim. Training day: +10 % energy, all of it carbs.
     * Fat is 27 % of rest-day energy (never under 0.6 g/kg); carbs fill the rest.
     */
    fun day(b: Body, wanted: Aim, sessionsPerWeek: Int, training: Boolean): DayTargets {
        val aim = safe(b, wanted)
        val rest = rest(b, aim, sessionsPerWeek)
        val kcal = if (training) rest * 1.10 else rest
        val protein = proteinPerKg(aim) * b.weightKg
        val fat = maxOf(rest * 0.27 / 9, 0.6 * b.weightKg)
        val carbs = ((kcal - protein * 4 - fat * 9) / 4).coerceAtLeast(50.0)
        val fiber = (kcal / 1000 * 14)
        return DayTargets(round(kcal, 10), protein.roundToInt(), carbs.roundToInt(), fat.roundToInt(), fiber.roundToInt(), training)
    }

    private fun round(x: Double, step: Int) = ((x / step).roundToInt() * step)
}
