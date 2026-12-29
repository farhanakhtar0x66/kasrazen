package app.kasrazen.figure

import app.kasrazen.engine.model.Catalog
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class SkinTest {
    private val catalog = Catalog.parse(File("../app/src/main/assets/catalog.json").readText())
    private val meshes = listOf("male", "female").map {
        AthleteSource.decode(File("../app/src/main/res/raw/athlete_$it.kzm").readBytes()).shaped(Physique(it == "female"))
    }

    @Test fun packedMeshesFitThePaletteAndMobileBudget() {
        for (mesh in meshes) {
            val count = mesh.vertices.remaining() / AthleteMesh.STRIDE
            assertTrue(count in 1..12000)
            assertTrue(mesh.indices.remaining() / 6 < 18000)
            for (j in 0 until mesh.indices.remaining() step 2) {
                assertTrue((mesh.indices.getShort(j).toInt() and 65535) < count)
            }
            for (v in 0 until count) {
                fun byte(offset: Int) = mesh.vertices.get(v * AthleteMesh.STRIDE + offset).toInt() and 255
                assertTrue((10..13).all { byte(it) < AthleteMesh.BONES })
                assertEquals(255, (14..17).sumOf { byte(it) })
            }
        }
    }

    @Test fun warmupLoopsHaveContinuousJointsAndFiniteRigidTransforms() {
        val scanner = JankScan()
        val chain = catalog.data.chains.single { it.id == "warmup" }
        for (id in chain.steps) {
            val motion = Demos.of(catalog.ex(id)).motion
            val issues = scanner.scan(id, motion)
            assertTrue(issues.isEmpty(), "$id: ${issues.take(3)}")
            val skins = meshes.map(::Skin)
            for (frame in 0..(motion.period * 60).toInt()) {
                val pose = motion.poseAt(frame / 60f)
                val s = Rig.solve(pose)
                for (skin in skins) {
                    skin.update(pose, s, motion.props)
                    assertTrue(skin.flexion in 0f..1f)
                    assertTrue(skin.duals.all { it.isFinite() })
                    for (i in 0 until AthleteMesh.BONES) {
                        val r = skin.rotations
                        var length = 0f
                        for (j in i * 4 until i * 4 + 4) length += r[j] * r[j]
                        assertTrue(abs(length - 1f) < .0001f, "$id, $frame, $i")
                    }
                }
            }
        }
    }

    @Test fun theAthleteIsOnlyUsedForRealExercises() {
        val ready = catalog.data.exercises.filter { it.id in StudioReady }
        assertTrue(ready.size > 300, "only ${ready.size}")
        assertTrue(catalog.data.chains.single { it.id == "warmup" }.steps.all { it in StudioReady })
    }

    /** A forearm turned against its upper arm by more than a fold tears the skin at the elbow. */
    @Test fun elbowsFoldWithoutTwisting() {
        fun q(skin: Skin, bone: Int) = skin.rotations.let { Quat(it[bone * 4 + 3], it[bone * 4], it[bone * 4 + 1], it[bone * 4 + 2]) }
        for (mesh in meshes) for (id in listOf("shoulder_band_work", "squat_sky_reach", "bodyline_drills", "pullup", "dip", "pushup")) {
            val motion = Demos.of(catalog.ex(id)).motion
            val skin = Skin(mesh)
            for (frame in 0..(motion.period * 20).toInt()) {
                val pose = motion.poseAt(frame / 20f)
                skin.update(pose, Rig.solve(pose), motion.props)
                for (i in 0..1) {
                    val axis = (mesh.rest[13 + i] - mesh.rest[11 + i]).norm()
                    val upper = q(skin, 19 + i); val fore = q(skin, 13 + i)
                    // The fold takes the upper arm's axis to the forearm's by the shortest turn, so it carries no twist about it.
                    val fold = fun(v: V) = Quat(upper.w, -upper.x, -upper.y, -upper.z).rotate(fore.rotate(v))
                    val side = (axis cross V.X).norm()
                    val shortest = Rig.angle(fold(axis), axis)
                    if (shortest < 60f) assertTrue(Rig.angle(fold(side), side) <= shortest + 25f, "$id frame $frame")
                }
            }
        }
    }
}
