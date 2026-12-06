package com.karmakameleon.android.ui.components

import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// The real player only goes full screen from inside its WebView, so these tests call the listener the way it does.
@RunWith(RobolectricTestRunner::class)
class YouTubeFullscreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var activity: ComponentActivity
    private lateinit var fullscreen: YouTubeFullscreen

    private val content get() = activity.findViewById<ViewGroup>(android.R.id.content)

    private fun setContent(player: @Composable () -> Unit) {
        composeRule.setContent {
            activity = LocalActivity.current as ComponentActivity
            fullscreen = remember { YouTubeFullscreen(activity) }
            player()
        }
    }

    @Test
    fun back_leavesFullscreenInsteadOfTheScreen() {
        var screenClosed = false
        setContent {
            BackHandler { screenClosed = true }
            YouTubePlayer(videoId = "dQw4w9WgXcQ", fullscreen = fullscreen)
        }
        val before = activity.requestedOrientation
        val fullscreenView = View(activity)
        var playerExited = false
        composeRule.runOnIdle {
            fullscreen.onEnterFullscreen(fullscreenView) { playerExited = true }
        }
        composeRule.runOnIdle {
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR, activity.requestedOrientation)
            assertTrue(fullscreenView.isAttachedToWindow)
            activity.onBackPressedDispatcher.onBackPressed()
        }

        composeRule.runOnIdle {
            assertTrue(playerExited)
            assertFalse(screenClosed)
            assertFalse(fullscreen.isFullscreen)
            assertNull(fullscreenView.parent)
            assertEquals(before, activity.requestedOrientation)
            // Back works for the screen again once full screen is closed.
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.runOnIdle { assertTrue(screenClosed) }
    }

    @Test
    fun playerLeaving_removesTheFullscreenView() {
        var showPlayer by mutableStateOf(true)
        setContent {
            if (showPlayer) YouTubePlayer(videoId = "dQw4w9WgXcQ", fullscreen = fullscreen)
        }
        val before = activity.requestedOrientation
        val childrenBefore = content.childCount
        val fullscreenView = View(activity)
        composeRule.runOnIdle { fullscreen.onEnterFullscreen(fullscreenView) {} }
        composeRule.runOnIdle { assertEquals(childrenBefore + 1, content.childCount) }

        showPlayer = false

        composeRule.runOnIdle {
            assertFalse(fullscreen.isFullscreen)
            assertEquals(childrenBefore, content.childCount)
            assertNull(fullscreenView.parent)
            assertEquals(before, activity.requestedOrientation)
        }
    }

    @Test
    fun withoutAnActivity_staysInline() {
        setContent {}
        val withoutActivity = YouTubeFullscreen(null)
        val fullscreenView = View(activity)
        var playerExited = false

        composeRule.runOnIdle {
            withoutActivity.onEnterFullscreen(fullscreenView) { playerExited = true }
            withoutActivity.exit()
        }

        assertFalse(withoutActivity.isFullscreen)
        assertNull(fullscreenView.parent)
        assertFalse(playerExited)
    }

    @Test
    fun playerExit_restoresTheScreenOnce() {
        setContent {}
        val childrenBefore = content.childCount
        val before = activity.requestedOrientation
        composeRule.runOnIdle {
            fullscreen.onEnterFullscreen(View(activity)) {}
            fullscreen.onExitFullscreen()
            // The player's own button, then a late report: the second one changes nothing.
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            fullscreen.onExitFullscreen()
        }

        composeRule.runOnIdle {
            assertEquals(childrenBefore, content.childCount)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activity.requestedOrientation)
            activity.requestedOrientation = before
        }
    }
}
