package app.kasrazen.feature.you

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.engine.model.Aggressiveness
import app.kasrazen.engine.model.Profile
import app.kasrazen.feel.feel
import app.kasrazen.ui.Words
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.HoldButton
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.Icon
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Rule
import app.kasrazen.ui.kit.Segmented
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.kit.TopBand
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything that can be changed. Changes to the plan apply from the next workout. */
@Composable
fun SettingsPage(model: AppModel, onBack: () -> Unit, onEditSetup: () -> Unit) {
    val p = model.saved.profile ?: Profile()
    fun set(f: Profile.() -> Profile) = model.updateProfile(p.f())
    var confirmReset by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    fun write(uri: android.net.Uri?, done: String, text: suspend () -> String) {
        if (uri == null) return
        scope.launch {
            note = runCatching {
                val t = text()
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(t.encodeToByteArray()) } }
            }.fold({ done }, { "Couldn't save there. Try another folder." })
        }
    }
    val saveTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { write(it, "Backed up.") { model.exportAll() } }
    val csvTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { write(it, "Exported.") { model.fuel.csv() } }
    val loadFrom = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            note = if (text != null && model.importAll(text)) "Restored." else "That isn't a Kasrazen backup."
        }
    }

    Box {
        Page(topInset = false, band = { TopBand("Settings", onBack) }) {
            Heading("Your setup")
            val gear = Words.gear(p.equipment)
            Line("Body, gear and goal", when (gear.size) { 0 -> "Floor and wall"; 1, 2 -> gear.joinToString(); else -> "${gear.take(2).joinToString()} and ${gear.size - 2} more" }, onEditSetup)
            Number("Days a week", p.daysPerWeek, 2..6) { set { copy(daysPerWeek = it) } }
            Number("Minutes a workout", p.minutesPerSession, 15..90, step = 5) { set { copy(minutesPerSession = it) } }
            Number("Most moves", p.maxExercises, 3..10) { set { copy(maxExercises = it) } }
            Number("Sets each", p.setsPerExercise, 2..5) { set { copy(setsPerExercise = it) } }

            Heading("Plan")
            Txt("How fast it gets harder", Kz.type.bodyStrong)
            Gap(Kz.s2)
            Segmented(listOf(Aggressiveness.CONSERVATIVE to "Slow", Aggressiveness.STANDARD to "Normal", Aggressiveness.AGGRESSIVE to "Fast"), p.aggressiveness, { a -> set { copy(aggressiveness = a) } }, says = "How fast it gets harder")
            Gap(Kz.s2)
            Toggle("Warm-up first", p.warmup, { set { copy(warmup = !warmup) } })
            Toggle("Move up on its own", p.autoAdvance, { set { copy(autoAdvance = !autoAdvance) } }, sub = "Off: you confirm each harder move")
            Toggle("Extra work for weak spots", p.balanceFocus, { set { copy(balanceFocus = !balanceFocus) } })
            Toggle("Supersets when short on time", p.supersets, { set { copy(supersets = !supersets) } })
            Toggle("Rest between workouts", model.saved.restLock, { model.setRestLock(!model.saved.restLock) }, sub = "At least ${AppModel.RECOVERY_HOURS} hours, with a way around")
            // Moves dropped with "Can't do it here", each with a way back in.
            p.excluded.mapNotNull { model.catalog.exercises[it] }.forEach { ex ->
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Txt(ex.name, Kz.type.bodyStrong); Txt("Left out of your plan", Kz.type.label, color = Kz.colors.inkSoft) }
                    TextAction("Allow again", { model.allowAgain(ex.id) })
                }
                Rule()
            }

            Heading("Reminders")
            ReminderPicker(model.saved.reminder) { model.setReminder(it) }

            Heading("App")
            Segmented(listOf("s" to "System", "l" to "Light", "d" to "Dark"), when (model.dark) { null -> "s"; false -> "l"; true -> "d" }, { model.setTheme(when (it) { "l" -> false; "d" -> true; else -> null }) }, says = "Theme")
            Gap(Kz.s2)
            Toggle("Voice coach", model.saved.voiceCoach, { model.setVoiceCoach(!model.saved.voiceCoach) }, sub = "Reads each move and the last seconds of rest")
            Toggle("Vibration", model.saved.haptics, { model.setFeel(haptics = !model.saved.haptics) })
            Toggle("Sounds", model.saved.sound, { model.setFeel(sound = !model.saved.sound) })

            PhotoSettings(model)
            ShareSettings(model.share)

            Heading("Your data")
            Line("Back up", "One file with everything in it") { saveTo.launch("kasrazen-${LocalDate.now()}.json") }
            Line("Restore a backup", null) { confirmRestore = true }
            Line("Export the food log", "As a spreadsheet (CSV)") { csvTo.launch("kasrazen-food-${LocalDate.now()}.csv") }
            Line("Privacy", "What stays on this phone, and what doesn't") { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/farhanakhtar0x66/kasrazen/blob/main/PRIVACY.md"))) } }
            Line("Start over", null, danger = true) { confirmReset = true }
            note?.let { Gap(Kz.s3); Txt(it, Kz.type.bodyStrong) }

            Gap(Kz.s5)
            Txt("Kasrazen isn't medical advice. Sharp pain means stop.", Kz.type.label, color = Kz.colors.inkSoft)
            Txt("Version " + remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty() }, Kz.type.label, color = Kz.colors.inkSoft)
        }
        Sheet(confirmRestore, { confirmRestore = false }) {
            Txt("Restore a backup?", Kz.type.headline)
            Gap(Kz.s1)
            Txt("It replaces everything on this phone.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s5)
            HoldButton("Hold to pick a file", { confirmRestore = false; loadFrom.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, Modifier.fillMaxWidth())
        }
        Sheet(confirmReset, { confirmReset = false }) {
            Txt("Start over?", Kz.type.headline)
            Gap(Kz.s1)
            Txt("Your rank, level and plan go back to zero. Your history stays.", Kz.type.body, color = Kz.colors.inkSoft)
            Gap(Kz.s5)
            HoldButton("Hold to start over", { confirmReset = false; model.startOver() }, Modifier.fillMaxWidth(), accent = Kz.colors.danger)
        }
    }
}

