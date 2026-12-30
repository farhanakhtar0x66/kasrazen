package app.kasrazen.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.model.Family
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** A secondary line in sentence case: "Push · Beginner", "5 exercises · 33 min". */
@Composable
fun Label(vararg parts: String, modifier: Modifier = Modifier, color: Color = Kz.colors.inkSoft) {
    val shown = parts.filter { it.isNotBlank() }
    Txt(shown.mapIndexed { i, p -> if (i == 0) sentence(p) else rest(p) }.joinToString(" · "), Kz.type.label, modifier, color = color, maxLines = 1)
}

/** Later parts of a line: "SUPERSET" → "superset"; names and mixed case stay as written. */
private fun rest(s: String): String = if (s == s.uppercase() && s.any { it.isLetter() }) s.lowercase() else s

/** "PUSH" or "push" → "Push"; anything already mixed-case stays as written. */
fun sentence(s: String): String = if (s == s.uppercase() || s == s.lowercase()) s.lowercase().replaceFirstChar { it.uppercase() } else s

/** A small outlined chip: focus markers like LEGS +1. [accent] fills it. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, accent: Color? = null) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier
            .heightIn(min = 32.dp)
            .then(if (accent != null) Modifier.background(accent, shape) else Modifier.background(Kz.colors.key, shape).border(1.dp, Kz.colors.keyEdge, shape))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Dark fills (the ink "selected" chip) take paper text; light accents take ink.
        val on = when { accent == null -> Kz.colors.ink; accent.luminance() < 0.35f -> Kz.colors.paper; else -> Kz.colors.onAccent }
        Txt(sentence(text), Kz.type.label, color = on, maxLines = 1)
    }
}

/** Tiny colored square marking a family, like the hexagon sectors. */
@Composable
fun FamilyMark(family: Family, modifier: Modifier = Modifier) {
    Box(modifier.padding(end = 6.dp).background(Kz.colors.accent(family), RoundedCornerShape(3.dp)).padding(5.dp))
}

/** Bottom sheet: scrim + paper panel that slides up. Tap the scrim to dismiss. [plain] is the look in DESIGN.md. */
@Composable
fun Sheet(visible: Boolean, onDismiss: () -> Unit, plain: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    // Back closes the sheet, not the screen under it.
    androidx.activity.compose.BackHandler(enabled = visible, onBack = onDismiss)
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.64f)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss))
    }
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            // Rides above the keyboard and scrolls when it can't fit: the label sheet's Save button sat behind the keyboard.
            Column(
                Modifier.fillMaxWidth()
                    .then(if (plain) Modifier.background(app.kasrazen.ui.theme.Look.current.paper, RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                        else Modifier.background(Kz.colors.paper).systemWindow(Kz.colors.isDark))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Kz.s5).padding(bottom = Kz.s5),
            ) {
                // Material drag handle: says "this is a sheet; swipe or tap outside to close".
                Box(Modifier.fillMaxWidth().padding(vertical = Kz.s3), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 42.dp, height = 2.dp).background(if (plain) app.kasrazen.ui.theme.Look.current.line else Kz.colors.arc))
                }
                content()
            }
        }
    }
}
