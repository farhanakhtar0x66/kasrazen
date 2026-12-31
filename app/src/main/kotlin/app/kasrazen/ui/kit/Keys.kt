package app.kasrazen.ui.kit

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/**
 * A tappable surface filled with [face]. Pressing shrinks it a touch with a haptic tick.
 */
@Composable
fun KeyCap(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    face: Color = Kz.colors.key,
    enabled: Boolean = true,
    label: String? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(Kz.radius),
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val f = feel
    LaunchedEffect(source) {
        source.interactions.collect { if (it is PressInteraction.Press && enabled) f?.press() }
    }
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed && enabled && !Kz.reduceMotion) 0.97f else 1f, spring(dampingRatio = 0.7f, stiffness = 1400f), label = "press")
    Box(
        modifier
            .height(height)
            .androidx_scale(scale)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(face)
            .clickable(source, androidx.compose.material3.ripple(), enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

private fun Modifier.androidx_scale(s: Float) = this.then(Modifier.graphicsLayer { scaleX = s; scaleY = s })

/**
 * A button: a pill with a word, an icon, or both. [accent] fills it: [KzColors.primary] for the one next action, the
 * band for what's picked. Plain buttons are quiet grey. Icon-only buttons need [description] for screen readers.
 */
@Composable
fun KeyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    icon: Ico? = null,
    description: String? = null,
) {
    val c = Kz.colors
    val ink = when (accent) { null -> c.ink; c.band -> c.onBand; else -> Color.White }
    KeyCap(onClick, if (description != null) modifier.semantics { contentDescription = description } else modifier, height = height, face = accent ?: c.key, enabled = enabled, label = description ?: text,
        shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, tint = ink)
            if (icon != null && text.isNotEmpty()) Spacer(Modifier.width(Kz.s2))
            if (text.isNotEmpty()) Txt(text, Kz.type.button, color = ink, maxLines = 1)
        }
    }
}

/** − value + on keycaps. Long ranges are fine: each press is one step with a tick. */
@Composable
fun Stepper(
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    range: IntRange = 0..999,
    unit: String = "",
    width: Dp = 96.dp,
    step: Int = 1,
) {
    val f = feel
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        KeyCap({ if (value > range.first) { onChange((value - step).coerceAtLeast(range.first)); f?.tick(0.4f) } }, Modifier.size(56.dp), enabled = value > range.first, label = "Less", shape = androidx.compose.foundation.shape.CircleShape) {
            Txt("−", Kz.type.headline)
        }
        Box(Modifier.width(width), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.Bottom) {
                Odometer(value, Kz.type.display)
                if (unit.isNotEmpty()) Txt(unit, Kz.type.label, Modifier.padding(start = Kz.s1, bottom = 6.dp), color = Kz.colors.inkSoft)
            }
        }
        KeyCap({ if (value < range.last) { onChange((value + step).coerceAtMost(range.last)); f?.tick(0.6f) } }, Modifier.size(56.dp), enabled = value < range.last, label = "More", shape = androidx.compose.foundation.shape.CircleShape) {
            Txt("+", Kz.type.headline)
        }
    }
}
