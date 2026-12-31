package app.kasrazen.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/** How many screens up now are dark behind the clock, whatever the theme. */
val LocalDarkScreens = staticCompositionLocalOf<MutableIntState> { mutableIntStateOf(0) }

/** While this is up, the phone's clock and icons are light: the top of the screen is navy or black in both themes. */
@Composable
fun LightBars() {
    val screens = LocalDarkScreens.current
    DisposableEffect(Unit) { screens.intValue++; onDispose { screens.intValue-- } }
}
