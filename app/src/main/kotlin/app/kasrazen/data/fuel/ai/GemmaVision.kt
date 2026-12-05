package app.kasrazen.data.fuel.ai

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import app.kasrazen.BuildConfig
import app.kasrazen.fuel.ScaleHint
import app.kasrazen.fuel.Seen
import app.kasrazen.fuel.SeenItem
import app.kasrazen.fuel.Vision
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import android.os.SystemClock
import java.io.File

/** System 2: names the foods in a photo and estimates grams. Never totals calories. */
interface FoodVisionEngine {
    /** [onItems] gets the foods read so far, each time another line of the answer is finished. */
    suspend fun analyze(image: File, hint: ScaleHint, onItems: (List<SeenItem>) -> Unit = {}): Seen
}

class VisionError(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Gemma 4 E2B through LiteRT-LM. Loaded only when the plate camera needs it, unloaded [IDLE_MS] after the last read
 * (or at once when Android is short of memory), so the 2.6 GB file costs nothing while you aren't photographing food.
 * GPU first, CPU if the phone's GPU path won't start.
 */
class GemmaVision(
    private val ctx: Context, private val model: () -> File?, private val scope: CoroutineScope,
    private val visualTokens: Int = VISUAL_TOKENS,
) : FoodVisionEngine {
    enum class Phase { UNLOADED, LOADING, READY, READING }

    private val _phase = MutableStateFlow(Phase.UNLOADED)
    val phase: StateFlow<Phase> = _phase
    var backend: String = "—"; private set

    private val lock = Mutex()
    private var engine: Engine? = null
    private var unloadJob: Job? = null

    init {
        Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
        ctx.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) { if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) scope.launch { unload() } }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Android") override fun onLowMemory() { scope.launch { unload() } }
        })
    }

    /** Warm it up while the user is still framing the shot. */
    fun preload() {
        scope.launch(Dispatchers.Default) { runCatching { lock.withLock { warm(ensure()); scheduleUnload(PRELOAD_IDLE_MS) } } }
    }

    private var warmed: Engine? = null

    /**
     * A one-token read of a blank image, once per load. It pulls the weights into memory while the user is still
     * framing the shot; without it the first real photo after a load took twice as long on a 4 GB emulator.
     */
    private fun warm(e: Engine) {
        if (warmed === e) return
        val t0 = SystemClock.elapsedRealtime()
        runCatching {
            val blank = File(ctx.cacheDir, "warm.jpg")
            if (!blank.exists()) blank.outputStream().use {
                android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.RGB_565).apply { eraseColor(android.graphics.Color.GRAY) }
                    .compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it)
            }
            e.createConversation(ConversationConfig(maxOutputToken = 1, thinkingConfig = ThinkingConfig(enableThinking = false))).use { c ->
                c.sendMessage(Message.user(Contents.of(Content.ImageFile(blank.absolutePath), Content.Text("ok"))))
            }
            warmed = e
        }.onFailure { Log.w(TAG, "warm-up failed", it) }
        Log.i(TAG, "warmed in ${SystemClock.elapsedRealtime() - t0} ms")
    }

    /** How long the user waited for the last photo, for the confirm screen ("read in 12 s"). */
    var lastReadMs: Long = 0; private set

    override suspend fun analyze(image: File, hint: ScaleHint, onItems: (List<SeenItem>) -> Unit): Seen {
        // Timed from the moment the photo arrives, so the number shown includes any wait for loading or warm-up.
        val t0 = SystemClock.elapsedRealtime()
        return lock.withLock { withContext(Dispatchers.Default) {
            unloadJob?.cancel()
            val e = ensure()
            _phase.value = Phase.READING
            try {
                val reply = ask(e, image, hint, onItems)
                Vision.parse(reply) ?: run {
                    Log.w(TAG, "unreadable reply (${reply.length} chars): ${reply.take(600)}")
                    throw VisionError("Couldn't read the model's answer. Try another photo.")
                }
            } finally {
                lastReadMs = SystemClock.elapsedRealtime() - t0
                Log.i(TAG, "read in $lastReadMs ms on $backend, native heap ${nativeMb()} MB")
                _phase.value = Phase.READY
                scheduleUnload()
            }
        } }
    }

    /**
     * One fresh conversation per photo, so nothing from the last plate leaks into this one. Thinking off, greedy,
     * capped at [MAX_OUT] tokens. The answer streams in; each finished line is handed to [onItems] at once.
     */
    private suspend fun ask(e: Engine, image: File, hint: ScaleHint, onItems: (List<SeenItem>) -> Unit): String = try {
        e.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(Vision.SYSTEM),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.1),
                maxOutputToken = MAX_OUT,
                thinkingConfig = ThinkingConfig(enableThinking = false),
            )
        ).use { c ->
            val msg = Message.user(Contents.of(Content.ImageFile(image.absolutePath), Content.Text(Vision.prompt(hint))))
            val text = StringBuilder()
            var shown = 0
            c.sendMessageAsync(msg).collect { chunk ->
                text.append(chunk.toString())
                val done = text.lastIndexOf("\n")
                if (done > 0) {
                    val items = Vision.lines(text.substring(0, done))?.items.orEmpty()
                    if (items.size > shown) { shown = items.size; onItems(items) }
                }
            }
            text.toString()
        }
    } catch (t: Throwable) {
        if (t is kotlinx.coroutines.CancellationException) throw t
        throw VisionError("The model failed to read the photo.", t)
    }

    private fun ensure(): Engine {
        engine?.let { return it }
        val f = model() ?: throw VisionError("The food model isn't downloaded yet.")
        _phase.value = Phase.LOADING
        // A phone whose GPU path failed once goes straight to CPU next time instead of paying for the failure again.
        val prefs = ctx.getSharedPreferences("gemma", Context.MODE_PRIVATE)
        val gpuFailed = prefs.getInt("gpu_failed_version", -1) == BuildConfig.VERSION_CODE
        val e = (if (gpuFailed) null else open(f, gpu = true)?.also { prefs.edit().remove("gpu_failed_version").apply() }
            ?: run { prefs.edit().putInt("gpu_failed_version", BuildConfig.VERSION_CODE).apply(); null })
            ?: open(f, gpu = false)
        if (e == null) { _phase.value = Phase.UNLOADED; throw VisionError("The food model wouldn't start. The file may be damaged; delete and download it again.") }
        engine = e
        _phase.value = Phase.READY
        Log.i(TAG, "loaded on $backend, native heap ${nativeMb()} MB")
        return e
    }

    @OptIn(ExperimentalApi::class)
    private fun open(f: File, gpu: Boolean): Engine? = try {
        // Fewer image tokens: the vision encoder was the slowest single step, and 140 tokens read Indian plates as well as 280.
        ExperimentalFlags.visualTokenBudget = visualTokens
        Engine(
            EngineConfig(
                modelPath = f.absolutePath,
                backend = if (gpu) Backend.GPU() else Backend.CPU(),
                visionBackend = if (gpu) Backend.GPU() else Backend.CPU(),
                // Audio tower stays on disk unless voice notes are built in.
                audioBackend = if (BuildConfig.ENABLE_AUDIO_NOTES) Backend.CPU() else null,
                maxNumTokens = CONTEXT,
                maxNumImages = 1,
                cacheDir = ctx.cacheDir.path,
            )
        ).also { it.initialize(); backend = if (gpu) "GPU" else "CPU" }
    } catch (t: Throwable) {
        Log.w(TAG, "engine on ${if (gpu) "GPU" else "CPU"} failed", t)
        null
    }

    private fun scheduleUnload(after: Long = IDLE_MS) {
        unloadJob?.cancel()
        unloadJob = scope.launch { delay(after); unload() }
    }

    suspend fun unload() = lock.withLock {
        unloadJob?.cancel()
        engine?.let { runCatching { it.close() } }
        if (engine != null) Log.i(TAG, "unloading")
        engine = null
        _phase.value = Phase.UNLOADED
        Log.i(TAG, "unloaded, native heap ${nativeMb()} MB")
    }

    private fun nativeMb() = android.os.Debug.getNativeHeapAllocatedSize() / 1_048_576

    companion object {
        private const val TAG = "GemmaVision"
        const val IDLE_MS = 45_000L
        /** Warmed up but no photo yet: let go after two minutes of framing. */
        const val PRELOAD_IDLE_MS = 120_000L
        /** Context window: ~630 tokens of image and prompt plus a 256-token answer. Smaller is less KV cache on a 4 GB phone. */
        const val CONTEXT = 1280
        /** The line format is ~20 tokens a food, so eight foods and the meal line fit with room to spare. */
        const val MAX_OUT = 256
        const val VISUAL_TOKENS = 140
    }
}
