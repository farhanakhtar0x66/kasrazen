package app.kasrazen.feature.you

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.kit.Segmented
import app.kasrazen.ui.kit.NumberSlider
import app.kasrazen.ui.kit.Heading
import app.kasrazen.feature.fuel.Field
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.DisciplineStart
import app.kasrazen.engine.model.Body
import app.kasrazen.engine.model.Change
import app.kasrazen.feature.figure.AthletePreview
import app.kasrazen.engine.model.Goal
import app.kasrazen.engine.model.Limitation
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.Sex
import app.kasrazen.engine.model.Slot
import app.kasrazen.engine.model.Track
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Choice
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Stepper
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlin.math.roundToInt

/**
 * Everything onboarding asked, editable later: gear, sore spots, extra paths, goal, body, name.
 * Saving fits the running plan to the new setup (nothing is reset); what moved is listed after.
 */
@Composable
fun Setup(model: AppModel, onClose: () -> Unit) {
    val start = remember { model.saved.profile ?: Profile() }
    var name by remember { mutableStateOf(start.name) }
    var goal by remember { mutableStateOf(start.goal) }
    var gear by remember { mutableStateOf(start.equipment.toList()) }
    val sore = remember { mutableStateListOf<Limitation>().apply { addAll(start.limitations) } }
    val tracks = remember { mutableStateListOf<Track>().apply { addAll(start.tracks - Track.STRENGTH) } }
    var bodyOn by remember { mutableStateOf(start.body.age != null || start.body.heightCm != null) }
    var age by remember { mutableIntStateOf(start.body.age ?: 25) }
    var sex by remember { mutableStateOf(start.body.sex) }
    var height by remember { mutableIntStateOf(start.body.heightCm?.toInt() ?: 170) }
    var weight by remember { mutableIntStateOf(start.body.weightKg?.roundToInt() ?: 70) }
    var fatKnown by remember { mutableStateOf(start.body.bodyFatPct != null) }
    var fat by remember { mutableIntStateOf((start.body.bodyFatPct ?: start.body.bodyFat ?: 20f).toInt()) }
    var muscle by remember { mutableStateOf(start.body.muscle) }
    val levels = remember { mutableStateMapOf<Slot, Int>() }
    var result by remember { mutableStateOf<List<Change>?>(null) }

    fun draft() = start.copy(
        name = name.trim(),
        goal = goal,
        equipment = gear.toSet(),
        limitations = sore.toSet(),
        tracks = setOf(Track.STRENGTH) + tracks,
        body = if (bodyOn) start.body.copy(age = age, sex = sex, heightCm = height.toFloat(), weightKg = start.body.weightKg?.takeIf { it.roundToInt() == weight } ?: weight.toFloat(),
            bodyFatPct = if (fatKnown) fat.toFloat() else null, muscle = muscle) else Body(),
    )
    val p = draft()
    val program = model.program
    // Paths that are brand new (never trained, not parked) need a starting point.
    val fresh = remember(p.tracks, p.equipment, p.limitations) {
        p.enabledSlots().filter { !it.strength && it !in program.slots && it !in program.parked }
            .associateWith { model.engineFor(p).disciplineLadder(it) }.filterValues { it.isNotEmpty() }
    }

    BackHandler { onClose() }
    result?.let { changes -> Done(changes, onClose); return }

    Page(topInset = false, band = { TopBand("Your setup", onClose) }, bottom = {
        KeyButton("Save changes", {
            result = model.applySetup(draft(), fresh.keys.associateWith { DisciplineStart(levels[it] ?: 0) })
        }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, enabled = p != start, height = 60.dp)
    }) {
        Field("What should we call you?", name, { name = it }, number = false, max = 24)

        Section("Also train", "Strength is always in")
        Picks {
            Words.pickableTracks.forEach { t ->
                val (title, s) = Words.track(t)
                Choice(title, t in tracks, { tracks.toggle(t) }, sub = s)
                // A new path asks where to start, right under its switch.
                if (t in tracks) fresh.filterKeys { slotTrack(it) == t }.forEach { (slot, ladder) ->
                    val options = (0..4).map { (it * ladder.lastIndex) / 4 }.distinct()
                    Column(Modifier.padding(start = Kz.s4), verticalArrangement = Arrangement.spacedBy(Kz.s2)) {
                        Label(Words.slot(slot), "where are you at?")
                        options.forEachIndexed { n, idx ->
                            Choice(ladder[idx].name, (levels[slot] ?: 0) == idx, { levels[slot] = idx },
                                sub = if (n == 0) "Start from the beginning" else "Step ${idx + 1} of ${ladder.size}")
                        }
                    }
                }
            }
        }

        Section("Gear")
        EquipmentPicks(gear) { gear = it }

        Section("Sore spots", "Moves that load these are left out")
        Picks { Limitation.entries.forEach { l -> Choice(Words.limitation(l), l in sore, { sore.toggle(l) }) } }

        Section("Goal", "Changes the rep ranges")
        Picks {
            Goal.entries.forEach { g ->
                val (t, s) = Words.goal(g)
                Choice(t, goal == g, { goal = g }, sub = s)
            }
        }

        Section("Body", "Optional")
        Picks {
            Choice("Use my body details", bodyOn, { bodyOn = !bodyOn })
            if (bodyOn) {
                AthletePreview(p.body, Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(28.dp)))
                Segmented(listOf(Sex.FEMALE to "Female", Sex.MALE to "Male", Sex.UNSPECIFIED to "Not saying"), sex, { sex = it }, says = "Sex")
                NumberSlider("Age", age, 13..95, "years") { age = it }
                NumberSlider("Height", height, 120..220, "cm") { height = it; weight = weight.coerceIn(Body.weights(it)) }
                NumberSlider("Weight", weight, Body.weights(height), "kg") { weight = it }
                Txt("Muscle", Kz.type.bodyStrong)
                Segmented(listOf("-" to "Slight", "" to "Average", "+" to "Strong"), when (muscle) { -1f -> "-"; 1f -> "+"; else -> "" }, { muscle = when (it) { "-" -> -1f; "+" -> 1f; else -> null } }, says = "Muscle")
                Choice("I know my body fat", fatKnown, { fatKnown = !fatKnown })
                if (fatKnown) NumberSlider("Body fat", fat, 4..60, "%") { fat = it }
            }
        }
        Gap(Kz.s5)
    }
}

