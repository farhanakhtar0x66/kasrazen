package app.kasrazen.feature.you

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import app.kasrazen.feature.path.RankTile
import app.kasrazen.feel.feel
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.KeyCap
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.Odometer
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.SectionTitle
import app.kasrazen.ui.kit.systemWindow
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
            }.fold({ "Saved." }, { "Couldn't save. Try another spot." })
        }
    }
    val csvTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            note = runCatching {
                val text = model.fuel.csv()
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.encodeToByteArray()) } }
            }.fold({ "Exported." }, { "Couldn't save. Try another spot." })
        }
    }
    val loadFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            note = if (text != null && model.importAll(text)) "Restored." else "Not a Kasrazen backup."
        }
    }

    Box {
        Page(topInset = false, band = {
            val status = remember(model.program, model.today()) { model.status() }
            TopBand("Player", below = "${p.name} · Lv. ${status.level} · ${status.totalXp} XP") {
                RankTile(status, 48.dp)
            }
        }) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Loadout", Modifier.weight(1f))
                TextAction("Edit setup", onEditSetup, color = Kz.colors.arc)
            }
            Gap(6.dp)
            Column(Modifier.fillMaxWidth().systemWindow(Kz.colors.isDark).padding(18.dp, 12.dp)) {
                SetupSummary(p)
            }
            Gap(Kz.s5)
            SectionTitle("Reminders")
            Gap(Kz.s2)
            ReminderPicker(model.saved.reminder) { model.setReminder(it) }
            Gap(Kz.s5)
            SectionTitle("Schedule")
            Gap(Kz.s2)
            Setting("Days a week", p.daysPerWeek, 2..6) { set { copy(daysPerWeek = it) } }
            Setting("Minutes a session", p.minutesPerSession, 15..90, step = 5) { set { copy(minutesPerSession = it) } }
            Setting("Most exercises", p.maxExercises, 3..10) { set { copy(maxExercises = it) } }
            Setting("Sets each", p.setsPerExercise, 2..5) { set { copy(setsPerExercise = it) } }

            Gap(Kz.s5)
            SectionTitle("Progression speed")
            Gap(Kz.s2)
            Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                listOf(Aggressiveness.CONSERVATIVE to "Slow", Aggressiveness.STANDARD to "Normal", Aggressiveness.AGGRESSIVE to "Fast").forEach { (a, name) ->
                    KeyButton(name, { set { copy(aggressiveness = a) } }, Modifier.weight(1f), height = 48.dp,
                        accent = if (p.aggressiveness == a) Kz.colors.band else null)
                }
            }

            Gap(Kz.s5)
            SectionTitle("Plan")
            Gap(Kz.s1)
            Rule()
            Column {
                Toggle("Warm-up first", p.warmup, { set { copy(warmup = !warmup) } })
                Toggle("Move up on its own", p.autoAdvance, { set { copy(autoAdvance = !autoAdvance) } })
                Toggle("Extra work for weak spots", p.balanceFocus, { set { copy(balanceFocus = !balanceFocus) } })
                Toggle("Supersets when short on time", p.supersets, { set { copy(supersets = !supersets) } })
                Toggle("Rest lock", model.saved.restLock, { model.setRestLock(!model.saved.restLock) },
                    sub = "${AppModel.RECOVERY_HOURS} h between sessions")
                // Exercises dropped with "Can't do it here", each with a way back in.
                p.excluded.mapNotNull { model.catalog.exercises[it] }.forEach { ex ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Txt(ex.name, Kz.type.bodyStrong); Label("Left out of your plan") }
                        TextAction("Allow again", { model.allowAgain(ex.id) }, color = Kz.colors.arc)
                    }
                    Rule()
                }
            }

            Gap(Kz.s5)
            SectionTitle("Phone")
            Gap(Kz.s1)
            Rule()
            Column {
                Toggle("Voice coach", model.saved.voiceCoach, { model.setVoiceCoach(!model.saved.voiceCoach) })
                Toggle("Vibration", model.saved.haptics, { model.setFeel(haptics = !model.saved.haptics) })
                Toggle("Sounds", model.saved.sound, { model.setFeel(sound = !model.saved.sound) })
                ThemePicker(model.dark) { model.setTheme(it) }
            }

            Gap(Kz.s5)
            SectionTitle("History")
            Gap(Kz.s1)
            Rule()
            if (sessions.isEmpty()) Txt("Nothing yet.", Kz.type.body, Modifier.padding(vertical = Kz.s3), color = Kz.colors.inkSoft)
            sessions.takeLast(10).asReversed().forEach { s -> HistoryRow(model, s) }

            Gap(Kz.s5)
            Label("Your data")
            Gap(Kz.s2)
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
            ShareSettings(model.share)

            Gap(Kz.s5)
            Rule()
            TextAction("Start over", { confirmReset = true }, Modifier.fillMaxWidth().padding(vertical = Kz.s1), color = Kz.colors.danger)
            Rule()

            // Credits and licences live in the GitHub README.
            Gap(Kz.s5)
            Txt("Not medical advice. Sharp pain means stop.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s4)
            Label("Kasrazen", "v" + remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() })
        }
        Sheet(confirmRestore, { confirmRestore = false }) {
            Txt("Restore a backup?", Kz.type.headline)
            Gap(Kz.s2)
            Txt("Replaces everything on this phone.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s5)
            HoldButton("Hold to pick a file", { confirmRestore = false; loadFrom.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
        }
        Sheet(confirmReset, { confirmReset = false }) {
            Txt("Start over?", Kz.type.headline)
            Gap(Kz.s2)
            Txt("Rank, level and plan reset. History stays.", Kz.type.body, color = Kz.colors.inkSoft)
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
        "Gear" to app.kasrazen.ui.Words.gear(p.equipment).ifEmpty { listOf("Floor and wall") }.joinToString(", "),
        "Sore spots" to p.limitations.map { app.kasrazen.ui.Words.limitation(it) }.ifEmpty { listOf("None") }.joinToString(", "),
        "Goal" to app.kasrazen.ui.Words.goal(p.goal).first,
    )
    rows.forEach { (k, v) ->
        Row(Modifier.fillMaxWidth().padding(vertical = Kz.s2)) {
            Label(k, modifier = Modifier.width(96.dp))
            Txt(v, Kz.type.body, Modifier.weight(1f), maxLines = 2)
        }
    }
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
        KeyCap({ onChange((value - step).coerceAtLeast(range.first)); f?.tick(0.4f) }, Modifier.size(48.dp), height = 48.dp, enabled = value > range.first, label = "Less $title") {
            Txt("−", Kz.type.title)
        }
        Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) { Odometer(value, Kz.type.title) }
        KeyCap({ onChange((value + step).coerceAtMost(range.last)); f?.tick(0.6f) }, Modifier.size(48.dp), height = 48.dp, enabled = value < range.last, label = "More $title") {
            Txt("+", Kz.type.title)
        }
    }
    Rule()
}

