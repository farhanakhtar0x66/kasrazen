package app.kasrazen.feature.fuel

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import app.kasrazen.data.fuel.ai.ModelStore
import app.kasrazen.data.fuel.ai.VisionError
import app.kasrazen.data.fuel.ai.prepareForModel
import app.kasrazen.data.fuel.ai.wholeCode
import app.kasrazen.fuel.SeenItem
import app.kasrazen.fuel.Item
import app.kasrazen.fuel.Route
import app.kasrazen.fuel.ScaleHint
import java.io.File
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kasrazen.AppModel
import app.kasrazen.feel.feel
import app.kasrazen.fuel.Food
import app.kasrazen.fuel.Label
import app.kasrazen.fuel.Nutrients
import app.kasrazen.ui.kit.Gap
import app.kasrazen.ui.kit.Ico
import app.kasrazen.ui.kit.IconAction
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Page
import app.kasrazen.ui.kit.Sheet
import app.kasrazen.ui.theme.Kz
import app.kasrazen.ui.theme.Txt
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.math.roundToInt
import app.kasrazen.ui.kit.Label as Caps

private enum class Mode { PHOTO, BARCODE, LABEL }

/**
 * The scanner. A plate photo goes through the router first: a barcode or nutrition table in the shot short-circuits
 * to the exact path, blur and non-food are caught, and only a real plate wakes the vision model, whose foods are then
 * looked up in the offline database. Barcodes resolve straight from the database; an unknown packet gets its
 * nutrition table read and saved under that barcode. Everything runs on the phone.
 */
