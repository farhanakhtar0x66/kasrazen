package app.kasrazen.figure

import app.kasrazen.engine.model.Catalog
import java.io.File
import kotlin.test.Test

class JankDebug {
    @Test fun dump() {
        val cat = Catalog.parse(File("../app/src/main/assets/catalog.json").readText())
        val out = StringBuilder()
        for ((id, t0) in listOf("partial_pistol_squat" to 4.53f, "downward_dog_pushup" to 1.70f, "chair_dip" to 3.28f, "donkey_kick" to 6.30f)) {
            val m = Demos.of(cat.ex(id)).motion
            out.append("== $id keys=${m.keys.map { "${it.hold}/${it.move} toe=${it.pose.toeL?.f()}" }}\n")
            for (i in 0..6) {
                val t = t0 + i / 60f
                val p = m.poseAt(t); val s = Rig.solve(p)
                out.append("t=%.3f k=%d toe=%s ank=%s knee=%s ptoe=%s\n".format(t, m.keyAt(t), s.toe[0].f(), s.ankle[0].f(), s.knee[0].f(), p.toeL?.f()))
            }
        }
        File("build/jankdebug.txt").writeText(out.toString())
    }
    private fun V.f() = "(%.2f,%.2f,%.2f)".format(x, y, z)
}
