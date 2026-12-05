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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/**
 * A physical keycap: a face sitting on a darker edge. Pressing pushes the face down onto the
 * edge with a click and a haptic tick. [face] overrides the keycap color (accents).
 */
@Composable
fun KeyCap(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 56.dp,
    face: Color = Kz.colors.key,
    edge: Color = Kz.colors.keyEdge,
    enabled: Boolean = true,
    label: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val f = feel
    LaunchedEffect(source) {
        source.interactions.collect { if (it is PressInteraction.Press && enabled) f?.press() }
    }
    val depth = Kz.keyDepth
    val sink by animateDpAsState(if (pressed && enabled) depth - 1.dp else 0.dp, spring(dampingRatio = 0.55f, stiffness = 1400f), label = "sink")
    val shape = RoundedCornerShape(Kz.radius)
    Box(
        modifier
            .height(height + depth)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
    ) {
        // edge
        Box(Modifier.fillMaxWidth().height(height).offset(y = depth).background(edge, shape))
        // face
        Box(
            Modifier.fillMaxWidth().height(height).offset(y = sink)
                .background(face, shape)
                .border(1.dp, Kz.colors.ink.copy(alpha = if (Kz.colors.isDark) 0.18f else 0.10f), shape),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

/**
 * A keycap with a word on it, an icon, or both. [accent] fills the face (used for the one primary
 * action). Icon-only keys need [description] for screen readers.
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
    val ink = if (accent != null) Kz.colors.onAccent else Kz.colors.ink
    KeyCap(onClick, modifier, height = height, face = accent ?: Kz.colors.key, edge = accent?.let { darken(it) } ?: Kz.colors.keyEdge,
        enabled = enabled, label = description ?: text) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, tint = ink)
            if (icon != null && text.isNotEmpty()) Spacer(Modifier.width(Kz.s2))
            if (text.isNotEmpty()) Txt(text.uppercase(), Kz.type.label.copy(fontSize = Kz.type.label.fontSize * 1.15f), color = ink)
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
        KeyCap({ if (value > range.first) { onChange((value - step).coerceAtLeast(range.first)); f?.tick(0.4f) } }, Modifier.size(56.dp), enabled = value > range.first, label = "Less") {
            Txt("−", Kz.type.headline)
        }
        Box(Modifier.width(width), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.Bottom) {
                Odometer(value, Kz.type.display)
                if (unit.isNotEmpty()) Txt(unit.uppercase(), Kz.type.label, Modifier.padding(start = Kz.s1, bottom = 6.dp), color = Kz.colors.inkSoft)
            }
        }
        KeyCap({ if (value < range.last) { onChange((value + step).coerceAtMost(range.last)); f?.tick(0.6f) } }, Modifier.size(56.dp), enabled = value < range.last, label = "More") {
            Txt("+", Kz.type.headline)
        }
    }
}

internal fun darken(c: Color, by: Float = 0.22f) = Color(c.red * (1 - by), c.green * (1 - by), c.blue * (1 - by), c.alpha)
