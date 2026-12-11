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

/** Session done: XP earned, level and rank, what the engine changed, and next time's targets. */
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

    Page(bottom = { KeyButton("Home", { model.home() }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.HOME) }) {
        Gap(Kz.s4)
        Txt("+${shown.value.toInt()} xp", Kz.type.display)
        Label("Done in ${s.minutes} min")
        Gap(Kz.s3)
        gain?.parts?.forEach { p ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Txt(p.label, Kz.type.body, Modifier.weight(1f), color = Kz.colors.inkSoft)
                Txt("+${p.xp}", Kz.type.mono)
            }
        }
        Gap(Kz.s4)
        if (gain?.rankUp == true) Banner("Rank ${s.before.rank.name} → ${s.after.rank.name}", "Earned by getting stronger.")
        if (gain?.levelUp == true) Banner("Level ${gain.levelBefore} → ${s.after.level}", "Level up.")
        // The banner already says the new level; the bar line only says how far into it.
        Row { Label(if (gain?.levelUp == true) "Into this level" else "Level ${s.after.level}", modifier = Modifier.weight(1f)); Label("${s.after.xpInto} / ${s.after.xpNeed} xp") }
        Gap(Kz.s1)
        Bar(s.after.xpInto.toFloat() / s.after.xpNeed)
        Gap(Kz.s2)
        Row { Label("Rank ${s.after.rank.name}", modifier = Modifier.weight(1f)); s.after.rank.next?.let { Label("${(s.after.rankProgress * 100).toInt()}% to ${it.name}") } }
        Gap(Kz.s1)
        Bar(s.after.rankProgress, height = 4.dp)

        if (s.outcome.changes.isNotEmpty()) {
            Gap(Kz.s6)
            Label("What's different now")
            Gap(Kz.s2)
            Rule()
            s.outcome.changes.forEach { c ->
                // One sentence: the change, with its ladder after it ("… · Pull").
                Column(Modifier.padding(vertical = Kz.s3)) {
                    Txt(c.message, Kz.type.body)
                    Label(Words.slot(c.slot))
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
private fun Banner(big: String, line: String) {
    Box(Modifier.fillMaxWidth().background(Kz.colors.band, RoundedCornerShape(Kz.radius)).padding(Kz.s4)) {
        Column {
            Txt(big, Kz.type.headline, color = Kz.colors.onBand)
            Txt(line, Kz.type.body, color = Kz.colors.onBand.copy(alpha = 0.75f))
        }
    }
    Gap(Kz.s4)
}
