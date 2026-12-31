package app.kasrazen.ui.kit

import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
    /** A fixed band above the scrolling content (a [TopBand]); it pads for the status bar itself. */
    band: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(Kz.colors.paper)) {
    // Edge to edge, the keyboard doesn't resize the window: imePadding shrinks the page above it, so a focused field
    // (the "What's wrong?" box) scrolls into view and its button stays tappable.
    Column(Modifier.fillMaxSize().imePadding()) {
        band?.invoke()
        val state = rememberScrollState()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier.fillMaxSize()
                    .then(if (scroll) Modifier.verticalScroll(state) else Modifier)
                    .then(if (topInset && band == null) Modifier.statusBarsPadding() else Modifier)
                    .padding(horizontal = Kz.s4)
                    .padding(top = Kz.s2, bottom = Kz.s5),
                content = content,
            )
            // When more sits below, the last line fades into the paper instead of being cut by the bottom keys.
            if (scroll && state.canScrollForward) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                    .background(Brush.verticalGradient(listOf(Kz.colors.paper.copy(alpha = 0f), Kz.colors.paper))),
            )
        }
        // While typing, the keyboard leaves little room: on pages that ask, the bottom bar steps aside for the field.
        if (bottom != null && !(hideBottomWhileTyping && WindowInsets.isImeVisible)) {
            Column(
                Modifier.fillMaxWidth().background(Kz.colors.paper).navigationBarsPadding()
                    .padding(horizontal = Kz.s4).padding(top = Kz.s2, bottom = Kz.s3),
                verticalArrangement = Arrangement.spacedBy(Kz.s3),
                content = bottom,
            )
        } else Spacer(Modifier.navigationBarsPadding())
    }
    // Paper scrim under the status bar so scrolled content never collides with the clock.
    if (topInset && band == null) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Kz.colors.paper))
    }
}

/** One answer to a question: a wide row with a title and an optional line under it. Picked, it fills and gets a check. */
@Composable
fun Choice(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, sub: String? = null) {
    val c = Kz.colors
    KeyCap(onClick, modifier.fillMaxWidth().semantics { this.selected = selected }, height = if (sub != null) 72.dp else 56.dp, face = if (selected) c.band else c.key, label = title) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Kz.s4), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val ink = if (selected) c.onBand else c.ink
                Txt(title, Kz.type.bodyStrong, color = ink, maxLines = 1)
                if (sub != null) Txt(sub, Kz.type.label, color = if (selected) ink.copy(alpha = .78f) else c.inkSoft, maxLines = 1)
            }
            if (selected) Icon(Ico.CHECK, tint = c.onBand)
        }
    }
}

/** A text button (Material): a secondary action in words, 48 dp tall. [flush] lines its words up with the page's edge. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Kz.colors.ink, flush: Boolean = false) {
    val f = feel
    Box(
        modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(remember { MutableInteractionSource() }, androidx.compose.material3.ripple(), role = Role.Button) { f?.tick(0.3f); onClick() }
            .padding(horizontal = if (flush) 0.dp else Kz.s3),
        contentAlignment = Alignment.Center,
    ) { Txt(text, Kz.type.bodyStrong, color = color, maxLines = 1) }
}

/** Thin horizontal progress bar. */
@Composable
fun Bar(progress: Float, modifier: Modifier = Modifier, color: Color = Kz.colors.ink, height: androidx.compose.ui.unit.Dp = 8.dp) {
    Box(modifier.fillMaxWidth().height(height).background(Kz.colors.line, RoundedCornerShape(50))) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).background(color, RoundedCornerShape(50)))
    }
}

/** Vertical gap from the spacing scale. */
@Composable
fun Gap(h: androidx.compose.ui.unit.Dp) = Spacer(Modifier.height(h))

/** The top of a page: back, its name, and room on the right for one action. */
@Composable
fun TopBand(title: String, onBack: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().background(Kz.colors.paper).statusBarsPadding().heightIn(min = 64.dp)
            .padding(start = if (onBack != null) Kz.s1 else Kz.s4, end = Kz.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconAction(Ico.BACK, "Back", onBack)
        Txt(title, Kz.type.headline, Modifier.weight(1f).semantics { heading() }, maxLines = 1)
        trailing?.invoke()
    }
}
