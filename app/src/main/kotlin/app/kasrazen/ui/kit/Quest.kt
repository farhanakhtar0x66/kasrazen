package app.kasrazen.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.rpg.Status
import app.kasrazen.ui.theme.*

fun Modifier.rankField() = systemWindow(dark = true, prominent = true)

@Composable
fun PlayerCard(name: String, status: Status, estimate: Boolean, onExplain: () -> Unit) {
    val c = Kz.colors
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "How rank and XP work", onClick = onExplain)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Crest(status.rank, Modifier.size(78.dp, 74.dp))
        Column(Modifier.weight(1f).padding(start = 8.dp,end = 5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(name.ifBlank { "Player" }, Kz.type.title, Modifier.weight(1f), maxLines = 1)
                Txt("LV. ${status.level}", poster(20), color = c.arc)
            }
            Gap(5.dp)
            Bar(status.xpProgress, color = c.arc, height = 4.dp)
            Gap(5.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(if (estimate) "Initial rank ${status.rank}" else "Rank ${status.rank}", Kz.type.label, Modifier.weight(1f), color = c.inkSoft)
                Txt("${status.xpInto} / ${status.xpNeed} XP", Kz.type.label, color = c.arc)
            }
        }
    }
}

@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Txt(title.uppercase(), inscription(16,.065f), modifier, color = Kz.colors.arc)
}

@Composable
fun NoticeMark(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(BeamColor.copy(.65f),Color.Transparent),center,r))
        drawCircle(Ice.copy(.36f),r*.84f,style=Stroke(1.dp.toPx()))
        drawCircle(Color.White,r*.73f,style=Stroke(1.4.dp.toPx()))
        val x = center.x
        val y = center.y
        drawPath(Path().apply {
            moveTo(x - .07f*r, y - .45f*r)
            lineTo(x + .07f*r, y - .45f*r)
            lineTo(x + .035f*r, y + .14f*r)
            lineTo(x - .035f*r, y + .14f*r)
            close()
        }, Color.White)
        drawCircle(Color.White, .07f*r, Offset(x, y + .36f*r))
    }
}

private val BeamColor = Color(0xFF148BFF)
