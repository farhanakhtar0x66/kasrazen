package app.kasrazen.data.fuel.ai

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import app.kasrazen.fuel.Label
import app.kasrazen.fuel.Route
import app.kasrazen.fuel.RouteVerdict
import app.kasrazen.fuel.Router
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The trained photo router: a MobileNetV3 classifier (ml-pipeline/classifier) run with LiteRT, about 10–30 ms on a
 * phone CPU. ML Kit still reads the barcode and the nutrition table, because those carry the value the next screen
 * needs; the classifier decides everything else. Used when `assets/router/router.tflite` is present, otherwise the
 * app keeps [KitRouter].
 */
class CnnRouter private constructor(model: ByteBuffer, meta: JSONObject) : RouterEngine {
    private val routes: List<Route> = meta.getJSONArray("routes").let { a -> List(a.length()) { Route.valueOf(a.getString(it)) } }
    private val size: Int = meta.getJSONObject("input").getJSONArray("shape").getInt(1)
    private val threshold: Double = meta.optDouble("plated_threshold", Router.PLATED_THRESHOLD)
    private val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(4))
    private val lock = Mutex()   // one Interpreter, one photo at a time
    private val probsIdx: Int
    private val qualityIdx: Int

    init {
        val shapes = (0 until interpreter.outputTensorCount).map { interpreter.getOutputTensor(it).shape().toList() }
        probsIdx = shapes.indexOfFirst { it.lastOrNull() == routes.size }
        qualityIdx = shapes.indexOfFirst { it.lastOrNull() == 1 }
        require(probsIdx >= 0 && qualityIdx >= 0 && probsIdx != qualityIdx) { "router outputs $shapes don't match ${routes.size} routes + quality" }
    }

    private val barcodes = BarcodeScanning.getClient(BarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E).build())
    private val text = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    override suspend fun route(photo: Bitmap): RouteVerdict = coroutineScope {
        val img = InputImage.fromBitmap(photo, 0)
        val code = async { runCatching { barcodes.process(img).await().wholeCode(photo.width, photo.height) }.getOrNull() }
        val words = async { runCatching { text.process(img).await().text }.getOrDefault("") }
        val (probs, quality) = async(Dispatchers.Default) { classify(photo) }.await()
        val t = words.await()
        val label = Label.parse(t)
        if (app.kasrazen.BuildConfig.DEBUG && label != null) Log.d(TAG, "label text: ${t.replace('\n', '|')} -> $label")
        Router.fromClassifier(probs, quality, code.await(), label, threshold)
    }

    /** Route probabilities (calibrated in the graph) and photo quality, 0 unusable … 1 sharp. */
    suspend fun classify(photo: Bitmap): Pair<Map<Route, Double>, Double> = lock.withLock {
        val t0 = SystemClock.elapsedRealtime()
        val input = pixels(photo, size)
        val t1 = SystemClock.elapsedRealtime()
        val probs = Array(1) { FloatArray(routes.size) }
        val quality = Array(1) { FloatArray(1) }
        interpreter.runForMultipleInputsOutputs(arrayOf<Any>(input), mapOf<Int, Any>(probsIdx to probs, qualityIdx to quality))
        Log.d(TAG, "resize ${t1 - t0} ms + model ${SystemClock.elapsedRealtime() - t1} ms: ${routes.zip(probs[0].toList())}")
        routes.indices.associate { routes[it] to probs[0][it].toDouble() } to quality[0][0].toDouble()
    }

    override fun close() { interpreter.close(); barcodes.close(); text.close() }

    companion object {
        private const val TAG = "CnnRouter"
        private const val DIR = "router"

        /** The classifier router if the app ships one, else null (the caller falls back to [KitRouter]). */
        fun open(ctx: Context): CnnRouter? = runCatching {
            val names = ctx.assets.list(DIR).orEmpty()
            if ("router.tflite" !in names || "router_meta.json" !in names) return null
            val bytes = ctx.assets.open("$DIR/router.tflite").use { it.readBytes() }
            val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { rewind() }
            val meta = JSONObject(ctx.assets.open("$DIR/router_meta.json").bufferedReader().use { it.readText() })
            CnnRouter(model, meta)
        }.onFailure { Log.w(TAG, "classifier router unavailable, using ML Kit", it) }.getOrNull()

        /**
         * What training does (classifier/train_router.py `phone_tensor`): stretch to size×size, RGB in 0..1, NHWC.
         * Big photos are halved first so the last bilinear step doesn't alias (PIL's resize filters over the whole
         * footprint; Android's single bilinear step on a 4000 px photo would sample only a few pixels).
         */
        fun pixels(src: Bitmap, size: Int): ByteBuffer {
            var b = src
            while (b.width >= size * 4 && b.height >= size * 4) {
                val half = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
                if (b !== src) b.recycle()
                b = half
            }
            val s = Bitmap.createScaledBitmap(b, size, size, true)
            if (b !== src && b !== s) b.recycle()
            val px = IntArray(size * size).also { s.getPixels(it, 0, size, 0, 0, size, size) }
            if (s !== src) s.recycle()
            val buf = ByteBuffer.allocateDirect(4 * 3 * size * size).order(ByteOrder.nativeOrder())
            for (p in px) {
                buf.putFloat(((p shr 16) and 0xFF) / 255f)
                buf.putFloat(((p shr 8) and 0xFF) / 255f)
                buf.putFloat((p and 0xFF) / 255f)
            }
            return buf.apply { rewind() }
        }
    }
}
