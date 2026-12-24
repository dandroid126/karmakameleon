package com.karmakameleon.android.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.karmakameleon.shared.domain.model.FlairRichtext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a post's flair shows, and which flairs show nothing. */
@RunWith(RobolectricTestRunner::class)
class FlairChipTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    private fun showFlair(
        text: String?,
        vararg richtext: FlairRichtext,
    ): Boolean {
        val post = testPost().copy(linkFlairText = text, linkFlairRichtext = richtext.toList())
        composeRule.setContent {
            Row(modifier = Modifier.testTag(FLAIRS)) { PostFlairChips(post) }
        }
        return post.hasFlairs
    }

    private fun assertNoChip() {
        composeRule.onNodeWithTag(FLAIRS).onChildren().assertCountEquals(0)
    }

    // Screen readers read the name, since they can't read the image.
    @Test
    fun emoji_isDescribedByItsName() {
        assertTrue(showFlair(":cat3:", catsFlairRichtext.first()))

        composeRule.onNodeWithContentDescription(":cat3:").assertIsDisplayed()
    }

    @Test
    fun blankText_showsNoChip() {
        assertFalse(showFlair(" "))

        assertNoChip()
    }

    @Test
    fun blankRichtext_showsNoChip() {
        assertFalse(showFlair(" ", FlairRichtext(type = "text", text = " ")))

        assertNoChip()
    }

    @Test
    fun emojiWithoutAnImage_showsThePlainText() {
        assertTrue(showFlair(":cat3: CATS", FlairRichtext(type = "emoji", text = ":cat3:")))

        composeRule.onNodeWithText(":cat3: CATS").assertIsDisplayed()
    }

    private companion object {
        const val FLAIRS = "flairs"
    }
}
