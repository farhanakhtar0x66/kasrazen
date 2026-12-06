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
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.kit.TextAction
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Photo reading settings: precise reading with the user's own Gemini key, the plate/katori/glass sizes the portions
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
    var exportNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { fixes = fm.correctionCount() }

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
                .fold({ n -> "Saved $n fixes with their photos. Send the file only to someone you trust with your food photos." }, { "Couldn't write that file. Try another spot." })
        }
    }

    Label("Photo reading")
    Gap(Kz.s2)
    Toggle("Precise photo reading", enabled, { enabled = !enabled; keys.enabled = enabled },
        sub = "Plates the phone isn't sure of go to Gemini")
    if (enabled) {
        Gap(Kz.s2)
        Txt("Uses your own Gemini API key. Only the photo is sent. With a free key, Google may use the photos to improve its products; a paid key keeps them out.",
            Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s2)
        when {
            hasOwn -> Txt("Your key is saved, encrypted on this phone.", Kz.type.body)
            keys.hasBuildKey -> Txt("Using the developer key built into this test version.", Kz.type.body)
            else -> TextAction("Get a free key at aistudio.google.com", {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            })
        }
        Gap(Kz.s2)
        Field(if (hasOwn) "Replace key" else "Paste your Gemini API key", keyText, { keyText = it }, number = false)
        Gap(Kz.s2)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            KeyButton("Save key", {
                keys.set(keyText); keyText = ""; hasOwn = true; keyNote = "Saved."
            }, Modifier.weight(1f), height = 48.dp, enabled = keyText.trim().length >= 20)
            KeyButton(if (testing) "Testing…" else "Test key", {
                testing = true; keyNote = null
                scope.launch {
                    keyNote = try { fm.testCloud(); "Gemini answered. Precise reading is ready." } catch (e: CloudError) { e.message } finally { testing = false }
                }
            }, Modifier.weight(1f), height = 48.dp, enabled = !testing && keys.get() != null)
        }
        if (hasOwn) TextAction("Remove my key", { keys.clear(); hasOwn = false; keyNote = "Removed." }, color = Kz.colors.danger)
        keyNote?.let { Gap(Kz.s1); Txt(it, Kz.type.body) }
    }

    Gap(Kz.s4)
    Label("Your plate and katori")
    Gap(Kz.s1)
    Txt("Portions are scaled to these. Measure across the plate rim; a katori is usually 150 ml.", Kz.type.body, color = Kz.colors.inkSoft)
    Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
        Field("Plate cm", plate, { plate = it; saveSizes() }, Modifier.weight(1f))
        Field("Katori ml", katori, { katori = it; saveSizes() }, Modifier.weight(1f))
        Field("Glass ml", glass, { glass = it; saveSizes() }, Modifier.weight(1f))
    }

    Gap(Kz.s4)
    Label("Teach the recognizer")
    Gap(Kz.s1)
    Txt(if (fixes == 0) "When you fix a photo's foods, the fix is remembered here, so the same mistake is corrected next time."
        else "$fixes fixes remembered on this phone. Export them (with their photos) to help retrain the recognizer.", Kz.type.body, color = Kz.colors.inkSoft)
    if (fixes > 0) {
        Gap(Kz.s2)
        KeyButton("Export my fixes", { zipTo.launch("kasrazen-fixes-${LocalDate.now()}.zip") }, Modifier.fillMaxWidth(), height = 48.dp)
    }
    exportNote?.let { Gap(Kz.s1); Txt(it, Kz.type.body) }
}
