package app.kasrazen.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.schedule.DayRing
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look
import app.kasrazen.ui.theme.Txt
import kotlin.math.roundToInt

/** Fills from empty when it first shows, then follows [to]. */
@Composable
private fun filling(to: Float): State<Float> {
    val still = Kz.reduceMotion
    val amount = remember { Animatable(if (still) to else 0f) }
    LaunchedEffect(to, still) { if (still) amount.snapTo(to) else amount.animateTo(to, tween(900, easing = CubicBezierEasing(.16f, 1f, .3f, 1f))) }
    return amount.asState()
}

/**
 * The day's ring: runs clockwise from the top centre of a pill, with a wedge at [mark] (today's goal). Past the mark
 * it changes colour. [onCard] is for a navy card, else the page.
 */
private fun Modifier.dayRing(progress: State<Float>, mark: Float?, look: Look, onCard: Boolean = true) = drawWithCache {
    val ground = if (onCard) look.card else look.paper
    val sharp = if (onCard) Color.White else look.ink
    val u = 1.dp.toPx()
    val pad = 5 * u
    val r = (size.height - 2 * pad) / 2
    val mid = size.width / 2
    val left = pad; val right = size.width - pad; val top = pad; val low = size.height - pad
    val track = Path().apply {
        moveTo(mid, top); lineTo(right - r, top)
        arcTo(Rect(Offset(right - 2 * r, top), Size(2 * r, 2 * r)), -90f, 180f, false)
        lineTo(left + r, low)
        arcTo(Rect(Offset(left, top), Size(2 * r, 2 * r)), 90f, 180f, false)
        lineTo(mid, top)
    }
    val measure = PathMeasure().apply { setPath(track, false) }
    val whole = measure.length
    val stroke = Stroke(9 * u, cap = StrokeCap.Butt)
    val wedge = mark?.let {
        val at = measure.getPosition(whole * it); val along = measure.getTangent(whole * it)
        val out = Offset(along.y, -along.x)
        fun p(o: Float, a: Float) = at + out * (o * u) + along * (a * u)
        Path().apply { listOf(p(8f, -5f), p(8f, 5f), p(-7f, 3f), p(-7f, -3f)).forEachIndexed { i, q -> if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }
    }
    val part = Path()
    onDrawBehind {
        fun fill(from: Float, to: Float, color: Color) {
            if (to <= from) return
            part.rewind(); measure.getSegment(whole * from, whole * to, part, true); drawPath(part, color, style = stroke)
        }
        drawPath(track, if (onCard) Color.White.copy(alpha = .19f) else look.line, style = stroke)
        val p = progress.value.coerceIn(0f, 1f)
        fill(0f, minOf(p, mark ?: 1f), look.ringGoal)
        if (mark != null) fill(mark, p, look.ringPush)
        drawLine(ground, Offset(mid, 0f), Offset(mid, 2 * pad), 2 * u)
        if (wedge != null) { drawPath(wedge, ground, style = Stroke(3 * u)); drawPath(wedge, sharp) }
    }
}

/**
 * The Start button inside the day's ring. It shows only [text] (the minutes left); [spoken] is the whole sentence for
 * screen readers. [quiet] greys it when there is nothing to start.
 */
@Composable
fun RingButton(progress: Float, mark: Float?, icon: Ico, text: String, spoken: String, onClick: () -> Unit, modifier: Modifier = Modifier, quiet: Boolean = false, onCard: Boolean = true) {
    val look = Look.current
    val f = feel
    val shape = RoundedCornerShape(50)
    val go = { f?.press(); onClick() }
    Box(modifier.fillMaxWidth().heightIn(min = 84.dp).dayRing(filling(progress), mark, look, onCard).padding(14.dp), propagateMinConstraints = true) {
        Row(
            Modifier.clip(shape).background(if (quiet) Color.White.copy(alpha = .12f) else look.red)
                .clickable(remember { MutableInteractionSource() }, ripple(color = Color.White), role = Role.Button) { go() }
                .clearAndSetSemantics { contentDescription = spoken; role = Role.Button; onClick { go(); true } }
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, tint = Color.White)
            Txt(text, Anek.action, color = Color.White, maxLines = 1)
        }
    }
}

/** The day's ring at the end of a workout, with what it adds up to inside. */
@Composable
fun RingResult(ring: DayRing, below: String, modifier: Modifier = Modifier) {
    val percent = (ring.progress * 100).roundToInt()
    Column(
        modifier.fillMaxWidth().heightIn(min = 156.dp).dayRing(filling(ring.progress), ring.mark, Look.current, onCard = false).padding(20.dp)
            .clearAndSetSemantics { contentDescription = "$percent percent of today. $below" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Txt("$percent%", Anek.number(56), color = Look.current.ink)
        Txt(below, Anek.strongBody, color = Look.current.soft)
    }
}

/** A plain circle with an icon in it: one of the three readings on Home. */
@Composable
fun SmallRing(progress: Float, color: Color, icon: Ico, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val look = Look.current
    val p = filling(progress.coerceIn(0f, 1f))
    Box(modifier.size(size).drawBehind {
        val w = 4.dp.toPx()
        val box = Size(this.size.width - w, this.size.height - w); val at = Offset(w / 2, w / 2)
        drawArc(look.line, 0f, 360f, false, at, box, style = Stroke(w))
        if (p.value > 0f) drawArc(color, -90f, 360f * p.value, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
    }, contentAlignment = Alignment.Center) { Icon(icon, tint = look.ink, size = size * .46f) }
}
