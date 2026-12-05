package app.kasrazen.feature.home

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.rpg.Stat
import app.kasrazen.engine.rpg.Status
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.feature.session.targetsText
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Chip
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.feature.figure.FigureStill
import androidx.compose.foundation.layout.size
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.WeekDots
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun Home(model: AppModel, onOpen: (String) -> Unit = {}, onFuel: () -> Unit = {}) {
    val program = model.program
    val day = model.today()
    val status = remember(program, day) { model.status() }
    val plan = remember(program, day) { model.nextPlan() }
    val profile = model.engine.profile
    // Ticks every 20 s so the recovery countdown and the unlock stay current.
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(20_000) } }
    val unlockAt = model.unlockAt(now)
    val recovering = unlockAt != null
    val today = LocalDate.now()
    val monday = today.toEpochDay() - (today.dayOfWeek.value - 1)
    val doneThisWeek = program.questDays.count { model.epochOf(it) >= monday }

    var skipRest by remember { mutableStateOf(false) }
    Box {
    Page(topInset = false, bottom = {
            if (unlockAt != null) {
                Recovering(unlockAt, now, model.saved.lastSessionAt)
                TextAction("Train anyway", { skipRest = true }, Modifier.align(Alignment.CenterHorizontally))
            }
            else HoldButton("Hold to start", { model.startSession() })
        }) {
            Txt(greeting(), Kz.type.title, color = Kz.colors.inkSoft)
            Txt(profile.name.ifEmpty { "Athlete" }, Kz.type.display, maxLines = 1)
            Gap(Kz.s5)
            RankCard(status)
            Gap(Kz.s5)
            Stats(status)
            Gap(Kz.s5)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("This week", "$doneThisWeek of ${profile.daysPerWeek}", modifier = Modifier.weight(1f))
                WeekDots(profile.daysPerWeek, doneThisWeek)
            }
            Gap(Kz.s4)
            FuelStrip(model, onFuel)
            Gap(Kz.s5)
            Quest(model, plan, recovering, onOpen)
    }
    Sheet(skipRest, { skipRest = false }) {
        Txt("Train before you've rested?", Kz.type.headline)
        Gap(Kz.s2)
        Txt("Muscles grow back between sessions, not during them. Going again this soon usually means flatter numbers and a higher chance of a tweak. Your call.",
            Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s5)
        HoldButton("Hold to train anyway", { skipRest = false; model.trainAnyway() }, accent = Kz.colors.danger)
        Gap(Kz.s2)
        Txt("To stop seeing the timer at all, turn off Rest lock on the You page.", Kz.type.label, color = Kz.colors.inkSoft)
    }
    }
}

/**
 * Takes the start button's place after a session: how long until the next quest opens, a bar that
 * fills as you recover, and the clock time it opens. "Train anyway" under it skips the wait after a warning.
 */
@Composable
private fun Recovering(unlockAt: Long, now: Long, since: Long) {
    val shape = RoundedCornerShape(Kz.radius)
    val left = (unlockAt - now).coerceAtLeast(0)
    val h = left / 3_600_000L
    val m = (left / 60_000L) % 60
    val opens = java.time.Instant.ofEpochMilli(unlockAt).atZone(java.time.ZoneId.systemDefault())
    val day = if (opens.toLocalDate() == LocalDate.now()) "today" else "tomorrow"
    val time = opens.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
    Column(
        Modifier.fillMaxWidth().background(Kz.colors.key, shape).border(1.dp, Kz.colors.ink.copy(alpha = 0.10f), shape)
            .padding(horizontal = Kz.s4, vertical = Kz.s3)
            .semantics(mergeDescendants = true) {},
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Label("Resting up")
                Txt(if (h > 0) "${h} h ${m} m" else "${m.coerceAtLeast(1)} m", Kz.type.headline)
            }
            Label("Opens $day", time, modifier = Modifier.padding(bottom = 6.dp))
        }
        Gap(Kz.s2)
        Bar((now - since).toFloat() / (unlockAt - since).coerceAtLeast(1), color = Kz.colors.discipline, height = 4.dp)
    }
}

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Good morning,"
    in 12..16 -> "Good afternoon,"
    in 17..21 -> "Good evening,"
    else -> "Late one,"
}