@Composable
fun Scan(model: AppModel, onClose: () -> Unit, onFood: (Food) -> Unit, onPlate: (List<Item>, String?, List<String>) -> Unit) {
    val ctx = LocalContext.current
    val fm = model.fuel
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var mode by remember { mutableStateOf(if (fm.device.lite) Mode.BARCODE else Mode.PHOTO) }
    var code by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var read by remember { mutableStateOf<Label.Read?>(null) }
    var busy by remember { mutableStateOf(false) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build() }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var stage by remember { mutableStateOf<String?>(null) }
    var seenSoFar by remember { mutableStateOf<List<SeenItem>>(emptyList()) }
    var notFood by remember { mutableStateOf(false) }
    val modelState by fm.models.state.collectAsState()
    val phase by fm.vision.phase.collectAsState()
    val scope = rememberCoroutineScope()
    val f = feel
    val photoReady = mode == Mode.PHOTO && !fm.device.lite && modelState is ModelStore.State.Ready

    // Warm the model while the shot is framed: loading takes a few seconds, reading the plate a few more.
    LaunchedEffect(photoReady) { if (photoReady) fm.vision.preload() }

    fun onBarcode(c: String) {
        if (busy || read != null) return
        busy = true
        scope.launch {
            val food = fm.barcode(c)
            // Found: stay busy. The camera keeps reading the same code for a few frames while the screen changes,
            // and each read used to add the packet again (Parle-G logged twice on the emulator).
            if (food != null) { f?.restDone(); onFood(food); return@launch }
            else {
                code = c; mode = Mode.LABEL
                note = "This packet isn't in the offline database yet. Point at its nutrition table and it's saved for next time."
                f?.tick(0.6f)
            }
            busy = false
        }
    }

    /** Vision model → database. Runs after the router said "plate", or when the user insists it is food. */
    suspend fun readPlate(b: Bitmap) {
        try {
            val file = prepareForModel(b, File(ctx.cacheDir, "plate.jpg"))
            stage = "Reading your plate"
            seenSoFar = emptyList()
            val g = fm.readPlate(file, ScaleHint.Anchors) { seenSoFar = it }
            if (g.items.isEmpty()) {
                note = if (g.unmatched.isEmpty()) "Couldn't make out any food. Try again closer, from above, in good light."
                else "Saw ${g.unmatched.joinToString()}, but couldn't match it. Search for it instead."
                photo = null
            } else { f?.restDone(); onPlate(g.items, null, g.unmatched) }
        } catch (e: VisionError) {
            note = e.message; photo = null
        } catch (e: Exception) {
            note = "Something went wrong reading the photo. Try again."; photo = null
        } finally { stage = null; seenSoFar = emptyList() }
    }

    fun snap() {
        if (stage != null) return
        note = null; notFood = false
        f?.tick(0.5f)
        stage = "Checking the photo"
        capture.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val b = image.toBitmap().let { raw ->
                    val r = image.imageInfo.rotationDegrees
                    if (r == 0) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(r.toFloat()) }, true)
                }
                image.close()
                photo = b
                scope.launch {
                    val v = runCatching { fm.router.route(b) }.getOrNull()
                    when (v?.route) {
                        Route.BARCODE_PACKAGE -> {
                            stage = null; photo = null
                            v.barcode?.let(::onBarcode) ?: run { note = "Looks like a packet. Fit its whole barcode in the frame and try again." }
                        }
                        Route.NUTRITION_LABEL -> {
                            stage = null; photo = null
                            read = v.label
                            if (v.label == null) note = "Looks like a nutrition label. Get closer so the whole table fits, then try again."
                        }
                        Route.BLURRY_UNUSABLE -> { stage = null; photo = null; note = "Too blurry to read. Hold still for a moment and try again." }
                        Route.NOT_FOOD -> { stage = null; notFood = true; note = "That doesn't look like food." }
                        else -> readPlate(b) // a plate, or the router failed: let the model decide
                    }
                }
            }
            override fun onError(e: ImageCaptureException) { stage = null; note = "The camera didn't take the photo. Try again." }
        })
    }

    Page(bottom = {
        if (photoReady && photo == null) KeyButton("Snap the plate", ::snap, Modifier.fillMaxWidth(), accent = Kz.colors.push, height = 64.dp, enabled = stage == null)
        if (notFood && photo != null) KeyButton("It's food: read it anyway", { notFood = false; note = null; stage = "Reading your plate"; scope.launch { readPlate(photo!!) } },
            Modifier.fillMaxWidth(), accent = Kz.colors.push)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            KeyButton("Photo", { mode = Mode.PHOTO; note = null; photo = null; notFood = false }, Modifier.weight(1f), accent = if (mode == Mode.PHOTO) Kz.colors.push else null)
            KeyButton("Barcode", { mode = Mode.BARCODE; note = null; photo = null; notFood = false }, Modifier.weight(1f), accent = if (mode == Mode.BARCODE) Kz.colors.push else null)
            KeyButton("Label", { mode = Mode.LABEL; photo = null; notFood = false }, Modifier.weight(1f), accent = if (mode == Mode.LABEL) Kz.colors.push else null)
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Ico.CLOSE, "Close the scanner", onClose)
            Column(Modifier.padding(start = Kz.s2)) {
                when (mode) {
                    Mode.PHOTO -> { Caps("Photo", "on this phone"); Txt("Photograph your plate", Kz.type.title) }
                    Mode.BARCODE -> { Caps("Scan"); Txt("Point at the barcode", Kz.type.title) }
                    Mode.LABEL -> { Caps("Read the label", code ?: ""); Txt("Point at the nutrition table", Kz.type.title) }
                }
            }
        }
        Gap(Kz.s3)
        if (!granted) {
            Txt("Kasrazen needs the camera for plates, barcodes and labels. Nothing leaves your phone.", Kz.type.body)
            Gap(Kz.s3)
            KeyButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth(), accent = Kz.colors.push)
            return@Page
        }
        if (mode == Mode.PHOTO && fm.device.lite) { LiteNote(fm.device); return@Page }
        if (mode == Mode.PHOTO && modelState !is ModelStore.State.Ready) { ModelCard(fm.models, modelState, fm.device); return@Page }
        val shape = RoundedCornerShape(Kz.radius)
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(shape).border(1.dp, Kz.colors.ink.copy(alpha = 0.2f), shape).background(Color.Black)) {
            // The camera stops while a photo is frozen on screen: on a 4-core phone the live preview was taking CPU
            // the food model needed, and its buffers memory.
            if (photo == null) Camera(mode, capture, onBarcode = ::onBarcode, onText = { t ->
                if (read == null) Label.parse(t)?.takeIf { it.found >= 4 }?.let { read = it; f?.tick(0.8f) }
            })
            val shot = photo
            if (shot != null) Image(shot.asImageBitmap(), "Your photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (mode != Mode.PHOTO) Box(Modifier.align(Alignment.Center).fillMaxWidth(if (mode == Mode.BARCODE) 0.75f else 0.88f).aspectRatio(if (mode == Mode.BARCODE) 2.2f else 0.8f)
                .border(2.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(12.dp)))
            stage?.let { s -> Reading(s, phase, seenSoFar, Modifier.align(Alignment.BottomCenter)) }
        }
        note?.let { Gap(Kz.s3); Txt(it, Kz.type.body, color = Kz.colors.inkSoft) }
        if (mode == Mode.PHOTO && photo == null && note == null) {
            Gap(Kz.s3)
            Txt("From above, the whole plate in frame. A spoon or your hand in the shot helps judge size.", Kz.type.body, color = Kz.colors.inkSoft)
        }
    }

    SaveLabel(read, code, onCancel = { read = null }) { name, per100, serving ->
        scope.launch {
            val food = fm.makeFood(name, per100, serving, code)
            read = null
            onFood(food)
        }
    }
}

