package app.kasrazen.figure

import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Catalog
import app.kasrazen.engine.model.Sex
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.test.Test

/**
 * Writes the very surfaces the phone draws, for the checks in tools/motion/contacts.py.
 * GEAR=1 adds the equipment, for pictures. MOTIONS picks exercises by ID, or "all" for one of each distinct demo. The default is the warm-ups.
 */
class ExportPoseCheck {
    @Test fun writePosesForSurfaceCheck() {
        val catalog = Catalog.parse(File("../app/src/main/assets/catalog.json").readText())
        val out = File("build/pose-check").apply { deleteRecursively(); mkdirs() }
        val wanted = System.getenv("MOTIONS").orEmpty()
        val picked = catalog.data.exercises.filter { e ->
            if (wanted.isEmpty()) e.chainId == "warmup" else wanted == "all" || e.id in wanted.split(",")
        }
        val fixedRate = System.getenv("RATE")?.toInt() ?: if (wanted == "all") null else 60
        // Many exercises share a demo: check it once, under the first one's name.
        val same = picked.groupBy { e -> Demos.of(e).motion.let { m -> m.keys.map { listOf(it.pose.copy(), it.hold, it.move) } to m.props } }.values
        File(out, "same.txt").writeText(same.joinToString("\n") { g -> g.joinToString(" ") { it.id } })
        val meshes = bodies(System.getenv("BODIES").orEmpty()).mapValues { (name, who) ->
            source(who.female).shaped(who).also { m -> File(out, "$name.body").writeBytes(packed(m)); File(out, "$name.give").writeText("${who.give}") }
        }
        for (group in same) {
            val m = Demos.of(group.first()).motion
            // Short demos move fast: limbs could pass through each other between two slow samples.
            val rate = fixedRate ?: (45 / m.period).roundToInt().coerceIn(6, 15)
            fun solid(hips: Float) = m.props.map { if (it is Prop.Block) it.fitted(hips) else it }.mapNotNull {
                when (it) {
                    is Prop.Block -> listOf(it.x0, it.x1, if (it.legs) it.y - .045f else 0f, it.y, it.z0, it.z1)
                    is Prop.Wall -> if (m.poseAt(0f).pelvis.x < it.x) listOf(it.x, it.x + 1f, 0f, 3f, -1f, 1f) else listOf(it.x - 1f, it.x, 0f, 3f, -1f, 1f)
                    else -> null
                }?.joinToString(" ")
            }.joinToString("\n")
            File(out, "${group.first().id}.view").writeText("${m.view} ${m.tilt}")
            if (Prop.Floor !in m.props) File(out, "${group.first().id}.deep").writeText("no floor")
            fun bars(hips: Float) = m.props.flatMap {
                fun line(a: V, b: V) = listOf(a.x, a.y, a.z, b.x, b.y, b.z).joinToString(" ")
                when (it) {
                    is Prop.Bar -> listOf(line(v(it.x, it.y, -.6), v(it.x, it.y, .6)))
                    is Prop.Pole -> listOf(line(v(it.x, .12, it.z), v(it.x, 2.4, it.z)))
                    is Prop.Dips -> Hands.gap(it.halfGap, hips).let { z -> listOf(line(v(it.x0, it.y, z), v(it.x1, it.y, z)), line(v(it.x0, it.y, -z), v(it.x1, it.y, -z))) }
                    is Prop.Handles -> Hands.gap(it.halfGap, hips).let { z -> listOf(line(v(it.x - .13, it.y, z), v(it.x + .13, it.y, z)), line(v(it.x - .13, it.y, -z), v(it.x + .13, it.y, -z))) }
                    else -> emptyList()
                }
            }.joinToString("\n")
            for ((preset, mesh) in meshes) {
                val body = AthleteBody(mesh)
                File(out, "${preset}_${group.first().id}.solid").writeText(solid(body.skin.hipWidth))
                File(out, "${preset}_${group.first().id}.bars").writeText(bars(body.skin.hipWidth))
                val gear = if (System.getenv("GEAR") != null) File(out, "${preset}_${group.first().id}.gear").outputStream().buffered() else null
                val equipment = PropMesh()
                val stands = StringBuilder()
                val frame = java.nio.ByteBuffer.allocate(body.count * 9).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                File(out, "${preset}_${group.first().id}.bin").outputStream().buffered(1 shl 16).use { stream ->
                    for (k in 0 until ceil(m.period * rate).toInt()) {
                        val t = k / rate.toFloat()
                        if (m.fadeAt(t) < .5f) continue // Not on screen.
                        val p = m.poseAt(t)
                        body.update(p, Rig.solve(p), m.props)
                        frame.clear()
                        body.position.forEach { frame.putShort((it * 8000).roundToInt().toShort()) }
                        body.normal.forEach { frame.put((it * 127).roundToInt().toByte()) }
                        stream.write(frame.array())
                        stands.append(body.skin.stands.joinToString(" ")).append('\n')
                        if (gear != null) {
                            equipment.update(m.props, body.skin, p.pelvis.x, Camera(m.view, m.tilt), mesh.physique.heightCm / Physique.HEIGHT, (t / m.duration) % 1f)
                            val b = java.nio.ByteBuffer.allocate(4 + equipment.count * 16).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(equipment.count)
                            for (i in 0 until equipment.count) for (c in intArrayOf(0, 1, 2, 6)) b.putFloat(equipment.buffer.get(i * PropMesh.FLOATS + c))
                            gear.write(b.array())
                        }
                    }
                }
                gear?.close()
                File(out, "${preset}_${group.first().id}.stands").writeText(stands.toString())
            }
        }
    }

    private fun source(female: Boolean) = AthleteSource.decode(File("../app/src/main/res/raw/athlete_${if (female) "female" else "male"}.kzm").readBytes())

    private fun packed(m: AthleteMesh): ByteArray {
        val v = ByteArray(m.vertices.limit()).also { m.vertices.duplicate().get(it) }
        val i = ByteArray(m.indices.limit()).also { m.indices.duplicate().get(it) }
        val head = java.nio.ByteBuffer.allocate(8 + m.rest.size * 12).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        head.putInt(0x324d5a4b).putShort((v.size / AthleteMesh.STRIDE).toShort()).putShort((i.size / 6).toShort())
        m.rest.forEach { head.putFloat(it.x).putFloat(it.y).putFloat(it.z) }
        return head.array() + v + i
    }

    companion object {
        /**
         * People by their details, "name:sex:age:cm:kg:fat%:muscle" with - for unknown, or by raw shape,
         * "name:=female:build:muscle:fat:soft:full:height:stoop". Separated by spaces. The default is the plain male and female.
         */
        fun bodies(spec: String): Map<String, Physique> = spec.ifBlank { "male:=0:0:0:0:0:0:175:0 female:=1:0:0:0:0:0:175:0" }.trim().split(" ").associate { b ->
            val f = b.split(":")
            f[0] to if (f[1].startsWith("=")) {
                val n = f.drop(2).map { it.toFloat() }
                Physique(f[1] == "=1", n[0], n[1], n[2], n[3], n[4], n[5], n[6])
            } else Physique.of(Body(f[2].toIntOrNull(), if (f[1] == "f") Sex.FEMALE else Sex.MALE, f[3].toFloatOrNull(), f[4].toFloatOrNull(), f[5].toFloatOrNull(), f[6].toFloatOrNull()))
                .also { println("BODY ${f[0]} $it") }
        }
    }
}
