package app.kasrazen.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kasrazen.engine.rpg.Rank
import app.kasrazen.feel.feel
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look
import app.kasrazen.ui.theme.Txt

/** Secondary words on a navy card. */
val OnCardSoft = Color.White.copy(alpha = .78f)

/** A quiet grouped area on the page. */
@Composable
fun Modifier.panel(): Modifier = clip(RoundedCornerShape(28.dp)).background(Kz.colors.key)

/** The navy card: what the screen is about. White words on it. */
@Composable
fun Modifier.navyCard(): Modifier = clip(RoundedCornerShape(32.dp)).background(Look.current.card)

/** The name of a part of the page, with room for one action on the right. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(text, Anek.row, Modifier.weight(1f).semantics { heading() })
        action?.invoke()
    }
}

/** The rank letter on a navy square, or "?" until there is one. */
@Composable
fun RankBadge(rank: Rank?, size: Dp = 88.dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).background(Look.current.cardDeep, RoundedCornerShape(size * .18f))
            .clearAndSetSemantics { contentDescription = if (rank == null) "No rank yet" else "Rank ${rank.name}" },
        contentAlignment = Alignment.Center,
    ) { Txt(rank?.name ?: "?", Anek.number((size.value * .64f).toInt()), color = Color.White, maxLines = 1) }
}

/** Where strength stands between the rank below and the rank above. It can move either way. */
@Composable
fun RankBar(rank: Rank?, progress: Float, modifier: Modifier = Modifier, ground: Color = Look.current.fill) {
    val look = Look.current
    val below = if (rank == null) Rank.E else Rank.entries.getOrNull(rank.ordinal - 1) ?: rank
    val above = if (rank == null) Rank.S else rank.next ?: rank
    Row(modifier.fillMaxWidth().clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
        Txt(below.name, Anek.strongBody, color = look.ink)
        Box(Modifier.padding(horizontal = 8.dp).weight(1f).heightIn(min = 16.dp).drawBehind {
            val bar = 8.dp.toPx(); val top = (size.height - bar) / 2; val round = CornerRadius(bar / 2)
            drawRoundRect(look.line, Offset(0f, top), Size(size.width, bar), round)
            if (rank != null) {
                val x = (size.width * progress).coerceIn(bar / 2, size.width - bar / 2)
                drawRoundRect(look.ink, Offset(0f, top), Size(x, bar), round)
                drawRect(ground, Offset(x - 4.dp.toPx(), 0f), Size(8.dp.toPx(), size.height))
                drawRoundRect(look.redText, Offset(x - 2.dp.toPx(), 0f), Size(4.dp.toPx(), size.height), CornerRadius(2.dp.toPx()))
            }
        })
        Txt(above.name, Anek.strongBody, color = look.ink)
    }
}

/** One of a few, as a full-width pill: Sore / OK / Fresh, Slow / Normal / Fast. [onCard] is for navy cards. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, picked: T?, onPick: (T) -> Unit, modifier: Modifier = Modifier, says: String = "", locked: Boolean = false, onCard: Boolean = false) {
    val c = Kz.colors
    val f = feel
    val shape = RoundedCornerShape(50)
    Row(
        modifier.fillMaxWidth().background(if (onCard) Color.White.copy(alpha = .12f) else c.key, shape).padding(4.dp)
            .selectableGroup().semantics { if (says.isNotEmpty()) contentDescription = says },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, name) ->
            val on = value == picked
            val fill = if (!on) Color.Transparent else if (onCard) Color.White else c.band
            val ink = when { on && onCard -> Look.current.cardDeep; on -> c.onBand; onCard -> Color.White.copy(alpha = if (locked) .55f else 1f); else -> c.ink }
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(shape).background(fill)
                    .selectable(on, enabled = !locked, role = Role.RadioButton) { if (!on) { f?.tick(.4f); onPick(value) } },
                contentAlignment = Alignment.Center,
            ) { Txt(name, Anek.strongBody, color = ink, maxLines = 1) }
        }
    }
}
