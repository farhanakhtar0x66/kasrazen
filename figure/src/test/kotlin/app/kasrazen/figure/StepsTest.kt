package app.kasrazen.figure

import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Catalog
import java.io.File
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the phone replays has to be the movement that was drawn. */
class StepsTest {
    private val catalog = Catalog.parse(File("../app/src/main/assets/catalog.json").readText())

    private val body = AthleteBody(AthleteSource.decode(File("../app/src/main/res/raw/athlete_male.kzm").readBytes()).shaped(Physique.of(Body())))

    @Test fun `every loop fits on the chip and starts at the start`() {
        for (e in catalog.exercises.values) Steps.of(Demos.of(e).motion, body).run {
            assertTrue(size in 1..300, "${e.id} has $size")
            assertEquals(0f, times[0])
            for (i in 1 until size) assertTrue(times[i] > times[i - 1], e.id)
        }
    }

    @Test fun `the skin between two steps is where the real movement has it`() {
        fun skin(m: Motion, t: Float): FloatArray { val p = m.poseAt(t); body.update(p, Rig.solve(p), m.props); return body.position.copyOf() }
        val seen = HashSet<List<Key>>(); val off = ArrayList<Pair<Float, String>>(); var steps = 0; var seconds = 0f; var most = 0
        for (e in catalog.exercises.values) {
            val m = Demos.of(e).motion
            if (!seen.add(m.keys)) continue
            val s = Steps.of(m, body); steps += s.size; seconds += m.period; most = maxOf(most, s.size)
            var worst = 0f
            for (k in 0 until s.size step 5) {
                val from = s.times[k]; val to = if (k + 1 < s.size) s.times[k + 1] else m.period
                val mid = (from + to) / 2
                if (m.fadeAt(mid) < .9f) continue
                val a = skin(m, from); val b = skin(m, to); val real = skin(m, mid)
                for (i in real.indices step 3) {
                    val x = (a[i] + b[i]) / 2 - real[i]; val y = (a[i + 1] + b[i + 1]) / 2 - real[i + 1]; val z = (a[i + 2] + b[i + 2]) / 2 - real[i + 2]
                    worst = maxOf(worst, x * x + y * y + z * z)
                }
            }
            off += sqrt(worst) to e.id
        }
        off.sortBy { it.first }
        println("STEPS ${"%.1f".format(steps / seconds)} a second, most $most, worst point mm: median ${off[off.size / 2].first * 1000}, 90% ${off[off.size * 9 / 10].first * 1000}, last ${off.takeLast(12).map { it.second to (it.first * 1000).toInt() }}")
        assertTrue(off[off.size * 9 / 10].first < .02f)
    }
}