/** After saving: what moved, so nothing changes behind the user's back. */
@Composable
private fun Done(changes: List<Change>, onClose: () -> Unit) {
    Page(bottom = { KeyButton("Done", onClose, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 60.dp) }) {
        Gap(Kz.s4)
        Txt("Saved", Kz.type.headline)
        Txt(if (changes.isEmpty()) "Nothing in your plan had to change." else "Here's what changed in your plan.", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s4)
        changes.forEachIndexed { i, c ->
            if (i > 0) Rule()
            Column(Modifier.fillMaxWidth().padding(vertical = Kz.s3)) {
                Txt(Words.slot(c.slot), Kz.type.bodyStrong)
                Txt(c.message, Kz.type.body, color = Kz.colors.inkSoft)
            }
        }
    }
}

@Composable
private fun Section(title: String, sub: String? = null) {
    Gap(Kz.s3)
    Heading(title)
    if (sub != null) { Txt(sub, Kz.type.body, color = Kz.colors.inkSoft); Gap(Kz.s2) }
}

@Composable
private fun Picks(content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(Kz.s2)) { content() }

private fun slotTrack(s: Slot): Track? = when (s) {
    Slot.RUN -> Track.RUN
    Slot.SPRINT, Slot.PLYO -> Track.SPRINT
    Slot.SWIM -> Track.SWIM
    Slot.MARTIAL -> Track.MARTIAL
    Slot.ACRO -> Track.ACRO
    Slot.GRIP -> Track.GRIP
    else -> null
}

private fun <T> MutableList<T>.toggle(x: T) { if (x in this) remove(x) else add(x) }
