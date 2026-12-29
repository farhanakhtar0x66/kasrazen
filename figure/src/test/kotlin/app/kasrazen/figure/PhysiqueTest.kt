package app.kasrazen.figure

import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Sex
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhysiqueTest {
    private val sources = listOf(false, true).associateWith { female ->
        AthleteSource.decode(File("../app/src/main/res/raw/athlete_${if (female) "female" else "male"}.kzm").readBytes())
    }

    private fun of(sex: Sex, age: Int = 30, cm: Int = 175, kg: Int = 75, fat: Float? = null, muscle: Float? = null) =
        Physique.of(Body(age, sex, cm.toFloat(), kg.toFloat(), fat, muscle))

    /** Belly width and depth: what a change of build should show first. */
    private fun waist(p: Physique): Float {
        val m = sources.getValue(p.female).shaped(p).vertices
        var width = 0f; var depth = 0f
        for (i in 0 until m.limit() step AthleteMesh.STRIDE) if (m.get(i + 10) <= 2 && m.getShort(i + 2) / AthleteMesh.UNIT in 1.00f..1.10f) {
            width = maxOf(width, abs(m.getShort(i + 4) / AthleteMesh.UNIT)); depth = maxOf(depth, m.getShort(i) / AthleteMesh.UNIT)
        }
        return width + depth
    }

    @Test fun withoutDetailsTheAthleteIsAsSculpted() {
        assertEquals(Physique(false), Physique.of(Body()))
        assertEquals(Physique(true), Physique.of(Body(sex = Sex.FEMALE)))
    }

    @Test fun weightShowsStepByStep() {
        for (sex in listOf(Sex.MALE, Sex.FEMALE)) {
            val waists = (45..185 step 10).map { waist(of(sex, cm = 170, kg = it)) }
            assertTrue(waists.zipWithNext().all { (a, b) -> b >= a - .002f }, "$sex $waists")
            assertTrue(waists.last() > waists.first() + .15f)
        }
    }

    @Test fun eachDetailChangesTheRightThing() {
        val base = of(Sex.MALE)
        assertTrue(of(Sex.MALE, fat = 30f).fat > of(Sex.MALE, fat = 10f).fat + .3f)
        assertTrue(of(Sex.MALE, fat = 30f).soft > of(Sex.MALE, fat = 10f).soft)
        assertTrue(of(Sex.MALE, muscle = 1f).muscle > base.muscle + .2f)
        assertTrue(of(Sex.MALE, muscle = 1f).fat < base.fat)
        val old = of(Sex.MALE, age = 80)
        assertTrue(old.stoop > .5f && old.fat > base.fat && old.muscle < base.muscle + .01f && old.soft > base.soft)
        assertTrue(of(Sex.MALE, cm = 150, kg = 55).head > of(Sex.MALE, cm = 195, kg = 90).head)
    }

    /** Everything the setup screen accepts gives a finite, sane body, and small changes never make it jump. */
    @Test fun everySettingWorks() {
        for (sex in Sex.entries) for (age in intArrayOf(10, 15, 16, 30, 60, 95)) for (cm in 120..220 step 20) for (kg in 30..200 step 10)
            for (fat in listOf(null, 4f, 25f, 60f)) for (muscle in listOf(null, -1f, 1f)) {
                val p = of(sex, age, cm, kg, fat, muscle)
                assertTrue(p.build in -1f..1f && p.muscle in -1f..1.3f && p.fat in -.7f..1.1f && p.full in Physique.THINNEST..Physique.FULLEST && p.soft in 0f..1f && p.stoop in 0f..1f, "$p")
                val q = of(sex, age, cm, kg + 1, fat, muscle)
                assertTrue(abs(p.fat - q.fat) < .25f && abs(p.muscle - q.muscle) < .25f && abs(p.build - q.build) < .3f && abs(p.full - q.full) < .25f, "$sex $age $cm $kg $fat $muscle: $p -> $q")
            }
    }

    /** Whatever the setup screen accepts is drawn as big as that person is. */
    @Test fun everyBodyIsTrueToSize() {
        var worst = 0f; var at = ""
        for (sex in Sex.entries) for (age in intArrayOf(10, 15, 30, 60, 95)) for (cm in 120..220 step 5) for (kg in Body.weights(cm) step 5)
            for (fat in listOf(null, 4f, 25f, 60f)) for (muscle in listOf(null, -1f, 1f)) {
                val off = abs(of(sex, age, cm, kg, fat, muscle).litres() / (kg / 1.03f * (178f / cm).let { it * it * it }) - 1f)
                if (off > worst) { worst = off; at = "$sex $age $cm cm $kg kg fat $fat muscle $muscle: ${of(sex, age, cm, kg, fat, muscle)}" }
            }
        assertTrue(worst < .04f, "${worst * 100} % off: $at")
    }

    @Test fun packedShapesFitTheirRange() {
        for ((female, source) in sources) for (p in listOf(of(if (female) Sex.FEMALE else Sex.MALE, 50, 165, 200), of(if (female) Sex.FEMALE else Sex.MALE, 11, 220, 30))) {
            val b = AthleteBody(source.shaped(p))
            for (t in listOf(0f, 1.3f)) {
                val m = Demos.standing; val pose = m.poseAt(t)
                b.update(pose, Rig.solve(pose), m.props)
                assertTrue(b.position.all { it.isFinite() && abs(it) < 2.5f } && b.normal.all { it.isFinite() })
            }
        }
    }
}
