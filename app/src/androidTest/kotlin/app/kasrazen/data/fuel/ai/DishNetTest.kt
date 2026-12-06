package app.kasrazen.data.fuel.ai

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The dish recognizer on this phone: time per photo (views + model) and what it names, for the test-APK plates
 * (assets/foodtest) and any photos pushed to files/foodtest. `-e only rajma,thali` limits the photos. Tag "DishNet".
 */
@RunWith(AndroidJUnit4::class)
class DishNetTest {
    @Test fun readsPlatesFast() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val net = DishNet.open(ctx)
        assertNotNull("assets/dish is missing from this build", net)
        val only = InstrumentationRegistry.getArguments().getString("only")?.split(',')
        fun wanted(n: String) = n.endsWith(".jpg") && (only == null || only.any { it in n })
        val photos = inst.context.assets.list("foodtest").orEmpty().filter(::wanted).sorted().map { n ->
            n to inst.context.assets.open("foodtest/$n").use { BitmapFactory.decodeStream(it) }
        } + ctx.getExternalFilesDir("foodtest")!!.listFiles().orEmpty().filter { wanted(it.name) }.map { it.name to BitmapFactory.decodeFile(it.path) }
        val times = mutableListOf<Long>()
        net!!.read(photos.first().second)   // first call allocates; time the rest like a warm app
        for ((name, b) in photos) {
            val t0 = SystemClock.elapsedRealtime()
            val r = net.read(b)
            val ms = SystemClock.elapsedRealtime() - t0
            times += ms
            Log.i(TAG, "$name ${ms} ms sure=${r.sure} items=${r.items.map { "${it.displayName} ${it.grams.toInt()} g" }} top=${r.scores.take(3).map { "${it.first} %.2f".format(it.second) }}")
        }
        val sorted = times.sorted()
        Log.i(TAG, "photos ${times.size}, median ${sorted[sorted.size / 2]} ms, max ${sorted.last()} ms")
        assertTrue("median read over 1 s", sorted[sorted.size / 2] < 1000)
    }

    private companion object { const val TAG = "DishNet" }
}
