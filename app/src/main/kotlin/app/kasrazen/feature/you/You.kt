package app.kasrazen.feature.you

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.Kasrazen.Node
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.rpg.Stat
import app.kasrazen.feature.figure.FigureStill
import app.kasrazen.feature.figure.RenderedMove
import app.kasrazen.feature.path.AreaSheet
import app.kasrazen.feature.path.RankSheet
import app.kasrazen.feature.path.areaRank
import app.kasrazen.feature.session.targetsText
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.RankBadge
import app.kasrazen.ui.kit.RankBar
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.SmallRing
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.kit.panel
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look
import app.kasrazen.ui.theme.Txt
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** How you stand: rank, the three rings in words, every move you're building, and what you've done. */
@Composable
fun YouPage(model: AppModel, onBack: () -> Unit, onSettings: () -> Unit, onFood: () -> Unit, onOpen: (String) -> Unit) {
    val c = Kz.colors
    val look = Look.current
    val program = model.program
    val engine = model.engine
    val day = model.today()
    val status = remember(program, day, engine) { model.status() }
    val days = remember(program, day, engine) { engine.disciplineWindow(program, day) }
    val (up, all) = remember(program, day) { engine.risen(program, day) }
    val isNew = program.questDays.isEmpty()
    val sessions by produceState(emptyList<SessionLog>(), model.saved.lastSessionAt) { value = model.sessions() }
    var explain by remember { mutableStateOf(false) }
    var area by remember { mutableStateOf<Stat?>(null) }
    var demos by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var weigh by remember { mutableStateOf(false) }

    Box {
        Page(topInset = false, band = { TopBand(engine.profile.name.ifBlank { "You" }, onBack) { IconAction(Ico.GEAR, "Settings", onSettings) } }) {
            Row(Modifier.fillMaxWidth().panel().clickable(role = Role.Button, onClickLabel = "What rank and level mean") { explain = true }.padding(Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                RankBadge(if (isNew) null else status.rank)
                Column(Modifier.weight(1f).padding(horizontal = Kz.s4)) {
                    RankBar(if (isNew) null else status.rank, status.rankProgress)
                    Gap(Kz.s2)
                    val next = status.rank.next
                    Txt(if (isNew) "Your rank shows after your first workout." else if (next == null) "The top rank." else "${(status.rankProgress * 100).roundToInt()}% of the way to ${next.name}. It follows how hard your moves are.",
                        Kz.type.label, color = c.inkSoft)
                }
            }
            Gap(Kz.s2)
            val target = model.fuel.targets(); val eaten = model.fuel.eaten.kcal
            Reading(Ico.STRENGTH, look.redText, up.toFloat() / all.coerceAtLeast(1), "Strength", "$up of $all moves went up in 28 days") { explain = true }
            Rule()
            Reading(Ico.BOWL, look.fuel, if (target == null) 0f else (eaten / target.kcal).toFloat(), "Fuel", if (target == null) "Set your targets" else "${eaten.roundToInt()} of ${target.kcal} kcal today", onFood)
            Rule()
            Reading(Ico.FLAME, look.discipline, days.done.toFloat() / days.planned, "Discipline", "${days.done} of ${days.planned} days in 28") { area = Stat.DIS }

            Heading("Your moves") { TextAction("All demos", { demos = true }, flush = true) }
            Slot.entries.mapNotNull { program.slots[it] }.forEachIndexed { i, s ->
                if (i > 0) Rule()
                val ex = model.catalog.ex(s.activeId)
                val next = remember(program, s.slot) { engine.path(program, s.slot) }.firstOrNull { it.second == Node.NEXT }?.first
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "About ${ex.name}") { onOpen(ex.id) }.padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                    FigureStill(ex, Modifier.size(56.dp))
                    Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
                        Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                        Txt(when {
                            s.advanceReady && next != null -> "Ready for ${next.name}"
                            s.chainComplete || next == null -> "Top of this ladder"
                            else -> "Then ${next.name}"
                        }, Kz.type.label, color = if (s.advanceReady) c.danger else c.inkSoft, maxLines = 1)
                    }
                    Txt(targetsText(ex, if (s.standInId != null && s.standInTargets.isNotEmpty()) s.standInTargets else s.targets), Kz.type.mono)
                }
            }

            Heading("Where you're strong")
            // Each area on the same letters as the rank at the top, which is their average.
            Stat.entries.filter { it != Stat.DIS && it in status.stats }.forEachIndexed { i, st ->
                if (i > 0) Rule()
                val (rank, way) = areaRank(status.stats[st] ?: 0)
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "The moves behind it") { area = st }.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(st.label, Kz.type.bodyStrong, Modifier.weight(2f))
                    Txt("Rank ${rank.name}", Kz.type.label, Modifier.padding(end = Kz.s4), color = c.inkSoft)
                    RankBar(if (isNew) null else rank, way, Modifier.weight(3f), ground = c.paper)
                }
            }

            Heading("Level ${status.level}") { Txt("${status.xpInto} / ${status.xpNeed} XP", Kz.type.label, color = c.inkSoft) }
            Bar(status.xpProgress)

            Gap(Kz.s2)
            Weight(model) { weigh = true }

            Gap(Kz.s2)
            Heading("History") { if (sessions.size > 3) TextAction("See all", { history = true }, flush = true) }
            Month(remember(sessions) { sessions.map { it.epochDay ?: model.epochOf(it.day) }.toSet() })
            Gap(Kz.s4)
            if (sessions.isEmpty()) Txt("Your workouts show up here.", Kz.type.body, color = c.inkSoft)
            sessions.takeLast(3).asReversed().forEachIndexed { i, s -> if (i > 0) Rule(); Past(model, s) }
        }
        Sheet(demos, { demos = false }) {
            Txt("Demos", Kz.type.headline)
            Gap(Kz.s2)
            RenderedMove.entries.forEachIndexed { i, move ->
                val ex = model.catalog.ex(move.exerciseId)
                if (i > 0) Rule()
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { demos = false; onOpen(ex.id) }.padding(vertical = Kz.s2), verticalAlignment = Alignment.CenterVertically) {
                    FigureStill(ex, Modifier.size(56.dp))
                    Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
                        Txt(ex.name, Kz.type.bodyStrong)
                        if (!engine.canDo(ex)) Txt("Needs other gear", Kz.type.label, color = c.inkSoft)
                    }
                    Icon(Ico.CHEVRON, tint = c.inkSoft)
                }
            }
        }
        Sheet(history, { history = false }) {
            Txt("History", Kz.type.headline)
            Gap(Kz.s2)
            sessions.asReversed().take(100).forEachIndexed { i, s -> if (i > 0) Rule(); Past(model, s) }
        }
        WeighSheet(model, weigh) { weigh = false }
        RankSheet(explain, status, isNew) { explain = false }
        AreaSheet(area, model, status, days, onDismiss = { area = null }, onOpen = { id -> area = null; onOpen(id) })
    }
}

