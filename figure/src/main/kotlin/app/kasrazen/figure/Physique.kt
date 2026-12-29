package app.kasrazen.figure

import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Sex
import kotlin.math.pow

/**
 * How one person's athlete differs from the model as sculpted. [of] works it out from body details, so that the figure
 * has about the volume that person's weight takes up, split between muscle and fat. It pictures the numbers given and
 * predicts nothing.
 */
data class Physique(
    val female: Boolean = false,
    /** Frame, muscle and fat: 0 as sculpted, 1 the fullest and -1 the slightest the sculptor made. */
    val build: Float = 0f,
    val muscle: Float = 0f,
    val fat: Float = 0f,
    /** 0 carved muscle as sculpted, 1 smooth. */
    val soft: Float = 0f,
    /** Weight all over, beyond what [fat] can show. Below 0 the whole body is thinner than sculpted. */
    val full: Float = 0f,
    val heightCm: Float = HEIGHT,
    /** Forward curve of the upper back that comes with age, 0 to 1. */
    val stoop: Float = 0f,
) {
    /** Head size against the body's: heads grow less than height does. */
    val head: Float get() = (HEIGHT / heightCm).pow(.55f)

    /** Extra depth in metres that flesh gives where parts press together. */
    val give: Float get() = maxOf(0f, fat) * .010f + full.coerceIn(0f, 1.8f) * .016f

    /** Litres at the model's own height, from slices through the exported meshes. */
    internal fun litres() = (if (female) FEMALE else MALE).let { v ->
        v[0] + v[1] * build + v[2] * muscle + v[3] * fat + v[4] * full + CROSS * maxOf(0f, fat) * (muscle + build + full * 3.4f) + 10f * full * maxOf(0f, full)
    }

    companion object {
        /** The rig's own height, and the models'. */
        const val HEIGHT = 175f
        private const val MODEL = 178f
        /** As sculpted without clothes, then what a full step of build, muscle, fat and fullness adds. */
        private val MALE = floatArrayOf(82f, 7.9f, 9.4f, 18.4f, 42f)
        private val FEMALE = floatArrayOf(70f, 7.0f, 7.5f, 16f, 40f)
        private const val CROSS = .8f
        private const val DENSITY = 1.03f

        fun of(body: Body, female: Boolean = body.sex == Sex.FEMALE): Physique {
            val plain = Physique(female)
            val known = body.heightCm != null || body.weightKg != null || body.age != null || body.bodyFatPct != null || body.muscle != null
            if (!known) return plain
            val male = if (female) 0f else 1f
            val age = (body.age ?: 30).coerceIn(10, 95)
            val height = (body.heightCm ?: if (female) 163f else 175f).coerceIn(120f, 220f)
            val metres = height / 100f
            val weight = (body.weightKg ?: (metres * metres * if (age < 16) 14f + age * .4f else 23f)).coerceIn(25f, 250f)
            val bmi = weight / (metres * metres)
            val muscular = body.muscle ?: 0f
            // Deurenberg's adult and under-16 estimates. At one weight, more muscle means less fat.
            val fatShare = (body.bodyFatPct ?: ((if (age < 16) 1.51f * bmi - .70f * age - 3.6f * male + 1.4f
                else 1.20f * bmi + .23f * age - 10.8f * male - 5.4f) - 7f * muscular)).coerceIn(4f, 60f) / 100f

            // Everything at the model's height, where its volumes were measured.
            val scale = (MODEL / height).pow(3)
            val wanted = weight / DENSITY * scale
            val lean = wanted * (1 - fatShare); val soft = wanted * fatShare
            val v = if (female) FEMALE else MALE
            val leanStart = v[0] * if (female) .76f else .87f
            val extra = lean - leanStart
            var muscle = (extra * .6f / v[2] + muscular * .35f).coerceIn(-1f, 1.3f)
            var build = ((extra - (muscle - muscular * .2f) * v[2]) / v[1]).coerceIn(-1f, 1f)
            if (age < 16) { muscle = muscle.coerceAtMost(.2f) }
            val more = soft - (v[0] - leanStart)
            var fat = (more / v[3]).coerceIn(-.7f, 1.1f)
            var full = ((more - fat * v[3]) / v[4]).coerceIn(0f, FULLEST)
            var out = plain.copy(build = build, muscle = muscle, fat = fat, full = full)
            // What rounding and limits left over goes where there is room, so the weight still shows.
            repeat(24) {
                val off = wanted - out.litres()
                if (off > 0) {
                    if (out.full < 0f) full = (out.full + off / v[4] * .6f).coerceAtMost(0f)
                    else if (out.fat < 1.1f) fat = (out.fat + off / v[3] * .7f).coerceAtMost(1.1f) else full = (out.full + off / v[4] * .6f).coerceAtMost(FULLEST)
                } else if (out.full > 0f) full = (out.full + off / v[4] * .6f).coerceAtLeast(0f)
                else if (out.fat > -.7f && body.bodyFatPct == null) fat = (out.fat + off / v[3] * .7f).coerceAtLeast(-.7f)
                else if (out.build <= -1f && out.muscle <= -1f && out.full <= THINNEST) fat = (out.fat + off / v[3] * .7f).coerceAtLeast(-.7f) // Body fat that cannot be right for the weight.
                else if (out.build <= -1f && out.muscle <= -1f) full = (out.full + off / v[4] * .8f).coerceAtLeast(THINNEST)
                else { build = (out.build + off / v[1] * .4f).coerceAtLeast(-1f); muscle = (out.muscle + off / v[2] * .4f).coerceAtLeast(-1f) }
                out = plain.copy(build = build, muscle = muscle, fat = fat, full = full)
            }
            val percent = fatShare * 100
            val smooth = (percent - (if (female) 23f else 13f)) / 11f + (age - 45).coerceAtLeast(0) / 60f - muscular * .25f + (if (age < 16) .7f else 0f)
            return out.copy(
                soft = smooth.coerceIn(0f, 1f), heightCm = height,
                stoop = ((age - 55) / 35f).coerceIn(0f, 1f),
            )
        }

        /** Past this the figure stops growing: a BMI of about 91, or 200 kg at 148 cm. */
        const val FULLEST = 2.9f
        /** And the thinnest it goes. [Body.weights] keeps the setup screen between the two. */
        const val THINNEST = -.45f
    }
}
