package app.kasrazen.figure

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** One athlete with one person's shape baked in: a single vertex and index stream, ready for the GPU and for [Skin]. */
class AthleteMesh internal constructor(
    val rest: List<V>,
    val physique: Physique,
    /** [STRIDE] bytes each: position, normal, material, four joints, their weights, and the flat hand, fist and hip fold shapes. */
    val vertices: ByteBuffer,
    val indices: ByteBuffer,
) {
    companion object {
        /** Joints stored in the file, then four twist joints: the far ends of the upper arms and the forearms. */
        const val JOINTS = 19
        const val BONES = JOINTS + 4
        const val STRIDE = 32
        /** Position units per metre. */
        const val UNIT = 16000f
        /** Material of skin that is always under clothes. It guides them and is not drawn. */
        const val HIDDEN = 9
    }
}

/**
 * An athlete as exported by tools/motion/mobile.py, with the shapes that turn it into different people. All axes, offsets
 * and sizes use Rig's metres. Nothing here requires a graphics context.
 */
class AthleteSource private constructor(private val rest: List<V>, private val data: ByteBuffer, private val count: Int, private val indices: ByteBuffer) {

    /** Vertices that share a place, split only by material: they must keep one normal, or a seam shows. */
    private val weld: IntArray by lazy {
        val seen = HashMap<Long, Int>()
        IntArray(count) { i ->
            val at = i * SOURCE
            seen.getOrPut((data.getShort(at).toLong() and 65535 shl 32) or (data.getShort(at + 2).toLong() and 65535 shl 16) or (data.getShort(at + 4).toLong() and 65535)) { i }
        }
    }

    private fun faceNormals(p: FloatArray): FloatArray {
        val n = FloatArray(count * 3)
        for (t in 0 until indices.limit() / 6) {
            val a = (indices.getShort(t * 6).toInt() and 65535) * 3
            val b = (indices.getShort(t * 6 + 2).toInt() and 65535) * 3
            val c = (indices.getShort(t * 6 + 4).toInt() and 65535) * 3
            val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
            val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
            val x = uy * vz - uz * vy; val y = uz * vx - ux * vz; val z = ux * vy - uy * vx
            for (k in intArrayOf(a, b, c)) { val w = weld[k / 3] * 3; n[w] += x; n[w + 1] += y; n[w + 2] += z }
        }
        for (i in 0 until count) {
            val w = weld[i] * 3
            if (w != i * 3) continue
            val l = kotlin.math.sqrt(n[w] * n[w] + n[w + 1] * n[w + 1] + n[w + 2] * n[w + 2]).coerceAtLeast(1e-12f)
            n[w] /= l; n[w + 1] /= l; n[w + 2] /= l
        }
        return n
    }

    fun shaped(who: Physique): AthleteMesh {
        val before = FloatArray(count * 3)
        val after = FloatArray(count * 3)
        val neck = rest[3]
        for (i in 0 until count) {
            val at = i * SOURCE
            var headShare = 0
            for (k in 0..3) when (data.get(at + 10 + k).toInt()) {
                4 -> headShare += 2 * (data.get(at + 14 + k).toInt() and 255)
                3 -> headShare += data.get(at + 14 + k).toInt() and 255
            }
            // Heads vary far less than bodies do: relative to the rest, a short person's is larger.
            val head = 1f + (who.head - 1f) * (headShare / 510f)
            for (k in 0..2) {
                val p = data.getShort(at + k * 2) / AthleteMesh.UNIT
                before[i * 3 + k] = p
                val q = p + data.get(at + 27 + k) * who.build / BUILD + data.get(at + 30 + k) * who.muscle / MUSCLE + data.get(at + 33 + k) * who.fat / FAT +
                    data.get(at + 36 + k) * who.soft / SOFT + data.get(at + 39 + k) * who.full / FULL
                val pivot = when (k) { 0 -> neck.x; 1 -> neck.y; else -> neck.z }
                after[i * 3 + k] = pivot + (q - pivot) * head
            }
        }
        val was = faceNormals(before)
        val now = faceNormals(after)
        val out = ByteBuffer.allocateDirect(count * AthleteMesh.STRIDE).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            val at = i * SOURCE; val to = i * AthleteMesh.STRIDE; val w = weld[i] * 3
            // The authored normal, turned by as much as the surface has.
            val n = V(data.get(at + 6) / 127f + now[w] - was[w], data.get(at + 7) / 127f + now[w + 1] - was[w + 1], data.get(at + 8) / 127f + now[w + 2] - was[w + 2]).norm()
            for (k in 0..2) out.putShort(to + k * 2, (after[i * 3 + k] * AthleteMesh.UNIT).roundToInt().toShort())
            out.put(to + 6, (n.x * 127).roundToInt().toByte()); out.put(to + 7, (n.y * 127).roundToInt().toByte()); out.put(to + 8, (n.z * 127).roundToInt().toByte())
            for (k in 9 until 27) out.put(to + k, data.get(at + k))
        }
        return AthleteMesh(rest, who, out.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN), indices.duplicate().order(ByteOrder.LITTLE_ENDIAN))
    }

    companion object {
        private const val SOURCE = 44
        private const val BUILD = 4000f
        private const val MUSCLE = 4000f
        private const val FAT = 2400f
        private const val SOFT = 4000f
        private const val FULL = 1300f

        fun decode(bytes: ByteArray): AthleteSource {
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(data.int == 0x354d5a4b) { "Unsupported athlete mesh" } // KZM5
            val count = data.short.toInt() and 65535
            val triangles = data.short.toInt() and 65535
            require(count > 0 && triangles > 0 && data.remaining() == AthleteMesh.JOINTS * 12 + count * SOURCE + triangles * 6)
            val rest = List(AthleteMesh.JOINTS) { v(data.float, data.float, data.float) }
            fun buffer(n: Int): ByteBuffer {
                val start = data.position()
                data.position(start + n)
                return ByteBuffer.allocateDirect(n).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put(bytes, start, n)
                    rewind()
                }.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
            }
            return AthleteSource(rest, buffer(count * SOURCE), count, buffer(triangles * 6))
        }
    }
}
