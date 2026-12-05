package app.kasrazen.ui.kit

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** Rolling digits: each digit slides up when the number grows, down when it shrinks. */
@Composable
fun Odometer(value: Int, style: TextStyle, modifier: Modifier = Modifier, pad: Int = 1) {
    var previous by remember { mutableIntStateOf(value) }
    val up = value >= previous
    val digits = value.toString().padStart(pad, '0')
    val reduce = Kz.reduceMotion
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = value.toString() }) {
        digits.forEachIndexed { i, ch ->
            AnimatedContent(
                targetState = ch,
                transitionSpec = {
                    if (reduce) fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                    else (slideInVertically(spring(dampingRatio = 0.7f, stiffness = 500f)) { h -> if (up) h else -h } + fadeIn()) togetherWith
                        (slideOutVertically(spring(dampingRatio = 0.7f, stiffness = 500f)) { h -> if (up) -h else h } + fadeOut())
                },
                label = "digit$i",
            ) { d -> Txt(d.toString(), style) }
        }
    }
    previous = value
}

/** Sets in this exercise: done (filled), current (ringed), to come (outline). */
@Composable
fun SetDots(total: Int, done: Int, modifier: Modifier = Modifier) {
    val c = Kz.colors
    Row(modifier.semantics { contentDescription = "Set ${minOf(done + 1, total)} of $total" }, horizontalArrangement = Arrangement.spacedBy(Kz.s2), verticalAlignment = Alignment.CenterVertically) {
        repeat(total) { i ->
            Canvas(Modifier.size(14.dp)) {
                val r = size.minDimension / 2
                when {
                    i < done -> drawCircle(c.ink, r)
                    i == done -> { drawCircle(c.push, r); drawCircle(c.ink, r - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx())) }
                    else -> drawCircle(c.faint, r - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                }
            }
        }
    }
}

/** Week progress: sessions done of the weekly target. No streaks, no guilt. */
@Composable
fun WeekDots(target: Int, done: Int, modifier: Modifier = Modifier) {
    val c = Kz.colors
    Row(modifier.semantics { contentDescription = "$done of $target sessions this week" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(target) { i ->
            Canvas(Modifier.size(width = 22.dp, height = 8.dp)) {
                val filled = i < done
                drawRoundRect(if (filled) c.ink else c.line, cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
            }
        }
    }
}

/** A thin ink rule. */
@Composable
fun Rule(modifier: Modifier = Modifier) {
    val c = Kz.colors.line
    Canvas(modifier.fillMaxWidth().height(1.dp)) { drawLine(c, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx()) }
}
