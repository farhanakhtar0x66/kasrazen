package app.kasrazen.video

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.kasrazen.engine.model.Video
import app.kasrazen.ui.kit.KeyButton
import app.kasrazen.ui.kit.Label
import app.kasrazen.ui.theme.Kz
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

/**
 * The exercise's demo video, cued at the catalog's start time. Created only when shown. If the
 * embed fails (removed, embedding blocked, offline), it offers to open the video in YouTube instead.
 */
@Composable
fun ExerciseVideo(video: Video, modifier: Modifier = Modifier) {
    var failed by remember(video) { mutableStateOf(false) }
    val shape = RoundedCornerShape(Kz.radius)
    val ctx = LocalContext.current
    if (failed) {
        Column(
            modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Kz.colors.key).padding(Kz.s4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label("Video won't play here", modifier = Modifier.padding(top = Kz.s4, bottom = Kz.s4))
            KeyButton("Open in YouTube", { openInYouTube(ctx, video) })
        }
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    Box(modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Kz.colors.ink)) {
        AndroidView(
            factory = { context ->
                YouTubePlayerView(context).apply {
                    enableAutomaticInitialization = false
                    val options = IFramePlayerOptions.Builder(context).controls(1).rel(0).ivLoadPolicy(3).build()
                    initialize(object : AbstractYouTubePlayerListener() {
                        override fun onReady(youTubePlayer: YouTubePlayer) {
                            youTubePlayer.cueVideo(video.youtubeId, video.startSec.toFloat())
                        }
                        override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                            failed = true
                        }
                    }, options)
                    lifecycle.addObserver(this) // pauses when the app goes to the background
                }
            },
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            onRelease = { lifecycle.removeObserver(it); it.release() },
        )
    }
}

fun openInYouTube(ctx: Context, video: Video) {
    val url = "https://www.youtube.com/watch?v=${video.youtubeId}" + if (video.startSec > 0) "&t=${video.startSec}s" else ""
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) { }
}
