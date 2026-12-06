package app.kasrazen.data.fuel.ai

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import java.io.File

/** How much memory this phone has. Photo reading runs on every phone; this only tunes copy and limits. */
data class DeviceClass(val ramBytes: Long) {
    val ramGb: Double get() = ramBytes / 1_073_741_824.0
    /** A phone sold as "4 GB" reports about 3.6 GB. */
    val lite: Boolean get() = ramBytes < 3_400_000_000L

    companion object {
        fun of(ctx: Context): DeviceClass {
            val mi = ActivityManager.MemoryInfo()
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            return DeviceClass(mi.totalMem)
        }

        /**
         * Up to v0.2.x the app could download a 2.6 GB on-device food model (Gemma). v0.3 reads plates with the
         * built-in recognizer and, if the user turns it on, Gemini; the old file is deleted so the space comes back.
         */
        fun removeOldFoodModel(ctx: Context) {
            val dirs = listOfNotNull(ctx.getExternalFilesDir("models"), File(ctx.filesDir, "models"))
            for (d in dirs) d.listFiles().orEmpty().filter { it.name.startsWith("gemma") }.forEach { f ->
                val mb = f.length() / 1_048_576
                if (f.delete()) Log.i("DeviceClass", "deleted old food model ${f.name} ($mb MB)")
                else Log.w("DeviceClass", "couldn't delete old food model ${f.path} ($mb MB)")
            }
        }
    }
}

/** A photo couldn't be read; the message is shown to the user as is. */
class VisionError(message: String, cause: Throwable? = null) : Exception(message, cause)
