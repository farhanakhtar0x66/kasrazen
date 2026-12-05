package app.kasrazen.feature.path

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.Kasrazen.Node
import app.kasrazen.engine.model.Equip
import app.kasrazen.engine.model.Exercise
import app.kasrazen.feature.session.targetsText
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Chip
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.video.ExerciseVideo
import app.kasrazen.feature.figure.FigureDemo

/**
 * One exercise: how to do it, what it needs, what it works, and where it sits in your plan. From
 * here you can move a ladder up or down, or train a different step.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExerciseDetail(model: AppModel, id: String, onClose: () -> Unit, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val ex = model.catalog.ex(id)
    val program = model.program
    val engine = model.engine
    val day = model.today()
    val slot = remember(program, id) { engine.slotFor(program, id) }
    val state = slot?.let { program.slots[it] }
    val path = remember(program, slot) { slot?.let { engine.path(program, it) }.orEmpty() }
    val node = path.firstOrNull { it.first.id == id }?.second
    val alternatives = remember(id, engine) { engine.alternativesFor(id) }
    val canDo = remember(id, engine) { engine.canDo(ex) }
    var video by remember(id) { mutableStateOf(false) }
    val accent = Kz.colors.accent(ex.family)

    val hasAction = slot != null && state != null && (state.exerciseId == id || (canDo && node != null))
    val actions: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = actions@{
        if (slot == null || state == null) return@actions
        when {
            state.exerciseId == id && state.advanceReady ->
                KeyButton("Move up", { model.changeProgram { k, p -> k.confirmAdvance(p, slot) } }, Modifier.fillMaxWidth(), accent = accent, icon = Ico.NEXT)
            state.exerciseId == id -> Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                val first = path.firstOrNull()?.first?.id == id
                val last = path.lastOrNull()?.first?.id == id
                // Step the ladder, then show the step you landed on.
                fun move(f: (app.kasrazen.engine.Kasrazen, app.kasrazen.engine.model.ProgramState) -> app.kasrazen.engine.model.ProgramState) {
                    model.changeProgram(f)
                    model.program.slots[slot]?.exerciseId?.let { onBack(); onOpen(it) }
                }
                KeyButton("Easier", { move { k, p -> k.stepDown(p, slot) } }, Modifier.weight(1f), enabled = !first)
                KeyButton("Harder", { move { k, p -> k.stepUp(p, slot) } }, Modifier.weight(1f), enabled = !last)
            }
            canDo && node != null -> KeyButton("Train this instead", { model.changeProgram { k, p -> k.setExercise(p, slot, id) } }, Modifier.fillMaxWidth(), icon = Ico.CHECK)
        }
    }
    Page(bottom = if (hasAction) actions else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Ico.CLOSE, "Close", onClose, Modifier.padding(end = Kz.s1))
            Label(ex.family.name, Words.tier(ex.tier), "lv %.1f".format(ex.level), modifier = Modifier.weight(1f))
        }
        Gap(Kz.s3)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FamilyMark(ex.family)
            if (ex.milestone) Chip("Milestone")
        }
        Gap(Kz.s2)
        Txt(ex.name, Kz.type.display)
        if (ex.aliases.isNotEmpty()) Label("Also called ${ex.aliases.joinToString()}")

        if (state != null && node != null) {
            Gap(Kz.s4)
            Plan(model, ex, node, state.targets.takeIf { state.exerciseId == id || state.standInId == id }, state.history.takeIf { state.exerciseId == id }, slot, day)
        }

        Gap(Kz.s5)
        FigureDemo(ex)
        ex.video?.let { v ->
            Gap(Kz.s3)
            if (video) ExerciseVideo(v) else KeyButton("Watch a video", { video = true }, Modifier.fillMaxWidth(), icon = Ico.VIDEO)
        }

        if (ex.cues.isNotEmpty()) {
            Gap(Kz.s5)
            Label("How")
            Gap(Kz.s2)
            ex.cues.forEach { c ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Txt("—", Kz.type.body, Modifier.width(22.dp), color = Kz.colors.inkSoft)
                    Txt(c, Kz.type.body)
                }
            }
        }
        ex.safety?.let {
            Gap(Kz.s3)
            Txt(it, Kz.type.body, color = Kz.colors.danger)
        }

        Gap(Kz.s5)
        Label("Needs")
        Gap(Kz.s2)
        val gear = ex.equipment - Equip.ALWAYS
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Kz.s2), verticalArrangement = Arrangement.spacedBy(Kz.s2)) {
            if (gear.isEmpty()) Chip("Just you")
            gear.forEach { Chip(Words.equip(it), accent = if (model.engine.profile.has(it)) null else Kz.colors.danger.copy(alpha = 0.85f)) }
        }
        if (!canDo) { Gap(Kz.s2); Txt("Not in your plan: you don't have the gear, or it's hard on something you flagged.", Kz.type.body, color = Kz.colors.inkSoft) }

        if (ex.muscles.isNotEmpty()) {
            Gap(Kz.s5)
            Label("Works")
            Gap(Kz.s2)
            val names = model.catalog.data.muscles.associate { it.id to it.name }
            val (main, helpers) = ex.muscles.entries.sortedByDescending { it.value }.partition { it.value >= 1f }
            Txt(main.joinToString { names[it.key] ?: it.key }, Kz.type.bodyStrong)
            if (helpers.isNotEmpty()) Txt("plus " + helpers.joinToString { names[it.key] ?: it.key }, Kz.type.body, color = Kz.colors.inkSoft)
        }

        if (alternatives.isNotEmpty()) {
            Gap(Kz.s5)
            Label("Same level, different setup")
            Gap(Kz.s1)
            Rule()
            alternatives.forEach { a -> Step(a, null, onOpen) }
        }

        if (path.size > 1) {
            Gap(Kz.s5)
            Label("The ladder", "${path.count { it.second == Node.DONE }} of ${path.size} done")
            Gap(Kz.s1)
            Rule()
            path.forEach { (e, n) -> Step(e, n, onOpen, here = e.id == id) }
        }
    }
}

@Composable
private fun Plan(model: AppModel, ex: Exercise, node: Node, targets: List<Int>?, history: List<app.kasrazen.engine.model.ProgressPoint>?, slot: app.kasrazen.engine.model.Slot?, day: Int) {
    val eta = slot?.let { remember(model.program, it, day) { model.engine.eta(model.program, it, day) } }
    val line = when (node) {
        Node.DONE -> "Done. You've moved past this one."
        Node.CURRENT -> if (targets != null) "You're on this now: ${targetsText(ex, targets)}." else "You're on this now."
        Node.NEXT -> "Next up on this ladder."
        Node.LOCKED -> "Further up the ladder."
    }
    Txt(line, Kz.type.title)
    if (node == Node.CURRENT && eta != null) Label("${model.catalog.ex(eta.exerciseId).name} in about ${days(eta.days)}")
    if (history != null && history.size >= 2) {
        Gap(Kz.s3)
        Spark(history, Modifier.fillMaxWidth().height(48.dp))
    }
}

/** A row for one exercise in a list: its mark, name and tier. [here] is the page you're on. */
@Composable
private fun Step(e: Exercise, n: Node?, onOpen: (String) -> Unit, here: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !here, onClickLabel = "About ${e.name}") { onOpen(e.id) }.padding(vertical = Kz.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (n != null) Ladder(listOf(n), Kz.colors.accent(e.family), Modifier.width(26.dp)) else FamilyMark(e.family)
        Txt(e.name, if (here) Kz.type.bodyStrong else Kz.type.body, Modifier.weight(1f), color = if (n == Node.LOCKED) Kz.colors.inkSoft else Kz.colors.ink, maxLines = 1)
        Label(Words.tier(e.tier))
    }
    Rule()
}
