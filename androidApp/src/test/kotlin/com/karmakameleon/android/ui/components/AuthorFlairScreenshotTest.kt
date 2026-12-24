package com.karmakameleon.android.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.domain.model.NsfwPreviewMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The author's flair on full-size and expanded compact cards. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AuthorFlairScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    private val plainFlair = testPost().copy(selfText = null, authorFlairText = "Kotlin fan", authorFlairBackgroundColor = "#0079d3")
    private val richFlair =
        plainFlair.copy(
            authorFlairText = ":cat3: CATS :cat1:",
            authorFlairRichtext = catsFlairRichtext,
            authorFlairBackgroundColor = "#ffd635",
        )

    // The flair is cut off, so the names and the age still show.
    private val longFlair = plainFlair.copy(authorFlairText = "Has been writing Kotlin since before version 1.0 came out")

    // The names leave next to no room for the flair.
    private val longNames = plainFlair.copy(subreddit = "Damnthatsinteresting", author = "a_very_long_username")

    @Test
    fun light() = capture("author_flair_light", darkTheme = false)

    @Test
    fun dark() = capture("author_flair_dark", darkTheme = true)

    private fun capture(
        name: String,
        darkTheme: Boolean,
    ) {
        composeRule.setContent {
            // Dynamic colors come from the wallpaper, which would make the screenshots depend on the machine.
            KarmaKameleonTheme(darkTheme = darkTheme, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column {
                        listOf(plainFlair, richFlair, longFlair, longNames).forEach {
                            PostCard(post = it, actions = noPostActions, isLoggedIn = true)
                        }
                        listOf(richFlair, longFlair).forEach {
                            CompactPostCard(
                                post = it,
                                isExpanded = true,
                                isHighlighted = false,
                                onToggleExpansion = {},
                                actions = noPostActions,
                                isLoggedIn = true,
                                isRead = false,
                                nsfwPreviewMode = NsfwPreviewMode.DO_NOT_PREFETCH,
                            )
                        }
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }
}
