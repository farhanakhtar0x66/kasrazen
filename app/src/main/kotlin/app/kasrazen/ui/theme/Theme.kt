package app.kasrazen.ui.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

val LocalKzColors = staticCompositionLocalOf { Paper }
val LocalKzType = staticCompositionLocalOf { KzType() }
/** True when the system animation scale is 0 or the user asked for less motion. */
val LocalReduceMotion = staticCompositionLocalOf { false }

object Kz {
    val colors: KzColors @Composable @ReadOnlyComposable get() = LocalKzColors.current
    val type: KzType @Composable @ReadOnlyComposable get() = LocalKzType.current
    val reduceMotion: Boolean @Composable @ReadOnlyComposable get() = LocalReduceMotion.current

    /** Spacing scale: 4-based, used everywhere instead of ad-hoc numbers. */
    val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp; val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp
    val radius = 14.dp
    val keyDepth = 5.dp
}

@Composable
fun KasrazenTheme(dark: Boolean = isSystemInDarkTheme(), reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val systemNoMotion = remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val colors = if (dark) Graphite else Paper
    CompositionLocalProvider(
        LocalKzColors provides colors,
        LocalKzType provides KzType(),
        LocalReduceMotion provides (reduceMotion || systemNoMotion),
        LocalTextSelectionColors provides TextSelectionColors(colors.ink, colors.push.copy(alpha = 0.4f)),
        content = content,
    )
}

/** Text in the house style. Color defaults to ink. */
@Composable
fun Txt(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Kz.colors.ink,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = if (align != null) style.copy(color = color, textAlign = align) else style.copy(color = color),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}
