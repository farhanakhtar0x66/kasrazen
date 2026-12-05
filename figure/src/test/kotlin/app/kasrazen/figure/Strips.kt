package app.kasrazen.figure

import app.kasrazen.engine.model.Catalog
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/** 8 frames across one loop for a list of exercises, to check motion by eye. -Dstrips=id,id,... */
class Strips {
    @Test fun strips() {
        val ids = (System.getProperty("strips") ?: System.getenv("STRIPS") ?: return).split(",")
        val cat = Catalog.parse(File("../app/src/main/assets/catalog.json").readText())
        val sheet = ContactSheet()
        val cols = 8; val tw = 150; val th = 135
        val img = BufferedImage(cols * tw, ids.size * (th + 14), BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0xEEE8DF); g.fillRect(0, 0, img.width, img.height)
        g.font = Font("SansSerif", Font.PLAIN, 11)
        ids.forEachIndexed { r, id ->
            val d = Demos.of(cat.ex(id)); val m = d.motion
            g.color = Color(0x161514); g.drawString("$id  %.1fs".format(m.period), 4, r * (th + 14) + 11)
            for (c in 0 until cols) sheet.render(d, m.period * c / cols, tw, th, g, c * tw, r * (th + 14) + 14)
        }
        ImageIO.write(img, "png", File("build/strips.png"))
    }
}
