package app.kasrazen.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.kasrazen.AppModel
import app.kasrazen.data.Pick
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.rpg.Rank
import app.kasrazen.engine.rpg.Status
import app.kasrazen.engine.schedule.Area
import app.kasrazen.engine.schedule.DayRing
import app.kasrazen.engine.schedule.Readiness
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.engine.schedule.minutesLeft
import app.kasrazen.feature.figure.AthleteLoop
import app.kasrazen.feature.figure.FigureStill
import app.kasrazen.feature.figure.studioBackdrop
import app.kasrazen.feature.path.RankSheet
import app.kasrazen.feature.session.targetsText
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.RingButton
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.SmallRing
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Look
import app.kasrazen.ui.theme.Txt
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Home's grid: one gutter for every block, one inset inside the card, one gap between its rows. */
internal val GUTTER = 16.dp
private val INNER = 20.dp
private val ROWS = 12.dp
/** Every card has the same split between picture and words, so nothing jumps from day to day. */
private val WORDS = 244.dp

/** What today's button does. */
private sealed interface Next {
    data object Start : Next
    /** Every set is done, or nothing more is left. */
    data object Done : Next
    /** The rest lock: when the next workout opens. */
    data class Rest(val until: Long) : Next
    /** Nothing in the catalog fits the user's setup. */
    data object Nothing : Next
}

