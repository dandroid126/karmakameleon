package com.karmakameleon.android.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso.pressBack
import com.karmakameleon.android.data.VideoCacheProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VideoPlayerFullscreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun releaseCache() = VideoCacheProvider.release()

    @Test
    fun fullscreen_followsTheSensorUntilItCloses() {
        var activity: Activity? = null
        composeRule.setContent {
            activity = LocalActivity.current
            VideoPlayer(videoUrl = "https://example.com/video.mp4", isGif = false)
        }
        val before = activity?.requestedOrientation

        composeRule.onNodeWithContentDescription("Fullscreen").performClick()
        composeRule.waitForIdle()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR, activity?.requestedOrientation)

        composeRule.onNodeWithContentDescription("Exit fullscreen").performClick()
        composeRule.waitForIdle()
        assertEquals(before, activity?.requestedOrientation)
    }

    @Test
    fun exitButton_givesTheVideoBackToTheInlineView() {
        val activity = showFullscreen()

        composeRule.onNodeWithContentDescription("Exit fullscreen").performClick()

        assertInlineViewShowsTheVideo(activity)
    }

    @Test
    fun back_givesTheVideoBackToTheInlineView() {
        val activity = showFullscreen()

        pressBack()

        assertInlineViewShowsTheVideo(activity)
    }

    private fun showFullscreen(): Activity {
        var activity: Activity? = null
        composeRule.setContent {
            activity = LocalActivity.current
            VideoPlayer(videoUrl = "https://example.com/video.mp4", isGif = false)
        }
        composeRule.onNodeWithContentDescription("Fullscreen").performClick()
        composeRule.waitForIdle()
        return checkNotNull(activity)
    }

    // The player listens to the surface of the view it shows the video on, and stops listening when it moves to
    // another one, like the full-screen dialog's.
    private fun assertInlineViewShowsTheVideo(activity: Activity) {
        composeRule.waitForIdle()
        val inline = textureViews(activity.window.decorView).single()
        assertNotNull(inline.surfaceTextureListener)
    }

    private fun textureViews(view: View): List<TextureView> =
        when (view) {
            is TextureView -> listOf(view)
            is ViewGroup -> (0 until view.childCount).flatMap { textureViews(view.getChildAt(it)) }
            else -> emptyList()
        }
}
