package app.kasrazen.feature.path

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.rpg.Status
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** The rank letter on a small ink tile. */
@Composable
fun RankTile(s: Status, size: Dp = 44.dp) {
    Box(Modifier.size(size).background(Kz.colors.ink, RoundedCornerShape(size / 4)), contentAlignment = Alignment.Center) {
        Txt(s.rank.name, Kz.type.title, color = Kz.colors.paper)
    }
}

/** What rank, level and stats mean, in four short lines. No penalties, so nothing here can go down. */
@Composable
fun RankSheet(visible: Boolean, s: Status, onDismiss: () -> Unit) {
    Sheet(visible, onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RankTile(s, 56.dp)
            Txt("Rank ${s.rank.name}  ·  Level ${s.level}", Kz.type.headline, Modifier.padding(start = Kz.s4), maxLines = 1)
        }
        Gap(Kz.s5)
        Line("Rank", "Goes up as your exercises get harder.")
        Line("Level", "Every session and every step up adds to it.")
        Line("Stats", "How strong each area is, out of 999.")
        Gap(Kz.s2)
        Txt("Missing a day never takes anything away.", Kz.type.body, color = Kz.colors.inkSoft)
    }
}

@Composable
private fun Line(name: String, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = Kz.s2)) {
        Txt(name, Kz.type.bodyStrong, Modifier.width(72.dp))
        Txt(text, Kz.type.body, Modifier.weight(1f))
    }
}
