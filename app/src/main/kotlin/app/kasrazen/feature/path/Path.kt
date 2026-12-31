package app.kasrazen.feature.path

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.Kasrazen.Node
import app.kasrazen.engine.model.ProgressPoint
import app.kasrazen.engine.rpg.DisciplineWindow
import app.kasrazen.engine.rpg.Rpg
import app.kasrazen.engine.rpg.Stat
import app.kasrazen.engine.rpg.Status
import app.kasrazen.feature.session.targetsText
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.RankBar
import app.kasrazen.ui.kit.Rule
import app.kasrazen.engine.rpg.Rank
import app.kasrazen.feature.figure.FigureStill
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** An area's score as a rank and how far it is to the next one. Scores are the strength index times 50. */
internal fun areaRank(score: Int): Pair<Rank, Float> {
    val index = score / 50f
    val rank = Rank.of(index)
    return rank to (rank.next?.let { ((index - rank.minIndex) / (it.minIndex - rank.minIndex)).coerceIn(0f, 1f) } ?: 1f)
}

/** One area of strength: its rank, and the moves behind it. */
@Composable
fun AreaSheet(stat: Stat?, model: AppModel, status: Status, discipline: DisciplineWindow, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    Sheet(stat != null, onDismiss) {
        val st = stat ?: return@Sheet
        val score = status.stats[st] ?: 0
        Row(verticalAlignment = Alignment.Bottom) {
            Txt(st.label, Kz.type.headline, Modifier.weight(1f))
            Txt(if (st == Stat.DIS) "${discipline.done} of ${discipline.planned} days" else "Rank ${areaRank(score).first.name}", Kz.type.body, color = Kz.colors.inkSoft)
        }
        Gap(Kz.s3)
        if (st == Stat.DIS) Bar(discipline.done.toFloat() / discipline.planned.coerceAtLeast(1))
        else areaRank(score).let { (rank, way) -> RankBar(rank, way, ground = Kz.colors.paper) }
        Gap(Kz.s4)
        if (st == Stat.DIS) {
            Txt("You trained on ${discipline.done} of ${discipline.planned} planned days in the last ${discipline.days}.", Kz.type.body)
            Gap(Kz.s1)
            Txt("Missing a day never lowers your rank or XP.", Kz.type.body, color = Kz.colors.inkSoft)
            return@Sheet
        }
        val slots = remember(model.program, st) { Rpg.slotsForStat(model.program, st) }
        slots.forEachIndexed { i, s ->
            if (i > 0) Rule()
            val ex = model.catalog.ex(s.activeId)
            val next = remember(model.program, s.slot) { model.engine.path(model.program, s.slot) }.firstOrNull { it.second == Node.NEXT }?.first
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "About ${ex.name}") { onOpen(ex.id) }.padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                FigureStill(ex, Modifier.size(56.dp))
                Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
                    Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                    Txt(when {
                        s.advanceReady && next != null -> "Ready for ${next.name}"
                        s.chainComplete || next == null -> "Top of this ladder"
                        s.hi > 0 && s.targets.isNotEmpty() -> "${next.name} at ${targetsText(ex, List(s.targets.size) { s.hi })}"
                        else -> "Then ${next.name}"
                    }, Kz.type.label, color = Kz.colors.inkSoft, maxLines = 2)
                }
                Txt(targetsText(ex, s.targets), Kz.type.mono)
            }
        }
    }
}

fun days(d: Int) = when {
    d < 14 -> "$d days"
    d < 60 -> "${(d + 3) / 7} weeks"
    else -> "${(d + 15) / 30} months"
}

/** One mark per step: filled = done, the coloured one pulses = now, outlined = next, faint = later. */
@Composable
fun Ladder(nodes: List<Node>, accent: Color, modifier: Modifier = Modifier, unit: Dp = 10.dp) {
    val pulse = if (Kz.reduceMotion) 1f else {
        val t = rememberInfiniteTransition(label = "now")
        t.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse").value
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        nodes.forEach { n ->
            when (n) {
                Node.DONE -> Box(Modifier.size(unit).background(Kz.colors.ink, RoundedCornerShape(3.dp)))
                Node.CURRENT -> Box(
                    Modifier.size(unit * 1.6f).graphicsLayer { scaleX = pulse; scaleY = pulse }
                        .background(accent, RoundedCornerShape(4.dp)).border(1.5.dp, Kz.colors.ink, RoundedCornerShape(4.dp)),
                )
                Node.NEXT -> Box(Modifier.size(unit).border(1.5.dp, Kz.colors.ink, RoundedCornerShape(3.dp)))
                Node.LOCKED -> Box(Modifier.size(unit * 0.5f).background(Kz.colors.faint, CircleShape))
            }
        }
    }
}

/** Progress index over time, as a tiny line. */
@Composable
fun Spark(points: List<ProgressPoint>, modifier: Modifier = Modifier) {
    val ink = Kz.colors.ink
    val dot = Kz.colors.primary
    Canvas(modifier) {
        val d0 = points.first().day; val d1 = points.last().day
        val lo = points.minOf { it.index }; val hi = points.maxOf { it.index }
        val span = (hi - lo).coerceAtLeast(0.5f)
        fun p(pt: ProgressPoint) = Offset(
            if (d1 == d0) size.width else (pt.day - d0) / (d1 - d0).toFloat() * size.width,
            size.height - (pt.index - lo) / span * size.height,
        )
        val path = Path().apply { points.forEachIndexed { i, pt -> val o = p(pt); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        drawPath(path, ink, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(dot, 3.5.dp.toPx(), p(points.last()))
            }
}
