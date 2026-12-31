package app.kasrazen.feature.you

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.kasrazen.data.share.Share
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** What an opted-in user shares, in one line. The same words in onboarding and in You. */
const val SHARE_FACTS = "Plate photos you log (no location), what the app read, your fixes, crashes and speed. No name, no account."

/** The beta's opt-in, in You: a switch, what it shares, and the random ID (resettable) that groups this phone's rows. */
@Composable
fun ShareSettings(share: Share) {
    if (!share.configured) return
    var on by remember { mutableStateOf(share.on) }
    var id by remember { mutableStateOf(share.id) }
    Heading("Help improve Kasrazen")
    Toggle("Share anonymously", on, { on = !on; share.on = on }, sub = "Off unless you turn it on")
    Gap(Kz.s2)
    Txt(SHARE_FACTS, Kz.type.body, color = Kz.colors.inkSoft)
    if (on) {
        Gap(Kz.s2)
        Label("Your ID", id.take(8))
        TextAction("New ID", { share.resetId(); id = share.id })
    }
}
