package app.kasrazen.data.fuel.ai

import android.graphics.Bitmap
import android.graphics.Color
import app.kasrazen.fuel.Label
import app.kasrazen.fuel.RouteSignals
import app.kasrazen.fuel.RouteVerdict
import app.kasrazen.fuel.Router
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** System 1: the cheap gate every photo goes through before the vision model is woken. */
interface RouterEngine {
    suspend fun route(photo: Bitmap): RouteVerdict
    fun close() = Unit
}

/**
 * Today's router, built from ML Kit: the barcode and text models already in the app, plus Play services' image labeler: barcode → packet,
 * nutrition-table text → label, Laplacian blur check, and food-ness from image labels. The trained
 * classifier router ([CnnRouter]) replaces it when the app ships one.
 */
class KitRouter : RouterEngine {
    private val barcodes = BarcodeScanning.getClient(BarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build())
    private val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.35f).build())

    override suspend fun route(photo: Bitmap): RouteVerdict = coroutineScope {
        val img = InputImage.fromBitmap(photo, 0)
        val code = async { runCatching { barcodes.process(img).await().wholeCode(photo.width, photo.height) }.getOrNull() }
        val words = async { text.process(img).await().text }
        // Null when Play services hasn't fetched the labeler yet: then food-ness is unknown and the photo isn't blocked.
        val labels = async { runCatching { labeler.process(img).await().map { it.text.lowercase() to it.confidence.toDouble() } }.getOrNull() }
        val sharp = async(Dispatchers.Default) { sharpness(photo) }
        val t = runCatching { words.await() }.getOrDefault("")
        val l = labels.await()
        val food = l.orEmpty().filter { (name, _) -> FOOD.any { it in name } }
        val dishware = l.orEmpty().any { (name, _) -> DISHWARE.any { it in name } }
        val foodScore = if (l == null) 1.0 else ((food.maxOfOrNull { it.second } ?: 0.0) + if (dishware && food.isNotEmpty()) 0.08 else 0.0).coerceAtMost(1.0)
        Router.decide(RouteSignals(
            barcode = code.await(),
            label = Label.parse(t),
            sharpness = sharp.await(),
            food = foodScore,
            foodLabels = food.size,
            textWords = t.split(Regex("\\s+")).count { it.length > 1 },
        ))
    }

    override fun close() { barcodes.close(); text.close(); labeler.close() }

    companion object {
        // ML Kit's base label set (~400 labels) names food broadly rather than by dish.
        private val FOOD = listOf("food", "cuisine", "dish", "meal", "vegetable", "fruit", "bread", "rice", "noodle", "soup",
            "meat", "egg", "cake", "cookie", "dessert", "pizza", "salad", "juice", "drink", "coffee", "tea", "snack", "curry", "pasta", "sandwich")
        private val DISHWARE = listOf("tableware", "plate", "bowl", "cutlery", "spoon", "fork", "dishware")

        /** Variance of the Laplacian on a 256-px grey copy: sharp photos have strong edges. */
        fun sharpness(src: Bitmap): Double {
            val w = 256
            val h = (src.height * w / src.width.toDouble()).toInt().coerceAtLeast(8)
            val b = Bitmap.createScaledBitmap(src, w, h, true)
            val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
            if (b !== src) b.recycle()
            val g = DoubleArray(px.size) { (0.299 * Color.red(px[it]) + 0.587 * Color.green(px[it]) + 0.114 * Color.blue(px[it])) }
            var sum = 0.0; var sq = 0.0; var n = 0
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                val v = 4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w]
                sum += v; sq += v * v; n++
            }
            val mean = sum / n
            return sq / n - mean * mean
        }
    }
}

/** The photo as the vision model sees it: longest side [max] px, JPEG. Smaller images mean fewer vision tokens. */
suspend fun prepareForModel(photo: Bitmap, out: File, max: Int = 768): File = withContext(Dispatchers.IO) {
    val k = max.toDouble() / maxOf(photo.width, photo.height)
    val b = if (k < 1) Bitmap.createScaledBitmap(photo, (photo.width * k).toInt(), (photo.height * k).toInt(), true) else photo
    FileOutputStream(out).use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    if (b !== photo) b.recycle()
    out
}

internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
}

/**
 * The first barcode whose box stays clear of the frame's edges. A code running off the edge can decode as a different,
 * shorter one: on the emulator half an EAN-13 for Parle-G read as the EAN-8 of Parle Cream Cracker. Those are ignored,
 * and the user is asked to fit the whole barcode in.
 */
fun List<com.google.mlkit.vision.barcode.common.Barcode>.wholeCode(width: Int, height: Int): String? {
    val m = (minOf(width, height) * 0.015).toInt()
    return firstOrNull { b ->
        val r = b.boundingBox
        b.rawValue != null && r != null && r.left > m && r.top > m && r.right < width - m && r.bottom < height - m
    }?.rawValue
}
