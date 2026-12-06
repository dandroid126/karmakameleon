package com.karmakameleon.android.ui.components

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

@Composable
fun YouTubePlayer(
    videoId: String,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = false,
) {
    val activity = LocalActivity.current
    val fullscreen = remember(activity) { YouTubeFullscreen(activity) }
    YouTubePlayer(videoId = videoId, fullscreen = fullscreen, modifier = modifier, autoPlay = autoPlay)
}

@Composable
internal fun YouTubePlayer(
    videoId: String,
    fullscreen: YouTubeFullscreen,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = false,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    // Without this, back closes the screen under the full-screen player, and the player's view stays on top.
    BackHandler(enabled = fullscreen.isFullscreen, onBack = fullscreen::exit)
    AndroidView(
        factory = { context ->
            YouTubePlayerView(context).apply {
                enableAutomaticInitialization = false

                val iFramePlayerOptions =
                    IFramePlayerOptions
                        .Builder(context)
                        .controls(1)
                        .fullscreen(1)
                        .build()

                addFullscreenListener(fullscreen)
                lifecycleOwner.lifecycle.addObserver(this)

                initialize(
                    object : AbstractYouTubePlayerListener() {
                        override fun onReady(youTubePlayer: YouTubePlayer) {
                            if (autoPlay) {
                                youTubePlayer.loadVideo(videoId, 0f)
                            } else {
                                youTubePlayer.cueVideo(videoId, 0f)
                            }
                        }
                    },
                    iFramePlayerOptions,
                )
            }
        },
        onRelease = { playerView ->
            fullscreen.release()
            lifecycleOwner.lifecycle.removeObserver(playerView)
            playerView.release()
        },
        modifier = modifier,
    )
}
