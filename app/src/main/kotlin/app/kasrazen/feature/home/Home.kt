package app.kasrazen.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kasrazen.AppModel
import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.feature.path.RankSheet
import app.kasrazen.feature.session.targetsText
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.PlayerCard
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.Sign
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.WeekDots
import app.kasrazen.ui.kit.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.text.style.TextAlign
import app.kasrazen.engine.rpg.Rpg
import app.kasrazen.ui.theme.inscription
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.ui.theme.poster
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
fun Home(model: AppModel, onOpen: (String) -> Unit = {}, onFuel: () -> Unit = {}) {
    val program = model.program
    val day = model.today()
    val engine = model.engine
    val status = remember(program, day, engine) { model.status() }
    val plan = remember(program, day, engine) { model.nextPlan() }
    val rankGoal = remember(program, engine) { engine.rankGoal(program) }
    val discipline = remember(program, day, engine) { engine.disciplineWindow(program, day) }
    val isFirstWorkout = program.questDays.isEmpty()
    val profile = engine.profile
    // Ticks every 20 s so the recovery countdown and the unlock stay current.
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(20_000) } }
    val unlockAt = model.unlockAt(now)
    val recovering = unlockAt != null
    val today = LocalDate.now()
    val monday = today.toEpochDay() - (today.dayOfWeek.value - 1)
    val doneThisWeek = program.questDays.count { model.epochOf(it) >= monday }

    var skipRest by remember { mutableStateOf(false) }
    var explain by remember { mutableStateOf(false) }
    Box {
        Page(bottom = {
            if (unlockAt != null) {
                Recovering(unlockAt, now, model.saved.lastSessionAt)
                TextAction("Train anyway", { skipRest = true }, Modifier.align(Alignment.CenterHorizontally))
            } else if (plan.items.isNotEmpty()) {
                KeyButton("Begin quest", model::startSession, Modifier.fillMaxWidth(), height = 58.dp,
                    accent = Kz.colors.band, icon = Ico.PLAY)
            }
        }) {
            PlayerCard(profile.name, status, isFirstWorkout) { explain = true }
            Gap(16.dp)
            Reveal {
                SystemWindow(prominent = true) {
                    Gap(6.dp)
                    SealTitle(if (recovering) "Next quest" else "Daily quest", size = 22)
                    Gap(10.dp)
                    val warmup = plan.warmup.isNotEmpty() && profile.warmup
                    Txt(listOfNotNull("${plan.estMinutes} min",
                        if (plan.items.size == 1) "1 exercise" else "${plan.items.size} exercises",
                        if (warmup) "${plan.warmup.size}-move warm-up" else null
                    ).joinToString("  ·  "), Kz.type.label, Modifier.fillMaxWidth(), color = Kz.colors.inkSoft, align = TextAlign.Center)
                    Gap(18.dp)
                    QuestList(model, plan, isFirstWorkout, onOpen)
                }
            }
            Gap(18.dp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt("Weekly objective", Kz.type.bodyStrong, Modifier.weight(1f))
                Txt("$doneThisWeek / ${profile.daysPerWeek} sessions", Kz.type.label, color = Kz.colors.arc)
            }
            Gap(9.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(profile.daysPerWeek) { index ->
                    Box(Modifier.weight(1f).height(4.dp).background(if (index < doneThisWeek) Kz.colors.arc else Kz.colors.line))
                }
            }
            val next = program.slots.values.firstOrNull { it.advanceReady }
            val goal = next ?: rankGoal?.lowestSlot?.let { program.slots[it] }
            if (goal != null && !isFirstWorkout) {
                Gap(Kz.s3)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Kz.radius))
                    .clickable { onOpen(goal.activeId) }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ico.PATH, tint = Kz.colors.arc)
                    Column(Modifier.padding(horizontal = Kz.s3).weight(1f)) {
                        Label(if (next != null) "Ready to move up" else "Next strength goal")
                        Txt(model.catalog.ex(goal.activeId).name, Kz.type.bodyStrong)
                    }
                    Icon(Ico.NEXT, tint = Kz.colors.arc, size = 18.dp)
                }
            }
            Gap(Kz.s5)
            FuelStrip(model, onFuel)
        }
        Sheet(skipRest, { skipRest = false }) {
            Txt("Train before you've rested?", Kz.type.headline)
            Gap(Kz.s5)
            HoldButton("Hold to train anyway", { skipRest = false; model.trainAnyway() }, accent = Kz.colors.danger)
        }
        RankSheet(explain, status, rankGoal = rankGoal, isEstimate = isFirstWorkout, discipline = discipline) { explain = false }
    }
}

