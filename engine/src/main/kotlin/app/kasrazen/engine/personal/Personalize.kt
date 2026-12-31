package app.kasrazen.engine.personal

import app.kasrazen.engine.model.Aggressiveness
import app.kasrazen.engine.model.Benchmark
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Tier
import kotlinx.serialization.Serializable

/**
 * What the user's body changes about the program. These are starting guesses and safety dials,
 * never verdicts: placement tests and logged sessions override every level guess, and the user
 * can switch all of it off (Profile.bodyAdjust).
 */
@Serializable
data class Personal(
    /** Added to the guessed starting level per strength slot (negative = start easier). */
    val levelOffset: Map<Slot, Float> = emptyMap(),
    /** Multiplies rest between sets. */
    val restScale: Float = 1f,
    /** Extra rest days between hard sessions of the same slot. */
    val extraRestDays: Map<Slot, Int> = emptyMap(),
    val aggressiveness: Aggressiveness = Aggressiveness.STANDARD,
    /** Jumps, bounds and sprints are left out (running itself stays, starting with run/walk). */
    val softImpact: Boolean = false,
    /** No added weight (backpack) moves. */
    val noWeighted: Boolean = false,
    /** Weekly growth of run/swim volume. */
    val enduranceGrowth: Float = 0.10f,
    /** Gentler first run: seconds per running bout and total seconds. */
    val runStart: Pair<Int, Int> = 60 to 480,
    /** Plain-language reasons, shown in the app. */
    val notes: List<String> = emptyList(),
)

object Personalize {
    private val UPPER = setOf(Slot.H_PUSH, Slot.V_PUSH, Slot.DIP, Slot.H_PULL, Slot.V_PULL, Slot.SKILL)
    private val LOWER = setOf(Slot.SQUAT, Slot.HINGE, Slot.PLYO)
    private val TRUNK = setOf(Slot.CORE, Slot.CORE_LATERAL, Slot.BACK)

    fun of(p: Profile): Personal {
        if (!p.bodyAdjust) return Personal(aggressiveness = p.aggressiveness)
        val b = p.body
        val notes = mutableListOf<String>()
        val offset = mutableMapOf<Slot, Float>()
        fun add(slots: Set<Slot>, v: Float) = slots.forEach { offset.merge(it, v, Float::plus) }

        // Sex: on average women start with less upper-body strength relative to body weight and
        // similar lower-body strength, recover faster between sets and resist fatigue better.
        var restScale = 1f
        when (b.sex) {
            Sex.FEMALE -> {
                add(UPPER, -1f); restScale *= 0.9f
                notes += "Upper-body moves start one step easier and rests are a little shorter. Your first workouts replace this guess."
            }
            Sex.UNSPECIFIED, Sex.MALE -> Unit // no guess without information
        }

        // Body fat: bodyweight moves get harder as the share of non-muscle mass rises.
        val bf = b.bodyFat
        if (bf != null) {
            val ref = when (b.sex) { Sex.MALE -> 18f; Sex.FEMALE -> 25f; Sex.UNSPECIFIED -> 21.5f }
            val excess = (bf - ref).coerceAtLeast(0f)
            if (excess >= 5f) {
                add(UPPER, -(0.08f * excess).coerceAtMost(2.5f))
                add(LOWER + TRUNK, -(0.05f * excess).coerceAtMost(1.5f))
                notes += "Starting steps are matched to your body weight${if (b.bodyFatIsEstimate) " (body fat estimated from BMI)" else ""}."
            }
        }

        // Age.
        val age = b.age
        var aggr = p.aggressiveness
        val extraRest = mutableMapOf<Slot, Int>()
        var growth = 0.10f
        var noWeighted = false
        if (age != null) {
            val a = when {
                age < 14 -> -1f; age < 18 -> -0.5f; age < 40 -> 0f; age < 50 -> -0.25f
                age < 60 -> -0.5f; age < 70 -> -1f; else -> -1.5f
            }
            if (a != 0f) add(UPPER + LOWER + TRUNK, a)
            when {
                age < 16 -> {
                    noWeighted = true
                    if (aggr == Aggressiveness.AGGRESSIVE) aggr = Aggressiveness.STANDARD
                    restScale *= 0.9f
                    notes += "Under 16: no added weight, steady progress, technique first."
                }
                age >= 60 -> {
                    restScale *= 1.25f; growth = 0.07f
                    (UPPER + LOWER).forEach { extraRest[it] = 1 }
                    if (age >= 65) aggr = aggr.down()
                    notes += "${age}: an extra rest day between hard sessions of the same muscles, longer rests, gentler ramp."
                }
                age >= 50 -> { restScale *= 1.1f; notes += "Slightly longer rests between sets." }
            }
            if (age >= 45) extraRest[Slot.SPRINT] = 1
        }

        // Size: very high BMI / body fat or 75+ → protect joints from impact first.
        val bmi = b.bmi
        val highBf = bf != null && bf >= when (b.sex) { Sex.MALE -> 35f; Sex.FEMALE -> 42f; Sex.UNSPECIFIED -> 38f }
        val softImpact = (bmi != null && bmi >= 35f) || highBf || (age != null && age >= 75)
        if (softImpact) notes += "Jumps and sprints wait for now. Walking and run/walk build the base first."
        if (bmi != null && bmi >= 30f) { growth = minOf(growth, if (bmi >= 35f) 0.05f else 0.07f) }
        if (bmi != null && bmi >= 35f && aggr != Aggressiveness.CONSERVATIVE) aggr = aggr.down()
        val runStart = if ((bmi != null && bmi >= 30f) || (age != null && age >= 60)) 30 to 360 else 60 to 480
        if (growth < 0.10f) notes += "Running and swimming volume grows about ${(growth * 100).toInt()}% a week."

        // Height: long limbs make straight-arm levers harder.
        val tall = b.heightCm?.let { h -> h > when (b.sex) { Sex.MALE -> 188f; Sex.FEMALE -> 175f; Sex.UNSPECIFIED -> 182f } } ?: false
        if (tall) { add(setOf(Slot.SKILL), -0.5f); add(setOf(Slot.V_PULL), -0.25f); notes += "Long levers: lever and planche skills start a little easier." }

        return Personal(offset, restScale, extraRest, aggr, softImpact, noWeighted, growth, runStart, notes)
    }

