package app.kasrazen.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.model.Effort
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/**
 * Three drawn faces: Easy (2+ left), Solid (0–1 left), Max (failure). No emoji. The picked one
 * pops and comes alive: Easy bobs with happy eyes, Solid blinks and purses its lips, Max shakes
 * and sweats.
 */
@Composable
fun EffortFaces(selected: Effort?, onSelect: (Effort) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        listOf(Effort.EASY to "Easy", Effort.SOLID to "Solid", Effort.MAX to "Max").forEach { (e, name) ->
            val on = e == selected
            val pop = remember { Animatable(1f) }
            LaunchedEffect(on) {
                if (on) { pop.snapTo(0.82f); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 600f)) }
            }
            KeyCap(
                onClick = { onSelect(e) },
                modifier = Modifier.weight(1f).semantics { this.selected = on },
                height = 96.dp,
                face = if (on) Kz.colors.push else Kz.colors.key,
                edge = if (on) darken(Kz.colors.push) else Kz.colors.keyEdge,
                label = name,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Face(e, Modifier.size(40.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }, if (on) Kz.colors.onAccent else Kz.colors.ink, live = on)
                    Spacer(Modifier.height(Kz.s2))
                    Txt(name.uppercase(), Kz.type.label, color = if (on) Kz.colors.onAccent else Kz.colors.ink)
                }
            }
        }
    }
}

/** Animation state for one face; all zero when still. */
private class Mood(val bob: Float = 0f, val blink: Float = 0f, val shake: Float = 0f, val sweat: Float = -1f, val purse: Float = 0f, val happy: Boolean = false)

@Composable
fun Face(effort: Effort, modifier: Modifier, ink: Color, live: Boolean = false) {
    if (!live || Kz.reduceMotion) {
        Canvas(modifier) { drawFace(effort, ink, Mood()) }
        return
    }
    val t = rememberInfiniteTransition(label = "face")
    // 0..1 over each loop; the drawing turns that into a bob, a blink, a shiver or a drop.
    val loop by t.animateFloat(0f, 1f, infiniteRepeatable(tween(
        when (effort) { Effort.EASY -> 1100; Effort.SOLID -> 2600; Effort.MAX -> 1500 }, easing = LinearEasing), RepeatMode.Restart), label = "loop")
    val mood = when (effort) {
        Effort.EASY -> Mood(bob = sin(loop * 2 * PI).toFloat(), happy = true)
        Effort.SOLID -> Mood(
            blink = if (loop in 0.86f..0.94f) 1f - abs((loop - 0.90f) / 0.04f) else 0f,
            purse = sin(loop * 4 * PI).toFloat() * 0.5f,
        )
        Effort.MAX -> Mood(
            shake = if (loop < 0.45f) sin(loop * 2 * PI * 9).toFloat() else 0f,
            sweat = loop,
        )
    }
    Canvas(modifier) { drawFace(effort, ink, mood) }
}

private fun DrawScope.drawFace(effort: Effort, ink: Color, m: Mood) {
    val w = size.minDimension
    val stroke = w * 0.07f
    val dx = m.shake * w * 0.035f
    val dy = -m.bob * w * 0.035f
    val c = Offset(w / 2 + dx, w / 2 + dy)
    drawCircle(ink, w / 2 - stroke / 2, c, style = Stroke(stroke))
    val eyeY = w * 0.40f + dy
    val mouthY = w * 0.64f + dy
    fun x(f: Float) = w * f + dx
    fun dotEyes() {
        val squash = 1f - m.blink
        if (squash < 0.2f) {
            drawLine(ink, Offset(x(0.31f), eyeY), Offset(x(0.41f), eyeY), stroke * 0.8f, StrokeCap.Round)
            drawLine(ink, Offset(x(0.59f), eyeY), Offset(x(0.69f), eyeY), stroke * 0.8f, StrokeCap.Round)
        } else {
            drawOval(ink, Offset(x(0.36f) - stroke * 0.8f, eyeY - stroke * 0.8f * squash), androidx.compose.ui.geometry.Size(stroke * 1.6f, stroke * 1.6f * squash))
            drawOval(ink, Offset(x(0.64f) - stroke * 0.8f, eyeY - stroke * 0.8f * squash), androidx.compose.ui.geometry.Size(stroke * 1.6f, stroke * 1.6f * squash))
        }
    }
    when (effort) {
        Effort.EASY -> {
            if (m.happy) {
                // happy closed eyes: little arches
                for (ex in listOf(0.36f, 0.64f)) {
                    val p = Path().apply { moveTo(x(ex - 0.07f), eyeY + w * 0.02f); quadraticTo(x(ex), eyeY - w * 0.07f, x(ex + 0.07f), eyeY + w * 0.02f) }
                    drawPath(p, ink, style = Stroke(stroke * 0.8f, cap = StrokeCap.Round))
                }
            } else dotEyes()
            val grin = if (m.happy) 0.04f else 0f
            val p = Path().apply { moveTo(x(0.32f - grin), mouthY - w * 0.04f); quadraticTo(x(0.5f), mouthY + w * (0.14f + grin), x(0.68f + grin), mouthY - w * 0.04f) }
            drawPath(p, ink, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Effort.SOLID -> {
            dotEyes()
            val half = 0.16f - 0.05f * abs(m.purse)
            drawLine(ink, Offset(x(0.5f - half + m.purse * 0.03f), mouthY), Offset(x(0.5f + half + m.purse * 0.03f), mouthY), stroke, StrokeCap.Round)
        }
        Effort.MAX -> {
            // squeezed eyes and gritted teeth
            drawLine(ink, Offset(x(0.29f), eyeY - w * 0.05f), Offset(x(0.42f), eyeY), stroke, StrokeCap.Round)
            drawLine(ink, Offset(x(0.71f), eyeY - w * 0.05f), Offset(x(0.58f), eyeY), stroke, StrokeCap.Round)
            val z = Path().apply {
                moveTo(x(0.30f), mouthY)
                for (k in 1..6) lineTo(x(0.30f + k * 0.067f), mouthY + if (k % 2 == 1) -w * 0.05f else 0f)
            }
            drawPath(z, ink, style = Stroke(stroke * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (m.sweat >= 0f) {
                // a drop slides off the temple and fades
                val a = (1f - m.sweat).coerceIn(0f, 1f)
                val sx = x(0.86f)
                val sy = w * (0.18f + 0.45f * m.sweat)
                val r = w * 0.07f
                val drop = Path().apply {
                    moveTo(sx, sy - r * 1.9f)
                    quadraticTo(sx + r * 1.1f, sy - r * 0.2f, sx, sy + r)
                    quadraticTo(sx - r * 1.1f, sy - r * 0.2f, sx, sy - r * 1.9f)
                    close()
                }
                drawPath(drop, ink.copy(alpha = a))
            }
        }
    }
}
