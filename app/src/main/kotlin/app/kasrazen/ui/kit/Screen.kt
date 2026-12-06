package app.kasrazen.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/**
 * A full screen: scrolling content between the system bars, with an optional pinned bottom bar
 * (the one primary action lives there, under the thumb).
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun Page(
    modifier: Modifier = Modifier,
    scroll: Boolean = true,
    /** False when something above (the tab strip) already sits under the status bar. */
    topInset: Boolean = true,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    /** Hide [bottom] while the keyboard is up, for pages whose field sits low (the plate's "What's wrong?" box). */
    hideBottomWhileTyping: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(Kz.colors.paper)) {
    // Edge to edge, the keyboard doesn't resize the window: imePadding shrinks the page above it, so a focused field
    // (the "What's wrong?" box) scrolls into view and its button stays tappable.
    Column(Modifier.fillMaxSize().imePadding()) {
        val state = rememberScrollState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize()
                    .then(if (scroll) Modifier.verticalScroll(state) else Modifier)
                    .then(if (topInset) Modifier.statusBarsPadding() else Modifier)
                    .padding(horizontal = Kz.s5)
                    .padding(top = Kz.s4, bottom = Kz.s5),
                content = content,
            )
            // When more sits below, the last line fades into the paper instead of being cut by the bottom keys.
            if (scroll && state.canScrollForward) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(32.dp)
                    .background(Brush.verticalGradient(listOf(Kz.colors.paper.copy(alpha = 0f), Kz.colors.paper))),
            )
        }
        // While typing, the keyboard leaves little room: on pages that ask, the bottom bar steps aside for the field.
        if (bottom != null && !(hideBottomWhileTyping && WindowInsets.isImeVisible)) {
            Column(
                Modifier.fillMaxWidth().background(Kz.colors.paper).navigationBarsPadding()
                    .padding(horizontal = Kz.s5).padding(top = Kz.s3, bottom = Kz.s4),
                verticalArrangement = Arrangement.spacedBy(Kz.s3),
                content = bottom,
            )
        } else Spacer(Modifier.navigationBarsPadding())
    }
    // Paper scrim under the status bar so scrolled content never collides with the clock.
    if (topInset) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Kz.colors.paper))
    }
}

/**
 * One answer to a question: a wide keycap with a title, an optional line under it and a check
 * mark when picked. Accent fill marks the selection.
 */
@Composable
fun Choice(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sub: String? = null,
    accent: Color = Kz.colors.push,
) {
    KeyCap(onClick, modifier.fillMaxWidth(), height = if (sub != null) 72.dp else 56.dp,
        face = if (selected) accent else Kz.colors.key, edge = if (selected) darken(accent) else Kz.colors.keyEdge, label = title) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Kz.s4), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val ink = if (selected) Kz.colors.onAccent else Kz.colors.ink
                Txt(title, Kz.type.bodyStrong, color = ink, maxLines = 1)
                if (sub != null) Txt(sub, Kz.type.label, color = ink.copy(alpha = 0.7f), maxLines = 1)
            }
            Box(
                Modifier.size(22.dp)
                    .border(1.5.dp, (if (selected) Kz.colors.onAccent else Kz.colors.ink).copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                    .background(if (selected) Kz.colors.onAccent else Color.Transparent, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) { if (selected) Txt("✓", Kz.type.label, color = accent) }
        }
    }
}

/** A plain text action (secondary): mono caps, underlined feel, no keycap. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Kz.colors.inkSoft) {
    val f = feel
    Box(
        modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { f?.tick(0.3f); onClick() }
            .padding(vertical = Kz.s3, horizontal = Kz.s2),
    ) { Txt(text.uppercase(), Kz.type.label, color = color) }
}

/** Thin horizontal progress bar. */
@Composable
fun Bar(progress: Float, modifier: Modifier = Modifier, color: Color = Kz.colors.ink, height: androidx.compose.ui.unit.Dp = 6.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Kz.colors.ink.copy(alpha = 0.10f), RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).background(color, RoundedCornerShape(50)))
    }
}

/** Vertical gap from the spacing scale. */
@Composable
fun Gap(h: androidx.compose.ui.unit.Dp) = Spacer(Modifier.height(h))