@Composable
private fun Reading(icon: Ico, color: Color, progress: Float, name: String, line: String, onClick: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
        SmallRing(progress, color, icon, size = 48.dp)
        Column(Modifier.weight(1f).padding(start = Kz.s4)) {
            Txt(name, Kz.type.bodyStrong)
            Txt(line, Kz.type.label, color = Kz.colors.inkSoft)
        }
        if (onClick != null) Icon(Ico.CHEVRON, tint = Kz.colors.inkSoft)
    }
}

/** One workout that was done: the day, the moves and the sets. */
@Composable
private fun Past(model: AppModel, s: SessionLog) {
    val date = LocalDate.ofEpochDay(s.epochDay ?: model.epochOf(s.day))
    val name = when (date) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern(if (date.year == LocalDate.now().year) "EEEE d MMMM" else "d MMMM yyyy"))
    }
    val sets = s.results.sumOf { r -> r.sets.count { it.done > 0 } }
    Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = Kz.s3)) {
            Txt(name, Kz.type.bodyStrong)
            Txt(s.results.map { it.slot }.distinct().joinToString(", ") { Words.slot(it) }, Kz.type.label, color = Kz.colors.inkSoft, maxLines = 1)
        }
        Txt(s.metres?.let { "%.1f km".format(it / 1000f) } ?: if (sets == 1) "1 set" else "$sets sets", Kz.type.body, color = Kz.colors.inkSoft)
    }
}
