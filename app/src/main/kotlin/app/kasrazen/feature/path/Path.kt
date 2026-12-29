package app.kasrazen.feature.path

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kasrazen.AppModel
import app.kasrazen.engine.Kasrazen.Node
import app.kasrazen.engine.model.ProgressPoint
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.rpg.DisciplineWindow
import app.kasrazen.engine.rpg.Rank
import app.kasrazen.engine.rpg.Rpg
import app.kasrazen.engine.rpg.Stat
import app.kasrazen.engine.rpg.Status
import app.kasrazen.feature.session.fmtIndex
import app.kasrazen.feature.session.targetsText
import app.kasrazen.feature.session.unitSuffix
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.Chip
import app.kasrazen.ui.kit.Crest
import app.kasrazen.ui.kit.FamilyMark
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Moonlight
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.SectionTitle
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.feature.figure.FigureStill
import app.kasrazen.feature.figure.RenderedMove
import app.kasrazen.ui.kit.SealTitle
import app.kasrazen.ui.kit.systemWindow
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.kit.rankField
import app.kasrazen.ui.kit.sentence
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import app.kasrazen.ui.theme.poster
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** Where you stand: strength rank vs XP level, tappable area scores, actionable goals, and every ladder. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PathPage(model: AppModel, onOpen: (String) -> Unit) {
    val program = model.program
    val day = model.today()
    val engine = model.engine
    val status = remember(program, day, engine) { model.status() }
    val report = remember(program, day) { engine.balance(program, day) }
    val rankGoal = remember(program, engine) { engine.rankGoal(program) }
    val discipline = remember(program, day, engine) { engine.disciplineWindow(program, day) }
    val isEstimate = program.questDays.isEmpty()

    var explain by remember { mutableStateOf(false) }
    var library by remember { mutableStateOf(false) }
    var selectedArea by remember { mutableStateOf<Stat?>(null) }

    Box {
        Page(topInset = false, band = {
            TopBand("Status", below = status.title ?: "Level ${status.level} · ${status.totalXp} XP") {
                IconAction(Ico.INFO, "What rank and level mean", { explain = true })
            }
        }) {
            RankTrack(status, isEstimate) { explain = true }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Attributes", Modifier.weight(1f))
                TextAction("3D skill archive", { library = true }, color = Kz.colors.arc)
            }
            Gap(Kz.s2)
            StatHex(status, { selectedArea = it })
            if (!isEstimate && report.focus.isNotEmpty()) {
                Gap(Kz.s5)
                Label("Working on")
                Gap(Kz.s2)
                report.focus.forEach { f ->
                    Row(Modifier.padding(vertical = Kz.s1)) {
                        Txt("—", Kz.type.body, Modifier.padding(end = Kz.s2), color = Kz.colors.inkSoft)
                        Txt(f.reason, Kz.type.body)
                    }
                }
            } else if (isEstimate) {
                Gap(Kz.s5)
                Txt("Starting estimates. Tap an attribute to see its exercises and unlock requirements.", Kz.type.body, color = Kz.colors.inkSoft)
            }

            Gap(Kz.s5)
            Row(verticalAlignment = Alignment.Bottom) {
                SectionTitle("Skills", Modifier.weight(1f))
                Txt("${program.slots.size}", Kz.type.mono, color = Kz.colors.inkSoft)
            }
            Gap(Kz.s2)
            Slot.entries.mapNotNull { program.slots[it] }.forEach { s ->
                val ex = model.catalog.ex(s.activeId)
                val path = remember(program, s.slot) { engine.path(program, s.slot) }
                val eta = remember(program, s.slot, day) { engine.eta(program, s.slot, day) }
                val slotIndex = remember(s, engine) { engine.progressIndex(s) }
                val nextStep = path.firstOrNull { it.second == Node.NEXT }?.first
                val unlockLine = when {
                    s.advanceReady && nextStep != null -> "Ready to move up to ${nextStep.name}"
                    s.advanceReady -> "Ready to move up"
                    s.chainComplete -> "Top of your current ladder"
                    nextStep != null && s.hi > 0 && s.targets.isNotEmpty() -> {
                        "Unlock ${nextStep.name} with ${s.targets.size} × ${s.hi}${unitSuffix(ex)}"
                    }
                    nextStep != null -> "Next up · ${nextStep.name}"
                    else -> null
                }
                Column(
                    Modifier.padding(bottom = Kz.s3).fillMaxWidth().clip(RoundedCornerShape(Kz.radius)).background(Kz.colors.key)
                        .clickable(onClickLabel = "About ${ex.name}") { onOpen(ex.id) }.padding(Kz.s4),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FamilyMark(ex.family)
                        Label(Words.slot(s.slot), fmtIndex(slotIndex), modifier = Modifier.weight(1f))
                        if (s.advanceReady) Chip("Ready to move up", accent = Kz.colors.accent(ex.family))
                        else if (eta != null) Label("${model.catalog.ex(eta.exerciseId).name} in ~${days(eta.days)}")
                    }
                    Gap(Kz.s2)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Txt(ex.name, Kz.type.title.copy(fontSize = Kz.type.title.fontSize * 1.05f), Modifier.weight(1f), maxLines = 2)
                        Txt(targetsText(ex, s.targets), Kz.type.mono, Modifier.padding(start = Kz.s3))
                    }
                    Gap(Kz.s3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ladder(path.map { it.second }, Kz.colors.accent(ex.family), Modifier.weight(1f))
                        if (s.history.size >= 2) Spark(s.history, Modifier.padding(start = Kz.s3).size(64.dp, 22.dp))
                    }
                    if (unlockLine != null) {
                        Gap(Kz.s2)
                        Txt(unlockLine, Kz.type.label, color = Kz.colors.inkSoft, maxLines = 2)
                    }
                }
            }
        }

        Sheet(library, { library = false }) {
            SealTitle("Skill archive")
            Gap(Kz.s3)
            Txt("View a 3D demonstration without changing your quest.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s3)
            RenderedMove.entries.forEach { move ->
                val ex = model.catalog.ex(move.exerciseId)
                Rule()
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                    library = false
                    onOpen(ex.id)
                }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    FigureStill(ex, Modifier.size(60.dp, 50.dp))
                    Column(Modifier.weight(1f).padding(horizontal = Kz.s3)) {
                        Txt(ex.name, Kz.type.bodyStrong)
                        Label(Words.tier(ex.tier), if (model.engine.canDo(ex)) "" else "Outside your setup")
                    }
                    Icon(Ico.CHEVRON, tint = Kz.colors.arc)
                }
            }
        }
        RankSheet(explain, status, rankGoal = rankGoal, isEstimate = isEstimate, discipline = discipline) { explain = false }
        AreaSheet(
            stat = selectedArea,
            model = model,
            status = status,
            discipline = discipline,
            day = day,
            onDismiss = { selectedArea = null },
            onOpen = { id -> selectedArea = null; onOpen(id) },
        )
    }
}