/** Rank letter on a keycap, level and XP beside it. */
@Composable
private fun RankCard(s: Status) {
    val shape = RoundedCornerShape(Kz.radius)
    Column(
        Modifier.fillMaxWidth().background(Kz.colors.key, shape)
            .border(1.dp, Kz.colors.ink.copy(alpha = 0.10f), shape).padding(Kz.s4),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(96.dp).aspectRatio(1f).background(Kz.colors.ink, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Txt(s.rank.name, Kz.type.display.copy(fontSize = Kz.type.display.fontSize * 1.3f), color = Kz.colors.paper) }
            Column(Modifier.padding(start = Kz.s4).weight(1f)) {
                Label("Rank ${s.rank.name}", "Level ${s.level}")
                Gap(Kz.s1)
                Txt(s.title ?: "No milestone yet", Kz.type.title, maxLines = 1)
                Gap(Kz.s3)
                Bar(s.xpInto.toFloat() / s.xpNeed, color = Kz.colors.push)
                Gap(Kz.s1)
                Label("${s.xpInto} / ${s.xpNeed} xp")
            }
        }
        Gap(Kz.s4)
        val next = s.rank.next
        if (next != null) {
            Row { Label("To rank ${next.name}", modifier = Modifier.weight(1f)); Label("${(s.rankProgress * 100).toInt()}%") }
            Gap(Kz.s1)
            Bar(s.rankProgress, height = 4.dp)
        } else Label("S rank. Nothing above this one.")
    }
}

@Composable
private fun Stats(s: Status) {
    val entries = Stat.entries.filter { it in s.stats }
    Column(verticalArrangement = Arrangement.spacedBy(Kz.s3)) {
        entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s4)) {
                row.forEach { st ->
                    val v = s.stats.getValue(st)
                    Column(Modifier.weight(1f)) {
                        Row {
                            Label(st.name, if (Words.stat(st).equals(st.name, true)) "" else Words.stat(st), modifier = Modifier.weight(1f))
                            Txt("$v", Kz.type.mono)
                        }
                        Gap(Kz.s1)
                        Bar(v / 999f, height = 4.dp)
                    }
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Quest(model: AppModel, plan: SessionPlan, cleared: Boolean, onOpen: (String) -> Unit) {
    Label(if (cleared) "Next quest" else "Today's quest", "${plan.items.size} exercises", "~${plan.estMinutes} min")
    Gap(Kz.s2)
    Txt(if (cleared) "Done for today. Go eat something good." else "Ready when you are.", Kz.type.title)
    Gap(Kz.s3)
    Rule()
    if (plan.warmup.isNotEmpty() && model.engine.profile.warmup) {
        Row(Modifier.fillMaxWidth().padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
            Txt("Warm-up", Kz.type.body, Modifier.weight(1f), color = Kz.colors.inkSoft)
            Label("${plan.warmup.size} moves")
        }
        Rule()
    }
    plan.items.forEach { p ->
        val ex = model.catalog.ex(p.exerciseId)
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "About ${ex.name}") { onOpen(ex.id) }.padding(vertical = Kz.s3), verticalAlignment = Alignment.CenterVertically) {
            FigureStill(ex, Modifier.padding(end = Kz.s3).size(56.dp))
            Column(Modifier.weight(1f)) {
                Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2), verticalAlignment = Alignment.CenterVertically) {
                    Label(Words.slot(p.slot), if (p.supersetWith != null) "superset" else "")
                    if (p.focus) Chip("Focus", accent = Kz.colors.accent(ex.family))
                }
            }
            Txt(targetsText(ex, p.targets), Kz.type.mono)
        }
        Rule()
    }
    plan.notes.take(3).forEach { Gap(Kz.s2); Txt("— ${it.message}", Kz.type.body, color = Kz.colors.inkSoft) }
}

/** Today's eating in one line, next to the training: energy and protein against the day's targets. Tap for Fuel. */
@Composable
private fun FuelStrip(model: AppModel, onFuel: () -> Unit) {
    val fm = model.fuel
    val t = fm.targets()
    val n = fm.eaten
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open Fuel") { onFuel() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Fuel", if (t?.training == true) "training day" else "rest day", modifier = Modifier.weight(1f))
            Txt(if (t != null) "${n.kcal.roundToInt()} / ${t.kcal} kcal" else "${n.kcal.roundToInt()} kcal", Kz.type.mono)
        }
        Gap(Kz.s1)
        if (t != null) {
            app.kasrazen.ui.kit.Bar(n.kcal.toFloat() / t.kcal, height = 4.dp)
            Gap(Kz.s1)
            Row {
                Label("Protein", modifier = Modifier.weight(1f))
                Txt("${n.protein.roundToInt()} / ${t.protein} g", Kz.type.label, color = Kz.colors.inkSoft)
            }
            app.kasrazen.ui.kit.Bar(n.protein.toFloat() / t.protein.coerceAtLeast(1), height = 4.dp, color = Kz.colors.legs)
        }
    }
}