/** What the label said, editable before it's saved as a food. */
@Composable
private fun SaveLabel(read: Label.Read?, code: String?, onCancel: () -> Unit, onSave: (String, Nutrients, Double?) -> Unit) {
    Sheet(read != null, onCancel) {
        val r = read ?: return@Sheet
        var name by remember(r) { mutableStateOf("") }
        var kcal by remember(r) { mutableStateOf(r.per100.kcal.roundToInt().toString()) }
        var p by remember(r) { mutableStateOf(fmt(r.per100.protein)) }
        var c by remember(r) { mutableStateOf(fmt(r.per100.carbs)) }
        var fat by remember(r) { mutableStateOf(fmt(r.per100.fat)) }
        var serving by remember(r) { mutableStateOf(r.servingG?.let { fmt(it) } ?: "") }
        // A per-serving label whose serving weight was cut off: ask for the weight and scale to 100 g on save.
        Caps("Read from the label", if (r.perServing) "per serving" else "per 100 g")
        Txt("Check and name it", Kz.type.headline)
        Gap(Kz.s2)
        Field("Name (brand and product)", name, { name = it }, number = false)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            Field("kcal", kcal, { kcal = it }, Modifier.weight(1f))
            Field("Protein g", p, { p = it }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            Field("Carbs g", c, { c = it }, Modifier.weight(1f))
            Field("Fat g", fat, { fat = it }, Modifier.weight(1f))
        }
        val servingG = serving.toDoubleOrNull()?.takeIf { it in 1.0..1000.0 }
        Field(if (r.perServing) "Serving size g (on the label)" else "Serving size g (optional)", serving, { serving = it })
        if (r.perServing) Txt("These amounts are for one serving. Type its weight in grams and they're saved per 100 g.", Kz.type.body, color = Kz.colors.inkSoft)
        Gap(Kz.s3)
        KeyButton(if (code != null) "Save for this barcode" else "Save food", {
            val k = if (r.perServing) 100.0 / servingG!! else 1.0
            onSave(name.ifBlank { "Packaged food" }, Nutrients((kcal.toDoubleOrNull() ?: 0.0) * k, (p.toDoubleOrNull() ?: 0.0) * k, (c.toDoubleOrNull() ?: 0.0) * k,
                (fat.toDoubleOrNull() ?: 0.0) * k, r.per100.fiber * k), servingG)
        }, Modifier.fillMaxWidth(), accent = Kz.colors.push, icon = Ico.CHECK, enabled = !r.perServing || servingG != null)
    }
}

private fun fmt(x: Double) = if (x == x.roundToInt().toDouble()) x.roundToInt().toString() else "%.1f".format(x)

/** CameraX preview, still capture for plates, and an analyzer that runs the barcode or text model on the latest frame only. */
@OptIn(ExperimentalGetImage::class)
@Composable
private fun Camera(mode: Mode, capture: ImageCapture, onBarcode: (String) -> Unit, onText: (String) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val currentMode by rememberUpdatedState(mode)
    val barcodeCb by rememberUpdatedState(onBarcode)
    val textCb by rememberUpdatedState(onText)
    val exec = remember { Executors.newSingleThreadExecutor() }
    val barcodes = remember {
        BarcodeScanning.getClient(BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build())
    }
    val text = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val main = remember { ContextCompat.getMainExecutor(ctx) }
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            var lastText = 0L
            var lastCode: String? = null
            analysis.setAnalyzer(exec) { proxy ->
                val img = proxy.image
                if (img == null || currentMode == Mode.PHOTO) { proxy.close(); return@setAnalyzer }
                val input = InputImage.fromMediaImage(img, proxy.imageInfo.rotationDegrees)
                if (currentMode == Mode.BARCODE) {
                    val turned = proxy.imageInfo.rotationDegrees % 180 != 0
                    val (w, h) = if (turned) img.height to img.width else img.width to img.height
                    barcodes.process(input)
                        .addOnSuccessListener(main) { list ->
                            // Only a code read whole, twice running: one misread frame never logs the wrong packet.
                            val c = list.wholeCode(w, h)
                            if (c != null && c == lastCode) barcodeCb(c)
                            lastCode = c
                        }
                        .addOnCompleteListener { proxy.close() }
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastText < 500) { proxy.close(); return@setAnalyzer }
                    lastText = now
                    text.process(input)
                        .addOnSuccessListener(main) { textCb(it.text) }
                        .addOnCompleteListener { proxy.close() }
                }
            }
            provider.unbindAll()
            provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis, capture)
        }, main)
        onDispose {
            runCatching { future.get().unbindAll() }
            barcodes.close(); text.close(); exec.shutdown()
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}
