package app.kasrazen.feature.figure

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.annotation.RawRes

/** A silent bundled loop. Never requests audio focus or holds the decoder after leaving the page. */
@SuppressLint("ViewConstructor") // Created only by AndroidView with a clip ID and error callback.
internal class FormClip(
    context: Context,
    @RawRes private val clip: Int,
    private val previewMs: Long,
    private val onFirstFrame: () -> Unit,
    private val onError: () -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var ready = false
    private var presented = false
    private var paused = false

    init { surfaceTextureListener = this }

    fun setPaused(value: Boolean) {
        paused = value
        syncPlayback()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncPlayback()
    }

    private fun syncPlayback() {
        val current = player ?: return
        if (!ready) return
        val play = !paused && windowVisibility == View.VISIBLE
        if (play && !current.isPlaying) current.start()
        else if (!play && current.isPlaying) current.pause()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        release()
        try {
            val next = MediaPlayer()
            player = next
            val surface = Surface(texture)
            try { next.setSurface(surface) } finally { surface.release() }
            next.setOnErrorListener { failed, _, _ ->
                if (player === failed) { release(); onError() }
                true
            }
            resources.openRawResourceFd(clip).use { fd ->
                next.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
            next.isLooping = true
            next.setVolume(0f, 0f)
            next.setOnPreparedListener {
                if (player === it) {
                    ready = true
                    if (paused) it.seekTo(previewMs, MediaPlayer.SEEK_CLOSEST)
                    syncPlayback()
                }
            }
            next.prepareAsync()
        } catch (_: Exception) {
            release()
            onError()
        }
    }

    fun release() {
        ready = false
        player?.release()
        player = null
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        if (!presented && ready) {
            presented = true
            onFirstFrame()
        }
    }
}