/** Drill-down for a tapped area score: exact score, contributing moves, history change, and next step. */
@Composable
private fun AreaSheet(
    stat: Stat?,
    model: AppModel,
    status: Status,
    discipline: DisciplineWindow,
    day: Int,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Sheet(stat != null, onDismiss) {
        val st = stat ?: return@Sheet
        val score = status.stats[st] ?: 0
        Row(verticalAlignment = Alignment.Bottom) {
            Txt(sentence(st.label), Kz.type.headline, Modifier.weight(1f))
            Txt("$score / 999", Kz.type.title, color = Kz.colors.inkSoft)
        }
        Gap(Kz.s2)
        Bar(score / 999f, height = 6.dp)
        Gap(Kz.s4)
        if (st == Stat.DIS) {
            Txt("${discipline.done} of ${discipline.planned} planned sessions in the last ${discipline.days} days.", Kz.type.body)
            Gap(Kz.s2)
            Txt("Missing a day never lowers your rank or XP.", Kz.type.label, color = Kz.colors.inkSoft)
            return@Sheet
        }
        val slots = remember(model.program, st) { Rpg.slotsForStat(model.program, st) }
        if (slots.isEmpty()) {
            Txt("No active movements in this area yet.", Kz.type.body, color = Kz.colors.inkSoft)
            return@Sheet
        }
        Txt(if (model.program.questDays.isEmpty()) "Starting scores from setup. Log a session to record real changes." else "Contributing movements from your current ladders.", Kz.type.label, color = Kz.colors.inkSoft)
        Gap(Kz.s3)
        Rule()
        slots.forEach { s ->
            val ex = model.catalog.ex(s.activeId)
            val idx = remember(s, model.engine) { model.engine.progressIndex(s) }
            val path = remember(model.program, s.slot) { model.engine.path(model.program, s.slot) }
            val next = path.firstOrNull { it.second == Node.NEXT }?.first
            val eta = remember(model.program, s.slot, day) { model.engine.eta(model.program, s.slot, day) }
            val deltaText = if (s.history.size >= 2) {
                val first = s.history.first()
                val diff = s.history.last().index - first.index
                val sign = if (diff >= 0f) "+" else ""
                "$sign${fmtIndex(diff)} since day ${first.day}"
            } else {
                "No logged trend yet"
            }
            val nextLine = when {
                s.advanceReady && next != null -> "Ready to move up to ${next.name}"
                s.chainComplete -> "Top of your current ladder"
                next != null && eta != null -> "Next: ${next.name} (~${days(eta.days)})"
                next != null && s.hi > 0 && s.targets.isNotEmpty() -> "Next: ${next.name} · hit ${s.targets.size} × ${s.hi}${unitSuffix(ex)}"
                next != null -> "Next: ${next.name}"
                else -> "Keep building ${targetsText(ex, s.targets)}"
            }
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "About ${ex.name}") { onOpen(ex.id) }.padding(vertical = Kz.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FamilyMark(ex.family)
                        Txt(ex.name, Kz.type.bodyStrong, maxLines = 1)
                    }
                    Gap(Kz.s1)
                    Label(Words.slot(s.slot), "index ${fmtIndex(idx)}", deltaText)
                    Txt(nextLine, Kz.type.label, color = Kz.colors.inkSoft, maxLines = 2)
                }
                Txt(targetsText(ex, s.targets), Kz.type.mono, Modifier.padding(horizontal = Kz.s2))
                Icon(Ico.NEXT, tint = Kz.colors.inkSoft, size = 18.dp)
            }
            Rule()
        }
    }
}