/** Home: how you stand, today's workout in front of the days around it, and the way to You and Food. */
@Composable
fun Home(model: AppModel, onOpen: (String) -> Unit, onFuel: () -> Unit, onStatus: () -> Unit, onYou: () -> Unit) {
    val look = Look.current
    // Ticks every 20 s so the rest lock opens and a new day starts while the page is up.
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(20_000) } }
    val day = remember(now) { model.today() }
    val engine = model.engine
    val program = model.program
    val status = remember(program, day, engine) { model.status() }
    val work = remember(model.saved.today, day) { model.todayWork }
    val pick = model.pick.takeIf { work == null }
    val planned = remember(program, day, engine, model.readiness) { model.planned() }
    val plan = work?.draft?.let { it.plan.copy(items = it.items) }
        ?: remember(program, day, engine, model.readiness, pick) { pick?.let(model::planFor) } ?: planned
    val ring = work?.draft?.ring ?: DayRing(0, plan.items.sumOf { it.sets })
    val minutes = if (work != null) plan.minutesLeft(work.draft.left) else plan.estMinutes
    val opens = model.unlockAt(now)
    val next = when {
        work != null -> if (work.base != null) Next.Start else Next.Done
        opens != null -> Next.Rest(opens)
        plan.items.isEmpty() -> Next.Nothing
        else -> Next.Start
    }
    // The move the athlete shows: the next one to do.
    val showing = plan.items.getOrNull(work?.draft?.left?.indexOfFirst { it > 0 }?.takeIf { it >= 0 } ?: if (work != null) plan.items.lastIndex else 0)
        ?.let { model.catalog.ex(it.exerciseId) }

    var explain by remember { mutableStateOf(false) }
    var moves by remember { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    // Once today's workout has started, there's nothing left to choose.
    if (work != null && choosing) choosing = false
    var rest by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().background(look.paper)) {
        val scale = LocalDensity.current.fontScale
        // On a short screen or with large text the page scrolls and the card keeps the room its controls need.
        val tight = maxHeight < 600.dp || scale > 1.3f
        Column(Modifier.fillMaxSize().then(if (tight) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .then(if (choosing) Modifier.clearAndSetSemantics {} else Modifier)) {
            RankPanel(model, status, day, isNew = program.questDays.isEmpty(), onRank = { explain = true }, onFuel, onStatus)
            val past = (day).coerceAtMost(3)
            DayStack(-past, 3, (if (tight) Modifier.height((420 + 130 * (scale - 1f).coerceAtLeast(0f)).dp) else Modifier.weight(1f)).fillMaxWidth().padding(horizontal = GUTTER)) { page, front ->
                if (page == 0 && pick == Pick.REST) DayCard("Today", { m -> Resting(m) }) {
                    Title("Rest", Ico.CHOOSE, "Pick something else") { choosing = true }
                    TrainAfterAll { model.choose(null) }
                } else if (page == 0) DayCard("Today", { m -> if (showing != null) AthleteLoop(showing, playing = front && !choosing, m) }) {
                    val name = if (plan.items.isEmpty()) "No workout" else workoutName(plan.items.map { it.slot })
                    if (work != null) Title(name, Ico.DOWN, "Show the moves") { moves = true }
                    else Title(name, Ico.CHOOSE, "Pick something else") { choosing = true }
                    FeelRow(model.readiness, locked = work != null) { model.setReadiness(it) }
                    Start(next, ring, minutes) { if (next == Next.Start) model.startSession() else rest = true }
                } else OtherDay(model, page, day, planned)
            }
            Corners(onYou, onFuel)
        }
        val close = { choosing = false }
        AnimatedVisibility(choosing,
            enter = if (Kz.reduceMotion) EnterTransition.None else slideInVertically(spring(1f, 260f)) { it },
            exit = if (Kz.reduceMotion) ExitTransition.None else slideOutVertically(spring(1f, 320f)) { it }) {
            val others = remember(program, day, engine, model.readiness) {
                Pick.entries.mapNotNull { p -> if (p == Pick.REST) Other(p, null) else model.planFor(p)?.let { Other(p, it.estMinutes) } }
            }
            val why = remember(program, day, engine, planned) {
                val monday = LocalDate.now().toEpochDay().let { it - (LocalDate.now().dayOfWeek.value - 1) }
                reason(engine.behind(program, day), Area.entries.filter { a -> planned.items.any { it.slot in a.slots } }.toSet(),
                    program.questDays.isEmpty(), program.questDays.count { model.epochOf(it) >= monday }, engine.profile.daysPerWeek)
            }
            Choose(planned, planned.items.firstOrNull()?.let { model.catalog.ex(it.exerciseId) }, why, others, pick, start = {
                Start(if (opens != null) Next.Rest(opens) else if (planned.items.isEmpty()) Next.Nothing else Next.Start,
                    DayRing(0, planned.items.sumOf { it.sets }), planned.estMinutes) { if (opens == null) { model.choose(null); model.startSession() } else rest = true }
            }, onMoves = { moves = true }, onPick = { model.choose(it); close() }, onClose = close)
        }
        // Scrolled content never collides with the clock.
        if (tight && !choosing) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(look.paper))
        Sheet(rest, { rest = false }, plain = true) {
            val done = next == Next.Done
            Txt(if (done) (if (ring.full) "Full. Rest now." else "Done for today.") else "Train before you've rested?", Anek.title, color = look.ink)
            Gap(Kz.s5)
            HoldButton("Hold to train anyway", { rest = false; if (choosing) model.choose(null); model.trainAnyway() }, accent = look.red,
                shape = RoundedCornerShape(20.dp), style = Anek.action.copy(fontSize = 19.sp), onAccent = Color.White)
        }
        Moves(moves, { moves = false }, model, if (choosing) planned else plan) { moves = false; onOpen(it) }
        RankSheet(explain, status, rankGoal = remember(program, engine) { engine.rankGoal(program) }, isEstimate = program.questDays.isEmpty(),
            discipline = remember(program, day, engine) { engine.disciplineWindow(program, day) }) { explain = false }
    }
}

// ------------------------------------------------------------ rank panel

