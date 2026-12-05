package app.kasrazen.data.fuel.ai

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kasrazen.fuel.ScaleHint
import app.kasrazen.fuel.Vision
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Where a photo read spends its time: engine start, prefill (image + prompt) and decode, for each runtime setting
 * passed with `-e cfg budget=140,spec=1,ynn=1` and each photo in `-e only`. Logs under tag "Speed".
 */
@OptIn(ExperimentalApi::class)
@RunWith(AndroidJUnit4::class)
class VisionSpeedTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    @Test fun timeOneConfig() {
        val model = File(ctx.getExternalFilesDir("models"), "gemma-4-E2B-it.litertlm")
        assumeTrue(model.length() > 2_000_000_000L)
        val args = InstrumentationRegistry.getArguments()
        val cfg = args.getString("cfg").orEmpty().split(',').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val only = args.getString("only")?.split(',')
        val extra = ctx.getExternalFilesDir("foodtest")!!
        val photos = inst.context.assets.list("foodtest").orEmpty().filter { n -> n.endsWith(".jpg") && (only == null || only.any { it in n }) }.sorted()
            .map { n -> File(ctx.cacheDir, n).apply { outputStream().use { o -> inst.context.assets.open("foodtest/$n").use { it.copyTo(o) } } } } +
            extra.listFiles().orEmpty().filter { f -> f.name.endsWith(".jpg") && (only == null || only.any { it in f.name }) }

        ExperimentalFlags.enableBenchmark = true
        cfg["budget"]?.let { ExperimentalFlags.visualTokenBudget = it.toInt() }
        cfg["spec"]?.let { ExperimentalFlags.enableSpeculativeDecoding = it == "1" }
        cfg["ynn"]?.let { ExperimentalFlags.enableYnnpack = it == "1" }
        val threads = cfg["threads"]?.toInt()
        var t = SystemClock.elapsedRealtime()
        val e = Engine(EngineConfig(model.path, Backend.CPU(threads, null), Backend.CPU(threads, null), null, GemmaVision.CONTEXT, 1, ctx.cacheDir.path))
        e.initialize()
        Log.i(TAG, "cfg $cfg | init ${SystemClock.elapsedRealtime() - t} ms")
        val format = cfg["format"] ?: "json"
        for (p in photos) {
            t = SystemClock.elapsedRealtime()
            e.createConversation(ConversationConfig(
                systemInstruction = Contents.of(Vision.SYSTEM),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.1),
                maxOutputToken = GemmaVision.MAX_OUT,
                thinkingConfig = ThinkingConfig(enableThinking = false),
            )).use { c ->
                val reply = c.sendMessage(Message.user(Contents.of(Content.ImageFile(p.path), Content.Text(Vision.prompt(ScaleHint.Anchors))))).toString()
                val ms = SystemClock.elapsedRealtime() - t
                val b = c.getBenchmarkInfo()
                Log.i(TAG, "${p.name} [$format] total $ms ms | ttft ${"%.1f".format(b.timeToFirstTokenInSecond)} s | prefill ${b.lastPrefillTokenCount} tok " +
                    "@ ${"%.0f".format(b.lastPrefillTokensPerSecond)}/s | decode ${b.lastDecodeTokenCount} tok @ ${"%.1f".format(b.lastDecodeTokensPerSecond)}/s | marks ${b.markDurationsInSecond}")
                Log.i(TAG, "${p.name} reply: ${reply.replace('\n', ' ').take(700)}")
            }
        }
        e.close()
    }

    /** Loading and closing the model repeatedly must not grow native memory: on a 4 GB phone each leaked copy costs ~600 MB. */
    @Test fun closeFreesMemory() = kotlinx.coroutines.runBlocking {
        val model = File(ctx.getExternalFilesDir("models"), "gemma-4-E2B-it.litertlm")
        assumeTrue(model.length() > 2_000_000_000L)
        val photo = File(ctx.cacheDir, "m.jpg").apply { outputStream().use { o -> inst.context.assets.open("foodtest/rajma_chawal_0.jpg").use { it.copyTo(o) } } }
        val vision = GemmaVision(ctx, { model }, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default))
        fun mb() = android.os.Debug.getNativeHeapAllocatedSize() / 1_048_576
        Log.i(TAG, "native before: ${mb()} MB")
        repeat(3) { i ->
            val t = SystemClock.elapsedRealtime()
            vision.analyze(photo, ScaleHint.Anchors)
            Log.i(TAG, "round $i read ${SystemClock.elapsedRealtime() - t} ms, native loaded: ${mb()} MB")
            vision.unload()
            System.gc(); Thread.sleep(500)
            Log.i(TAG, "round $i native after unload: ${mb()} MB")
        }
    }

    private companion object { const val TAG = "Speed" }
}
