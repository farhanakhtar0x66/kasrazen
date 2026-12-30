package app.kasrazen.feature.home

import android.os.Build
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** How much of each card behind shows, and how much narrower each one is per side. */
private val EDGE = 10.dp
private val INSET = 14.dp
internal val CardShape = RoundedCornerShape(32.dp)

/**
 * Where a card [d] places from the front sits. Later days lie on top and slide in from below, exactly with the finger.
 * The card they cover sinks back until it is the first edge above.
 */
internal class Place(d: Float) {
    /** 0 in place, 1 fully below. */
    val below = d.coerceIn(0f, 1f)
    /** 0 in front, 1 sunk into the pile. */
    val sunk = if (d < 0f) minOf(-d, 1f) else 0f
    val visible = d > -1f && d < 1f
    /** dp. Highest on the way, when the card is going out of focus. */
    val blur = 1.5f * sunk + 8f * sin(PI.toFloat() * sunk)
}

/** The drag in progress: the card it started on, how far one card is in pixels, and the animation it interrupts. */
private class Hand { var from = 0f; var step = 1f; var settling: Job? = null }

/**
 * A pile of cards you flick up and down, one at a time. The edges of up to two more days show above and below.
 * [first] and [last] bound the pages; 0 is today. Screen readers get "Next day" and "Previous day" and see only the
 * card in front.
 */
@Composable
internal fun DayStack(first: Int, last: Int, modifier: Modifier = Modifier, card: @Composable (page: Int, front: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val still = Kz.reduceMotion
    val look = Look.current
    val f = feel
    var at by rememberSaveable { mutableFloatStateOf(0f) }
    val front by remember(first, last) { derivedStateOf { at.roundToInt().coerceIn(first, last) } }
    val hand = remember { Hand() }

    fun to(page: Int, velocity: Float = 0f) {
        val goal = page.coerceIn(first, last).toFloat()
        if (goal != hand.from) f?.tick(.35f)
        hand.settling?.cancel()
        if (still) { at = goal; return }
        val start = at
        // No bounce: a card that overshoots would lift off the pile.
        hand.settling = scope.launch {
            animate(start, goal, velocity, spring(1f, 260f, .001f)) { v, _ -> at = if (goal >= start) minOf(v, goal) else maxOf(v, goal) }
        }
    }
    val drag = rememberDraggableState { dy ->
        at = (at - dy / hand.step).coerceIn(hand.from - 1f, hand.from + 1f).coerceIn(first - .06f, last + .06f)
    }
    Box(
        modifier
            .draggable(drag, Orientation.Vertical,
                startDragImmediately = false,
                onDragStarted = { hand.settling?.cancel(); hand.from = at.roundToInt().toFloat() },
                onDragStopped = { v ->
                    val speed = -v / hand.step
                    val moved = at - hand.from
                    // About a thumb width, or a quick flick the same way, changes the card. A flick back cancels.
                    val next = if (abs(speed) > .6f) (if (speed.sign == moved.sign) speed.sign else 0f) else if (abs(moved) > .14f) moved.sign else 0f
                    to((hand.from + next).toInt(), speed.coerceIn(-6f, 6f))
                })
            .semantics {
                customActions = listOfNotNull(
                    if (front < last) CustomAccessibilityAction("Next day") { hand.from = front.toFloat(); to(front + 1); true } else null,
                    if (front > first) CustomAccessibilityAction("Previous day") { hand.from = front.toFloat(); to(front - 1); true } else null,
                )
            }
            .padding(vertical = EDGE * 2),
    ) {
        // The pile itself: plain edges that stay put while cards move over them. One goes when no day is left on its side.
        for (k in 2 downTo 1) for (side in intArrayOf(-1, 1)) Box(
            Modifier.fillMaxSize().zIndex(-10f - k).graphicsLayer {
                val left = if (side < 0) at - first else last - at
                alpha = (left - (k - 1)).coerceIn(0f, 1f)
                translationY = side * k * EDGE.toPx()
                if (Build.VERSION.SDK_INT >= 31) { val r = 1.5.dp.toPx() * k; renderEffect = BlurEffect(r, r, TileMode.Decal) }
            }.padding(horizontal = INSET * k).background(lerp(look.card, look.paper, .3f * k), CardShape),
        )
        for (page in (front - 1).coerceAtLeast(first)..(front + 1).coerceAtMost(last)) key(page) {
            val pile = lerp(look.card, look.paper, .3f)
            Box(
                Modifier.fillMaxSize().zIndex(page.toFloat() - first)
                    .graphicsLayer {
                        val p = Place(page - at)
                        hand.step = size.height + (EDGE * 2).toPx()
                        alpha = if (p.visible) 1f else 0f
                        transformOrigin = TransformOrigin(.5f, 0f)
                        val s = 1f - p.sunk * 2 * INSET.toPx() / size.width
                        scaleX = s; scaleY = s
                        translationY = p.below * hand.step - p.sunk * EDGE.toPx()
                        shape = CardShape; clip = true
                        // Lifts the moving card off the one it covers; flat again once it lands.
                        shadowElevation = 18.dp.toPx() * (p.below * 5f).coerceAtMost(1f)
                        val r = p.blur.dp.toPx()
                        renderEffect = if (Build.VERSION.SDK_INT >= 31 && r > .5f) BlurEffect(r, r, TileMode.Decal) else null
                    }
                    .drawWithContent { drawContent(); val sunk = Place(page - at).sunk; if (sunk > 0f) drawRect(pile, alpha = sunk) }
                    .then(if (page == front) Modifier else Modifier.clearAndSetSemantics {}),
            ) { card(page, page == front) }
        }
    }
}