@Composable
private fun RankPanel(model: AppModel, status: Status, day: Int, isNew: Boolean, onRank: () -> Unit, onFuel: () -> Unit, onStatus: () -> Unit) {
    val look = Look.current
    val rank = status.rank
    val below = Rank.entries.getOrNull(rank.ordinal - 1)
    val says = if (isNew) "Your rank shows after your first workout" else
        "Rank ${rank.name}" + (rank.next?.let { ", ${(status.rankProgress * 100).roundToInt()} percent of the way to ${it.name}" } ?: "")
    // Above the cards, which slide out from under it.
    Box(Modifier.zIndex(1f).semantics { isTraversalGroup = true; traversalIndex = -1f }.background(look.paper).statusBarsPadding().padding(start = GUTTER, end = GUTTER, top = 8.dp, bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().background(look.fill, RoundedCornerShape(28.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(88.dp).clip(RoundedCornerShape(16.dp)).background(look.cardDeep).clickable(role = Role.Button, onClick = onRank)
                    .clearAndSetSemantics { contentDescription = "$says. Explain"; role = Role.Button; onClick { onRank(); true } },
                contentAlignment = Alignment.Center,
            ) { Txt(if (isNew) "?" else rank.name, Anek.number(56), color = Color.White, maxLines = 1) }
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 20.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                    // Strength moves the marker either way: below the left edge is the lower rank, past the right the next.
                    Txt(if (isNew) Rank.E.name else (below ?: rank).name, Anek.strongBody, color = look.ink)
                    val p = if (isNew) 0f else status.rankProgress
                    Box(Modifier.padding(horizontal = 8.dp).weight(1f).height(16.dp).drawBehind {
                        val bar = 8.dp.toPx(); val top = (size.height - bar) / 2; val round = CornerRadius(bar / 2)
                        drawRoundRect(look.line, Offset(0f, top), Size(size.width, bar), round)
                        if (!isNew) {
                            val x = (size.width * p).coerceIn(bar / 2, size.width - bar / 2)
                            drawRoundRect(look.ink, Offset(0f, top), Size(x, bar), round)
                            drawRect(look.fill, Offset(x - 4.dp.toPx(), 0f), Size(8.dp.toPx(), size.height))
                            drawRoundRect(look.redText, Offset(x - 2.dp.toPx(), 0f), Size(4.dp.toPx(), size.height), CornerRadius(2.dp.toPx()))
                        }
                    })
                    Txt(if (isNew) Rank.S.name else (rank.next ?: rank).name, Anek.strongBody, color = look.ink)
                }
                // The outer two line up with the ends of the bar above.
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    val (up, all) = remember(model.program, day) { model.engine.risen(model.program, day) }
                    val days = remember(model.program, day, model.engine) { model.engine.disciplineWindow(model.program, day) }
                    val target = model.fuel.targets(); val eaten = model.fuel.eaten.kcal
                    Reading("Strength", Ico.STRENGTH, look.redText, up.toFloat() / all.coerceAtLeast(1), "$up of $all moves went up in 28 days", onStatus)
                    Reading("Fuel", Ico.BOWL, look.fuel, if (target == null) 0f else (eaten / target.kcal).toFloat(),
                        if (target == null) "set your targets" else "${eaten.roundToInt()} of ${target.kcal} kcal today", onFuel)
                    Reading("Discipline", Ico.FLAME, look.discipline, days.done.toFloat() / days.planned, "${days.done} of ${days.planned} days in 4 weeks", onStatus)
                }
            }
        }
    }
}

@Composable
private fun Reading(name: String, icon: Ico, color: Color, progress: Float, says: String, onClick: () -> Unit) {
    Column(
        Modifier.widthIn(min = 48.dp)
            .clickable(remember { MutableInteractionSource() }, ripple(bounded = false, radius = 40.dp), role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = "$name: $says"; role = Role.Button; onClick { onClick(); true } },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SmallRing(progress, color, icon)
        // Three share a row, so past 1.3x text these names stop growing instead of being cut. Screen readers get the full line.
        val grow = LocalDensity.current.fontScale
        Txt(name, if (grow > 1.3f) Anek.label.copy(fontSize = Anek.label.fontSize * (1.3f / grow)) else Anek.label, Modifier.padding(top = 4.dp), color = Look.current.ink, maxLines = 1)
    }
}

// ------------------------------------------------------------ cards

@Composable
internal fun DayCard(name: String?, picture: @Composable (Modifier) -> Unit, words: Dp = WORDS, body: @Composable () -> Unit) {
    val look = Look.current
    Column(Modifier.fillMaxSize().background(look.card)) {
        Box(Modifier.weight(1f).fillMaxWidth().background(studioBackdrop)) {
            picture(Modifier.fillMaxSize())
            if (name != null) Txt(name, Anek.strongBody, Modifier.padding(start = INNER, top = 16.dp), color = Color.White)
        }
        Column(Modifier.fillMaxWidth().heightIn(min = words).padding(start = INNER, end = INNER, top = 12.dp, bottom = INNER), verticalArrangement = Arrangement.spacedBy(ROWS)) { body() }
    }
}