    private fun Aggressiveness.down() = when (this) {
        Aggressiveness.AGGRESSIVE -> Aggressiveness.STANDARD
        else -> Aggressiveness.CONSERVATIVE
    }
}

@Serializable
data class Rating(
    /** Highest tier reached, or null below BEGINNER ("getting started"). */
    val tier: Tier?,
    /** The time an adult (18–34) of the same sex would need for the same rating. */
    val ageGraded: Float,
    /** Time needed for the next tier at the user's age, null at ELITE. */
    val nextTarget: Float?,
)

/** Age- and sex-graded benchmark ratings. Times are approximate club standards, not records. */
object Standards {
    /** How much slower a typical athlete of [age] is than at 18–34. */
    fun ageFactor(age: Int?, model: String): Float {
        val a = age ?: return 1f
        val swim = model == "swim"
        return when {
            a < 12 -> 1.30f
            a < 14 -> 1.18f
            a < 16 -> 1.10f
            a < 18 -> 1.04f
            a < 35 -> 1f
            a < 60 -> 1f + (if (swim) 0.005f else 0.0065f) * (a - 34)
            else -> ageFactor(59, model) + (if (swim) 0.009f else 0.011f) * (a - 59)
        }
    }

    fun thresholds(b: Benchmark, body: Body): List<Float> {
        val base = when (body.sex) {
            Sex.MALE -> b.male
            Sex.FEMALE -> b.female
            Sex.UNSPECIFIED -> b.male.zip(b.female) { m, f -> (m + f) / 2f }
        }
        val k = ageFactor(body.age, b.ageModel)
        return base.map { it * k }
    }

    fun rate(b: Benchmark, seconds: Float, body: Body): Rating {
        val t = thresholds(b, body)
        val reached = t.indexOfLast { seconds <= it }
        val tier = if (reached < 0) null else Tier.entries[reached]
        val next = t.getOrNull(reached + 1)
        return Rating(tier, seconds / ageFactor(body.age, b.ageModel), next)
    }
}
