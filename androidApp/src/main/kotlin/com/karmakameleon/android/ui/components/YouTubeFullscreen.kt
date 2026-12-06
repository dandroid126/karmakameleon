package com.karmakameleon.android.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener

// Shows a YouTube player's full-screen view over the whole activity, and puts everything back when it closes.
internal class YouTubeFullscreen(
    private val activity: Activity?,
) : FullscreenListener {
    private class Session(
        val activity: Activity,
        val container: FrameLayout,
        val exitPlayerFullscreen: () -> Unit,
        val originalOrientation: Int,
    )

    private var session by mutableStateOf<Session?>(null)

    val isFullscreen get() = session != null

    override fun onEnterFullscreen(
        fullscreenView: View,
        exitFullscreen: () -> Unit,
    ) {
        val activity = activity ?: return
        restore()
        val container = FrameLayout(activity)
        container.addView(fullscreenView)
        activity.findViewById<ViewGroup>(android.R.id.content).addView(
            container,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        session = Session(activity, container, exitFullscreen, activity.requestedOrientation)
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR
        hideSystemBars(activity.window, activity.window.decorView)
    }

    override fun onExitFullscreen() {
        restore()
    }

    // Leaves full screen from the app's side, like back. The screen is restored first, so it comes back even if the
    // player never reports onExitFullscreen; when it does, there's nothing left to do.
    fun exit() {
        restore()?.exitPlayerFullscreen()
    }

    // The player is going away, so it won't report leaving full screen: restore the screen without it.
    fun release() {
        restore()
    }

    private fun restore(): Session? {
        val session = session ?: return null
        this.session = null
        session.container.removeAllViews()
        session.activity.findViewById<ViewGroup>(android.R.id.content).removeView(session.container)
        showSystemBars(session.activity.window, session.activity.window.decorView)
        session.activity.requestedOrientation = session.originalOrientation
        return session
    }
}