fun days(d: Int) = when {
    d < 14 -> "$d d"
    d < 60 -> "${(d + 3) / 7} wk"
    else -> "${(d + 15) / 30} mo"
}

/** Inspecting a tier never changes the earned rank. Thresholds come from the engine. */
@Composable
private fun RankTrack(status: Status, estimate: Boolean, onExplain: () -> Unit) {
    val c = Kz.colors
    var preview by remember(status.rank) { mutableStateOf(status.rank) }
    val current = preview == status.rank
    val next = status.rank.next
    val target = if (current) next else preview
    val hint = when {
        current && estimate -> "Starting rank"
        current -> "Current rank"
        preview < status.rank -> "Lower rank"
        else -> "Rank preview"
    }
    Column(Modifier.fillMaxWidth().rankField().padding(14.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "How strength rank works", onClick = onExplain)
            .padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Crossfade(preview, animationSpec = tween(if (Kz.reduceMotion) 0 else 180), label = "rank preview") { rank ->
                Crest(rank, Modifier.size(104.dp, 84.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Txt("$hint ${preview.name}", Kz.type.title, color = Color.White)
                if (current) {
                    Txt(next?.let { "${(status.rankProgress * 100).toInt()}% to rank ${it.name}" } ?: "Top rank", Kz.type.bodyStrong, color = c.band)
                } else {
                    Txt("Your rank · ${status.rank.name}", Kz.type.bodyStrong, color = c.band)
                }
                Txt(if (target == null) "Index ${fmtIndex(status.index)}" else
                    "Index ${fmtIndex(status.index)} · ${target.name} starts at ${fmtIndex(target.minIndex)}",
                    Kz.type.label, color = Moonlight)
            }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Rank.entries.forEach { rank ->
                val selected = rank == preview
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (selected) c.band else Color.White.copy(alpha = .08f))
                    .selectable(selected, role = Role.Tab) { preview = rank }
                    .semantics { contentDescription = "Rank ${rank.name}, strength index ${fmtIndex(rank.minIndex)}" },
                    contentAlignment = Alignment.Center) {
                    Txt(rank.name, poster(26), color = if (selected) c.onBand else Moonlight)
                }
            }
        }
    }
}

