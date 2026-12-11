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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import app.kasrazen.ui.kit.Bar
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import app.kasrazen.ui.kit.TopBand
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.Kasrazen.Node
import app.kasrazen.engine.model.ProgressPoint
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.rpg.Stat
import app.kasrazen.engine.rpg.Status
import app.kasrazen.feature.session.targetsText
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Chip
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.sentence
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Where you stand: the stat hexagon, what the plan is working on, and every ladder you're climbing. */
@Composable
fun PathPage(model: AppModel, onOpen: (String) -> Unit) {
    val program = model.program
    val day = model.today()
    val engine = model.engine
    val status = remember(program, day) { model.status() }
    val report = remember(program, day) { engine.balance(program, day) }

    var explain by remember { mutableStateOf(false) }
    Page(topInset = false, band = {
        TopBand("Path", below = status.title ?: "Level ${status.level}") {
            Box(Modifier.clip(RoundedCornerShape(Kz.signRadius)).clickable(role = Role.Button, onClickLabel = "What rank means") { explain = true }) {
                RankTile(status, 52.dp)
            }
        }
    }) {
        // Rank progress as the screen's one yellow card: where you are, and how far to the next letter.
        val next = status.rank.next
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Kz.radius)).background(Kz.colors.band)
            .clickable(role = Role.Button, onClickLabel = "What rank means") { explain = true }.padding(Kz.s4)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Txt(if (next != null) "${(status.rankProgress * 100).toInt()}%" else "Top rank", Kz.type.display, color = Kz.colors.onBand)
                if (next != null) Txt("of the way to rank ${next.name}", Kz.type.title, Modifier.padding(start = Kz.s2, bottom = Kz.s1), color = Kz.colors.onBand.copy(alpha = 0.7f))
            }
            if (next != null) {
                Gap(Kz.s2)
                Box(Modifier.fillMaxWidth().height(8.dp).background(Kz.colors.onBand.copy(alpha = 0.15f), RoundedCornerShape(50))) {
                    Box(Modifier.fillMaxWidth(status.rankProgress.coerceIn(0f, 1f)).height(8.dp).background(Kz.colors.onBand, RoundedCornerShape(50)))
                }
            }
        }
        RankSheet(explain, status) { explain = false }
        Gap(Kz.s4)
        StatHex(status, Modifier.fillMaxWidth().aspectRatio(1.15f))
        if (report.focus.isNotEmpty()) {
            Gap(Kz.s5)
            Label("Working on")
            Gap(Kz.s2)
            report.focus.forEach { f ->
                Row(Modifier.padding(vertical = Kz.s1)) {
                    Txt("—", Kz.type.body, Modifier.padding(end = Kz.s2), color = Kz.colors.inkSoft)
                    Txt(f.reason, Kz.type.body)
                }
            }
        }
        Gap(Kz.s5)
        Row(verticalAlignment = Alignment.Bottom) {
            Txt("Your ladders", Kz.type.title, Modifier.weight(1f))
            Txt("${program.slots.size}", Kz.type.mono, color = Kz.colors.inkSoft)
        }
        Gap(Kz.s2)
        Slot.entries.mapNotNull { program.slots[it] }.forEach { s ->
            val ex = model.catalog.ex(s.activeId)
            val path = remember(program, s.slot) { engine.path(program, s.slot) }
            val eta = remember(program, s.slot, day) { engine.eta(program, s.slot, day) }
            Column(Modifier.padding(bottom = Kz.s3).fillMaxWidth().clip(RoundedCornerShape(Kz.radius)).background(Kz.colors.key)
                .clickable(onClickLabel = "About ${ex.name}") { onOpen(ex.id) }.padding(Kz.s4)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FamilyMark(ex.family)
                    Label(Words.slot(s.slot), modifier = Modifier.weight(1f))
                    if (s.advanceReady) Chip("Ready to move up", accent = Kz.colors.accent(ex.family))
                    else if (eta != null) Label("${model.catalog.ex(eta.exerciseId).name} in ~${days(eta.days)}")
                }
                Gap(Kz.s2)
                Row(verticalAlignment = Alignment.Bottom) {
                    Txt(ex.name, Kz.type.title.copy(fontSize = Kz.type.title.fontSize * 1.05f), Modifier.weight(1f), maxLines = 2)
                    Txt(targetsText(ex, s.targets), Kz.type.mono, Modifier.padding(start = Kz.s3))
                }
                Gap(Kz.s3)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ladder(path.map { it.second }, Kz.colors.accent(ex.family), Modifier.weight(1f))
                    if (s.history.size >= 2) Spark(s.history, Modifier.padding(start = Kz.s3).size(64.dp, 22.dp))
                }
            }
        }
    }
}

