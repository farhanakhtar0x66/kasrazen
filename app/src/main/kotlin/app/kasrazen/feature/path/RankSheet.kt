package app.kasrazen.feature.path

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.rpg.DisciplineWindow
import app.kasrazen.engine.rpg.RankGoal
import app.kasrazen.engine.rpg.Status
import app.kasrazen.feature.session.fmtIndex
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.RankBadge
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** What rank and level are, in plain words. */
@Composable
fun RankSheet(visible: Boolean, s: Status, isNew: Boolean, onDismiss: () -> Unit) {
    Sheet(visible, onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RankBadge(if (isNew) null else s.rank, 72.dp)
            Column(Modifier.padding(start = Kz.s4)) {
                Txt(if (isNew) "No rank yet" else "Rank ${s.rank.name}", Kz.type.headline)
                Txt("Level ${s.level}", Kz.type.body, color = Kz.colors.inkSoft)
            }
        }
        Gap(Kz.s5)
        Txt("Rank is strength", Kz.type.bodyStrong)
        Txt("It's the average difficulty of your moves, from E to S. Harder moves raise it. It drops only if your moves get easier.", Kz.type.body, color = Kz.colors.inkSoft)
        val next = s.rank.next
        if (!isNew && next != null) Txt("You're at ${"%.1f".format(s.index)}. ${next.name} starts at ${"%.0f".format(next.minIndex)}.", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s4)
        Txt("Level is turning up", Kz.type.bodyStrong)
        Txt("Every set and every workout adds XP. ${s.xpToNext} more to level ${s.level + 1}.", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s4)
        Txt("Missing a day never takes anything away.", Kz.type.bodyStrong)
    }
}
