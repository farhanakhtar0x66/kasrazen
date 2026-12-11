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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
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
    if (topInset && band == null) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Kz.colors.paper))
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
    accent: Color = Kz.colors.band,
) {
    KeyCap(onClick, modifier.fillMaxWidth(), height = if (sub != null) 72.dp else 56.dp,
        face = if (selected) accent else Kz.colors.key, label = title) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Kz.s4), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val ink = if (selected) Kz.colors.onAccent else Kz.colors.ink
                Txt(title, Kz.type.bodyStrong, color = ink, maxLines = 1)
                if (sub != null) Txt(sub, Kz.type.label, color = if (selected) ink.copy(alpha = 0.75f) else Kz.colors.inkSoft, maxLines = 1)
            }
            Box(
                Modifier.size(24.dp)
                    .border(2.dp, if (selected) Kz.colors.sign else Kz.colors.keyEdge, androidx.compose.foundation.shape.CircleShape)
                    .background(if (selected) Kz.colors.sign else Color.Transparent, androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (selected) Icon(Ico.CHECK, tint = Kz.colors.onSign, size = 16.dp) }
        }
    }
}

/** A text button (Material): a secondary action in words, 48 dp tall. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Kz.colors.ink) {
    val f = feel
    Box(
        modifier.heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(remember { MutableInteractionSource() }, androidx.compose.material3.ripple(), role = Role.Button) { f?.tick(0.3f); onClick() }
            .padding(horizontal = Kz.s3),
        contentAlignment = Alignment.Center,
    ) { Txt(text, Kz.type.button.copy(fontSize = Kz.type.label.fontSize * 1.07f), color = color, maxLines = 1) }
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

/**
 * The top of a destination: the screen's name on the ground under the status bar, and room on the right for its one
 * sign or action. [below] adds a line under the title (a date, a count).
 */
@Composable
fun TopBand(title: String, below: String? = null, trailing: (@Composable () -> Unit)? = null) {
    val c = Kz.colors
    Row(
        Modifier.fillMaxWidth().background(c.paper).statusBarsPadding()
            .padding(start = Kz.s5, end = Kz.s4, top = Kz.s4, bottom = Kz.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, Kz.type.headline.copy(fontSize = Kz.type.headline.fontSize * 1.15f), color = c.ink, maxLines = 1)
            if (below != null) Txt(below, Kz.type.label, color = c.inkSoft, maxLines = 1)
        }
        trailing?.invoke()
    }
}

/**
 * The signature: one decision, monumental, like a gate sign. A pictogram square, what it is, and its number at
 * gate scale. Used for the next exercise on Today, the set in the player and the rest countdown.
 */
@Composable
fun SignBand(
    kicker: String,
    title: String,
    number: String,
    modifier: Modifier = Modifier,
    unit: String = "",
    icon: Ico = Ico.STRENGTH,
    sign: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    /** A white card instead of yellow: for a second sign on a screen that already has its yellow one. */
    quiet: Boolean = false,
) {
    val c = Kz.colors
    val shape = RoundedCornerShape(Kz.radius)
    val ground = if (quiet) c.key else c.band
    val ink = if (quiet) c.ink else c.onBand
    Row(
        modifier.fillMaxWidth().clip(shape).background(ground)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(Kz.s4),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(64.dp).background(if (quiet) c.paper else Color.White, RoundedCornerShape(Kz.signRadius)), contentAlignment = Alignment.Center) {
            if (sign != null) sign() else Icon(icon, tint = c.onBand, size = 32.dp)
        }
        // Stacked like a gate sign: what (kicker, name), then the number on its own line at full size.
        Column(Modifier.weight(1f).padding(start = Kz.s4)) {
            Txt(title, Kz.type.title, color = ink, maxLines = 2)
            Gap(Kz.s1)
            Row(verticalAlignment = Alignment.Bottom) {
                Txt(number, Kz.type.display, color = ink, maxLines = 1)
                if (unit.isNotEmpty()) Txt(unit, Kz.type.label, Modifier.padding(start = Kz.s2, bottom = 6.dp), color = ink.copy(alpha = 0.7f), maxLines = 1)
            }
            Txt(kicker, Kz.type.label, color = ink.copy(alpha = 0.7f), maxLines = 1)
        }
    }
}
