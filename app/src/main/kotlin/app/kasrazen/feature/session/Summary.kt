package app.kasrazen.feature.session

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.Ui
import app.kasrazen.engine.model.Change
import app.kasrazen.engine.model.ChangeKind
import app.kasrazen.engine.model.SlotState
import app.kasrazen.engine.schedule.DayRing
import app.kasrazen.feature.run.Route
import app.kasrazen.feature.run.Track
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.Bar
import app.kasrazen.ui.kit.navyCard
import app.kasrazen.ui.kit.Confetti
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.RankBadge
import app.kasrazen.ui.kit.RingResult
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.delay

/** The end of a workout: how much of today is done, and exactly what each move becomes next time, and why. */
@Composable
fun Summary(model: AppModel, s: Ui.Summary) {
    BackHandler { model.home() }
    val gain = s.outcome.xp
    val f = feel
    val ring = remember(s) { DayRing(s.results.sumOf { r -> r.sets.count { it.done > 0 } }.coerceAtMost(s.plan.items.sumOf { it.sets }), s.plan.items.sumOf { it.sets }) }
    val still = Kz.reduceMotion
    LaunchedEffect(s) {
        if (!still) delay(500)
        if (gain?.levelUp == true || gain?.rankUp == true) f?.levelUp() else f?.confirm()
    }
    val trained = s.outcome.state.let { st -> (st.slots.values + st.parked.values).filter { x -> s.plan.items.any { it.slot == x.slot } }.distinctBy { it.slot } }
    val (logged, untouched) = trained.partition { st -> s.results.any { it.slot == st.slot } }

    Confetti(ring.full && !still) {
        Page(bottom = { KeyButton("Done", { model.home() }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 60.dp) }) {
            Gap(Kz.s4)
            RingResult(ring, "+${gain?.total ?: 0} XP, ${s.minutes} min")
            Gap(Kz.s4)
            Txt(when {
                ring.full -> "Full. Rest now."
                ring.goalMet -> "Goal met, a little room left."
                else -> "Saved. Go on any time today."
            }, Kz.type.headline, Modifier.fillMaxWidth(), align = TextAlign.Center)

            if (gain?.rankUp == true || gain?.levelUp == true) {
                Gap(Kz.s4)
                Row(Modifier.fillMaxWidth().background(Kz.colors.key, RoundedCornerShape(28.dp)).padding(Kz.s3), verticalAlignment = Alignment.CenterVertically) {
                    if (gain.rankUp) RankBadge(s.after.rank, 64.dp, Modifier.padding(end = Kz.s4))
                    Column(Modifier.weight(1f).padding(horizontal = if (gain.rankUp) 0.dp else Kz.s1)) {
                        Txt(if (gain.rankUp) "You're rank ${s.after.rank.name} now" else "Level ${s.after.level}", Kz.type.title)
                        Txt(if (gain.rankUp) "Because you got stronger." else "For turning up.", Kz.type.body, color = Kz.colors.inkSoft)
                    }
                }
            }

            s.track?.let { Ran(it, s.runSeconds) }

            Gap(Kz.s4)
            Heading("Next time")
            logged.forEachIndexed { i, st -> if (i > 0) Rule(); NextTime(model, st, s.outcome.changes.filter { it.slot == st.slot }) }
            if (untouched.isNotEmpty()) {
                Gap(Kz.s4)
                Heading("Left for later")
                untouched.forEachIndexed { i, st -> if (i > 0) Rule(); NextTime(model, st, emptyList()) }
            }
            if (s.results.any { r -> r.sets.any { it.pain } }) {
                Gap(Kz.s4)
                Txt("Sharp or lasting pain needs a doctor, not a lighter set.", Kz.type.body, color = Kz.colors.danger)
            }
        }
    }
}

/** A measured run: the route, how far, how fast, and each kilometre. */
@Composable
private fun Ran(track: Track, seconds: Int) {
    val c = Kz.colors
    fun time(s: Int) = "%d:%02d".format(s / 60, s % 60)
    Gap(Kz.s4)
    if (track.fixes.size > 1) { Route(track, Modifier.fillMaxWidth().height(200.dp).navyCard().padding(28.dp)); Gap(Kz.s4) }
    Row(Modifier.fillMaxWidth()) {
        listOfNotNull("%.2f km".format(track.metres / 1000) to "Distance", Track.pace(track.metres, seconds)?.let { time(it) to "Per km" }, time(seconds) to "Time").forEach { (n, name) ->
            Column(Modifier.weight(1f)) { Txt(n, Kz.type.title); Txt(name, Kz.type.label, color = c.inkSoft) }
        }
    }
    val laps = track.splits.mapIndexed { i, at -> at - (track.splits.getOrNull(i - 1) ?: 0) }
    if (laps.isNotEmpty()) {
        Gap(Kz.s2)
        val slow = laps.max()
        laps.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("${i + 1} km", Kz.type.bodyStrong, Modifier.width(56.dp))
                Bar(s / slow.toFloat(), Modifier.weight(1f), color = if (s == laps.min()) c.primary else c.ink)
                Txt(time(s), Kz.type.mono, Modifier.width(56.dp), align = TextAlign.End)
            }
        }
    }
}

/** One move: its next targets on the right, and the reason under its name. */
@Composable
private fun NextTime(model: AppModel, st: SlotState, changes: List<Change>) {
    val ex = model.catalog.ex(st.activeId)
    val targets = if (st.standInId != null && st.standInTargets.isNotEmpty()) st.standInTargets else st.targets
    val why = changes.firstOrNull()?.let(::reason)
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = Kz.s2), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = Kz.s3)) {
            Txt(ex.name, Kz.type.bodyStrong)
            if (why != null) Txt(why, Kz.type.label, color = Kz.colors.inkSoft)
        }
        Txt(targetsText(ex, targets), Kz.type.mono)
    }
}

/** The engine's note without the name and the numbers, which are already in the row. */
internal fun reason(c: Change): String = when {
    c.kind == ChangeKind.TARGET_UP && c.message.endsWith("next time.") -> "You hit every set."
    c.kind == ChangeKind.CALIBRATED && ", " in c.message -> "Set from what you did today."
    else -> c.message.substringAfter(": ").replaceFirstChar(Char::uppercase)
}
