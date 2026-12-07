package app.kasrazen.data.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.kasrazen.BuildConfig
import app.kasrazen.KasrazenApp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.net.HttpURLConnection
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Opt-in, anonymous sharing for the beta: plate photos with what the app read and what the user fixed (to retrain
 * the recognizer), plus crash reports and a few usage counts. Off until the user turns it on.
 *
 * Nothing names the user: rows carry a random install ID (resettable), the app version and the phone model. Photos
 * are shrunk to [EDGE] px and re-encoded, which drops location and camera data. Everything waits in a private outbox
 * and goes up with WorkManager when there's internet; turning sharing off empties the outbox. The server (Supabase)
 * only lets the app add rows and photos, never read them back.
 */
class Share(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("share", Context.MODE_PRIVATE)
    private val outbox = File(ctx.filesDir, "share/outbox")

    /** This build has somewhere to send to (the developer's Supabase project in local.properties). */
    val configured: Boolean get() = BuildConfig.SHARE_URL.isNotBlank() && BuildConfig.SHARE_KEY.isNotBlank()

    /** The user's choice. Asked once in onboarding; changeable in You. */
    var on: Boolean
        get() = configured && prefs.getBoolean("on", false)
        set(v) {
            prefs.edit { putBoolean("on", v) }
            if (v) { daily(); kick() } else outbox.deleteRecursively()
        }

    /** A random ID for this install, so rows from one phone can be grouped. Not tied to anything else. */
    val id: String get() = prefs.getString("id", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("id", it) } }

    fun resetId() = prefs.edit { putString("id", UUID.randomUUID().toString()) }

    /**
     * One logged photo plate: the photo, the phone's and Gemini's reading, what was logged, the user's words and
     * who answered. Food names are foods.db rows with grams ("Dal tadka (toor / arhar)|150").
     */
    fun plate(photo: File?, phone: List<String>, gemini: List<String>?, logged: List<String>, words: String?, reader: String) {
        if (!on || full()) return
        val stem = stem()
        val pic = photo?.takeIf { it.exists() }?.let { runCatching { shrink(it, File(dir(), "$stem.jpg")) }.getOrNull() }
        put(stem, "plates", buildJsonObject {
            put("phone", list(phone)); put("gemini", gemini?.let(::list) ?: JsonNull); put("logged", list(logged))
            put("words", words?.take(500)); put("reader", reader)
        }, pic?.name)
    }

    /** A usage count or a measurement: plate reads, sessions, the daily open. */
    fun event(kind: String, data: Map<String, Any?> = emptyMap()) {
        if (!on || full()) return
        put(stem(), "events", buildJsonObject { put("kind", kind); put("device", device()); put("data", obj(data)) })
    }

    /** Called from the crash handler: written now, sent at the next start. Never throws. */
    fun crash(e: Throwable) {
        if (!on) return
        runCatching {
            val trace = e.stackTraceToString().lines().take(60).joinToString("\n")
            put(stem(), "events", buildJsonObject { put("kind", "crash"); put("device", device()); put("data", buildJsonObject { put("trace", trace) }) }, kick = false)
        }
    }

    /** One "open" a day (the phone, RAM and app version), and a push for anything left from last time. */
    fun daily() {
        if (!on) return
        val today = LocalDate.now().toString()
        if (prefs.getString("day", null) != today) { prefs.edit { putString("day", today) }; event("open") }
        kick()
    }

    // ---------------------------------------------------------------- outbox

    private fun dir() = outbox.apply { mkdirs() }
    private fun stem() = "${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(8)}"

    /** Capped so a phone that's offline for weeks never fills up. */
    private fun full() = (outbox.listFiles()?.sumOf { it.length() } ?: 0L) > MAX_BYTES

    private fun put(stem: String, table: String, row: JsonObject, photo: String? = null, kick: Boolean = true) {
        val rec = buildJsonObject { put("table", table); put("row", row); put("photo", photo) }
        File(dir(), "$stem.json.tmp").apply { writeText(rec.toString()); renameTo(File(outbox, "$stem.json")) }
        if (kick) kick()
    }

    private fun kick() {
        val work = OneTimeWorkRequestBuilder<ShareWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        runCatching { WorkManager.getInstance(ctx).enqueueUniqueWork("share", ExistingWorkPolicy.APPEND_OR_REPLACE, work) }
    }

    /**
     * Sends everything waiting, oldest first. True when the outbox is empty (or sharing was turned off); false asks
     * WorkManager to retry later. A record the server refuses outright (4xx other than 429) is dropped, not retried.
     */
    internal fun flush(): Boolean {
        if (!on) { outbox.deleteRecursively(); return true }
        val records = outbox.listFiles { f -> f.name.endsWith(".json") }?.sortedBy { it.name }.orEmpty()
        for (f in records) {
            val rec = runCatching { Json.parseToJsonElement(f.readText()).jsonObject }.getOrNull() ?: run { f.delete(); continue }
            val table = rec["table"]?.jsonPrimitive?.content ?: run { f.delete(); continue }
            val photoName = (rec["photo"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val photo = photoName?.let { File(outbox, it) }?.takeIf { it.exists() }
            var path: String? = null
            if (photo != null) {
                path = "$id/${photo.name}"
                when (val code = send("storage/v1/object/plates/$path", photo.readBytes(), "image/jpeg")) {
                    in 200..299, 409 -> Unit                       // 409: already there from an earlier try
                    429, in 500..599, -1 -> return false
                    else -> { android.util.Log.w(TAG, "photo refused: $code"); path = null }
                }
            }
            val row = buildJsonObject {
                put("install", id); put("app", BuildConfig.VERSION_NAME)
                if (table == "plates") put("photo", path)
                rec["row"]!!.jsonObject.forEach { (k, v) -> put(k, v) }
            }
            when (val code = send("rest/v1/$table", row.toString().toByteArray(), "application/json")) {
                in 200..299 -> Unit
                429, in 500..599, -1 -> return false
                else -> android.util.Log.w(TAG, "$table row refused: $code")
            }
            f.delete(); photo?.delete()
        }
        // Photos whose record went missing.
        outbox.listFiles { f -> f.name.endsWith(".jpg") && !File(outbox, f.nameWithoutExtension + ".json").exists() }?.forEach { it.delete() }
        return true
    }

    /** One POST to Supabase; the HTTP status, or -1 when there was no answer. */
    private fun send(path: String, body: ByteArray, type: String): Int = runCatching {
        val c = java.net.URI("${BuildConfig.SHARE_URL}/$path").toURL().openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.setRequestProperty("apikey", BuildConfig.SHARE_KEY)
            // Legacy anon keys are JWTs and also go as the bearer; new publishable keys (sb_publishable_…) only as apikey.
            if (BuildConfig.SHARE_KEY.startsWith("eyJ")) c.setRequestProperty("Authorization", "Bearer ${BuildConfig.SHARE_KEY}")
            c.setRequestProperty("Content-Type", type)
            c.setRequestProperty("Prefer", "return=minimal")
            c.outputStream.use { it.write(body) }
            c.responseCode
        } finally { c.disconnect() }
    }.getOrDefault(-1)

    private fun device() = buildJsonObject {
        put("model", "${Build.MANUFACTURER} ${Build.MODEL}".take(60))
        put("android", Build.VERSION.SDK_INT)
        val mem = android.app.ActivityManager.MemoryInfo().also { (ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }
        put("ram_gb", Math.round(mem.totalMem / 1e9 * 10) / 10.0)
    }

    /**
     * The photo at most [EDGE] px on the long side, turned upright, re-encoded: re-encoding drops EXIF, so location
     * and camera details never leave the phone.
     */
    private fun shrink(src: File, dst: File): File {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= EDGE) sample *= 2
        var b = BitmapFactory.decodeFile(src.path, BitmapFactory.Options().apply { inSampleSize = sample })!!
        val deg = when (runCatching { ExifInterface(src.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
        }
        val k = minOf(1f, EDGE.toFloat() / maxOf(b.width, b.height))
        if (deg != 0f || k < 1f) {
            val m = Matrix().apply { postScale(k, k); postRotate(deg) }
            b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
        }
        dst.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        b.recycle()
        return dst
    }

    private fun list(xs: List<String>) = kotlinx.serialization.json.JsonArray(xs.map { JsonPrimitive(it.take(120)) })

    private fun obj(m: Map<String, Any?>): JsonObject = JsonObject(m.mapValues { (_, v) -> json(v) })
    private fun json(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        else -> JsonPrimitive(v.toString().take(200))
    }

    companion object {
        private const val TAG = "Share"
        private const val EDGE = 768
        private const val MAX_BYTES = 30L * 1024 * 1024
    }
}

/** Empties the outbox in the background when there's internet; retried with backoff if the server is away. */
class ShareWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val share = (applicationContext as KasrazenApp).container.share
        val done = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { share.flush() }
        return if (done) Result.success() else Result.retry()
    }
}
