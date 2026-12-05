package app.kasrazen.figure

import app.kasrazen.engine.model.Catalog
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders every exercise's demonstration at a few moments into PNG contact sheets
 * (build/figure-sheets), so poses can be checked by eye. Also checks every catalog
 * exercise gets a demo and nothing produces NaNs.
 */
class ContactSheet {
    private val catalog by lazy { Catalog.parse(File("../app/src/main/assets/catalog.json").readText()) }

    private fun color(t: Tone) = when (t) {
        Tone.BODY -> Color(0xFBF8F3); Tone.BODY_FAR -> Color(0xD9D0C3)
        Tone.WORK -> Color(0xF5C542); Tone.WORK_FAR -> Color(0xC99A22)
        Tone.ASSIST -> Color(0xF7DE97); Tone.ASSIST_FAR -> Color(0xD2B86F)
        Tone.HEAD -> Color(0xFBF8F3)
        Tone.PROP -> Color(0x6B655E); Tone.PROP_SIDE -> Color(0xB3AA9E)
        Tone.FLOOR -> Color(0xE3DBCF); Tone.FLOOR_LINE -> Color(0xCFC6B8); Tone.SHADOW -> Color(0xCFC6B8)
        Tone.WATER -> Color(0x9CCBF5); Tone.STRAP -> Color(0x6B655E)
    }

    fun render(d: Demo, t: Float, w: Int, h: Int, g: java.awt.Graphics2D, ox: Int, oy: Int) {
        val m = d.motion
        val cam = Camera(m.view, m.tilt)
        val fit = Fit.of(m, cam)
        val prims = Scene.draw(m.poseAt(t), m.props, cam, fit, w.toFloat(), h.toFloat(), d.work)
        val ink = Color(0x161514)
        g.translate(ox, oy)
        g.clipRect(0, 0, w, h)
        for (p in prims) when (p) {
            is Seg -> {
                g.color = ink; g.stroke = BasicStroke(p.r * 2 + 2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(Line2D.Float(p.ax, p.ay, p.bx, p.by))
                g.color = if (p.wet) color(p.tone).darker() else color(p.tone); g.stroke = BasicStroke(p.r * 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(Line2D.Float(p.ax, p.ay, p.bx, p.by))
            }
            is Ball -> {
                g.color = ink; g.fill(Ellipse2D.Float(p.x - p.r - 1.25f, p.y - p.r - 1.25f, p.r * 2 + 2.5f, p.r * 2 + 2.5f))
                g.color = color(p.tone); g.fill(Ellipse2D.Float(p.x - p.r, p.y - p.r, p.r * 2, p.r * 2))
            }
            is Poly -> {
                val path = Path2D.Float(); path.moveTo(p.xs[0], p.ys[0]); for (i in 1 until p.xs.size) path.lineTo(p.xs[i], p.ys[i]); path.closePath()
                g.color = color(p.tone).let { if (p.tone == Tone.WATER) Color(it.red, it.green, it.blue, 90) else it }; g.fill(path)
            }
            is Line -> { g.color = color(p.tone); g.stroke = BasicStroke(p.w.coerceAtLeast(1f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND); g.draw(Line2D.Float(p.ax, p.ay, p.bx, p.by)) }
        }
        g.setClip(null)
        g.translate(-ox, -oy)
    }

    @Test fun `every exercise has a demo and the sheets render`() {
        val out = File("build/figure-sheets").apply { deleteRecursively(); mkdirs() }
        val only = System.getProperty("figure.only")?.split(",")?.toSet()
        val list = catalog.data.exercises.filter { only == null || it.chainId in only || it.id in only }
        // One tile per distinct motion signature is enough to review; group by chain.
        val byChain = list.groupBy { it.chainId }
        for ((chain, exs) in byChain) {
            val cols = 4; val tw = 220; val th = 200
            val img = BufferedImage(cols * tw, exs.size * (th + 18), BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.color = Color(0xEEE8DF); g.fillRect(0, 0, img.width, img.height)
            g.font = Font("SansSerif", Font.PLAIN, 12)
            for ((row, e) in exs.withIndex()) {
                val d = Demos.of(e)
                val m = d.motion
                g.color = Color(0x161514); g.drawString(e.name + "  (" + m.steps.size + " steps)", 6, row * (th + 18) + 13)
                for (c in 0 until cols) {
                    val t = m.duration * c / cols
                    val s = Rig.solve(m.poseAt(t))
                    val all = listOf(s.head, s.chest, s.pelvis) + s.hand + s.toe + s.knee + s.elbow
                    assertTrue(all.none { it.x.isNaN() || it.y.isNaN() || it.z.isNaN() }, "${e.id} NaN at $t")
                    render(d, t, tw, th, g, c * tw, row * (th + 18) + 18)
                    g.color = Color(0x6B655E); g.drawString(m.keys[m.keyAt(t)].say.take(32), c * tw + 4, row * (th + 18) + 18 + th - 4)
                }
            }
            ImageIO.write(img, "png", File(out, "$chain.png"))
        }
        assertTrue(catalog.data.exercises.all { Demos.of(it).motion.steps.isNotEmpty() })
        // Overview pages: three exercises per chain (first, middle, last), start and the far end of the move.
        val picks = byChain.values.flatMap { l -> listOf(l.first(), l[l.size / 2], l.last()).distinct() }
        picks.chunked(18).forEachIndexed { page, chunk ->
            val tw = 200; val th = 180; val cols = 6
            val rows = (chunk.size * 2 + cols - 1) / cols
            val img = BufferedImage(cols * tw, rows * (th + 16), BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.color = Color(0xEEE8DF); g.fillRect(0, 0, img.width, img.height)
            g.font = Font("SansSerif", Font.PLAIN, 11)
            chunk.forEachIndexed { i, e ->
                val d = Demos.of(e); val m = d.motion
                val t2 = m.keys.take(1).sumOf { (it.hold + it.move).toDouble() }.toFloat()
                for ((j, t) in listOf(0f, t2).withIndex()) {
                    val k = i * 2 + j; val x = (k % cols) * tw; val y = (k / cols) * (th + 16)
                    g.color = Color(0x161514); g.drawString((if (j == 0) e.name else "").take(30), x + 4, y + 12)
                    render(d, t, tw, th, g, x, y + 16)
                }
            }
            ImageIO.write(img, "png", File(out, "overview-$page.png"))
        }
    }
}
