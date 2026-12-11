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
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.feature.session.targetsText
import app.kasrazen.feature.path.RankSheet
import app.kasrazen.feature.path.RankTile
import androidx.compose.ui.semantics.Role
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
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.kit.SignBand
import app.kasrazen.ui.kit.Sign
import app.kasrazen.ui.kit.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.time.LocalDate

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
    var explain by remember { mutableStateOf(false) }
    Box {
    Page(topInset = false, band = {
        // The header: who you are, where you stand this week, and the rank sign (tap: what it means).
        TopBand(profile.name.ifEmpty { "Today" }, below = "Level ${status.level} · $doneThisWeek of ${profile.daysPerWeek} sessions this week") {
            Box(Modifier.clip(RoundedCornerShape(Kz.signRadius)).clickable(role = Role.Button, onClickLabel = "What rank means") { explain = true }) {
                RankTile(status, 52.dp)
            }
        }
    }, bottom = {
            if (unlockAt != null) {
                Recovering(unlockAt, now, model.saved.lastSessionAt)
                TextAction("Train anyway", { skipRest = true }, Modifier.align(Alignment.CenterHorizontally))
            }
            else HoldButton("Hold to start", { model.startSession() })
        }) {
            Quest(model, plan, recovering, onOpen)
            Gap(Kz.s5)
            FuelStrip(model, onFuel)
    }
    Sheet(skipRest, { skipRest = false }) {
        Txt("Train before you've rested?", Kz.type.headline)
        Gap(Kz.s5)
        HoldButton("Hold to train anyway", { skipRest = false; model.trainAnyway() }, accent = Kz.colors.danger)
    }
    RankSheet(explain, status) { explain = false }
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
    val time = opens.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
    val c = Kz.colors
    Column(
        Modifier.fillMaxWidth().background(c.key, shape)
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
private fun Quest(model: AppModel, plan: SessionPlan, cleared: Boolean, onOpen: (String) -> Unit) {
    val c = Kz.colors
    val first = plan.items.firstOrNull() ?: return
    val ex0 = model.catalog.ex(first.exerciseId)
    // The signature: the next move and its number, monumental.
    SignBand(
        kicker = if (cleared) "Next session · 1 of ${plan.items.size}" else "First up · 1 of ${plan.items.size}",
        title = ex0.name,
        number = targetsText(ex0, first.targets),
        sign = { FigureStill(ex0, Modifier.size(56.dp)) },
        onClick = { onOpen(ex0.id) },
    )
    Gap(Kz.s3)
    Label("${plan.items.size} exercises", "about ${plan.estMinutes} min", if (plan.warmup.isNotEmpty() && model.engine.profile.warmup) "${plan.warmup.size}-move warm-up" else "")
    Gap(Kz.s3)
    val shape = RoundedCornerShape(Kz.radius)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.key)) {
        plan.items.drop(1).forEachIndexed { i, p ->
            val ex = model.catalog.ex(p.exerciseId)
            if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 80.dp).height(1.dp).background(c.line))
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "About ${ex.name}") { onOpen(ex.id) }.padding(horizontal = Kz.s4, vertical = Kz.s3),
                verticalAlignment = Alignment.CenterVertically) {
                FigureStill(ex, Modifier.size(48.dp).clip(RoundedCornerShape(Kz.signRadius)).background(c.paper).padding(2.dp))
                Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
                    Txt(ex.name, Kz.type.bodyStrong, maxLines = 2)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FamilyMark(ex.family)
                        Label(Words.slot(p.slot), if (p.supersetWith != null) "superset" else "", if (p.focus) "focus" else "")
                    }
                }
                Txt(targetsText(ex, p.targets), Kz.type.mono)
            }
        }
    }
    plan.notes.take(2).forEach { Gap(Kz.s2); Txt(it.message, Kz.type.label, color = c.inkSoft) }
}

/** Today's eating as one sign: kcal left and protein, against the day's targets. Tap for Fuel. */
@Composable
private fun FuelStrip(model: AppModel, onFuel: () -> Unit) {
    val fm = model.fuel
    val t = fm.targets()
    val n = fm.eaten
    val c = Kz.colors
    val shape = RoundedCornerShape(Kz.radius)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(c.key)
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
