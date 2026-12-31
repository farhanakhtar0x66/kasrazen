package app.kasrazen.feature.figure

import android.opengl.GLES20.*
import app.kasrazen.figure.AthleteBody
import app.kasrazen.figure.Camera
import app.kasrazen.figure.Fit
import app.kasrazen.figure.Motion
import app.kasrazen.figure.Physique
import app.kasrazen.figure.Prop
import app.kasrazen.figure.PropMesh
import app.kasrazen.figure.Rig
import app.kasrazen.figure.Steps
import app.kasrazen.figure.V
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.pow

/** GLES 2.0. The athlete's surface as [AthleteBody] bends it, a studio backdrop and whatever equipment the motion uses. */
internal class AthleteRenderer {
    private val body = Program(VERTEX, FRAGMENT, "position", "normalIn", "material", "position2", "normal2")
    private val studio = Program(PLANE, STUDIO, "point")
    private val prop = Program(PROP, FRAGMENT, "position", "normalIn", "tone")
    private val equipment = PropMesh()
    private val order = IntArray(1)
    private var athlete: AthleteBody? = null
    private var room = ByteBuffer.allocateDirect(0)
    private var loop: Loop? = null
    /** On screen, and to be kept as a [loop] once its first picture is up. */
    private var wanted: Motion? = null
    private var plan: Steps.Plan? = null
    private val still = IntArray(1)
    private var triangles = 0
    private val quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val camera = FloatArray(9)
    private val projection = FloatArray(4)
    private val shadows = FloatArray(24)

    init { glGenBuffers(1, order, 0); glGenBuffers(1, still, 0) }

