package app.kasrazen.feature.session

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.Ui
import app.kasrazen.feel.feel
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.delay

/** Quest clear: XP earned, level and rank, what the engine changed, and next time's targets. */
@Composable
fun Summary(model: AppModel, s: Ui.Summary) {
    BackHandler { model.home() }
    val gain = s.outcome.xp
    val f = feel
    // Count the XP up, then fill the bar; level-up gets its own thud.
    val shown = remember { Animatable(0f) }
    LaunchedEffect(s) {
        delay(250)
        shown.animateTo((gain?.total ?: 0).toFloat(), tween(900))
        if (gain?.levelUp == true || gain?.rankUp == true) f?.levelUp() else f?.confirm()
    }
    val trained = s.outcome.state.slots.values.filter { st -> s.plan.items.any { it.slot == st.slot } }

    Page(bottom = { KeyButton("Home", { model.home() }, Modifier.fillMaxWidth(), accent = Kz.colors.push, height = 64.dp, icon = Ico.HOME) }) {
        Label("Done", "${s.minutes} min")
        Gap(Kz.s4)
        Txt("+${shown.value.toInt()} xp", Kz.type.display)
        Gap(Kz.s3)
        gain?.parts?.forEach { p ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Txt(p.label, Kz.type.body, Modifier.weight(1f), color = Kz.colors.inkSoft)
                Txt("+${p.xp}", Kz.type.mono)
            }
        }
        Gap(Kz.s4)
        if (gain?.rankUp == true) Banner("Rank up", "Rank ${s.after.rank.name}", "Your strength moved you up. That one is earned, not farmed.")
        if (gain?.levelUp == true) Banner("Level up", "Level ${s.after.level}", "From level ${gain.levelBefore}.")
        Row { Label("Level ${s.after.level}", modifier = Modifier.weight(1f)); Label("${s.after.xpInto} / ${s.after.xpNeed} xp") }
        Gap(Kz.s1)
        Bar(s.after.xpInto.toFloat() / s.after.xpNeed, color = Kz.colors.push)
        Gap(Kz.s2)
        Row { Label("Rank ${s.after.rank.name}", modifier = Modifier.weight(1f)); Label("strength ${"%.1f".format(s.after.index)}") }
        Gap(Kz.s1)
        Bar(s.after.rankProgress, height = 4.dp)

        if (s.outcome.changes.isNotEmpty()) {
            Gap(Kz.s6)
            Label("What's different now")
            Gap(Kz.s2)
            Rule()
            s.outcome.changes.forEach { c ->
                Column(Modifier.padding(vertical = Kz.s3)) {
                    Label(Words.slot(c.slot), c.kind.name.replace('_', ' '))
                    Txt(c.message, Kz.type.body)
                }
                Rule()
            }
        }
        Gap(Kz.s6)
        Label("Next time")
        Gap(Kz.s2)
        Rule()
        trained.forEach { st ->
            val ex = model.catalog.ex(st.activeId)
            val t = if (st.standInId != null && st.standInTargets.isNotEmpty()) st.standInTargets else st.targets
            Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                FamilyMark(ex.family)
                Column(Modifier.weight(1f)) {
                    Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                    st.easierId?.let { model.catalog.exercises[it] }?.let { Label("then finish with ${it.name}") }
                }
                Txt(targetsText(ex, t), Kz.type.mono)
            }
            Rule()
        }
    }
}

@Composable
private fun Banner(kicker: String, big: String, line: String) {
    Box(Modifier.fillMaxWidth().background(Kz.colors.ink, RoundedCornerShape(Kz.radius)).padding(Kz.s4)) {
        Column {
            Label(kicker, color = Kz.colors.push)
            Txt(big, Kz.type.headline, color = Kz.colors.paper)
            Txt(line, Kz.type.body, color = Kz.colors.paper.copy(alpha = 0.7f))
        }
    }
    Gap(Kz.s4)
}
