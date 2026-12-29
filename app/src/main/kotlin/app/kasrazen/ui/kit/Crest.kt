package app.kasrazen.ui.kit

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.kasrazen.engine.rpg.Rank

// Centered on the shield's vertical axis. Use the same diagonal cut on each letter.
private fun glyph(rank: Rank?): List<List<Int>> = when (rank) {
    null -> listOf(listOf(-13, -19, -3, -19, -11, 19, -21, 19),
        listOf(11,-19,24,-19,4,1,15,19,3,19,-7,2))
    Rank.E -> listOf(listOf(-11,-19,18,-19,12,-11,-3,-11,-5,-4,10,-4,8,4,-7,4,-8,11,10,11,8,19,-19,19))
    Rank.D -> listOf(listOf(-11,-19,10,-19,17,-11,12,11,3,19,-19,19),
        listOf(-3,-11,-7,11,0,11,4,7,7,-8,5,-11))
    Rank.C -> listOf(listOf(-11,-12,-3,-19,18,-19,12,-10,-2,-10,-6,10,10,10,9,19,-12,19,-17,13))
    Rank.B -> listOf(listOf(-11,-19,13,-19,18,-13,16,-4,11,0,14,4,12,13,5,19,-19,19),
        listOf(-3,-11,-4,-4,6,-4,7,-11), listOf(-6,4,-7,11,3,11,4,4))
    Rank.A -> listOf(listOf(-22,19,-2,-19,13,-19,16,19,5,19,5,12,-7,12,-10,19),
        listOf(-3,4,5,4,4,-10))
    Rank.S -> listOf(listOf(-12,-12,-4,-19,19,-19,13,-11,-2,-11,-3,-5,11,-2,14,3,12,13,5,19,-19,19,-13,11,2,11,3,5,-11,2,-14,-3))
}

/** Facets, inlay and letter are cached at the actual display size. No image or render loop. */
@Composable
fun Crest(rank: Rank?, modifier: Modifier = Modifier) {
    val semantics = if (rank == null) Modifier else Modifier.semantics { contentDescription = "Strength rank ${rank.name}" }
    Spacer(modifier.then(semantics).drawWithCache {
        val unit = minOf(size.width / 176f, size.height / 132f)
        val mid = Offset(size.width * .5f, size.height * .5f)
        fun pos(x: Int, y: Int) = mid + Offset(unit*x, unit*y)
        fun Path.loop(coords: List<Int>) {
            coords.chunked(2).forEachIndexed { index, v ->
                val pt = pos(v[0], v[1])
                if (index == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
            }
            close()
        }
        val tier = rank?.ordinal ?: 5
        val shine = listOf(0xFFDAF8FF,0xFFBEF9FF,0xFFD3D6FF,0xFFE6CCFF,0xFFFFE8CB,0xFFFFF0AB)[tier]
        val tint = listOf(0xFF41BAFF,0xFF52CBE6,0xFF6676F4,0xFFA471FA,0xFFFF8C58,0xFFFFCD35)[tier]
        val gem = Color(tint)
        val pearl = Color(shine)
        val ink = Color(0xFF020B1B)
        val parts = mutableListOf<Pair<Path, Brush>>()
        fun facet(color: Color, vararg points: Int) {
            parts += Path().apply { loop(points.toList()) } to androidx.compose.ui.graphics.SolidColor(color)
        }
        val metal = Brush.linearGradient(
            listOf(pearl,gem,pearl,gem,gem.copy(alpha=.48f)),pos(-32,-46),pos(28,50))
        val wash = Brush.linearGradient(
            listOf(Color(0xFF13406D),Color(0xFF061D3C),ink),pos(-24,-40),pos(26,32))
        val core = Path().apply { loop(listOf(0,-46,41,-25,35,20,0,54,-35,20,-41,-25)) }
        val plate = Path().apply { loop(listOf(0,-39,35,-21,29,17,0,46,-29,17,-35,-21)) }
        val letter = Path().apply {
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            glyph(rank).forEach { loop(it) }
        }
        for (d in listOf(-1,1)) {
            if (tier >= 2) {
                facet(gem, d*42,-20,d*85,-43,d*64,-14,d*43,-4)
                facet(pearl, d*42,-20,d*85,-43,d*55,-20)
                facet(gem.copy(alpha=.46f),d*42,-3,d*61,-12,d*47,7,d*40,11)
            }
            if (tier >= 4) {
                facet(gem.copy(alpha=.78f),d*7,-48,d*43,-60,d*33,-36)
                facet(pearl,d*7,-48,d*43,-60,d*24,-49)
            }
            facet(gem.copy(alpha=.5f), d*3,56,d*39,22,d*55,18,d*41,34)
            facet(pearl,d*37,27,d*55,18,d*41,29)
            facet(gem,0,63,d*23,46,0,57)
        }
        if (tier >= 1) facet(pearl,0,-63,5,-55,0,-49,-5,-55)
        val shineEdge = Path().apply { loop(listOf(0,-34,30,-18,25,15,0,40,-25,15,-30,-18)) }
        onDrawBehind {
            parts.forEach { (path, brush) -> drawPath(path,brush) }
            drawPath(core,metal)
            drawPath(plate,wash)
            drawPath(shineEdge,gem.copy(alpha=.45f),style=Stroke(unit*.8f))
            drawPath(letter, if (rank == null) Color(0xFFFFD539) else pearl)
        }
    })
}