@Composable
internal fun Title(text: String, icon: Ico = Ico.DOWN, says: String = "", onClick: (() -> Unit)? = null) {
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = says, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(text, Anek.title, Modifier.weight(1f, fill = false), color = Color.White, maxLines = 1)
        if (onClick != null) Icon(icon, Modifier.padding(start = 4.dp, end = 8.dp), Color.White)
    }
}

/** Sore, OK or Fresh. Fixed once today's workout has started. */
@Composable
private fun FeelRow(picked: Readiness, locked: Boolean, onPick: (Readiness) -> Unit) {
    val f = feel
    Row(Modifier.fillMaxWidth().background(Color.White.copy(alpha = .12f), RoundedCornerShape(50)).padding(4.dp).selectableGroup()
        .semantics { contentDescription = "How do you feel?" }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(Readiness.SORE to "Sore", Readiness.OK to "OK", Readiness.FRESH to "Fresh").forEach { (r, name) ->
            val on = r == picked
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
                    .selectable(on, enabled = !locked, role = Role.RadioButton) { if (!on) { f?.tick(.4f); onPick(r) } },
                contentAlignment = Alignment.Center,
            ) { Txt(name, Anek.strongBody, color = if (on) Look.current.cardDeep else Color.White.copy(alpha = if (locked) .55f else 1f), maxLines = 1) }
        }
    }
}

@Composable
private fun Start(next: Next, ring: DayRing, minutes: Int, onClick: () -> Unit) {
    val percent = (ring.progress * 100).roundToInt()
    when (next) {
        Next.Start -> RingButton(ring.progress, ring.mark, Ico.PLAY, "$minutes min",
            if (ring.done == 0) "Start today's workout, $minutes minutes"
            else "Go on with today's workout, $minutes minutes left. $percent percent done" + if (ring.goalMet) ", goal met" else "", onClick)
        Next.Done -> RingButton(ring.progress, ring.mark, Ico.CHECK, "Done", "Today's workout is done, $percent percent", onClick, quiet = true)
        is Next.Rest -> {
            val time = Instant.ofEpochMilli(next.until).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))
            RingButton(0f, null, Ico.BED, "Until $time", "Resting until $time. Train anyway", onClick, quiet = true)
        }
        Next.Nothing -> Txt("No exercises fit your setup. Change it in You.", Anek.body, Modifier, color = Color.White)
    }
}

/** The picture on a day without training. */
@Composable
private fun Resting(modifier: Modifier) = Box(modifier, contentAlignment = Alignment.Center) { Icon(Ico.BED, tint = Color.White, size = 72.dp) }

@Composable
private fun TrainAfterAll(onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .12f)).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Txt("Train after all", Anek.strongBody, color = Color.White) }

/** A day before or after today: what was done, or what's likely. */
@Composable
private fun OtherDay(model: AppModel, page: Int, day: Int, next: SessionPlan) {
    val date = LocalDate.now().plusDays(page.toLong())
    val name = when (page) { -1 -> "Yesterday"; 1 -> "Tomorrow"; else -> date.format(DateTimeFormatter.ofPattern("EEEE")) }
    val done = remember(model.program, day, page) { if (page < 0) model.program.records.filter { it.day == day + page } else emptyList() }
    val trains = if (page < 0) done.isNotEmpty() else likely(model, page, date)
    val slots = if (page < 0) done.map { it.slot } else next.items.map { it.slot }
    val ex: Exercise? = if (!trains) null else (if (page < 0) done.firstOrNull()?.exerciseId else next.items.getOrNull(page - 1)?.exerciseId)?.let { model.catalog.exercises[it] }
    DayCard(name, { m ->
        if (ex != null) FigureStill(ex, m)
        else Resting(m)
    }) {
        Title(if (trains) workoutName(slots) else "Rest")
        val quiet = Color.White.copy(alpha = .78f)
        if (page > 0) Txt("Likely", Anek.body, color = quiet)
        val rows = if (page < 0) done.mapNotNull { r -> model.catalog.exercises[r.exerciseId]?.let { it.name to if (r.sets == 1) "1 set" else "${r.sets} sets" } }
            else if (trains) next.items.mapNotNull { p -> model.catalog.exercises[p.exerciseId]?.let { it.name to "" } } else emptyList()
        val room = if (page > 0) 3 else 4
        rows.take(if (rows.size > room) room - 1 else room).forEach { (name, sets) ->
            Row(Modifier.fillMaxWidth()) {
                Txt(name, Anek.strongBody, Modifier.weight(1f), color = Color.White, maxLines = 1)
                if (sets.isNotEmpty()) Txt(sets, Anek.body, color = quiet)
            }
        }
        if (rows.size > room) Txt("${rows.size - room + 1} more", Anek.body, color = quiet)
    }
}