/** A row that opens something or does one thing. */
@Composable
internal fun Line(title: String, sub: String?, onClick: () -> Unit) = Line(title, sub, false, onClick)

@Composable
internal fun Line(title: String, sub: String?, danger: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 64.dp).padding(vertical = Kz.s2), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = Kz.s3)) {
            Txt(title, Kz.type.bodyStrong, color = if (danger) Kz.colors.danger else Kz.colors.ink)
            if (sub != null) Txt(sub, Kz.type.label, color = Kz.colors.inkSoft, maxLines = 1)
        }
        if (!danger) Icon(Ico.CHEVRON, tint = Kz.colors.inkSoft)
    }
    Rule()
}

/** A number setting: its name, then − n +. */
@Composable
private fun Number(title: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    val f = feel
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(title, Kz.type.bodyStrong, Modifier.weight(1f))
        Row(Modifier.background(Kz.colors.key, RoundedCornerShape(16.dp)), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Ico.MINUS, "Less: $title", { if (value > range.first) { f?.tick(.4f); onChange((value - step).coerceAtLeast(range.first)) } }, tint = if (value > range.first) Kz.colors.ink else Kz.colors.faint)
            Txt("$value", Kz.type.mono, Modifier.widthIn(min = 28.dp), align = TextAlign.Center)
            IconAction(Ico.PLUS, "More: $title", { if (value < range.last) { f?.tick(.6f); onChange((value + step).coerceAtMost(range.last)) } }, tint = if (value < range.last) Kz.colors.ink else Kz.colors.faint)
        }
    }
    Rule()
}

/** An on/off row. */
@Composable
internal fun Toggle(title: String, on: Boolean, onClick: () -> Unit, sub: String? = null) {
    val f = feel
    val c = Kz.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(on, role = Role.Switch) { f?.tick(0.4f); onClick() }.padding(vertical = Kz.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = Kz.s3)) {
            Txt(title, Kz.type.bodyStrong)
            if (sub != null) Txt(sub, Kz.type.label, color = c.inkSoft)
        }
        Switch(checked = on, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedTrackColor = c.primary, checkedThumbColor = Color.White, checkedBorderColor = c.primary,
            uncheckedTrackColor = c.key, uncheckedThumbColor = c.inkSoft, uncheckedBorderColor = c.keyEdge))
    }
    Rule()
}
