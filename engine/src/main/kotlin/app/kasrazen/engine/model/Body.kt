package app.kasrazen.engine.model

import kotlinx.serialization.Serializable

@Serializable
enum class Sex { FEMALE, MALE, UNSPECIFIED }

/** Optional body details. Everything is optional; missing values simply leave the defaults alone. */
@Serializable
data class Body(
    val age: Int? = null,
    val sex: Sex = Sex.UNSPECIFIED,
    val heightCm: Float? = null,
    val weightKg: Float? = null,
    /** Measured body fat, if the user knows it. Otherwise it is estimated from BMI, age and sex. */
    val bodyFatPct: Float? = null,
    /** How muscular for that weight, −1 slight to 1 very. Only shapes the 3D athlete. */
    val muscle: Float? = null,
) {
    val bmi: Float?
        get() {
            val h = heightCm ?: return null
            val w = weightKg ?: return null
            if (h < 100f || w < 25f) return null
            return w / ((h / 100f) * (h / 100f))
        }

    /**
     * Measured body fat, or the Deurenberg (1991) adult estimate
     * 1.20 × BMI + 0.23 × age − 10.8 × (male) − 5.4. Not used under 18, where it does not hold.
     */
    val bodyFat: Float?
        get() {
            bodyFatPct?.let { return it }
            val b = bmi ?: return null
            val a = age ?: return null
            if (a < 18) return null
            val male = when (sex) { Sex.MALE -> 1f; Sex.FEMALE -> 0f; Sex.UNSPECIFIED -> 0.5f }
            return (1.20f * b + 0.23f * a - 10.8f * male - 5.4f).coerceIn(4f, 60f)
        }

    val bodyFatIsEstimate: Boolean get() = bodyFatPct == null && bodyFat != null

    companion object {
        /** Weights in kg to offer at a height: wide enough for real people, and all of them shown true to size by the 3D athlete. */
        fun weights(heightCm: Int): IntRange {
            val size = (heightCm / 178f).let { it * it * it }
            return kotlin.math.ceil(36f * size).toInt().coerceAtLeast(30)..(320f * size).toInt().coerceIn(60, 200)
        }
    }
}

/**
 * A timed test (100 m sprint, 50 m freestyle…). Thresholds are adult times, in seconds,
 * to reach BEGINNER, INTERMEDIATE, ADVANCED and ELITE; they are age-graded with [ageModel].
 */
@Serializable
data class Benchmark(
    val id: String,
    val name: String,
    val slot: Slot,
    val male: List<Float>,
    val female: List<Float>,
    /** "sprint" or "swim": how fast times slow with age. */
    val ageModel: String = "sprint",
    val note: String = "",
)

@Serializable
data class BenchmarkResult(val day: Int, val benchmarkId: String, val seconds: Float)
