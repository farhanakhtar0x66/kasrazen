package app.kasrazen.data.fuel.ai

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import app.kasrazen.BuildConfig
import app.kasrazen.fuel.ScaleHint
import app.kasrazen.fuel.Seen
import app.kasrazen.fuel.Vision
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** System 2: names the foods in a photo and estimates grams. Never totals calories. */
interface FoodVisionEngine {
    suspend fun analyze(image: File, hint: ScaleHint): Seen
}

class VisionError(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Gemma 4 E2B through LiteRT-LM. Loaded only when the plate camera needs it, unloaded [IDLE_MS] after the last read
 * (or at once when Android is short of memory), so the 2.6 GB file costs nothing while you aren't photographing food.
 * GPU first, CPU if the phone's GPU path won't start.
 */
class GemmaVision(private val ctx: Context, private val model: () -> File?, private val scope: CoroutineScope) : FoodVisionEngine {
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
        scope.launch(Dispatchers.Default) { runCatching { lock.withLock { ensure(); scheduleUnload(PRELOAD_IDLE_MS) } } }
    }

    override suspend fun analyze(image: File, hint: ScaleHint): Seen = lock.withLock {
        withContext(Dispatchers.Default) {
            unloadJob?.cancel()
            val e = ensure()
            _phase.value = Phase.READING
            try {
                // The runtime may treat the JSON format as a hint only, so an unreadable answer gets one free-form retry.
                read(ask(e, image, hint, constrained = true))
                    ?: read(ask(e, image, hint, constrained = false))
                    ?: throw VisionError("Couldn't read the model's answer. Try another photo.")
            } finally {
                _phase.value = Phase.READY
                scheduleUnload()
            }
        }
    }

    /**
     * One fresh conversation per photo, so nothing from the last plate leaks into this one. Thinking off,
     * greedy decoding, output capped at [MAX_OUT] tokens and, when the runtime allows it, held to [Vision.SCHEMA].
     */
    private fun ask(e: Engine, image: File, hint: ScaleHint, constrained: Boolean): String? = try {
        e.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(Vision.SYSTEM),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.1),
                maxOutputToken = MAX_OUT,
                thinkingConfig = ThinkingConfig(enableThinking = false),
                enableResponseFormat = constrained,
            )
        ).use { c ->
            val msg = Message.user(Contents.of(Content.ImageFile(image.absolutePath), Content.Text(Vision.prompt(hint))))
            val reply = if (constrained) c.sendMessage(msg, responseFormat = ResponseFormat.json(Vision.SCHEMA)) else c.sendMessage(msg)
            reply.toString()
        }
    } catch (t: Throwable) {
        if (!constrained) throw VisionError("The model failed to read the photo.", t)
        Log.w(TAG, "constrained decoding unavailable, retrying free-form", t)
        null
    }

    private fun read(reply: String?): Seen? = reply?.let { r ->
        Vision.parse(r).also { if (it == null) Log.w(TAG, "unreadable reply (${r.length} chars): ${r.take(600)}") }
    }

    private fun ensure(): Engine {
        engine?.let { return it }
        val f = model() ?: throw VisionError("The food model isn't downloaded yet.")
        _phase.value = Phase.LOADING
        val e = open(f, gpu = true) ?: open(f, gpu = false)
        if (e == null) { _phase.value = Phase.UNLOADED; throw VisionError("The food model wouldn't start. The file may be damaged; delete and download it again.") }
        engine = e
        _phase.value = Phase.READY
        return e
    }

    private fun open(f: File, gpu: Boolean): Engine? = try {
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
        engine = null
        _phase.value = Phase.UNLOADED
    }

    companion object {
        private const val TAG = "GemmaVision"
        const val IDLE_MS = 45_000L
        /** Warmed up but no photo yet: let go after two minutes of framing. */
        const val PRELOAD_IDLE_MS = 120_000L
        /** Context window: image tokens + prompt + answer fit well inside this. */
        const val CONTEXT = 2048
        const val MAX_OUT = 768   // a 3–4 item plate in pretty-printed JSON is ~450 tokens; 300 cut answers off
    }
}
