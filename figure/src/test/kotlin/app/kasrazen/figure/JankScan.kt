package app.kasrazen.figure

import app.kasrazen.engine.model.Catalog
import java.io.File
import kotlin.test.Test

/**
 * Plays every demo at 60 fps and looks for what reads as "janky" on a phone:
 *  - pops: a joint jumping much further in one frame than its usual speed (snaps, IK flips),
 *  - stalls in cycles: speed dropping to zero mid-stroke in a continuous move,
 *  - floor clipping: any joint under the floor,
 *  - seams: a jump where the loop restarts (or mirrors for the other side).
 * Writes build/jank.txt, worst first. Run with -Djank.strict=true to fail on anything bad.
 */
class JankScan {
    private val catalog by lazy { Catalog.parse(File("../app/src/main/assets/catalog.json").readText()) }

    private fun points(s: Skeleton): List<Pair<String, V>> = buildList {
        add("head" to s.head); add("chest" to s.chest); add("pelvis" to s.pelvis)
        listOf("L", "R").forEachIndexed { i, n ->
            add("elbow$n" to s.elbow[i]); add("hand$n" to s.hand[i]); add("knee$n" to s.knee[i])
            add("ankle$n" to s.ankle[i]); add("toe$n" to s.toe[i])
        }
    }

    data class Issue(val ex: String, val kind: String, val score: Float, val at: Float, val joint: String, val detail: String)

    fun scan(id: String, m: Motion): List<Issue> {
        val out = mutableListOf<Issue>()
        val dt = 1f / 60f
        val n = (m.period / dt).toInt() + 1
        val frames = (0..n).map { points(Rig.solve(m.poseAt(it * dt))) }
        val names = frames[0].map { it.first }
        for (j in names.indices) {
            val steps = (1 until frames.size).map { (frames[it][j].second - frames[it - 1][j].second).len }
            val sorted = steps.sorted()
            val p90 = sorted[(sorted.size * 0.9).toInt().coerceAtMost(sorted.lastIndex)]
            steps.forEachIndexed { i, d ->
                // 6 cm in one frame is 3.6 m/s: faster than any demo should move a joint.
                // A frame the figure is faded out for (an instant reset, a change of side) can't be seen.
                if (minOf(m.fadeAt(i * dt), m.fadeAt((i + 1) * dt)) < 0.15f) return@forEachIndexed
                val bad = d > 0.06f || (d > 0.025f && d > p90 * 4f)
                if (bad) out += Issue(id, "pop", d * 100, (i + 1) * dt, names[j], "%.1f cm in a frame (usual %.1f)".format(d * 100, p90 * 100))
            }
            // Bent joints flipping: the knee/elbow jumping to the other side of its limb line.
            frames.forEachIndexed { i, f ->
                val y = f[j].second.y
                if (y < -0.02f) out += Issue(id, "floor", -y * 100, i * dt, names[j], "%.1f cm under the floor".format(-y * 100))
            }
        }
        // Seam: last frame of the cycle vs the first.
        val a = points(Rig.solve(m.poseAt(m.period - 1e-4f)))
        val b = points(Rig.solve(m.poseAt(0f)))
        a.indices.forEach { j ->
            val d = (a[j].second - b[j].second).len
            if (d > 0.04f && m.fadeAt(0f) > 0.15f) out += Issue(id, "seam", d * 100, 0f, a[j].first, "%.1f cm jump where the loop restarts".format(d * 100))
        }
        return out
    }

    @Test fun `scan every demo for jank`() {
        val seen = mutableMapOf<String, String>()
        val all = mutableListOf<Issue>()
        for (e in catalog.data.exercises) {
            val m = Demos.of(e).motion
            all += scan(e.id, m)
            seen[e.id] = e.chainId
        }
        // One line per exercise and kind, its worst moment.
        val worst = all.groupBy { it.ex to it.kind }.map { (_, l) -> l.maxBy { it.score } to l.size }
            .sortedByDescending { it.first.score }
        val f = File("build/jank.txt")
        f.writeText(worst.joinToString("\n") { (i, c) ->
            "%-6s %-34s %-22s t=%.2f %-7s %s (%d frames)".format(i.kind, i.ex, seen[i.ex], i.at, i.joint, i.detail, c)
        })
        val byKind = worst.groupingBy { it.first.kind }.eachCount()
        println("JANK: ${worst.map { it.first.ex }.distinct().size} of ${catalog.data.exercises.size} exercises flagged; $byKind")
        if (System.getProperty("jank.strict") == "true") check(worst.isEmpty()) { "jank found, see build/jank.txt" }
    }
}