@Composable
private fun HistoryRow(model: AppModel, s: SessionLog) {
    val date = LocalDate.ofEpochDay(s.epochDay ?: model.epochOf(s.day)).format(DateTimeFormatter.ofPattern("EEE d MMM"))
    val sets = s.results.sumOf { r -> r.sets.count { it.done > 0 } }
    val names = s.results.mapNotNull { model.catalog.exercises[it.exerciseId]?.name }
    Column(Modifier.fillMaxWidth().padding(vertical = Kz.s3)) {
        Row {
            Txt(date, Kz.type.bodyStrong, Modifier.weight(1f))
            Label(if (sets == 1) "1 set" else "$sets sets")
        }
        Txt(names.joinToString(", "), Kz.type.body, color = Kz.colors.inkSoft, maxLines = 1)
    }
    Rule()
}

/** An on/off row: a quiet line with a small switch, so a page of settings doesn't shout. */
@Composable
internal fun Toggle(title: String, on: Boolean, onClick: () -> Unit, sub: String? = null) {
    val f = feel
    val c = Kz.colors
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(on, role = androidx.compose.ui.semantics.Role.Switch) { f?.tick(0.4f); onClick() }
            .padding(vertical = Kz.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Kz.s3)) {
            Txt(title, Kz.type.bodyStrong)
            if (sub != null) Label(sub)
        }
        androidx.compose.material3.Switch(
            checked = on, onCheckedChange = null,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedTrackColor = c.primary, checkedThumbColor = c.onPrimary, checkedBorderColor = c.primary,
                uncheckedTrackColor = c.key, uncheckedThumbColor = c.inkSoft, uncheckedBorderColor = c.inkSoft,
            ),
        )
    }
    Rule()
}

/** System, light or dark, as one row of three choices. */
@Composable
private fun ThemePicker(value: Boolean?, onPick: (Boolean?) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = Kz.s2)) {
        Txt("Theme", Kz.type.bodyStrong)
        Gap(Kz.s2)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
            listOf<Pair<String, Boolean?>>("System" to null, "Light" to false, "Dark" to true).forEach { (name, v) ->
                KeyButton(name, { onPick(v) }, Modifier.weight(1f), accent = if (value == v) Kz.colors.band else null, height = 48.dp)
            }
        }
    }
    Rule()
}
