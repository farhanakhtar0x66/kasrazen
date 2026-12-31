package app.kasrazen.feature.figure

import android.opengl.GLES20.*
import app.kasrazen.figure.AthleteBody
import app.kasrazen.figure.Motion
import app.kasrazen.figure.Rig
import app.kasrazen.figure.Steps
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * One demo's loop, kept on the graphics chip. Bending the skin is far too slow to do for every picture on a modest
 * phone, and every time round the loop is the same. So each of its [Steps] is worked out once, and the chip draws the
 * moments between two. Belongs to one GL context.
 */
internal class Loop(val motion: Motion, private val person: AthleteBody, private val steps: Steps) {
    private val buffers = IntArray(steps.size)
    private var ready = 0
    private var next = 0
    /** Every step is on the chip: nothing is left to work out. */
    val whole get() = ready == buffers.size

    /** Binds the two steps around [time] to attributes 0..4 and returns how far it is between them. */
    fun bind(time: Float, room: ByteBuffer): Float = steps.at(time) { a, between ->
        val b = (a + 1) % buffers.size
        next = (b + 1) % buffers.size
        attach(0, step(a, room)); attach(3, step(b, room))
        between
    }

    /** Works out one more step while there is nothing to draw. */
    fun ahead(room: ByteBuffer) {
        if (whole) return
        for (i in buffers.indices) { val k = (next + i) % buffers.size; if (buffers[k] == 0) { step(k, room); next = (k + 1) % buffers.size; return } }
    }

    private fun step(k: Int, room: ByteBuffer): Int {
        if (buffers[k] != 0) return buffers[k]
        val pose = motion.poseAt(steps.times[k])
        person.update(pose, Rig.solve(pose), motion.props)
        pack(person, room)
        val id = IntArray(1).also { glGenBuffers(1, it, 0) }[0]
        glBindBuffer(GL_ARRAY_BUFFER, id)
        glBufferData(GL_ARRAY_BUFFER, room.limit(), room, GL_STATIC_DRAW)
        buffers[k] = id; ready++
        return id
    }

    fun drop() { glDeleteBuffers(buffers.size, buffers, 0); buffers.fill(0); ready = 0 }

    companion object {
        /** Bytes a vertex: position in shorts, material, normal. */
        const val STRIDE = 12
        /** Shorts to a metre: a sixth of a millimetre, out to five metres. */
        const val UNIT = 6000f
        fun room(person: AthleteBody): ByteBuffer = ByteBuffer.allocateDirect(person.count * STRIDE).order(ByteOrder.nativeOrder())

        private fun short(v: Float) = (v * UNIT).roundToInt().coerceIn(-32767, 32767).toShort()

        fun attach(first: Int, buffer: Int) {
            glBindBuffer(GL_ARRAY_BUFFER, buffer)
            glVertexAttribPointer(first, 3, GL_SHORT, false, STRIDE, 0)
            glVertexAttribPointer(first + 1, 3, GL_BYTE, true, STRIDE, 8)
            if (first == 0) glVertexAttribPointer(2, 1, GL_UNSIGNED_BYTE, false, STRIDE, 6)
        }

        fun pack(b: AthleteBody, into: ByteBuffer) {
            into.clear()
            for (i in 0 until b.count) {
                val k = i * 3
                into.putShort(short(b.position[k])).putShort(short(b.position[k + 1])).putShort(short(b.position[k + 2])).put(b.material[i]).put(0)
                into.put((b.normal[k] * 127f).toInt().toByte()).put((b.normal[k + 1] * 127f).toInt().toByte()).put((b.normal[k + 2] * 127f).toInt().toByte()).put(0)
            }
            into.flip()
        }
    }
}
