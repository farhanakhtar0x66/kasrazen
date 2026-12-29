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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.Ui
import app.kasrazen.feature.path.RankVsXpCard
import app.kasrazen.feel.feel
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Crest
import app.kasrazen.ui.kit.Reveal
import app.kasrazen.ui.kit.SealTitle
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.rankField
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.ui.theme.poster
import kotlinx.coroutines.delay

/** Session recap: actual work done, XP earned, strength rank vs XP level, engine changes, and next targets. */
@Composable
fun Summary(model: AppModel, s: Ui.Summary) {
    BackHandler { model.home() }
    val gain = s.outcome.xp
    val f = feel
    val rankGoal = remember(s.outcome.state, model.engine) { model.engine.rankGoal(s.outcome.state) }
    val plannedExercises = s.plan.items.size
    val plannedSets = s.plan.items.sumOf { it.sets }
    // By slot: an exercise swapped part-way is two results but still one of the planned exercises.
    val completedExercises = s.results.filter { r -> r.sets.any { it.done > 0 } }.distinctBy { it.slot }.size
    val completedSets = s.results.sumOf { r -> r.sets.count { it.done > 0 } }
    val partial = completedExercises < plannedExercises || completedSets < plannedSets
    val anyPain = s.results.any { r -> r.sets.any { it.pain } }
    val loggedSlots = remember(s.results) { s.results.map { it.slot }.toSet() }

    // Count the XP up, then fill the bar; level-up or rank-up gets its own thud.
    val shown = remember { Animatable(0f) }
    val reduced = Kz.reduceMotion
    LaunchedEffect(s) {
        if (reduced) shown.snapTo((gain?.total ?: 0).toFloat())
        else {
            delay(250)
            shown.animateTo((gain?.total ?: 0).toFloat(), tween(900))
        }
        if (gain?.levelUp == true || gain?.rankUp == true) f?.levelUp() else f?.confirm()
    }
    val trained = s.outcome.state.slots.values.filter { st -> s.plan.items.any { it.slot == st.slot } }

    Page(bottom = { KeyButton("Return to quests", { model.home() }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 64.dp, icon = Ico.HOME) }) {
        SealTitle(if (partial) "Progress saved" else "Quest clear")
        Gap(Kz.s4)
        Reveal { Row(Modifier.fillMaxWidth().rankField()
            .padding(vertical = 14.dp, horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("+${shown.value.toInt()} XP", poster(48), Modifier.weight(1f), color = Kz.colors.band)
            Crest(s.after.rank, Modifier.size(110.dp, 88.dp))
        } }
        Gap(Kz.s3)
        val statusLine = if (partial) {
            "Partial session · $completedExercises of $plannedExercises exercises · $completedSets of $plannedSets sets · ${s.minutes} min"
        } else {
            "Complete session · $completedExercises exercises · $completedSets sets · ${s.minutes} min"
        }
        Txt(statusLine, Kz.type.label, color = Kz.colors.inkSoft)
        if (partial && gain?.parts?.any { it.label == "Session done" } == true) {
            Gap(Kz.s1)
            Txt("Includes the bonus for logging a session.", Kz.type.label, color = Kz.colors.inkSoft)
        }
        Gap(Kz.s3)
        gain?.parts?.forEach { p ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Txt(if (p.label == "Session done") "Session bonus" else p.label, Kz.type.body, Modifier.weight(1f), color = Kz.colors.inkSoft)
                Txt("+${p.xp}", Kz.type.mono)
            }
        }
        Gap(Kz.s4)
        when {
            gain?.rankUp == true && gain.levelUp -> Banner(
                "Rank ${s.before.rank.name} → ${s.after.rank.name} · Level ${s.after.level}",
                "Earned by getting stronger and turning up.",
            )
            gain?.rankUp == true -> Banner(
                "Rank ${s.before.rank.name} → ${s.after.rank.name}",
                "Earned by getting stronger.",
            )
            gain?.levelUp == true -> Banner(
                "Level ${gain.levelBefore} → ${s.after.level}",
                "XP rewards turning up. Strength rank stays ${s.after.rank.name}.",
            )
        }
        RankVsXpCard(
            status = s.after,
            rankGoal = rankGoal,
            beforeStatus = s.before,
        )

        if (anyPain) {
            Gap(Kz.s4)
            Txt("Pain was flagged today. Check any adjusted targets before your next session.", Kz.type.body, color = Kz.colors.danger)
        }

        if (s.results.isNotEmpty()) {
            Gap(Kz.s6)
            Label("Logged today", "$completedSets of $plannedSets sets")
            Gap(Kz.s2)
            Rule()
            s.results.forEach { r ->
                val ex = model.catalog.ex(r.exerciseId)
                val setsText = r.sets.joinToString(" / ") { set ->
                    val base = if (set.doneOther != null) "${set.done}–${set.doneOther}" else "${set.done}"
                    if (set.pain) "$base (pain)" else base
                }
                Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                    FamilyMark(ex.family)
                    Column(Modifier.weight(1f)) {
                        Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                        val count = r.sets.count { it.done > 0 }
                        Label(Words.slot(r.slot), if (count == 1) "1 set logged" else "$count sets logged")
                    }
                    Txt(setsText, Kz.type.mono, Modifier.padding(start = Kz.s2))
                }
                Rule()
            }
        }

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
            val skipped = st.slot !in loggedSlots
            Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                FamilyMark(ex.family)
                Column(Modifier.weight(1f)) {
                    Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                    when {
                        skipped -> Label("Not logged today · stays ready next session")
                        st.easierId != null -> st.easierId?.let { model.catalog.exercises[it] }?.let { Label("then finish with ${it.name}") }
                    }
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