    /** Switches to another person, giving back the one before. */
    fun load(next: AthleteBody): AthleteBody? {
        val before = athlete
        athlete = next
        loop?.drop(); loop = null; plan = null
        room = Loop.room(next)
        val corners = ByteBuffer.allocateDirect(next.drawn.size * 2).order(ByteOrder.nativeOrder())
        corners.asShortBuffer().put(next.drawn)
        triangles = next.drawn.size
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, order[0])
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, next.drawn.size * 2, corners, GL_STATIC_DRAW)
        check(glGetError() == GL_NO_ERROR) { "Unable to upload athlete" }
        return before
    }

    /** Works out one more step of the loop on screen. False when it is all there. */
    fun ahead(): Boolean {
        val person = athlete ?: return false
        val now = loop ?: run {
            val motion = wanted ?: return false
            val plan = plan ?: Steps.Plan(motion, person).also { plan = it }
            // A few moments at a time: until the plan is ready, every picture is worked out by itself.
            for (i in 0 until 8) plan.more()?.let { loop = Loop(motion, person, it); this.plan = null; return true }
            return true
        }
        now.ahead(room)
        return !now.whole
    }

    /** [playing] keeps the loop for the next time round; a single picture needs only its own moment. */
    fun draw(frame: StudioFrame, width: Int, height: Int, playing: Boolean = true) {
        val motion = frame.motion
        val pose = motion.poseAt(frame.time)
        val skeleton = Rig.solve(pose)
        val person = athlete ?: return
        if (playing && wanted !== motion) { loop?.drop(); loop = null; plan = null; wanted = motion }
        val kept = if (playing) loop else null
        val between = if (kept != null) kept.bind(frame.time, room) else {
            person.update(pose, skeleton, motion.props)
            Loop.pack(person, room)
            glBindBuffer(GL_ARRAY_BUFFER, still[0])
            glBufferData(GL_ARRAY_BUFFER, room.limit(), room, GL_STREAM_DRAW)
            0f
        }
        // Equipment follows the hands of this very moment, which cost little to find.
        val skin = person.skin
        if (kept != null) skin.update(pose, skeleton, motion.props)
        val view = Camera(frame.yaw, motion.tilt)
        val fit = frame.fit
        // Everything grows with the athlete, so hands stay on bars. The frame takes back most of it: a tall one
        // fills more of the picture, a short one less, against a door and a wall that keep their size.
        val tall = person.mesh.physique.heightCm / Physique.HEIGHT
        val size = tall.pow(.45f) * .96f
        val scale = fit.scale(width.toFloat(), height.toFloat()) * size
        val ground = view.view(V.ZERO).y
        for (i in 0..2) {
            val column = view.view(when (i) { 0 -> V.X; 1 -> V.Y; else -> V.Z })
            camera[3*i] = column.x
            camera[3*i+1] = column.y
            camera[3*i+2] = column.z
        }
        projection[0] = 2f * scale / width
        projection[1] = 2f * scale / height
        projection[2] = -(fit.minX + fit.maxX) * scale / width
        // Sized about the floor, so nobody floats.
        projection[3] = (-(fit.minY + fit.maxY) * scale / size + 2f * ground * scale * (1f / size - 1f)) / height
        glViewport(0, 0, width, height)
        glClear(GL_DEPTH_BUFFER_BIT)
        glDisable(GL_DEPTH_TEST)
        glBindBuffer(GL_ARRAY_BUFFER, 0)
        glUseProgram(studio.id)
        for (i in 0..5) {
            val p = when (i) {
                0, 1 -> skeleton.ankle[i]
                2, 3 -> skeleton.wrist[i-2]
                4 -> skeleton.pelvis
                else -> skeleton.chest
            }
            val point = view.view(p.withY(0f))
            val size = if (i < 4) .115f else .28f
            shadows[4*i] = point.x * projection[0] + projection[2]
            shadows[4*i+1] = point.y * projection[1] + projection[3]
            shadows[4*i+2] = size + .2f * max(0f, p.y)
            shadows[4*i+3] = (.24f / (.3f + max(0f, p.y) * 1.6f))
        }
        glUniform4fv(studio["shadows"], 6, shadows, 0)
        // No shadow reaches above this.
        glUniform1f(studio["top"], (0..5).maxOf { shadows[4*it+1] + projection[1] * shadows[4*it+2] * 1.3f })
        glUniform2f(studio["scale"], projection[0], projection[1])
        rect(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        glEnable(GL_DEPTH_TEST)
        equipment.update(motion.props, skin, skeleton.pelvis.x, view, tall, (frame.time / motion.duration) % 1f)
        glUseProgram(prop.id)
        glUniform1f(prop["alpha"], 1f)
        equip()
        glUseProgram(body.id)
        glUniform1f(body["alpha"], 1f)
        glUniformMatrix3fv(body["camera"], 1, false, camera, 0)
        glUniform4fv(body["box"], 1, projection, 0)
        glUniform1f(body["between"], between)
        for (i in 0..4) glEnableVertexAttribArray(i)
        if (kept != null) kept.bind(frame.time, room) else for (first in intArrayOf(0, 3)) Loop.attach(first, still[0])
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, order[0])
        glDrawElements(GL_TRIANGLES, triangles, GL_UNSIGNED_SHORT, 0)
        for (i in 1..4) glDisableVertexAttribArray(i)
        glBindBuffer(GL_ARRAY_BUFFER, 0)
        motion.props.filterIsInstance<Prop.Water>().firstOrNull()?.let {
            glEnable(GL_BLEND)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            glBindBuffer(GL_ARRAY_BUFFER, 0)
            glUseProgram(prop.id)
            glUniform1f(prop["alpha"], .34f)
            equipment.surface(it.y)
            equip()
            glDisable(GL_BLEND)
        }
        check(glGetError() == GL_NO_ERROR) { "Failed to draw athlete" }
    }

    /** Draws whatever [equipment] holds. */
    private fun equip() {
        if (equipment.count == 0) return
        glUniformMatrix3fv(prop["camera"], 1, false, camera, 0)
        glUniform4fv(prop["box"], 1, projection, 0)
        for ((i, n) in intArrayOf(3, 3, 1).withIndex()) {
            equipment.buffer.position(i * 3)
            glEnableVertexAttribArray(i)
            glVertexAttribPointer(i, n, GL_FLOAT, false, PropMesh.FLOATS * 4, equipment.buffer)
        }
        glDrawArrays(GL_TRIANGLES, 0, equipment.count)
        for (i in 1..2) glDisableVertexAttribArray(i)
    }

    private fun rect(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float) {
        quad.clear()
        quad.put(ax).put(ay).put(bx).put(by).put(cx).put(cy).put(dx).put(dy)
        quad.rewind()
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, quad)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private class Program(vertex: String, fragment: String, vararg attributes: String) {
        val id = glCreateProgram()
        private val uniforms = mutableMapOf<String, Int>()
        operator fun get(name: String) = uniforms.getOrPut(name) { glGetUniformLocation(id, name) }
        init {
            fun attach(type: Int, source: String) {
                val shader = glCreateShader(type)
                glShaderSource(shader, source)
                glCompileShader(shader)
                val status = IntArray(1)
                glGetShaderiv(shader, GL_COMPILE_STATUS, status, 0)
                check(status[0] != 0) { glGetShaderInfoLog(shader) }
                glAttachShader(id, shader)
                glDeleteShader(shader)
            }
            attach(GL_VERTEX_SHADER, vertex)
            attach(GL_FRAGMENT_SHADER, fragment)
            attributes.forEachIndexed { i, a -> glBindAttribLocation(id, i, a) }
            glLinkProgram(id)
            val status = IntArray(1)
            glGetProgramiv(id, GL_LINK_STATUS, status, 0)
            check(status[0] != 0) { glGetProgramInfoLog(id) }
        }
    }
}

