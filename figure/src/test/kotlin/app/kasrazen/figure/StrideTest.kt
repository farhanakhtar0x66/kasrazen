package app.kasrazen.figure

import kotlin.test.Test
import kotlin.test.assertTrue

class StrideTest {
    @Test fun `strides are smooth and stay on the ground`() {
        for (g in Sport.Gait.entries) if (g != Sport.Gait.CARIOCA) {
            val st = Stride.of(g); val n = 400; val dt = st.period / n
            val f = (0..n + 2).map { Rig.solve(st.pose((it % n) / n.toFloat())) }
            fun points(s: Skeleton) = listOf(s.pelvis, s.head) + s.knee + s.ankle + s.elbow + s.wrist
            // Speed may change quickly, as when a foot lands, but no joint may jump.
            val names = listOf("pelvis", "head", "left knee", "right knee", "left ankle", "right ankle", "left elbow", "right elbow", "left wrist", "right wrist")
            val (jump, where) = names.indices.flatMap { j -> (0..n).map { i ->
                val a = points(f[i])[j]; val b = points(f[i + 1])[j]; val c = points(f[i + 2])[j]
                ((c - b) - (b - a)).len / dt to "${names[j]} at ${i * 100 / n}%"
            } }.maxBy { it.first }
            val lowest = f.minOf { s -> minOf(s.ankle.minOf { it.y } - .07f, s.toe.minOf { it.y }) }
            println("$g: biggest change of speed $jump m/s ($where), lowest point $lowest m")
            assertTrue(jump < 4f, "$g jerks: $jump m/s, $where")
            assertTrue(lowest > -.02f, "$g goes through the floor: $lowest")
        }
    }

    @Test fun `running never fades out`() {
        for (g in Sport.Gait.entries) if (g != Sport.Gait.CARIOCA) {
            val m = Motion(Stride.of(g).keys("Run"), listOf(Prop.Floor), listOf("Run"))
            for (i in 0..200) assertTrue(m.fadeAt(m.duration * i / 200f) > .99f, "$g fades")
        }
    }
}