/** Reminder days when they're on, else training days spread evenly from today. */
private fun likely(model: AppModel, ahead: Int, date: LocalDate): Boolean {
    // Something else today moves the planned workout to tomorrow.
    val moved = if (model.pick != null) 1 else 0
    if (moved == ahead) return true
    val r = model.saved.reminder
    if (r.on) return date.dayOfWeek.value in r.days
    val gap = (7f / model.engine.profile.daysPerWeek.coerceIn(1, 7)).roundToInt().coerceAtLeast(1)
    return (ahead - moved) % gap == 0
}

/** The plain name of a workout, from what it trains. */
internal fun workoutName(slots: Collection<Slot>): String {
    val upper = slots.any { it in setOf(Slot.H_PUSH, Slot.V_PUSH, Slot.H_PULL, Slot.V_PULL, Slot.DIP) }
    val legs = slots.any { it in setOf(Slot.SQUAT, Slot.HINGE) }
    return when {
        upper && legs -> "Full body"
        upper -> "Upper body"
        legs -> "Legs"
        slots.any { it == Slot.CORE || it == Slot.CORE_LATERAL || it == Slot.BACK } -> "Core"
        Slot.RUN in slots -> "Run"
        Slot.SPRINT in slots -> "Sprint"
        Slot.SWIM in slots -> "Swim"
        Slot.MARTIAL in slots -> "Boxing and kicks"
        Slot.GRIP in slots -> "Grip"
        else -> "Skills"
    }
}

// ------------------------------------------------------------ corners and moves

@Composable
private fun Corners(onYou: () -> Unit, onFood: () -> Unit) {
    val look = Look.current
    Row(Modifier.zIndex(1f).fillMaxWidth().background(look.paper).navigationBarsPadding().padding(start = GUTTER, end = GUTTER, top = 12.dp, bottom = 12.dp)) {
        @Composable fun Corner(icon: Ico, says: String, onClick: () -> Unit) = Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(20.dp)).background(look.fill).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, tint = look.ink) }
        Corner(Ico.YOU, "You: stats and settings", onYou)
        Spacer(Modifier.weight(1f))
        Corner(Ico.BOWL, "Food", onFood)
    }
}

/** Today's moves in order, each opening its own page. */
@Composable
private fun Moves(visible: Boolean, onClose: () -> Unit, model: AppModel, plan: SessionPlan, onOpen: (String) -> Unit) = Sheet(visible, onClose, plain = true) {
    val look = Look.current
    plan.items.forEach { item ->
        val ex = model.catalog.ex(item.exerciseId)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClickLabel = "Show how") { onOpen(ex.id) }.heightIn(min = 56.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(ex.name, Anek.strongBody, color = look.ink)
                if (model.program.slots[item.slot]?.advanceReady == true) Txt("Ready to move up", Anek.label, color = look.soft)
            }
            Spacer(Modifier.width(12.dp))
            Txt(targetsText(ex, item.targets), Anek.strongBody, color = look.ink)
        }
    }
    plan.notes.take(2).forEach { Txt(it.message, Anek.body, Modifier.padding(top = 8.dp), color = look.soft) }
}
