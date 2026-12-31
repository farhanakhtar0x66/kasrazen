package app.kasrazen.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bed
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.automirrored.rounded._360
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RiceBowl
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look

/** The app's icons: Material Symbols (rounded), one stroke family everywhere. */
enum class Ico(val vector: ImageVector) {
    INFO(Icons.Rounded.Info), BACK(Icons.AutoMirrored.Rounded.ArrowBack), CHEVRON(Icons.AutoMirrored.Rounded.KeyboardArrowRight),
    CLOSE(Icons.Rounded.Close), SKIP(Icons.Rounded.SkipNext), SKIP_ALL(Icons.Rounded.FastForward), CHECK(Icons.Rounded.Check),
    PLAY(Icons.Rounded.PlayArrow), STOP(Icons.Rounded.Stop), PLUS(Icons.Rounded.Add), VIDEO(Icons.Rounded.Videocam),
    FIGURE(Icons.AutoMirrored.Rounded.DirectionsRun), SUN(Icons.Rounded.LightMode), MOON(Icons.Rounded.DarkMode),
    REDO(Icons.Rounded.Replay), NEXT(Icons.AutoMirrored.Rounded.ArrowForward), HOME(Icons.Rounded.Home), PEN(Icons.Rounded.Edit),
    SPEAK(Icons.AutoMirrored.Rounded.VolumeUp), BELL(Icons.Rounded.Notifications),
    TODAY(Icons.Rounded.Today), FUEL(Icons.Rounded.Restaurant), PATH(Icons.Rounded.Route), YOU(Icons.Rounded.Person),
    CAMERA(Icons.Rounded.PhotoCamera), SCAN(Icons.Rounded.QrCodeScanner), SEARCH(Icons.Rounded.Search),
    SWAP(Icons.Rounded.SwapHoriz), TIMER(Icons.Rounded.Timer), STRENGTH(Icons.Rounded.FitnessCenter), DELETE(Icons.Rounded.DeleteOutline),
    PAUSE(Icons.Rounded.Pause), TURN(Icons.AutoMirrored.Rounded._360), MUTE(Icons.AutoMirrored.Rounded.VolumeOff), GEAR(Icons.Rounded.Settings), MINUS(Icons.Rounded.Remove), BOWL(Icons.Rounded.RiceBowl), FLAME(Icons.Rounded.LocalFireDepartment), BED(Icons.Rounded.Bed), POOL(Icons.Rounded.Pool), CHOOSE(Icons.Rounded.UnfoldMore), DOWN(Icons.Rounded.KeyboardArrowDown),
}

@Composable
fun Icon(icon: Ico, modifier: Modifier = Modifier, tint: Color = Kz.colors.ink, size: Dp = 24.dp) {
    androidx.compose.material3.Icon(icon.vector, contentDescription = null, modifier = modifier.size(size), tint = tint)
}

/** A bare icon you can tap: 48 dp target, a tick on press, and a spoken name for screen readers. */
@Composable
fun IconAction(icon: Ico, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Kz.colors.ink, enabled: Boolean = true) {
    val f = feel
    Box(
        modifier.size(48.dp).alpha(if (enabled) 1f else .3f)
            .clickable(remember { MutableInteractionSource() }, androidx.compose.material3.ripple(bounded = false, radius = 24.dp), enabled = enabled, role = Role.Button) { f?.tick(0.3f); onClick() }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, tint = tint) }
}

/** The pictogram square of a sign: a white symbol on navy. [content] replaces the symbol (a rank letter, a figure). */
@Composable
fun Sign(icon: Ico?, modifier: Modifier = Modifier, size: Dp = 48.dp, content: (@Composable () -> Unit)? = null) {
    Box(
        modifier.size(size).background(Look.current.cardDeep, RoundedCornerShape(Kz.signRadius)),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) content() else if (icon != null) Icon(icon, tint = Color.White, size = size * 0.55f)
    }
}
