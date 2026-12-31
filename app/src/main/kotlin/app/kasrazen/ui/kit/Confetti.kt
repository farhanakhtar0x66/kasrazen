package app.kasrazen.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kasrazen.ui.theme.Look
import kotlin.random.Random

/** One fall of paper over [content] when [on]: a full day, and nothing smaller. */
@Composable
fun Confetti(on: Boolean, content: @Composable () -> Unit) {
    val time = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(on) { if (on) time.animateTo(1f, tween(2600, easing = LinearEasing)) }
    val look = Look.current
    val bits = remember { val r = Random(7); List(56) { FloatArray(5) { r.nextFloat() } } }
    val colors = listOf(look.red, look.ringPush, look.cardDeep, look.ringGoal, Color(0xFFA9DCF5))
    Box(Modifier.drawWithContent {
        drawContent()
        val t = time.value
        if (t < 1f) bits.forEachIndexed { i, b ->
            val own = ((t - b[1] * .25f) / .75f).coerceIn(0f, 1f)
            if (own <= 0f || own >= 1f) return@forEachIndexed
            val at = Offset(size.width * (b[0] + (b[2] - .5f) * .3f * own), size.height * 1.1f * own * own * (.7f + .3f * b[3]) - 20.dp.toPx())
            rotate(b[4] * 720f * own, at) { drawRect(colors[i % colors.size], at, Size(8.dp.toPx(), 14.dp.toPx())) }
        }
    }) { content() }
}
