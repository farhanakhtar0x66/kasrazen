package app.kasrazen.data.fuel.ai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.kasrazen.fuel.Route
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteOrder

/** On-device check of the classifier router: loads from assets, runs, and times it. Skipped if the app ships none. */
@RunWith(AndroidJUnit4::class)
class CnnRouterTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    private fun photo(w: Int = 3000, h: Int = 4000) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.rgb(200, 190, 170))
        Canvas(this).drawCircle(w / 2f, h / 2f, w / 3f, Paint().apply { color = Color.rgb(150, 60, 30) })
    }

    @Test fun pixelsAreRgbInZeroToOneNhwc() {
        val b = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(255, 128, 0)) }
        val buf = CnnRouter.pixels(b, 224).order(ByteOrder.nativeOrder())
        assertEquals(4 * 3 * 224 * 224, buf.capacity())
        val f = buf.asFloatBuffer()
        assertEquals(1f, f.get(0), 1e-6f); assertEquals(128 / 255f, f.get(1), 1e-6f); assertEquals(0f, f.get(2), 1e-6f)
    }

    @Test fun loadsClassifiesAndRoutes() = runBlocking {
        val r = CnnRouter.open(ctx)
        assumeTrue("no router in assets/router", r != null)
        r!!
        val p = photo()
        repeat(3) { r.classify(p) }                                  // warm-up
        val ms = (1..10).map { val t = SystemClock.elapsedRealtimeNanos(); r.classify(p); (SystemClock.elapsedRealtimeNanos() - t) / 1e6 }
        val (probs, quality) = r.classify(p)
        Log.i("CnnRouterTest", "classify median ${ms.sorted()[ms.size / 2]} ms (min ${ms.min()}, max ${ms.max()}) on a 3000×4000 photo; probs $probs quality $quality")
        assertEquals(Route.entries.toSet(), probs.keys)
        assertEquals(1.0, probs.values.sum(), 1e-3)
        assertTrue(quality in 0.0..1.0)
        val v = r.route(p)                                            // with ML Kit's barcode/text reads alongside
        assertNotNull(v.route)
        Log.i("CnnRouterTest", "route ${v.route}, food ${v.food}")
        r.close()
    }
}
