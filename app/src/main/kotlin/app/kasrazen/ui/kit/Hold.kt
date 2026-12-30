package app.kasrazen.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.launch

/**
 * Hold to confirm. The fill builds while held (anticipation, rising haptic ticks); letting go
 * early plays it back; reaching the end fires at once, with a thud and a burst. Screen readers get a plain click.
 */
@Composable
fun HoldButton(
    text: String,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "Hold",
    accent: Color = Kz.colors.primary,
    holdMillis: Int = 900,
    height: Dp = 64.dp,
    shape: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.CutCornerShape(9.dp),
    style: androidx.compose.ui.text.TextStyle = Kz.type.title,
    onAccent: Color? = null,
) {
    val progress = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    val press = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val f = feel
    val reduce = Kz.reduceMotion
    val colors = Kz.colors
    // The pill is the accent; holding sweeps the highlight across it, the label inverting under the sweep.
    val sweep = if (accent == colors.band) colors.sign else colors.band
    val labelOn = onAccent ?: when (accent) { colors.primary -> colors.onPrimary; colors.band -> colors.onBand; colors.danger -> if (colors.isDark) colors.onAccent else Color.White; else -> colors.onAccent }
    val labelSwept = if (sweep == colors.band) colors.onBand else colors.onSign

    fun complete() {
        f?.confirm()
        onComplete()
        scope.launch {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(if (reduce) 1 else 520, easing = FastOutSlowInEasing))
            burst.snapTo(0f)
        }
        scope.launch { progress.animateTo(0f, tween(400, delayMillis = 250)) }
    }

    Box(
        modifier
            .height(height)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = text) { complete(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    // Fires the moment the fill completes; the finger doesn't have to lift.
                    var fired = false
                    val ticks = scope.launch {
                        var last = -1
                        androidx.compose.runtime.snapshotFlow { (progress.value * 8).toInt() }.collect { step ->
                            if (step != last && step in 1..7) f?.tick(0.2f + step * 0.1f)
                            last = step
                        }
                    }
                    val fill = scope.launch {
                        press.animateTo(1f, tween(120))
                        val start = progress.value
                        progress.animateTo(1f, tween(((1f - start) * holdMillis).toInt(), easing = LinearEasing))
                        fired = true
                        ticks.cancel()
                        launch { press.animateTo(0f, tween(120)) }
                        complete()
                    }
                    val released = tryAwaitRelease()
                    ticks.cancel()
                    if (!fired) {
                        fill.cancel()
                        scope.launch { press.animateTo(0f, tween(160)) }
                        scope.launch { progress.animateTo(0f, tween(if (released) 320 else 160, easing = FastOutSlowInEasing)) }
                    }
                })
            },
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize()
                .graphicsLayer { val k = 1f - 0.02f * press.value; scaleX = k; scaleY = k }
                .clip(shape)
                .background(accent),
        ) {
            val w = maxWidth
            @Composable fun Label(color: Color) = Box(Modifier.requiredWidth(w).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Txt(text, style, color = color, maxLines = 1)
            }
            Label(labelOn)
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress.value).clipToBounds().background(sweep), contentAlignment = Alignment.CenterStart) {
                Label(labelSwept)
            }
        }
        // burst ring
        if (burst.value > 0f) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension * (0.4f + burst.value * 1.4f)
                drawCircle(accent.copy(alpha = (1f - burst.value) * 0.8f), radius = r, style = Stroke(width = 6.dp.toPx() * (1f - burst.value) + 1f))
            }
        }
    }
}