/**
 * Takes the start button's place after a session: how long until the next quest opens, a bar that
 * fills as you recover, and the clock time it opens. "Train anyway" under it skips the wait after a warning.
 */
@Composable
private fun Recovering(unlockAt: Long, now: Long, since: Long) {
    val left = (unlockAt - now).coerceAtLeast(0)
    val h = left / 3_600_000L
    val m = (left / 60_000L) % 60
    val opens = java.time.Instant.ofEpochMilli(unlockAt).atZone(java.time.ZoneId.systemDefault())
    val time = opens.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
    val c = Kz.colors
    Column(
        Modifier.fillMaxWidth().systemWindow(c.isDark)
            .padding(Kz.s4)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sign(Ico.TIMER, size = 44.dp)
            Column(Modifier.weight(1f).padding(start = Kz.s3)) {
                Txt("Resting · ${if (h > 0) "${h}h ${m}m" else "${m.coerceAtLeast(1)}m"} left", Kz.type.title, maxLines = 1)
                Label("Next session opens at $time")
            }
        }
        Gap(Kz.s3)
        Bar((now - since).toFloat() / (unlockAt - since).coerceAtLeast(1), height = 6.dp)
    }
}

@Composable
private fun QuestList(model: AppModel, plan: SessionPlan, isFirstWorkout: Boolean, onOpen: (String) -> Unit) {
    val c = Kz.colors
    if (plan.items.isEmpty()) {
        Txt("No exercises fit this plan. Check your setup in Player.", Kz.type.body)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Objectives", Kz.type.bodyStrong, Modifier.weight(1f), color = c.arc)
            Txt("Sets × target", Kz.type.label, color = c.inkSoft)
        }
        Gap(Kz.s2)
        Rule()
        plan.items.forEachIndexed { i, item ->
            val ex = model.catalog.ex(item.exerciseId)
            Row(Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "View ${ex.name}") { onOpen(ex.id) }
                .heightIn(min = 56.dp).padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Txt((i + 1).toString().padStart(2, '0'), poster(18), Modifier.width(30.dp), color = c.arc)
                Column(Modifier.weight(1f).padding(end = 6.dp)) {
                    Txt(ex.name, Kz.type.bodyStrong)
                    if (item.supersetWith != null || item.focus && !isFirstWorkout) {
                        Label(Words.slot(item.slot), if (item.supersetWith != null) "superset" else "", if (item.focus && !isFirstWorkout) "focus" else "")
                    }
                }
                Txt(targetsText(ex, item.targets), poster(20), Modifier.widthIn(max = 112.dp))
                Icon(Ico.CHEVRON, Modifier.padding(start = 6.dp), c.arc, 16.dp)
            }
            Rule()
        }
        val plannedXp = plan.items.sumOf { item -> Rpg.setXp(model.catalog.ex(item.exerciseId).level) * item.sets }
        Gap(16.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt("Quest reward", Kz.type.bodyStrong)
                Txt("All planned sets + session bonus", Kz.type.label, color = c.inkSoft)
            }
            Txt("+${plannedXp + Rpg.QUEST_CLEAR} XP", poster(24), Modifier.padding(start = 4.dp), color = c.arc)
        }
    }
    // Avoid showing "behind" balance warnings before any workout has actually been logged.
    val notes = plan.notes.filter { !(isFirstWorkout && it.kind == ChangeKind.FOCUS) }.take(2)
    notes.forEach { Gap(Kz.s2); Txt(it.message, Kz.type.label, color = c.inkSoft) }
}

/** Today's eating as one sign: kcal left and protein, against the day's targets. Tap for Fuel. */
@Composable
private fun FuelStrip(model: AppModel, onFuel: () -> Unit) {
    val fm = model.fuel
    val t = fm.targets()
    val n = fm.eaten
    val c = Kz.colors
    Row(
        Modifier.fillMaxWidth().background(c.key, RoundedCornerShape(Kz.radius))
            .clickable(onClickLabel = "Open Fuel") { onFuel() }.padding(Kz.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sign(Ico.FUEL)
        Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
            if (t != null) {
                Txt("${(t.kcal - n.kcal).roundToInt().coerceAtLeast(0)} kcal left", Kz.type.title, maxLines = 1)
                Label(if (t.training) "Training day" else "Rest day", "protein ${n.protein.roundToInt()} of ${t.protein} g")
            } else {
                Txt("${n.kcal.roundToInt()} kcal today", Kz.type.title, maxLines = 1)
                Label("Set your targets in Fuel")
            }
        }
        Icon(Ico.NEXT, tint = c.inkSoft)
    }
}
