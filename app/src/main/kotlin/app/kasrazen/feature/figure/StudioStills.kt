package app.kasrazen.feature.figure

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Matrix
import android.opengl.EGL14.*
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.kasrazen.figure.AthleteBody
import app.kasrazen.figure.Physique
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.concurrent.Executors

/** Small pictures of the user's athlete for lists, drawn off screen one at a time and kept while the app runs. */
internal object StudioStills {
    data class Key(val exercise: String, val who: Physique, val width: Int, val height: Int)

    private val pictures = LruCache<Key, ImageBitmap>(200)
    private val thread = Executors.newSingleThreadExecutor { Thread(it, "Kasrazen stills").apply { priority = Thread.MIN_PRIORITY } }.asCoroutineDispatcher()
    // Only touched on the thread above.
    private var renderer: AthleteRenderer? = null
    private var body: AthleteBody? = null
    private var broken = false

    fun ready(key: Key): ImageBitmap? = pictures.get(key)

    /** Null when this phone cannot draw off screen. */
    suspend fun draw(key: Key, frame: StudioFrame, resources: Resources): ImageBitmap? = ready(key) ?: withContext(thread) {
        ready(key) ?: if (broken) null else try {
            val drawing = renderer ?: run { start(); AthleteRenderer().also { renderer = it } }
            if (body?.mesh?.physique != frame.who) {
                val person = Wardrobe.take(frame.who) { id -> resources.openRawResource(id).use { it.readBytes() } }
                drawing.load(person)?.let(Wardrobe::put)
                body = person
            }
            val w = key.width.coerceIn(1, SIZE); val h = key.height.coerceIn(1, SIZE)
            drawing.draw(frame, w, h, playing = false)
            val pixels = ByteBuffer.allocateDirect(w * h * 4)
            GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
            val upsideDown = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(pixels.rewind()) }
            Bitmap.createBitmap(upsideDown, 0, 0, w, h, Matrix().apply { setScale(1f, -1f) }, false).asImageBitmap().also { pictures.put(key, it) }
        } catch (error: RuntimeException) {
            Log.w("KasrazenStudio", "No athlete thumbnails", error)
            broken = true
            null
        } catch (error: java.io.IOException) {
            Log.w("KasrazenStudio", "No athlete thumbnails", error)
            broken = true
            null
        }
    }

    private fun start() {
        val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
        check(display != EGL_NO_DISPLAY && eglInitialize(display, null, 0, null, 0))
        for ((samples, depth) in listOf(4 to 24, 4 to 16, 0 to 24, 0 to 16)) {
            val attrs = intArrayOf(
                EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_DEPTH_SIZE, depth, EGL_SAMPLES, samples, EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1); val count = IntArray(1)
            if (!eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) || count[0] == 0) continue
            val context = eglCreateContext(display, configs[0], EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE), 0)
            val surface = eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL_WIDTH, SIZE, EGL_HEIGHT, SIZE, EGL_NONE), 0)
            if (context != EGL_NO_CONTEXT && surface != EGL_NO_SURFACE && eglMakeCurrent(display, surface, surface, context)) return
        }
        error("No off-screen EGL configuration")
    }

    private const val SIZE = 512
}