internal data class StudioFrame(
    val motion: Motion, val time: Float, val yaw: Float, val fit: Fit, val who: Physique,
)

private const val PLANE = """
    attribute vec2 point;
    varying mediump vec2 uv;
    void main() { uv = point; gl_Position = vec4(point, 0.0, 1.0); }
"""
private const val PROP = """
    attribute vec3 position, normalIn;
    attribute float tone;
    uniform vec4 box;
    uniform mat3 camera;
    varying mediump vec3 normal, tint;
    void main() {
        vec3 p = camera * position;
        gl_Position = vec4(p.xy * box.xy + box.zw, -.1*p.z, 1.0);
        normal = camera * normalIn;
        tint = tone < .5 ? vec3(.27,.45,.64) : tone < 1.5 ? vec3(.13,.25,.39) : vec3(.16,.80,.97);
    }
"""
private const val STUDIO = """
    #ifdef GL_FRAGMENT_PRECISION_HIGH
    precision highp float;
    #else
    precision mediump float;
    #endif
    varying vec2 uv;
    uniform vec2 scale;
    uniform float top;
    uniform vec4 shadows[6];
    void main() {
        float pool = 1.0 - smoothstep(-1.1, -.12, uv.y);
        vec3 color = mix(vec3(.063,.13,.22), vec3(.18,.33,.48), pool);
        color += vec3(.012,.032,.06) * max(0.0, 1.0-dot(uv,uv)*.6);
        float shade = 0.0;
        if (uv.y < top) for (int i=0;i<6;++i) {
            vec4 b = shadows[i];
            vec2 d = (uv - b.xy) / (scale * b.z) * vec2(.65, 3.1);
            d = clamp(d, -4.0, 4.0);
            shade += b.w * exp(-dot(d,d));
        }
        color *= 1.0 - min(.68, shade);
        // The header above is one flat colour: meet it without a seam.
        color = mix(color, vec3(.0706,.1451,.2510), smoothstep(.45, 1.0, uv.y));
        // A little noise, or dark blues show as rings on many screens.
        float grain = fract(52.9829 * fract(dot(gl_FragCoord.xy, vec2(.06711, .00584))));
        gl_FragColor = vec4(color + (grain - .5) / 128.0, 1.0);
    }
"""

private const val VERTEX = """
    attribute vec3 position, normalIn, position2, normal2;
    uniform float between;
    attribute float material;
    uniform vec4 box;
    uniform mat3 camera;
    varying mediump vec3 normal, tint;
    void main() {
        vec3 p = camera * (mix(position, position2, between) / 6000.0);
        gl_Position = vec4(p.xy * box.xy + box.zw, -.1*p.z, 1.0);
        normal = camera * mix(normalIn, normal2, between);
        tint = material < .5 || material > 8.5 ? vec3(.52,.635,.76) :
               material < 1.5 ? vec3(.107,.14,.186) :
               material < 2.5 ? vec3(.16,.80,.97) :
               material < 3.5 ? vec3(.068,.09,.126) : vec3(.16,.23,.30);
    }
"""
private const val FRAGMENT = """
    precision mediump float;
    varying vec3 normal, tint;
    uniform float alpha;
    void main() {
        vec3 n = normalize(normal);
        vec3 key = normalize(vec3(-.58,.86,.56));
        vec3 back = normalize(vec3(.65,.65,-.68));
        float wrap = max(0.0, (dot(n,key)+.28)/1.28);
        float rim = max(0.0, dot(n,back));
        vec3 result = tint * (.43 + .64*wrap + .06*n.y);
        result += vec3(.06,.34,.54) * rim*rim;
        result += vec3(.16,.21,.27) * pow(max(dot(n,normalize(key+vec3(0.,0.,1.))),0.),26.);
        gl_FragColor = vec4(result, alpha);
    }
"""