/** Scores are the interaction targets. Keep their labels in Compose for accessibility. */
@Composable
private fun StatHex(s: Status, onArea: (Stat) -> Unit) {
    val c = Kz.colors
    val stats = Stat.entries
    val ceiling = ceil(((s.stats.values.maxOrNull() ?: 0) * 1.12f).coerceAtLeast(50f) / 25f) * 25f
    val large = LocalDensity.current.fontScale > 1.2f
    BoxWithConstraints(Modifier.fillMaxWidth().systemWindow(c.isDark).padding(14.dp)) {
        val compact = maxWidth < 304.dp || large
        Column {
            Box(Modifier.fillMaxWidth()) {
                val graphHeight = if (compact) 184.dp else 268.dp
                val radius = if (compact) 63.dp else 78.dp
                Canvas(Modifier.fillMaxWidth().height(graphHeight).semantics {
                    contentDescription = "Stats chart. Outer edge at ${ceiling.toInt()} points."
                }) {
                    val rad = radius.toPx()
                    fun point(i: Int, pct: Float): Offset {
                        val angle = -PI / 2 + i * PI / 3
                        return center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * rad * pct
                    }
                    fun polygon(radius: (Int) -> Float) = Path().apply {
                        for (i in stats.indices) {
                            val p = point(i, radius(i))
                            if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                        }
                        close()
                    }
                    for (k in 1..4) drawPath(polygon { k / 4f }, c.keyEdge, style = Stroke(1.dp.toPx()))
                    stats.indices.forEach { i -> drawLine(c.keyEdge, center, point(i,1f), 1.dp.toPx()) }
                    fun fraction(i: Int) = (s.stats[stats[i]] ?: 0) / ceiling
                    val shape = polygon(::fraction)
                    drawPath(shape, c.arc.copy(alpha = .22f))
                    drawPath(shape, c.arc, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
                    stats.forEachIndexed { i, st ->
                        val tip = point(i,1f)
                        if (st in s.stats) {
                            drawCircle(c.arc, 3.dp.toPx(), point(i,fraction(i)))
                            drawCircle(c.key, 1.dp.toPx(), point(i,fraction(i)))
                        }
                        if (i != 0 && i != 3) {
                            val dir = if (tip.x > center.x) 1f else -1f
                            drawLine(c.keyEdge, tip, Offset(tip.x + 6.dp.toPx()*dir, tip.y), 1.dp.toPx())
                        }
                    }
                }
                stats.forEachIndexed { i, st ->
                    val score = s.stats[st]
                    val align = when (i) {
                        0 -> Alignment.TopCenter
                        3 -> Alignment.BottomCenter
                        1, 2 -> Alignment.CenterEnd
                        else -> Alignment.CenterStart
                    }
                    val shift = when (i) { 1, 5 -> -radius / 2; 2, 4 -> radius / 2; else -> 0.dp }
                    Column(Modifier.align(align).offset(y = shift)
                        .width(if (compact) 58.dp else 74.dp)
                        .heightIn(min = if (compact) 24.dp else 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !compact && score != null, role = Role.Button,
                            onClickLabel = "Details for ${st.label}") { onArea(st) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Txt(if (compact) st.name else st.label, Kz.type.label.copy(fontSize = if (compact) 10.sp else 12.sp), color = c.inkSoft)
                        if (!compact) Row(verticalAlignment = Alignment.CenterVertically) {
                            Txt(score?.toString() ?: "Off", if (score != null) Kz.type.mono else Kz.type.label, color = if (score == null) c.inkSoft else c.ink)
                            if (score != null) Icon(Ico.CHEVRON, size = 14.dp, tint = c.arc)
                        }
                    }
                }
            }
            if (compact) {
                Gap(Kz.s2)
                stats.forEach { st ->
                    val score = s.stats[st]
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .clickable(enabled = score != null, role = Role.Button,
                            onClickLabel = "Details for ${st.label}") { onArea(st) },
                        verticalAlignment = Alignment.CenterVertically) {
                        Txt(st.label, Kz.type.label, Modifier.weight(1f), color = c.inkSoft)
                        Txt(score?.toString() ?: "Off", Kz.type.mono)
                        if (score != null) Icon(Ico.CHEVRON, tint = c.arc, size = 16.dp)
                    }
                }
            }
        }
    }
}

/** One mark per step: filled = done, the coloured one pulses = now, outlined = next, faint = later. */
@Composable
fun Ladder(nodes: List<Node>, accent: Color, modifier: Modifier = Modifier, unit: Dp = 10.dp) {
    val pulse = if (Kz.reduceMotion) 1f else {
        val t = rememberInfiniteTransition(label = "now")
        t.animateFloat(0.85f, 1.15f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse").value
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        nodes.forEach { n ->
            when (n) {
                Node.DONE -> Box(Modifier.size(unit).background(Kz.colors.ink, RoundedCornerShape(3.dp)))
                Node.CURRENT -> Box(
                    Modifier.size(unit * 1.6f).graphicsLayer { scaleX = pulse; scaleY = pulse }
                        .background(accent, RoundedCornerShape(4.dp)).border(1.5.dp, Kz.colors.ink, RoundedCornerShape(4.dp)),
                )
                Node.NEXT -> Box(Modifier.size(unit).border(1.5.dp, Kz.colors.ink, RoundedCornerShape(3.dp)))
                Node.LOCKED -> Box(Modifier.size(unit * 0.5f).background(Kz.colors.faint, CircleShape))
            }
        }
    }
}

/** Progress index over time, as a tiny line. */
@Composable
fun Spark(points: List<ProgressPoint>, modifier: Modifier = Modifier) {
    val ink = Kz.colors.ink
    val dot = Kz.colors.band
    Canvas(modifier) {
        val d0 = points.first().day; val d1 = points.last().day
        val lo = points.minOf { it.index }; val hi = points.maxOf { it.index }
        val span = (hi - lo).coerceAtLeast(0.5f)
        fun p(pt: ProgressPoint) = Offset(
            if (d1 == d0) size.width else (pt.day - d0) / (d1 - d0).toFloat() * size.width,
            size.height - (pt.index - lo) / span * size.height,
        )
        val path = Path().apply { points.forEachIndexed { i, pt -> val o = p(pt); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
        drawPath(path, ink, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(dot, 3.5.dp.toPx(), p(points.last()))
        drawCircle(ink, 3.5.dp.toPx(), p(points.last()), style = Stroke(1.dp.toPx()))
    }
}
