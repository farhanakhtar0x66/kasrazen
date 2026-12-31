package app.kasrazen.figure

import kotlin.math.ceil

/**
 * The moments of a loop worth working out in full: close together where the body moves fast or turns, far apart where it
 * is slow or still. In between, a straight line from one to the next stays within a few millimetres of the real path.
 */
class Steps private constructor(
    /** Seconds from the start of the loop, first one at 0. */
    val times: FloatArray,
    private val period: Float,
) {

    val size get() = times.size

    /** The step at or before [time], and how far it is from there to the next: 0 to 1. */
    inline fun <R> at(time: Float, use: (step: Int, between: Float) -> R): R {
        val t = wrap(time)
        var low = 0; var high = size - 1
        while (low < high) { val mid = (low + high + 1) / 2; if (times[mid] <= t) low = mid else high = mid - 1 }
        val end = if (low + 1 < size) times[low + 1] else length
        return use(low, ((t - times[low]) / (end - times[low])).coerceIn(0f, 1f))
    }

    @PublishedApi internal val length get() = period
    @PublishedApi internal fun wrap(time: Float) = ((time % period) + period) % period

    /** Works the steps out a moment at a time, so a slow phone can keep drawing meanwhile. */
    class Plan(private val motion: Motion, private val person: AthleteBody) {
        private val all = arrayOfNulls<FloatArray>(ceil(motion.period * FINE).toInt().coerceAtLeast(2))
        private var done = 0

        /** Looks at one more moment. Returns the steps after the last. */
        fun more(): Steps? {
            if (done < all.size) all[done] = points(motion.period * done++ / all.size)
            return if (done < all.size) null else finish(all.requireNoNulls())
        }

        private fun finish(all: Array<FloatArray>): Steps {
            var near = NEAR
            var picked = pick(all, near)
            while (picked.size > MOST) { near *= 1.4f; picked = pick(all, near, if (near > 4 * NEAR) 2 else 1) }
            return Steps(FloatArray(picked.size) { picked[it] * motion.period / all.size }, motion.period)
        }

        /** Three points on every bone of the fitted body, so turning on the spot counts too. */
        private fun points(time: Float): FloatArray {
            val p = motion.poseAt(time)
            val skin = person.skin; val rest = person.mesh.rest
            skin.update(p, Rig.solve(p), motion.props)
            val r = skin.rotations; val d = skin.duals
            val out = FloatArray(AthleteMesh.BONES * 9)
            for (bone in 0 until AthleteMesh.BONES) for (k in 0..2) {
                val b = bone * 4; val pivot = rest[if (bone < AthleteMesh.JOINTS) bone else bone - 8]
                val x = pivot.x + (if (k == 0) ASIDE else 0f); val y = pivot.y + (if (k == 1) ASIDE else 0f); val z = pivot.z + (if (k == 2) ASIDE else 0f)
                val qx = r[b]; val qy = r[b + 1]; val qz = r[b + 2]; val qw = r[b + 3]
                val tx = d[b]; val ty = d[b + 1]; val tz = d[b + 2]; val tw = d[b + 3]
                val cx = qy * z - qz * y + qw * x; val cy = qz * x - qx * z + qw * y; val cz = qx * y - qy * x + qw * z
                val at = bone * 9 + k * 3
                out[at] = x + 2f * (qy * cz - qz * cy + qw * tx - tw * qx + qy * tz - qz * ty)
                out[at + 1] = y + 2f * (qz * cx - qx * cz + qw * ty - tw * qy + qz * tx - qx * tz)
                out[at + 2] = z + 2f * (qx * cy - qy * cx + qw * tz - tw * qz + qx * ty - qy * tx)
            }
            return out
        }

        private fun pick(all: Array<FloatArray>, near: Float, least: Int = 1): IntArray {
            val out = ArrayList<Int>()
            var a = 0
            while (a < all.size) {
                out += a
                var b = minOf(a + least, all.size)
                while (b < all.size && b + 1 - a <= FAR && straight(all, a, b + 1, near)) b++
                a = b
            }
            return out.toIntArray()
        }

        /** Whether every moment between [a] and [b] lies on the line from one to the other. */
        private fun straight(all: Array<FloatArray>, a: Int, b: Int, near: Float): Boolean {
            val from = all[a]; val to = all[b % all.size]
            for (m in a + 1 until b) {
                val u = (m - a).toFloat() / (b - a); val here = all[m]
                for (i in here.indices step 3) {
                    val x = from[i] + (to[i] - from[i]) * u - here[i]
                    val y = from[i + 1] + (to[i + 1] - from[i + 1]) * u - here[i + 1]
                    val z = from[i + 2] + (to[i + 2] - from[i + 2]) * u - here[i + 2]
                    if (x * x + y * y + z * z > near * near) return false
                }
            }
            return true
        }
    }

    companion object {
        fun of(motion: Motion, person: AthleteBody): Steps = Plan(motion, person).run { var s = more(); while (s == null) s = more(); s }

        /** Finest steps a second. */
        private const val FINE = 60
        /** Longest gap, in finest steps. */
        private const val FAR = 10
        /** Metres a point may be off the real path. */
        private const val NEAR = .003f
        private const val ASIDE = .08f
        /** About 35 MB on the graphics chip. */
        private const val MOST = 300
    }
}
