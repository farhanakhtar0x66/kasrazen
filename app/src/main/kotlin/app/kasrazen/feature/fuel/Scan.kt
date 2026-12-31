package app.kasrazen.feature.fuel

import app.kasrazen.ui.kit.LightBars
import app.kasrazen.ui.kit.Segmented
import app.kasrazen.ui.kit.OnCardSoft
import app.kasrazen.ui.kit.Icon
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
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
import app.kasrazen.data.fuel.ai.VisionError
import app.kasrazen.data.fuel.ai.prepareForModel
import app.kasrazen.data.fuel.ai.wholeCode
import app.kasrazen.fuel.SeenItem
import app.kasrazen.fuel.Item
import app.kasrazen.fuel.Route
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
import androidx.compose.foundation.clickable
import app.kasrazen.ui.kit.Chip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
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
import com.google.mlkit.common.MlKitException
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
    var mode by remember { mutableStateOf(Mode.PHOTO) }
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
    val scope = rememberCoroutineScope()
    val f = feel
    // The recognizer ships in the app; Gemini (the user's key) reads the plates it isn't sure of.
    val photoReady = mode == Mode.PHOTO && (fm.dishes != null || fm.keys.ready)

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
                note = "Not in the database. Scan its nutrition table."
                f?.tick(0.6f)
            }
            busy = false
        }
    }

    /** Recognizer (then Gemini, if on) → database. Runs after the router said "plate", or when the user insists it is food. */
    suspend fun readPlate(b: Bitmap) {
        try {
            val file = prepareForModel(b, File(ctx.cacheDir, "plate.jpg"))
            stage = "Reading your plate"
            seenSoFar = emptyList()
            val g = fm.readPlate(file, b) { seenSoFar = it }
            // Even an empty reading opens the plate: the user can say what it is in the "What's wrong?" box.
            if (g.items.isNotEmpty()) f?.restDone()
            onPlate(g.items, null, g.unmatched)
        } catch (e: VisionError) {
            note = e.message; photo = null
        } catch (e: Exception) {
            note = "Couldn't read that. Try again."; photo = null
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
                            v.barcode?.let(::onBarcode) ?: run { note = "Fit the whole barcode in the frame." }
                        }
                        Route.NUTRITION_LABEL -> {
                            stage = null; photo = null
                            read = v.label
                            if (v.label == null) note = "Get the whole label in the frame."
                        }
                        Route.BLURRY_UNUSABLE -> { stage = null; photo = null; note = "Too blurry. Hold still." }
                        Route.NOT_FOOD -> { stage = null; notFood = true; note = "That doesn't look like food." }
                        else -> readPlate(b) // a plate, or the router failed: let the model decide
                    }
                }
            }
            override fun onError(e: ImageCaptureException) { stage = null; note = "Camera failed. Try again." }
        })
    }

    // Dark whatever the theme: a bright page around a viewfinder makes the plate hard to judge.
    LightBars()
    Box(Modifier.fillMaxSize().background(Color(0xFF070F1B))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Kz.s4), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) { IconAction(Ico.BACK, "Close the camera", onClose, tint = Color.White) }
            if (!granted) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(Ico.CAMERA, tint = Color.White, size = 48.dp)
                    Gap(Kz.s4)
                    Txt("Let Kasrazen use the camera", Kz.type.headline, color = Color.White, align = TextAlign.Center)
                    Gap(Kz.s2)
                    Txt("It reads plates, barcodes and nutrition labels.", Kz.type.body, color = OnCardSoft, align = TextAlign.Center)
                    Gap(Kz.s5)
                    KeyButton("Allow camera", { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, height = 60.dp)
                }
                return@Column
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.Black)) {
                // The camera stops while a photo is frozen on screen: on a 4-core phone the live preview was taking CPU
                // the food model needed, and its buffers memory.
                if (photo == null) Camera(mode, capture, onBarcode = ::onBarcode, onText = { t ->
                    if (read == null) Label.parse(t)?.takeIf { it.found >= 4 }?.let { read = it; f?.tick(0.8f) }
                }, onNotReady = { note = "Getting the reader ready. Keep the camera open a moment." })
                val shot = photo
                if (shot != null) Image(shot.asImageBitmap(), "Your photo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (mode != Mode.PHOTO) Box(Modifier.align(Alignment.Center).fillMaxWidth(if (mode == Mode.BARCODE) 0.75f else 0.88f).aspectRatio(if (mode == Mode.BARCODE) 2.2f else 0.8f)
                    .border(3.dp, Color.White, RoundedCornerShape(20.dp)))
                stage?.let { s -> Reading(s, seenSoFar, Modifier.align(Alignment.BottomCenter)) }
            }
            Txt(note ?: when (mode) {
                Mode.PHOTO -> if (photoReady) "Fit the whole plate in the frame" else "This build can't read plates. Try a barcode."
                Mode.BARCODE -> "Point at the barcode"
                Mode.LABEL -> "Point at the nutrition table"
            }, Kz.type.body, Modifier.padding(vertical = Kz.s3).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White, align = TextAlign.Center)
            Box(Modifier.height(80.dp), contentAlignment = Alignment.Center) {
                if (notFood && photo != null) Row(horizontalArrangement = Arrangement.spacedBy(Kz.s2)) {
                    KeyButton("Try again", { photo = null; notFood = false; note = null }, Modifier.weight(1f), height = 60.dp)
                    KeyButton("It's food", { notFood = false; note = null; stage = "Reading your plate"; scope.launch { readPlate(photo!!) } }, Modifier.weight(1f), accent = Kz.colors.primary, height = 60.dp)
                } else if (photoReady && photo == null) Box(
                    Modifier.size(76.dp).border(4.dp, Color.White, CircleShape).padding(8.dp).clip(CircleShape).background(if (stage == null) Color.White else Color.Gray)
                        .clickable(enabled = stage == null, role = Role.Button, onClickLabel = "Take the photo") { snap() }.semantics { contentDescription = "Take the photo" },
                )
            }
            Gap(Kz.s2)
            Segmented(listOf(Mode.PHOTO to "Plate", Mode.BARCODE to "Barcode", Mode.LABEL to "Label"), mode, { m ->
                mode = m; photo = null; notFood = false; if (m != Mode.LABEL) note = null
            }, onCard = true)
            Gap(Kz.s3)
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
        Txt(if (r.perServing) "Per serving" else "Per 100 g", Kz.type.headline)
        Gap(Kz.s2)
        Field("Name", name, { name = it }, number = false, max = 80)
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            Field("kcal", kcal, { kcal = it }, Modifier.weight(1f))
            Field("Protein g", p, { p = it }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Kz.s3)) {
            Field("Carbs g", c, { c = it }, Modifier.weight(1f))
            Field("Fat g", fat, { fat = it }, Modifier.weight(1f))
        }
        val servingG = serving.toDoubleOrNull()?.takeIf { it in 1.0..1000.0 }
        Field(if (r.perServing) "Serving g" else "Serving g (optional)", serving, { serving = it })
        Gap(Kz.s3)
        KeyButton(if (code != null) "Save for this barcode" else "Save food", {
            val k = if (r.perServing) 100.0 / servingG!! else 1.0
            onSave(name.ifBlank { "Packaged food" }, Nutrients((kcal.toDoubleOrNull() ?: 0.0) * k, (p.toDoubleOrNull() ?: 0.0) * k, (c.toDoubleOrNull() ?: 0.0) * k,
                (fat.toDoubleOrNull() ?: 0.0) * k, r.per100.fiber * k), servingG)
        }, Modifier.fillMaxWidth(), accent = Kz.colors.primary, icon = Ico.CHECK, enabled = !r.perServing || servingG != null)
    }
}

private fun fmt(x: Double) = if (x == x.roundToInt().toDouble()) x.roundToInt().toString() else "%.1f".format(x)

/** CameraX preview, still capture for plates, and an analyzer that runs the barcode or text model on the latest frame only. */
@OptIn(ExperimentalGetImage::class)
@Composable
private fun Camera(mode: Mode, capture: ImageCapture, onBarcode: (String) -> Unit, onText: (String) -> Unit, onNotReady: () -> Unit = {}) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val currentMode by rememberUpdatedState(mode)
    val barcodeCb by rememberUpdatedState(onBarcode)
    val textCb by rememberUpdatedState(onText)
    val notReadyCb by rememberUpdatedState(onNotReady)
    // Barcode and text reading come from Google Play services: the first time, their models download in the background.
    val failed: (Exception) -> Unit = { e -> if (e is MlKitException && e.errorCode == MlKitException.UNAVAILABLE) notReadyCb() }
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
                        .addOnFailureListener(main, failed)
                        .addOnCompleteListener { proxy.close() }
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastText < 500) { proxy.close(); return@setAnalyzer }
                    lastText = now
                    text.process(input)
                        .addOnSuccessListener(main) { textCb(it.text) }
                        .addOnFailureListener(main, failed)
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
