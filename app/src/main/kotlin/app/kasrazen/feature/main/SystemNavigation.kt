package app.kasrazen.feature.main

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

private val destinations = listOf("Quests", "Fuel", "Status", "Player")

@Composable
internal fun NavBar(current: Int, onTab: (Int) -> Unit) {
    val c = Kz.colors
    val feedback = feel
    Column(Modifier.fillMaxWidth().background(c.paper).navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.keyEdge))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            destinations.forEachIndexed { index, label ->
                val selected = current == index
                val color by animateColorAsState(
                    if (selected) c.arc else c.inkSoft,
                    tween(if (Kz.reduceMotion) 0 else 160), label = "tab",
                )
                Column(
                    Modifier.weight(1f).selectable(selected, role = Role.Tab) {
                        if (!selected) { feedback?.tick(.3f); onTab(index) }
                    }.background(Brush.verticalGradient(listOf(
                        if (selected) c.arc.copy(alpha = .15f) else Color.Transparent, Color.Transparent
                    ))).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.fillMaxWidth(.65f).height(2.dp).background(if (selected) color else Color.Transparent))
                    Spacer(Modifier.height(9.dp))
                    Sigil(index, color)
                    Spacer(Modifier.height(4.dp))
                    Txt(label, Kz.type.label, color = color, maxLines = 1)
                }
            }
        }
    }
}

/** A blade, a flask, a stat crystal and a player silhouette on the same 24-unit grid. */
@Composable
private fun Sigil(index: Int, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val unit = size.width / 24f
        val stroke = Stroke(width = 1.6f, join = StrokeJoin.Round, cap = StrokeCap.Round)
        withTransform({ scale(unit, unit, Offset.Zero) }) {
            fun trace(vararg coords: Int) {
                val path = Path().apply {
                    moveTo(coords[0].toFloat(),coords[1].toFloat())
                    for (i in 2 until coords.size step 2) lineTo(coords[i].toFloat(),coords[i+1].toFloat())
                }
                drawPath(path,color,style=stroke)
            }
            when (index) {
                0 -> {
                    trace(8,13,18,3,22,2,21,7,11,17)
                    trace(5,11,13,19)
                    trace(9,15,3,21)
                    trace(2,20,4,22)
                }
                1 -> {
                    trace(8,3,16,3)
                    trace(10,3,10,8,4,16,4,19,6,21,18,21,20,19,20,16,14,8,14,3)
                    trace(7,13,12,14,17,13)
                }
                2 -> {
                    trace(12,1,21,7,21,17,12,23,3,17,3,7,12,1)
                    trace(12,6,17,10,15,16,8,17,6,11,12,6)
                }
                else -> {
                    drawCircle(color,4.2f,Offset(12f,7f),style=stroke)
                    trace(3,21,4,17,8,14,16,14,20,17,21,21,3,21)
                }
            }
        }
    }
}
