package app.kasrazen.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import app.kasrazen.ui.theme.Kz
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A multi-pick list where picked items rise to the top, in the order they were picked, so the
 * answers so far are always in view. The move waits a beat so the check mark lands first.
 */
@Composable
fun <T> PickList(items: List<T>, picked: List<T>, content: @Composable (T) -> Unit) {
    val reduce = Kz.reduceMotion
    var order by remember { mutableStateOf(sorted(items, picked)) }
    LaunchedEffect(picked.toList()) {
        if (!reduce) delay(220)
        order = sorted(items, picked)
    }
    Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) {
        order.forEach { item -> key(item) { androidx.compose.foundation.layout.Box(Modifier.animatePlacement(!reduce)) { content(item) } } }
    }
}

private fun <T> sorted(items: List<T>, picked: List<T>): List<T> = picked.filter { it in items } + items.filter { it !in picked }

/** Glides a child from its old place to its new one when its parent reorders it. */
fun Modifier.animatePlacement(enabled: Boolean = true): Modifier = if (!enabled) this else composed {
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(IntOffset.Zero) }
    var anim by remember { mutableStateOf<Animatable<IntOffset, AnimationVector2D>?>(null) }
    this
        .onPlaced { target = it.positionInParent().round() }
        .then(Modifier.offsetBy {
            val a = anim ?: Animatable(target, IntOffset.VectorConverter).also { anim = it }
            if (a.targetValue != target) scope.launch { a.animateTo(target, spring(dampingRatio = 0.8f, stiffness = 500f)) }
            a.value - target
        })
}

private fun Modifier.offsetBy(f: () -> IntOffset) = this.offset { f() }
