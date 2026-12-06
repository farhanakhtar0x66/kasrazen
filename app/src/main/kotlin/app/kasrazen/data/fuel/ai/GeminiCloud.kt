package app.kasrazen.data.fuel.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import app.kasrazen.fuel.Cloud
import app.kasrazen.fuel.GeminiClient
import app.kasrazen.fuel.Seen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Gemini Flash-Lite as the plate's second reader, with the user's own key ([CloudKey]). Only the photo, shrunk to
 * [EDGE] px, and the prompt are sent. Errors come back as [app.kasrazen.fuel.CloudError] with words for the screen.
 */
class GeminiCloud(
    private val keys: CloudKey,
    /** Exact foods.db names Gemini may answer with (the recognizer's rows plus common sides). */
    private val menu: () -> List<String> = { emptyList() },
    private val client: GeminiClient = GeminiClient({ keys.get() }),
) {
    val ready: Boolean get() = keys.ready

    var lastMs: Long = 0; private set

    suspend fun read(photo: File, guesses: List<String>, hint: String? = null, current: List<String> = emptyList(), correction: String? = null): Seen =
        withContext(Dispatchers.IO) {
            val t0 = SystemClock.elapsedRealtime()
            val jpeg = shrink(photo)
            val prompt = Cloud.prompt(guesses, hint, keys.dishware, current, correction, menu())
            try {
                client.read(jpeg, prompt)
            } catch (e: app.kasrazen.fuel.CloudError) {
                Log.w(TAG, "gemini refused: ${e.code} ${e.detail}")
                // The key's shape only, never its characters: standard Gemini keys are 39 chars starting "AIza".
                if (app.kasrazen.BuildConfig.DEBUG) keys.get()?.let { k ->
                    Log.w(TAG, "key shape: length ${k.length}, standard prefix ${k.startsWith("AIza")}, spaces ${k.any { it.isWhitespace() }}, " +
                        "non-ascii ${k.any { it.code > 126 }}, other chars ${k.filterNot { it.isLetterOrDigit() || it == '-' || it == '_' }.length}")
                }
                throw e
            } finally {
                lastMs = SystemClock.elapsedRealtime() - t0
                Log.i(TAG, "gemini ${GeminiClient.MODEL}: ${jpeg.size / 1024} KB sent, $lastMs ms")
            }
        }

    /** The long edge at most [EDGE] px, JPEG quality 82: ~40–90 KB, enough detail for food and quick on mobile data. */
    private fun shrink(photo: File): ByteArray {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(photo.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= EDGE) sample *= 2
        val b = BitmapFactory.decodeFile(photo.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return photo.readBytes()
        val k = EDGE.toFloat() / maxOf(b.width, b.height)
        val s = if (k < 1f) Bitmap.createScaledBitmap(b, (b.width * k).toInt(), (b.height * k).toInt(), true) else b
        return ByteArrayOutputStream().use { out -> s.compress(Bitmap.CompressFormat.JPEG, 82, out); out.toByteArray() }
            .also { if (s !== b) s.recycle(); b.recycle() }
    }

    private companion object {
        const val TAG = "GeminiCloud"
        const val EDGE = 768
    }
}
