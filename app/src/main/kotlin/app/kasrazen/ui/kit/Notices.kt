package app.kasrazen.ui.kit

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** Short messages that leave by themselves, with Undo where there's something to undo. */
@Composable
fun Notices(host: SnackbarHostState, modifier: Modifier = Modifier) = SnackbarHost(host, modifier) { d ->
    val c = Kz.colors
    Snackbar(
        Modifier.padding(horizontal = Kz.s4),
        shape = RoundedCornerShape(20.dp), containerColor = c.band, contentColor = c.onBand,
        action = d.visuals.actionLabel?.let { a -> { TextAction(a, { d.performAction() }, color = if (c.isDark) c.primary else androidx.compose.ui.graphics.Color(0xFFFF8F70)) } },
    ) { Txt(d.visuals.message, Kz.type.body, color = c.onBand) }
}
