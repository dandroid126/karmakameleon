package com.karmakameleon.android.ui.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.domain.model.NsfwPreviewMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** The author line of an expanded compact card. Only native graphics measure text at its real width. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompactPostCardAuthorTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun longNameInALargeFont_leavesRoomForTheCakeDayIcon() {
        val post = testPost().copy(author = "a_very_long_username", authorFullname = "t2_poster", authorFlairText = "Kotlin fan")
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalCakeDays provides cakeDayOf("t2_poster"),
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                KarmaKameleonTheme(dynamicColor = false) {
                    CompactPostCard(
                        post = post,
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

        composeRule.onNodeWithContentDescription("Cake day", useUnmergedTree = true).assertWidthIsEqualTo(14.dp)
    }
}
