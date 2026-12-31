package app.kasrazen.feature.you

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.kasrazen.AppModel
import app.kasrazen.feature.fuel.Field
import app.kasrazen.fuel.CloudError
import app.kasrazen.fuel.Dishware
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Heading
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Photo reading settings: Gemini reading with the user's own Gemini key, the plate/katori/glass sizes the portions
 * use, and the opt-in export of the user's fixes for retraining the recognizer.
 */
@Composable
internal fun PhotoSettings(model: AppModel) {
    val fm = model.fuel
    val keys = fm.keys
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(keys.enabled) }
    var hasOwn by remember { mutableStateOf(keys.hasOwn) }
    var keyText by remember { mutableStateOf("") }
    var keyNote by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val d = remember { keys.dishware }
    var plate by remember { mutableStateOf(d.plateCm.toString()) }
    var katori by remember { mutableStateOf(d.katoriMl.toString()) }
    var glass by remember { mutableStateOf(d.glassMl.toString()) }
    var fixes by remember { mutableIntStateOf(0) }
    var agree by remember { mutableStateOf<app.kasrazen.data.fuel.Diary.Agreement?>(null) }
    var exportNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { fixes = fm.correctionCount(); agree = fm.agreement() }

    fun saveSizes() {
        val p = plate.toIntOrNull() ?: return
        val k = katori.toIntOrNull() ?: return
        val g = glass.toIntOrNull() ?: return
        keys.dishware = Dishware(p, k, g)
    }

    val zipTo = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            exportNote = runCatching { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { fm.exportCorrections(it) } }
                .fold({ n -> "Saved $n plates." }, { "Couldn't save. Try another spot." })
        }
    }

    Heading("Reading photos")
    Toggle("Read plates with Gemini", enabled, { enabled = !enabled; keys.enabled = enabled }, sub = "More accurate, with your own free key")
    if (enabled) {
        Gap(Kz.s2)
        // The one sentence that must stay: where the photos go, and what a free key allows.
        Txt("Photos go to Google. Free keys let Google use them.", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s2)
        when {
            hasOwn -> Label("Key saved")
            keys.hasBuildKey -> Label("Developer key")
        }
        if (!hasOwn || keyNote?.let { it != "Saved. Working." && it != "Working." && it != "Removed." } == true) {
            TextAction("Get a free key", {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            })
        }
        Gap(Kz.s2)
        Field(if (hasOwn) "New key" else "API key", keyText, { keyText = it }, number = false, max = 300)
        Gap(Kz.s2)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            // Save cleans what pasting drags along, refuses the shortened copy from AI Studio's list,
            // then asks Google straight away so a bad key shows up here, not at the next plate.
            KeyButton("Save", {
                val problem = app.kasrazen.fuel.Cloud.keyProblem(keyText)
                if (problem != null) keyNote = problem
                else {
                    keys.set(keyText); keyText = ""; hasOwn = true; testing = true; keyNote = null
                    scope.launch {
                        // On failure, the saved key's length (never its characters) to compare with AI Studio's.
                        keyNote = try { fm.testCloud(); "Saved. Working." } catch (e: CloudError) { "${e.message} Saved key: ${keys.get()?.length ?: 0} characters." } finally { testing = false }
                    }
                }
            }, Modifier.weight(1f), height = 48.dp, enabled = keyText.isNotBlank() && !testing)
            KeyButton(if (testing) "Testing…" else "Test", {
                testing = true; keyNote = null
                scope.launch {
                    keyNote = try { fm.testCloud(); "Working." } catch (e: CloudError) { e.message } finally { testing = false }
                }
            }, Modifier.weight(1f), height = 48.dp, enabled = !testing && keys.get() != null)
        }
        if (hasOwn) TextAction("Remove key", { keys.clear(); hasOwn = false; keyNote = "Removed." }, color = Kz.colors.danger)
        keyNote?.let { Gap(Kz.s1); Txt(it, Kz.type.body) }
    }

    Gap(Kz.s2)
    Heading("Your plate and bowls")
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        Field("Plate cm", plate, { plate = it; saveSizes() }, Modifier.weight(1f))
        Field("Katori ml", katori, { katori = it; saveSizes() }, Modifier.weight(1f))
        Field("Glass ml", glass, { glass = it; saveSizes() }, Modifier.weight(1f))
    }

    // Learning: only once there is something learned to show or export.
    val plates = agree?.plates ?: 0
    if (fixes > 0 || plates > 0) {
        Heading("What it learned from you")
        Txt("$fixes fixes, $plates plates", Kz.type.body, color = Kz.colors.inkSoft)
        // How often the phone matched Gemini: a developer check, kept out of the public app.
        if (app.kasrazen.BuildConfig.DEBUG) agree?.takeIf { it.plates > 0 }?.let { a ->
            Gap(Kz.s1)
            Label("Matches Gemini", "${a.exact}/${a.plates}", "${(a.overlap * 100).toInt()}% overlap")
        }
        Gap(Kz.s2)
        KeyButton("Export fixes", { zipTo.launch("kasrazen-fixes-${LocalDate.now()}.zip") }, Modifier.fillMaxWidth(), height = 48.dp)
    }
    exportNote?.let { Gap(Kz.s1); Txt(it, Kz.type.body) }
}
