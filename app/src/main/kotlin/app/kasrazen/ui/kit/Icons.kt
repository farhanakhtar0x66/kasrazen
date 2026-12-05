package app.kasrazen.ui.kit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz

/** The app's icons, drawn in code on a 24-unit grid with one round stroke weight. No icon font. */
enum class Ico { CLOSE, SKIP, SKIP_ALL, CHECK, PLAY, STOP, PLUS, VIDEO, FIGURE, SUN, MOON, REDO, NEXT, HOME, PEN, SPEAK, BELL }

@Composable
fun Icon(icon: Ico, modifier: Modifier = Modifier, tint: Color = Kz.colors.ink, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) { draw(icon, tint) }
}

/** A bare icon you can tap: 48 dp target, a tick on press, and a spoken name for screen readers. */
@Composable
fun IconAction(icon: Ico, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Kz.colors.ink) {
    val f = feel
    Box(
        modifier.size(48.dp)
            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { f?.tick(0.3f); onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, tint = tint) }
}

private fun DrawScope.draw(icon: Ico, c: Color) {
    val u = size.minDimension / 24f
    val st = Stroke(width = 2.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, p(x1, y1), p(x2, y2), st.width, StrokeCap.Round)
    fun path(fill: Boolean = false, b: Path.() -> Unit) = drawPath(Path().apply(b), c, style = if (fill) androidx.compose.ui.graphics.drawscope.Fill else st)
    fun Path.m(x: Float, y: Float) = moveTo(x * u, y * u)
    fun Path.l(x: Float, y: Float) = lineTo(x * u, y * u)
    when (icon) {
        Ico.CLOSE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Ico.CHECK -> path { m(5f, 12.5f); l(10f, 17.5f); l(19f, 7f) }
        Ico.PLAY -> path(fill = true) { m(7f, 5f); l(19f, 12f); l(7f, 19f); close() }
        Ico.STOP -> drawRoundRect(c, p(6f, 6f), Size(12 * u, 12 * u), CornerRadius(2.5f * u))
        Ico.PLUS -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Ico.SKIP -> { path(fill = true) { m(5f, 6f); l(15f, 12f); l(5f, 18f); close() }; line(18.5f, 6f, 18.5f, 18f) }
        Ico.SKIP_ALL -> {
            path(fill = true) { m(3f, 6f); l(11f, 12f); l(3f, 18f); close() }
            path(fill = true) { m(11f, 6f); l(19f, 12f); l(11f, 18f); close() }
            line(21f, 6f, 21f, 18f)
        }
        Ico.NEXT -> { line(5f, 12f, 19f, 12f); path { m(13f, 6f); l(19f, 12f); l(13f, 18f) } }
        Ico.VIDEO -> {
            drawRoundRect(c, p(3f, 5f), Size(18 * u, 14 * u), CornerRadius(3 * u), style = st)
            path(fill = true) { m(10f, 9f); l(15f, 12f); l(10f, 15f); close() }
        }
        Ico.FIGURE -> {
            drawCircle(c, 2.4f * u, p(12f, 4.5f))
            line(12f, 8f, 12f, 14.5f) // torso
            line(6f, 10f, 18f, 10f) // arms
            line(12f, 14.5f, 8f, 20.5f); line(12f, 14.5f, 16f, 20.5f) // legs
        }
        Ico.SUN -> {
            drawCircle(c, 4f * u, p(12f, 12f), style = st)
            for (k in 0 until 8) {
                val a = Math.toRadians(k * 45.0)
                val (cs, sn) = kotlin.math.cos(a).toFloat() to kotlin.math.sin(a).toFloat()
                line(12f + cs * 7.5f, 12f + sn * 7.5f, 12f + cs * 9.5f, 12f + sn * 9.5f)
            }
        }
        Ico.MOON -> path {
            m(19f, 14.5f)
            cubicTo(17.5f * u, 18.5f * u, 12.5f * u, 20.5f * u, 8.5f * u, 18f * u)
            cubicTo(4.5f * u, 15.5f * u, 3.8f * u, 10f * u, 6.8f * u, 6.6f * u)
            cubicTo(8f * u, 5.2f * u, 9.5f * u, 4.4f * u, 11f * u, 4f * u)
            cubicTo(8.8f * u, 7.5f * u, 9.5f * u, 12f * u, 12.6f * u, 14.2f * u)
            cubicTo(14.6f * u, 15.6f * u, 17f * u, 15.6f * u, 19f * u, 14.5f * u)
        }
        Ico.REDO -> {
            drawArc(c, -60f, 290f, false, p(5f, 5f), Size(14 * u, 14 * u), style = st)
            path { m(16f, 3.5f); l(18.6f, 6.9f); l(14.4f, 7.9f) }
        }
        Ico.HOME -> path { m(4f, 11f); l(12f, 4f); l(20f, 11f); m(6.5f, 9.5f); l(6.5f, 19.5f); l(17.5f, 19.5f); l(17.5f, 9.5f) }
        Ico.SPEAK -> {
            path(fill = true) { m(3.5f, 9.5f); l(7.5f, 9.5f); l(12f, 5.5f); l(12f, 18.5f); l(7.5f, 14.5f); l(3.5f, 14.5f); close() }
            drawArc(c, -50f, 100f, false, p(11f, 8.5f), Size(6 * u, 7 * u), style = st)
            drawArc(c, -55f, 110f, false, p(11f, 5.5f), Size(10 * u, 13 * u), style = st)
        }
        Ico.BELL -> {
            path { m(6f, 16.5f); l(6f, 11f); cubicTo(6f * u, 7f * u, 8.5f * u, 4.5f * u, 12f * u, 4.5f * u); cubicTo(15.5f * u, 4.5f * u, 18f * u, 7f * u, 18f * u, 11f * u); l(18f, 16.5f); l(19.5f, 18f); l(4.5f, 18f); close() }
            line(10.5f, 20.5f, 13.5f, 20.5f)
        }
        Ico.PEN -> { path { m(5f, 19f); l(6f, 15f); l(15.5f, 5.5f); l(18.5f, 8.5f); l(9f, 18f); close() }; line(13.5f, 7.5f, 16.5f, 10.5f) }
    }
}
