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

/** Catalog code like EXR×042, built from a family and an index. */
fun code(prefix: String, n: Int) = "$prefix×${n.toString().padStart(3, '0')}"

/** Mono caps label row: EXR×042 · PULL · LV 7.3 */
@Composable
fun Label(vararg parts: String, modifier: Modifier = Modifier, color: Color = Kz.colors.inkSoft) {
    Txt(parts.filter { it.isNotBlank() }.joinToString("  ·  ") { it.uppercase() }, Kz.type.label, modifier, color = color, maxLines = 1)
}

/** A small outlined chip: focus markers like LEGS +1. [accent] fills it. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, accent: Color? = null) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .then(if (accent != null) Modifier.background(accent, shape) else Modifier.border(1.dp, Kz.colors.ink.copy(alpha = 0.35f), shape))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        // Dark fills (the ink "selected" chip) take paper text; light accents take ink.
        val on = when { accent == null -> Kz.colors.ink; accent.luminance() < 0.35f -> Kz.colors.paper; else -> Kz.colors.onAccent }
        Txt(text.uppercase(), Kz.type.label, color = on)
    }
}

/** Tiny colored square marking a family, like the hexagon sectors. */
@Composable
fun FamilyMark(family: Family, modifier: Modifier = Modifier) {
    Box(modifier.padding(end = 6.dp).background(Kz.colors.accent(family), RoundedCornerShape(2.dp)).padding(5.dp))
}

/** Section heading in the spec-sheet style: code + name, with a rule. */
@Composable
fun SectionHead(codeText: String, title: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(codeText, Kz.type.label, color = Kz.colors.inkSoft)
        }
        Txt(title, Kz.type.headline, Modifier.padding(top = 2.dp, bottom = Kz.s3))
        Rule()
    }
}

/** Bottom sheet: scrim + paper panel that slides up. Tap the scrim to dismiss. */
@Composable
fun Sheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    // Back closes the sheet, not the screen under it.
    androidx.activity.compose.BackHandler(enabled = visible, onBack = onDismiss)
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss))
    }
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            // Rides above the keyboard and scrolls when it can't fit: the label sheet's Save button sat behind the keyboard.
            Column(
                Modifier.fillMaxWidth()
                    .background(Kz.colors.paper, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(Kz.s5),
                content = content,
            )
        }
    }
}
