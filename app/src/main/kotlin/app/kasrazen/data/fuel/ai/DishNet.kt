package app.kasrazen.data.fuel.ai

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import app.kasrazen.fuel.DishMeta
import app.kasrazen.fuel.Dishware
import app.kasrazen.fuel.Plate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * The fast dish recognizer (ml-pipeline/dish): a MobileNetV3 trained ahead of time on Indian dishes, shipped in the
 * APK (assets/dish/), run with LiteRT in well under a second. It reads every plate photo first; the 2.6 GB photo
 * model is asked only about plates it isn't sure of, and only when downloaded.
 *
 * One call scores five views: the whole photo and its four corner tiles, cut exactly as train_dish.py cuts them
 * (photo stretched to 2×size square, corners `tile` of the side, each stretched to size).
 */
class DishNet private constructor(model: ByteBuffer, val meta: DishMeta) {
    private val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(4))
    private val lock = Mutex()

    /** How long the last read took, in ms (resize + model), for the confirm screen and logs. */
    var lastMs: Long = 0; private set

    suspend fun read(photo: Bitmap, dishware: Dishware = Dishware()): Plate.Reading = lock.withLock {
        withContext(Dispatchers.Default) {
            val t0 = SystemClock.elapsedRealtime()
            val input = views(photo, meta.size, meta.tile)
            val t1 = SystemClock.elapsedRealtime()
            val out = Array(1) { FloatArray(meta.classes.size) }
            interpreter.run(input, out)
            lastMs = SystemClock.elapsedRealtime() - t0
            val r = Plate.read(out[0], meta, dishware)
            Log.i(TAG, "views ${t1 - t0} ms + model ${lastMs - (t1 - t0)} ms | sure=${r.sure} | ${r.scores.joinToString { "${it.first} %.2f".format(it.second) }}")
            r
        }
    }

    fun close() = interpreter.close()

    companion object {
        private const val TAG = "DishNet"
        private const val DIR = "dish"

        /** The recognizer if the app ships one (assets/dish/dishnet.tflite + classes.json), else null. */
        fun open(ctx: Context): DishNet? = runCatching {
            val names = ctx.assets.list(DIR).orEmpty()
            if ("dishnet.tflite" !in names || "classes.json" !in names) return null
            val bytes = ctx.assets.open("$DIR/dishnet.tflite").use { it.readBytes() }
            val model = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).put(bytes).apply { rewind() }
            DishNet(model, DishMeta.parse(ctx.assets.open("$DIR/classes.json").bufferedReader().use { it.readText() }))
        }.onFailure { Log.w(TAG, "dish recognizer unavailable", it) }.getOrNull()

        /** (5, size, size, 3) floats in 0..1: whole, top-left, top-right, bottom-left, bottom-right. */
        fun views(photo: Bitmap, size: Int, tile: Double): ByteBuffer {
            val big = size * 2
            // Halve big photos first, as CnnRouter.pixels does, so the stretch to 2×size doesn't alias.
            var b = photo
            while (b.width >= big * 4 && b.height >= big * 4) {
                val half = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
                if (b !== photo) b.recycle()
                b = half
            }
            val square = Bitmap.createScaledBitmap(b, big, big, true)
            if (b !== photo && b !== square) b.recycle()
            val t = (big * tile).roundToInt()
            val crops = listOf(0 to 0, 0 to 0, big - t to 0, 0 to big - t, big - t to big - t)
            val buf = ByteBuffer.allocateDirect(5 * 4 * 3 * size * size).order(ByteOrder.nativeOrder())
            val px = IntArray(size * size)
            crops.forEachIndexed { i, (x, y) ->
                val src = if (i == 0) square else Bitmap.createBitmap(square, x, y, t, t)
                val s = Bitmap.createScaledBitmap(src, size, size, true)
                s.getPixels(px, 0, size, 0, 0, size, size)
                for (p in px) {
                    buf.putFloat(((p shr 16) and 0xFF) / 255f)
                    buf.putFloat(((p shr 8) and 0xFF) / 255f)
                    buf.putFloat((p and 0xFF) / 255f)
                }
                if (s !== src) s.recycle()
                if (src !== square) src.recycle()
            }
            if (square !== photo) square.recycle()
            return buf.apply { rewind() }
        }
    }
}
