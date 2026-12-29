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
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt

/** The rank letter on a small ink tile. */
@Composable
fun RankTile(s: Status, size: Dp = 44.dp) {
    Box(Modifier.size(size).background(app.kasrazen.ui.kit.NightInk, RoundedCornerShape(size / 4)), contentAlignment = Alignment.Center) {
        app.kasrazen.ui.kit.Crest(s.rank, Modifier.size(size))
    }
}

/**
 * Quiet comparison card showing strength rank (moves up only with harder exercises)
 * beside XP level (rewards turning up and logging sets). Uses tabular figures and no shadows.
 */
@Composable
fun RankVsXpCard(
    status: Status,
    modifier: Modifier = Modifier,
    rankGoal: RankGoal? = null,
    isEstimate: Boolean = false,
    beforeStatus: Status? = null,
    onClick: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val c = Kz.colors
    val shape = RoundedCornerShape(Kz.radius)
    val nextRank = status.rank.next
    val rankHeadline = if (beforeStatus != null && beforeStatus.rank != status.rank) {
        "${beforeStatus.rank.name} → ${status.rank.name}"
    } else {
        "Rank ${status.rank.name}"
    }
    val levelHeadline = if (beforeStatus != null && beforeStatus.level != status.level) {
        "Lv ${beforeStatus.level} → ${status.level}"
    } else {
        "Level ${status.level}"
    }
    val rankMeta = if (beforeStatus != null) {
        "${fmtIndex(beforeStatus.index)} → ${fmtIndex(status.index)} index"
    } else {
        "${fmtIndex(status.index)} strength index"
    }
    val rankSub = when {
        nextRank == null -> "Top rank reached"
        rankGoal != null && isEstimate -> "Estimate · ${fmtIndex(rankGoal.gap)} to ${nextRank.name}"
        rankGoal != null -> "${fmtIndex(rankGoal.gap)} index to ${nextRank.name}"
        else -> "${(status.rankProgress * 100).toInt()}% to ${nextRank.name}"
    }

    Column(
        modifier.fillMaxWidth().clip(shape).background(c.key)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "What rank and level mean", onClick = onClick) else Modifier)
            .padding(Kz.s4),
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = Kz.s3)) {
                Txt(rankHeadline, Kz.type.title, color = c.ink, maxLines = 1)
                Txt(rankMeta, Kz.type.label, color = c.inkSoft, maxLines = 2)
                Gap(Kz.s2)
                Bar(status.rankProgress, color = c.arc, height = 6.dp)
                Gap(Kz.s1)
                Txt(rankSub, Kz.type.label, color = c.inkSoft, maxLines = 2)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(c.line))
            Column(Modifier.weight(1f).padding(start = Kz.s3)) {
                Txt(levelHeadline, Kz.type.title, color = c.ink, maxLines = 1)
                Txt("${status.xpInto} / ${status.xpNeed} XP", Kz.type.label, color = c.inkSoft, maxLines = 2)
                Gap(Kz.s2)
                Bar(status.xpProgress, color = c.band, height = 6.dp)
                Gap(Kz.s1)
                Txt("${status.xpToNext} XP to level ${status.level + 1}", Kz.type.label, color = c.inkSoft, maxLines = 2)
            }
        }
        if (footer != null) {
            Gap(Kz.s3)
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            Gap(Kz.s3)
            footer()
        }
    }
}

/** What rank, level and stats mean, using actual engine scores. No penalties, so nothing here can go down. */
@Composable
fun RankSheet(
    visible: Boolean,
    s: Status,
    rankGoal: RankGoal? = null,
    isEstimate: Boolean = false,
    discipline: DisciplineWindow? = null,
    onDismiss: () -> Unit,
) {
    Sheet(visible, onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RankTile(s, 56.dp)
            Column(Modifier.padding(start = Kz.s4)) {
                Txt("Rank ${s.rank.name} · Level ${s.level}", Kz.type.headline, maxLines = 1)
                Label(if (isEstimate) "Starting estimate from setup" else "${s.questsCleared} sessions logged", "${s.totalXp} total XP")
            }
        }
        Gap(Kz.s5)
        val rankLine = buildString {
            append("Index ${fmtIndex(s.index)}")
            if (rankGoal != null) {
                append(" / ${fmtIndex(rankGoal.targetIndex)} (${fmtIndex(rankGoal.gap)} to ${rankGoal.next.name})")
                append(". Mean of your ${rankGoal.slotCount} strength slots, grip excluded.")
            } else {
                append(". Top rank reached.")
            }
            if (isEstimate) append(" Updates once you log your first session.")
        }
        Line("Rank", rankLine)
        Line("Level", "${s.xpInto} / ${s.xpNeed} XP toward level ${s.level + 1}. Every logged set, session, step up and milestone adds XP.")
        val statLine = if (discipline != null) {
            "Each area is scored 0–999 from its strength index. Discipline: ${discipline.done} of ${discipline.planned} sessions in the last ${discipline.days} days."
        } else {
            "Each area is scored 0–999 from its strength index."
        }
        Line("Stats", statLine)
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
