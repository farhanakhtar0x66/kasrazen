package app.kasrazen.feature.you

import androidx.compose.runtime.collectAsState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.model.Aggressiveness
import app.kasrazen.engine.model.Profile
import app.kasrazen.engine.model.SessionLog
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.KeyCap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Your settings, your history, and your data. Changes apply from the next session. */
@Composable
fun YouPage(model: AppModel, dark: Boolean, onToggleDark: () -> Unit, onEditSetup: () -> Unit = {}) {
    val p = model.saved.profile ?: Profile()
    fun set(f: Profile.() -> Profile) = model.updateProfile(p.f())
    var confirmReset by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val sessions by produceState(emptyList<SessionLog>(), model.saved.lastSessionAt) { value = model.sessions() }

    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            note = runCatching {
                val text = model.exportAll()
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.encodeToByteArray()) } }
            }.fold({ "Saved. Keep that file somewhere safe." }, { "Couldn't write that file. Try another spot." })
        }
    }
    val csvTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            note = runCatching {
                val text = model.fuel.csv()
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.encodeToByteArray()) } }
            }.fold({ "Food log saved as a spreadsheet file." }, { "Couldn't write that file. Try another spot." })
        }
    }
    val loadFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            note = if (text != null && model.importAll(text)) "Restored." else "That file isn't a Kasrazen backup. Nothing changed."
        }
    }

    Box {
        Page(topInset = false) {
            Txt(p.name.ifEmpty { "You" }, Kz.type.display, maxLines = 1)
            Label("${sessions.size} sessions logged")
            Gap(Kz.s5)

            Label("Your setup")
            Gap(Kz.s1)
            Rule()
            SetupSummary(p)
            KeyButton("Change setup", onEditSetup, Modifier.fillMaxWidth(), height = 48.dp, icon = Ico.PEN)
            Txt("Gear, sore spots, running, swimming and the other paths, goal, body. Your progress stays.", Kz.type.label, color = Kz.colors.inkSoft,
                modifier = Modifier.padding(top = Kz.s2))
            Gap(Kz.s5)

            Label("Reminders")
            Gap(Kz.s2)
            ReminderPicker(model.saved.reminder) { model.setReminder(it) }
            Gap(Kz.s5)

            Label("Schedule")
            Gap(Kz.s1)
            Rule()
            Setting("Days a week", p.daysPerWeek, 2..6) { set { copy(daysPerWeek = it) } }
            Setting("Minutes a session", p.minutesPerSession, 15..90, step = 5) { set { copy(minutesPerSession = it) } }
            Setting("Most exercises", p.maxExercises, 3..10) { set { copy(maxExercises = it) } }
            Setting("Sets each", p.setsPerExercise, 2..5, sub = "for new exercises") { set { copy(setsPerExercise = it) } }

            Gap(Kz.s5)
            Label("How fast to push")
            Gap(Kz.s2)
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                listOf(Aggressiveness.CONSERVATIVE to "Slow", Aggressiveness.STANDARD to "Normal", Aggressiveness.AGGRESSIVE to "Fast").forEach { (a, name) ->
                    KeyButton(name, { set { copy(aggressiveness = a) } }, Modifier.weight(1f), height = 48.dp,
                        accent = if (p.aggressiveness == a) Kz.colors.push else null)
                }
            }

            Gap(Kz.s5)
            Label("Plan")
            Gap(Kz.s1)
            Rule()
            Column {
                Toggle("Warm-up first", p.warmup, { set { copy(warmup = !warmup) } })
                Toggle("Move up on its own", p.autoAdvance, { set { copy(autoAdvance = !autoAdvance) } }, sub = "Turn off to be asked first")
                Toggle("Extra work for weak spots", p.balanceFocus, { set { copy(balanceFocus = !balanceFocus) } }, sub = "Never holds the strong ones back")
                Toggle("Supersets when short on time", p.supersets, { set { copy(supersets = !supersets) } }, sub = "Push and pull back to back")
                Toggle("Rest lock", model.saved.restLock, { model.setRestLock(!model.saved.restLock) },
                    sub = "Next quest opens ${AppModel.RECOVERY_HOURS} h after the last. You can still skip it")
            }

            Gap(Kz.s5)
            Label("Phone")
            Gap(Kz.s1)
            Rule()
            Column {
                Toggle("Voice coach", model.saved.voiceCoach, { model.setVoiceCoach(!model.saved.voiceCoach) },
                    sub = "Reads the form out loud for each new exercise")
                Toggle("Vibration", model.saved.haptics, { model.setFeel(haptics = !model.saved.haptics) })
                Toggle("Sounds", model.saved.sound, { model.setFeel(sound = !model.saved.sound) }, sub = "Only when the phone can't vibrate")
                Toggle("Dark theme", dark, onToggleDark)
            }

            Gap(Kz.s5)
            Label("History")
            Gap(Kz.s1)
            Rule()
            if (sessions.isEmpty()) Txt("Nothing yet. Your first session shows up here.", Kz.type.body, Modifier.padding(vertical = Kz.s3), color = Kz.colors.inkSoft)
            sessions.takeLast(10).asReversed().forEach { s -> HistoryRow(model, s) }

            Gap(Kz.s5)
            Label("Your data")
            Gap(Kz.s2)
            Txt("Everything lives on this phone, food log included. Back it up to a file before you switch phones.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s3)
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
                KeyButton("Back up", { saveTo.launch("kasrazen-${LocalDate.now()}.json") }, Modifier.weight(1f), height = 48.dp)
                KeyButton("Restore", { confirmRestore = true }, Modifier.weight(1f), height = 48.dp)
            }
            Gap(Kz.s3)
            KeyButton("Export food log (CSV)", { csvTo.launch("kasrazen-food-${LocalDate.now()}.csv") }, Modifier.fillMaxWidth(), height = 48.dp)
            note?.let { Gap(Kz.s2); Txt(it, Kz.type.body) }

            Gap(Kz.s5)
            PhotoSettings(model)

            Gap(Kz.s5)
            Rule()
            TextAction("Start over", { confirmReset = true }, color = Kz.colors.danger)
            Rule()

            Gap(Kz.s5)
            Label("Credits")
            Gap(Kz.s2)
            Txt(
                "Progressions from the r/bodyweightfitness sheet by u/shellerik. Skill tree idea from u/KNightNox. Videos belong to their creators.",
                Kz.type.body, color = Kz.colors.inkSoft,
            )
            Gap(Kz.s2)
            Txt(
                "Food data: USDA FoodData Central, the Indian Nutrient Databank (Jaacks et al.) and Open Food Facts (ODbL). " +
                    "The plate recognizer learned from the Khana dataset (Prabhu et al.), the Food Portion Benchmark (ISSAI, CC BY-NC 4.0) " +
                    "and Wikimedia Commons photos. Khana and FPB allow non-commercial use only, so Kasrazen is free.",
                Kz.type.body, color = Kz.colors.inkSoft,
            )
            Gap(Kz.s2)
            Txt("Not medical advice. If something hurts (sharp, not just hard), stop.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s4)
            Label("Kasrazen", "v" + remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() })
        }
        Sheet(confirmRestore, { confirmRestore = false }) {
            Txt("Restore a backup?", Kz.type.headline)
            Gap(Kz.s2)
            Txt("Whatever's on this phone now gets replaced by the file you pick.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s5)
            HoldButton("Hold to pick a file", { confirmRestore = false; loadFrom.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
        }
        Sheet(confirmReset, { confirmReset = false }) {
            Txt("Start over?", Kz.type.headline)
            Gap(Kz.s2)
            Txt("Wipes your rank, level and plan, then asks the questions again. Your workout history stays.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s5)
            HoldButton("Hold to start over", { confirmReset = false; model.startOver() }, accent = Kz.colors.danger)
        }
    }
}

/** One line per part of the setup, so it's clear what "Change setup" covers. */
@Composable
private fun SetupSummary(p: Profile) {
    val rows = listOf(
        "Paths" to (listOf("Strength") + (p.tracks - app.kasrazen.engine.model.Track.STRENGTH).map { app.kasrazen.ui.Words.track(it).first }).joinToString(", "),
        "Gear" to p.equipment.map { app.kasrazen.ui.Words.equip(it) }.ifEmpty { listOf("Floor and wall") }.joinToString(", "),
        "Sore spots" to p.limitations.map { app.kasrazen.ui.Words.limitation(it) }.ifEmpty { listOf("None") }.joinToString(", "),
        "Goal" to app.kasrazen.ui.Words.goal(p.goal).first,
    )
    rows.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth().padding(vertical = Kz.s2)) {
            Label(k, modifier = Modifier.width(96.dp))
            Txt(v, Kz.type.body, Modifier.weight(1f), maxLines = 2)
        }
    }
    Gap(Kz.s2)
}

