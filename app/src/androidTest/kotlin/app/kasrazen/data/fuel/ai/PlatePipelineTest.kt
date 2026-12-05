package app.kasrazen.data.fuel.ai

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kasrazen.data.fuel.FoodDb
import app.kasrazen.fuel.ScaleHint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.roundToInt

/**
 * The whole photo path on real pictures (androidTest/assets/foodtest, openly licensed, see SOURCES.md): router →
 * Gemma 4 E2B → database. Needs the model file in the app's models folder (ModelStore's path); skipped without it.
 * Every result is logged under tag "Plate" so a run can be read back with `adb logcat -s Plate`.
 */
@RunWith(AndroidJUnit4::class)
class PlatePipelineTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    @Test fun readsPhotosEndToEnd() = runBlocking {
        val model = File(ctx.getExternalFilesDir("models"), "gemma-4-E2B-it.litertlm")
        assumeTrue("no model at $model", model.length() > 2_000_000_000L)
        // -e only rajma,paneer  → just the photos whose names contain one of these
        val only = InstrumentationRegistry.getArguments().getString("only")?.split(',')
        val photos = inst.context.assets.list("foodtest").orEmpty().filter { n -> n.endsWith(".jpg") && (only == null || only.any { it in n }) }.sorted()
            .map { n -> File(ctx.cacheDir, n).apply { outputStream().use { o -> inst.context.assets.open("foodtest/$n").use { it.copyTo(o) } } } } +
            // Photos pushed to files/foodtest (kept off git), e.g. a plate photographed on a tester's phone.
            ctx.getExternalFilesDir("foodtest")!!.listFiles().orEmpty().filter { f -> f.name.endsWith(".jpg") && (only == null || only.any { it in f.name }) }
        val router = CnnRouter.open(ctx) ?: KitRouter()
        val budget = InstrumentationRegistry.getArguments().getString("budget")?.toInt() ?: GemmaVision.VISUAL_TOKENS
        val vision = GemmaVision(ctx, { model }, CoroutineScope(Dispatchers.Default + SupervisorJob()), budget)
        val db = FoodDb.open(ctx)
        Log.i(TAG, "router ${router::class.simpleName}, ${photos.size} photos, $budget image tokens")
        for (f in photos) {
            val name = f.name
            val bmp = BitmapFactory.decodeFile(f.path)
            var t = SystemClock.elapsedRealtime()
            val v = router.route(bmp)
            val routeMs = SystemClock.elapsedRealtime() - t
            Log.i(TAG, "$name | route ${v.route} in $routeMs ms | ${v.choice.entries.joinToString { "${it.key.name.take(5)}=${"%.2f".format(it.value)}" }}")
            t = SystemClock.elapsedRealtime()
            var firstItemMs = -1L
            val seen = runCatching { vision.analyze(f, ScaleHint.Anchors) { if (firstItemMs < 0) firstItemMs = SystemClock.elapsedRealtime() - t } }
            val visionMs = SystemClock.elapsedRealtime() - t
            seen.onFailure { Log.e(TAG, "$name | vision FAILED after $visionMs ms (${vision.backend}): ${it.message}", it) }
            val s = seen.getOrNull() ?: continue
            Log.i(TAG, "$name | vision ${vision.backend} $visionMs ms (first food at $firstItemMs ms) | ${s.mealName} | " +
                s.items.joinToString { "${it.term} ${it.grams.roundToInt()} g (${it.prep})" })
            val g = db.ground(s)
            val total = g.items.sumOf { it.nutrients.kcal }
            Log.i(TAG, "$name | grounded ${g.items.joinToString { "${it.food.name} ${it.grams.roundToInt()} g = ${it.nutrients.kcal.roundToInt()} kcal [${it.trust}]" }}" +
                " | unmatched ${g.unmatched} | total ${total.roundToInt()} kcal")
        }
        vision.unload()
    }

    private companion object { const val TAG = "Plate" }
}