fun days(d: Int) = when {
    d < 14 -> "$d d"
    d < 60 -> "${(d + 3) / 7} wk"
    else -> "${(d + 15) / 30} mo"
}

/**
 * The six stats on a hexagon, like a character sheet. The outer ring is a round number a bit above
 * your best stat, so the shape is readable from day one; it grows as you do.
 */
@Composable
fun StatHex(s: Status, modifier: Modifier = Modifier) {
    val ink = Kz.colors.ink
    val soft = Kz.colors.inkSoft
    val faint = Kz.colors.line
    val fill = Kz.colors.band
    val style = Kz.type.label
    val measurer = rememberTextMeasurer()
    val top = s.stats.values.maxOrNull() ?: 0
    val ring = (ceil((top * 1.2f).coerceAtLeast(200f) / 100f) * 100).toInt()
    val order = Stat.entries
    val desc = order.joinToString { "${it.label} ${s.stats[it] ?: "off"}" }
    Canvas(modifier.semantics { contentDescription = "Stats: $desc" }) {
        val c = Offset(size.width / 2, size.height / 2 + 4.dp.toPx())
        val r = minOf(size.width / 2 - 56.dp.toPx(), size.height / 2 - 28.dp.toPx())
        fun at(i: Int, f: Float): Offset {
            val a = -PI / 2 + i * PI / 3
            return Offset(c.x + (cos(a) * r * f).toFloat(), c.y + (sin(a) * r * f).toFloat())
        }
        fun hex(f: Float) = Path().apply { for (i in 0..5) { val p = at(i, f); if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }
        for (k in 1..3) drawPath(hex(k / 3f), faint, style = Stroke(1.dp.toPx()))
        for (i in 0..5) drawLine(faint, c, at(i, 1f), 1.dp.toPx())
        val shape = Path().apply {
            order.forEachIndexed { i, st ->
                val p = at(i, ((s.stats[st] ?: 0) / ring.toFloat()).coerceIn(0.03f, 1f))
                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
        drawPath(shape, fill.copy(alpha = 0.55f))
        drawPath(shape, ink, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        order.forEachIndexed { i, st ->
            val on = st in s.stats
            val v = s.stats[st]
            val p = at(i, 1f)
            val name = measurer.measure(sentence(st.label), style.copy(color = soft))
            val num = measurer.measure(v?.toString() ?: "Off", style.copy(color = if (on) ink else soft, fontSize = style.fontSize * (if (on) 1.25f else 1f)))
            val dx = p.x - c.x
            val ax = when { dx > 4 -> 0f; dx < -4 -> 1f; else -> 0.5f }
            val gap = 10.dp.toPx()
            val ox = p.x + when { dx > 4 -> gap; dx < -4 -> -gap; else -> 0f }
            val blockH = name.size.height + num.size.height
            val oy = when { p.y < c.y - r * 0.9f -> p.y - gap - blockH; p.y > c.y + r * 0.9f -> p.y + gap; else -> p.y - blockH / 2f }
            drawText(name, topLeft = Offset(ox - name.size.width * ax, oy))
            drawText(num, topLeft = Offset(ox - num.size.width * ax, oy + name.size.height))
        }
    }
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
    val dot = Kz.colors.band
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
        drawCircle(ink, 3.5.dp.toPx(), p(points.last()), style = Stroke(1.dp.toPx()))
    }
}