/** A number setting: name on the left, − n + on small keys on the right. */
@Composable
private fun Setting(title: String, value: Int, range: IntRange, step: Int = 1, sub: String? = null, onChange: (Int) -> Unit) {
    val f = feel
    Row(Modifier.fillMaxWidth().padding(vertical = Kz.s2), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(title, Kz.type.bodyStrong)
            if (sub != null) Label(sub)
        }
        KeyCap({ onChange((value - step).coerceAtLeast(range.first)); f?.tick(0.4f) }, Modifier.size(44.dp), height = 44.dp, enabled = value > range.first, label = "Less $title") {
            Txt("−", Kz.type.title)
        }
        Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) { Odometer(value, Kz.type.title) }
        KeyCap({ onChange((value + step).coerceAtMost(range.last)); f?.tick(0.6f) }, Modifier.size(44.dp), height = 44.dp, enabled = value < range.last, label = "More $title") {
            Txt("+", Kz.type.title)
        }
    }
    Rule()
}

@Composable
private fun HistoryRow(model: AppModel, s: SessionLog) {
    val date = LocalDate.ofEpochDay(model.epochOf(s.day)).format(DateTimeFormatter.ofPattern("EEE d MMM"))
    val sets = s.results.sumOf { r -> r.sets.count { it.done > 0 } }
    val names = s.results.mapNotNull { model.catalog.exercises[it.exerciseId]?.name }
    Column(Modifier.fillMaxWidth().padding(vertical = Kz.s3)) {
        Row {
            Txt(date, Kz.type.bodyStrong, Modifier.weight(1f))
            Label("$sets sets")
        }
        Txt(names.joinToString(", "), Kz.type.body, color = Kz.colors.inkSoft, maxLines = 1)
    }
    Rule()
}

/** An on/off row: a quiet line with a small switch, so a page of settings doesn't shout. */
@Composable
internal fun Toggle(title: String, on: Boolean, onClick: () -> Unit, sub: String? = null) {
    val f = feel
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    val knob by androidx.compose.animation.core.animateDpAsState(if (on) 20.dp else 2.dp, label = "knob")
    Row(
        Modifier.fillMaxWidth()
            .toggleable(on, role = androidx.compose.ui.semantics.Role.Switch) { f?.tick(0.4f); onClick() }
            .padding(vertical = Kz.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Kz.s3)) {
            Txt(title, Kz.type.bodyStrong)
            if (sub != null) Label(sub)
        }
        Box(
            Modifier.size(width = 42.dp, height = 24.dp)
                .background(if (on) Kz.colors.push else Kz.colors.ink.copy(alpha = 0.12f), shape)
                .border(1.dp, Kz.colors.ink.copy(alpha = if (on) 0.6f else 0.25f), shape),
        ) {
            Box(Modifier.padding(start = knob, top = 2.dp).size(20.dp).background(if (on) Kz.colors.onAccent else Kz.colors.inkSoft, androidx.compose.foundation.shape.CircleShape))
        }
    }
    Rule()
}
