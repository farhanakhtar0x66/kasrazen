package app.kasrazen.feature.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kasrazen.data.Pick
import app.kasrazen.engine.model.Exercise
import app.kasrazen.engine.schedule.Area
import app.kasrazen.engine.schedule.SessionPlan
import app.kasrazen.feature.figure.AthleteLoop
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.theme.Anek
import app.kasrazen.ui.theme.Look
import app.kasrazen.ui.theme.Txt

/** One thing to do today instead of the planned workout. */
internal class Other(val pick: Pick, val minutes: Int?)

/** What to do today: the planned workout, ready to start, or something else. */
@Composable
internal fun Choose(plan: SessionPlan, showing: Exercise?, reason: String, others: List<Other>, picked: Pick?, start: @Composable () -> Unit,
    onMoves: () -> Unit, onPick: (Pick) -> Unit, onClose: () -> Unit) {
    val look = Look.current
    BackHandler(onBack = onClose)
    // Takes every touch, so none reach Home underneath.
    BoxWithConstraints(Modifier.fillMaxSize().background(look.paper).pointerInput(Unit) { detectTapGestures { } }) {
        val scale = LocalDensity.current.fontScale
        val tight = maxHeight < 640.dp || scale > 1.3f
        Column(
            Modifier.fillMaxSize().then(if (tight) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .statusBarsPadding().navigationBarsPadding().padding(start = GUTTER, end = GUTTER, top = 8.dp, bottom = 12.dp),
        ) {
            Box((if (tight) Modifier.height((360 + 110 * (scale - 1f).coerceAtLeast(0f)).dp) else Modifier.weight(1f)).fillMaxWidth().clip(CardShape)) {
                DayCard(null, { m -> if (showing != null) AthleteLoop(showing, playing = true, m) }, words = 0.dp) {
                    Title(if (plan.items.isEmpty()) "No workout" else workoutName(plan.items.map { it.slot }), Ico.DOWN, "Show the moves", onMoves)
                    Txt(reason, Anek.strongBody, Modifier.background(Color.White.copy(alpha = .12f), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White)
                    start()
                }
                IconAction(Ico.BACK, "Back", onClose, Modifier.padding(start = 8.dp, top = 8.dp), tint = Color.White)
            }
            Txt("Or something else", Anek.strongBody, Modifier.padding(top = 20.dp, bottom = 4.dp).semantics { heading() }, color = look.soft)
            others.forEachIndexed { i, o ->
                val (icon, name) = when (o.pick) { Pick.RUN -> Ico.FIGURE to "Run"; Pick.SWIM -> Ico.POOL to "Swim"; Pick.REST -> Ico.BED to "Rest" }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp)
                        // A line between rows, starting under the words.
                        .drawBehind { if (i > 0) drawLine(look.line, Offset(64.dp.toPx(), 0f), Offset(size.width, 0f), 1.dp.toPx()) }
                        .clickable(role = Role.Button) { onPick(o.pick) }.semantics { selected = o.pick == picked },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(Modifier.size(48.dp).background(look.fill, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Icon(icon, tint = look.ink) }
                    Txt(name, Anek.row, Modifier.weight(1f), color = look.ink)
                    if (o.pick == picked) Icon(Ico.CHECK, tint = look.redText)
                    else if (o.minutes != null) Txt("${o.minutes} min", Anek.body, color = look.soft)
                }
            }
        }
        // Scrolled content never collides with the clock.
        if (tight) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(look.paper))
    }
}

/** Why this workout, in a few words. */
internal fun reason(behind: Area?, planned: Set<Area>, isNew: Boolean, doneThisWeek: Int, perWeek: Int): String = when {
    isNew -> "Finds your starting level"
    behind != null && behind in planned -> when (behind) {
        Area.UPPER -> "Upper body is behind this week"
        Area.LEGS -> "Legs are behind this week"
        Area.CORE -> "Core is behind this week"
    }
    doneThisWeek < perWeek -> "Day ${doneThisWeek + 1} of $perWeek this week"
    else -> "Extra this week"
}
