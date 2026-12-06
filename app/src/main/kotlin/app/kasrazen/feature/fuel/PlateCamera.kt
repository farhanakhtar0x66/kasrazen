package app.kasrazen.feature.fuel

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import app.kasrazen.fuel.SeenItem
import androidx.compose.ui.Alignment
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/**
 * What's happening after the shutter, over the frozen photo: the step, a running clock, and each food as soon as
 * the model has written it, so the wait shows progress instead of a spinner.
 */
@Composable
internal fun Reading(stage: String, seen: List<SeenItem>, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "reading")
    val a by t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    var secs by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); secs++ } }
    val text = when {
        seen.isNotEmpty() -> "Still looking"
        else -> stage
    }
    Column(modifier.fillMaxWidth().padding(Kz.s3).background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(14.dp)).padding(Kz.s3)) {
        seen.forEach { s ->
            Row(Modifier.fillMaxWidth().padding(bottom = Kz.s1)) {
                Txt(s.displayName.replaceFirstChar { it.uppercase() }, Kz.type.body, Modifier.weight(1f), color = Color.White, maxLines = 1)
                Txt("${s.grams.roundToInt()} g", Kz.type.mono, color = Color.White.copy(alpha = 0.8f))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("$text…", Kz.type.body, Modifier.weight(1f).alpha(a), color = Color.White)
            if (secs > 0) Txt("$secs s", Kz.type.mono, color = Color.White.copy(alpha = 0.6f))
        }
    }
}
