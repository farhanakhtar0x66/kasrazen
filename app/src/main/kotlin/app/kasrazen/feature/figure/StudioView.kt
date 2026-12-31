package app.kasrazen.feature.figure

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14.*
import android.opengl.EGLConfig
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.TextureView
import app.kasrazen.R
import app.kasrazen.figure.AthleteBody
import app.kasrazen.figure.AthleteSource
import app.kasrazen.figure.Physique
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/** The UI supplies frame times. A paused demo only redraws when the user turns it or switches athlete. */
@SuppressLint("ViewConstructor")
internal class StudioView(context: Context, private val onFailure: () -> Unit) :
    TextureView(context), TextureView.SurfaceTextureListener {
    private var session: Session? = null
    private var frame: StudioFrame? = null
    private var disposed = false
    private var seen = false

    // Nothing shows until there is a picture: some phones draw an empty surface black.
    init { surfaceTextureListener = this; alpha = 0f }

    fun show(next: StudioFrame) {
        frame = next
        session?.offer(next)
    }

    fun dispose() {
        disposed = true
        session?.stop()
        session = null
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        if (disposed) return
        seen = false
        alpha = 0f
        session = Session(texture, width, height).also { render -> frame?.let(render::offer) }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        session?.resize(width, height)
        frame?.let { session?.offer(it) }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        // The worker owns the SurfaceTexture until the last swap and EGL teardown complete.
        val render = session ?: return true
        session = null
        render.stop(releaseTexture = true)
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {
        if (seen) return
        seen = true
        alpha = 1f
    }

    private inner class Session(private val texture: SurfaceTexture, width: Int, height: Int) {
        private val thread = HandlerThread("Kasrazen studio").apply { start() }
        private val handler = Handler(thread.looper)
        private val pending = AtomicReference<StudioFrame?>()
        private val enqueued = AtomicBoolean()
        private val egl = Window()
        private var renderer: AthleteRenderer? = null
        private var body: AthleteBody? = null
        private var filling = false
        private var w = 0
        private var h = 0
        @Volatile private var stopped = false

        init { resize(width, height) }

        fun resize(width: Int, height: Int) {
            val zoom = minOf(1f, 920f / maxOf(width, height).coerceAtLeast(1))
            handler.post {
                if (stopped) return@post
                w = (width * zoom).roundToInt().coerceAtLeast(1)
                h = (height * zoom).roundToInt().coerceAtLeast(1)
                texture.setDefaultBufferSize(w, h)
            }
        }

        fun offer(frame: StudioFrame) {
            if (stopped) return
            pending.set(frame)
            if (enqueued.compareAndSet(false, true)) handler.post {
                enqueued.set(false)
                val next = pending.getAndSet(null) ?: return@post
                if (stopped) return@post
                try {
                    val drawing = renderer ?: run { egl.start(texture); AthleteRenderer().also { renderer = it } }
                    if (body?.mesh?.physique != next.who) {
                        val person = Wardrobe.take(next.who) { id -> resources.openRawResource(id).use { it.readBytes() } }
                        drawing.load(person)?.let(Wardrobe::put)
                        body = person
                    }
                    drawing.draw(next, w, h)
                    if (!stopped) { egl.present(); prepare() }
                } catch (error: RuntimeException) {
                    fail(error)
                } catch (error: java.io.IOException) {
                    fail(error)
                }
            }
        }

        /** Fills in the rest of the loop between pictures, a step at a time, so the next picture never waits long. On a phone
         * too slow to have time between pictures it still does one, or it would never catch up. */
        private fun prepare() {
            if (stopped || filling) return
            filling = true
            handler.post(fill)
        }

        private val fill = object : Runnable {
            override fun run() {
                filling = false
                if (stopped) return
                try { if (renderer?.ahead() == true) prepare() } catch (error: RuntimeException) { fail(error) }
            }
        }

        private fun fail(error: Exception) {
            if (stopped) return
            Log.w("KasrazenStudio", "Falling back to the exercise diagram", error)
            post { if (session === this && !disposed) onFailure() }
        }

        fun stop(releaseTexture: Boolean = false) {
            stopped = true
            pending.set(null)
            handler.post {
                egl.close()
                body?.let(Wardrobe::put)
                body = null
                if (releaseTexture) texture.release()
                thread.quitSafely()
            }
        }
    }

    /** Each self-contained context releases all its shaders and buffers with the surface. */
    private class Window {
        private var display = EGL_NO_DISPLAY
        private var context = EGL_NO_CONTEXT
        private var surface = EGL_NO_SURFACE
        private fun config(samples: Int, depth: Int): EGLConfig? {
            val attrs = intArrayOf(
                EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
                EGL_DEPTH_SIZE, depth, EGL_SAMPLES, samples, EGL_NONE,
            )
            val result = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (!eglChooseConfig(display, attrs, 0, result, 0, 1, count, 0) || count[0] == 0) return null
            return result[0]
        }

        fun start(texture: SurfaceTexture) {
            display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
            check(display != EGL_NO_DISPLAY && eglInitialize(display, null, 0, null, 0))
            for ((samples, depth) in listOf(4 to 24, 4 to 16, 0 to 24, 0 to 16)) {
                val config = config(samples, depth) ?: continue
                context = eglCreateContext(display, config, EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE), 0)
                if (context == EGL_NO_CONTEXT) continue
                surface = eglCreateWindowSurface(display, config, texture, intArrayOf(EGL_NONE), 0)
                if (surface != EGL_NO_SURFACE && eglMakeCurrent(display, surface, surface, context)) return
                if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface)
                eglDestroyContext(display, context)
                surface = EGL_NO_SURFACE
                context = EGL_NO_CONTEXT
            }
            error("No compatible EGL configuration")
        }

        fun present() = check(eglSwapBuffers(display, surface))

        fun close() {
            if (display == EGL_NO_DISPLAY) return
            eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
            if (surface != EGL_NO_SURFACE) eglDestroySurface(display, surface)
            if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
            eglReleaseThread()
            eglTerminate(display)
            display = EGL_NO_DISPLAY
            context = EGL_NO_CONTEXT
            surface = EGL_NO_SURFACE
        }
    }
}

/**
 * Athletes ready to draw. Fitting one takes a moment, and every demo in a workout shows the same person. Each is
 * lent to one view at a time, since drawing changes it.
 */
internal object Wardrobe {
    private val waiting = ArrayDeque<AthleteBody>()
    private val sources = HashMap<Boolean, AthleteSource>()

    @Synchronized private fun find(who: Physique) = waiting.firstOrNull { it.mesh.physique == who }?.also { waiting.remove(it) }
    @Synchronized private fun source(female: Boolean, read: (Int) -> ByteArray) =
        sources.getOrPut(female) { AthleteSource.decode(read(if (female) R.raw.athlete_female else R.raw.athlete_male)) }

    fun take(who: Physique, read: (Int) -> ByteArray): AthleteBody = find(who) ?: AthleteBody(source(who.female, read).shaped(who))
    @Synchronized fun put(body: AthleteBody) { waiting.addFirst(body); while (waiting.size > 3) waiting.removeLast() }
}
