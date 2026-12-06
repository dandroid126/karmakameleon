package com.karmakameleon.android.ui.components

import android.content.ContextWrapper
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.core.view.children
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.IdlingRegistry
import androidx.test.espresso.IdlingResource
import androidx.test.espresso.matcher.ViewMatchers.withHint
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import com.karmakameleon.shared.data.media.ImageFile
import com.karmakameleon.shared.ui.comment.ReplyImage
import com.karmakameleon.shared.ui.comment.ReplyImageStatus
import com.karmakameleon.shared.ui.comment.previewImageUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
class ReplyBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val navigation = NavigationRule()

    @get:Rule
    val fakeImages = FakeImagesRule()

    @get:Rule
    val dialogLayout: TestRule = DialogLayoutRule()

    private var replyText by mutableStateOf("")
    private var barShown by mutableStateOf(true)
    private val sent = mutableListOf<String>()

    private fun show(
        text: String = "",
        images: ReplyImageActions = ReplyImageActions(disabledReason = "No images here"),
    ) {
        replyText = text
        composeRule.setContent {
            KarmaKameleonTheme(dynamicColor = false) {
                if (barShown) {
                    ReplyBar(
                        replyText = replyText,
                        onReplyTextChange = { replyText = it },
                        onSubmit = { sent += replyText },
                        onCancel = {},
                        images = images,
                    )
                }
            }
        }
    }

    // The reply field is a platform EditText, which Compose's test APIs can't reach.
    private fun field(): EditText {
        var field: EditText? = null
        onView(withHint("Write a reply...")).check { view, _ -> field = view as EditText }
        return checkNotNull(field)
    }

    private fun select(
        start: Int,
        end: Int = start,
    ) {
        val field = field()
        composeRule.runOnUiThread { field.setSelection(start, end) }
    }

    private fun tap(description: String) {
        composeRule.onNodeWithContentDescription(description).performClick()
        composeRule.waitForIdle()
    }

    // With a dialog open, Robolectric's Compose never goes idle, so the link tests move the clock themselves.
    private fun openLinkDialog() {
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Link").performClick()
        settle()
    }

    // The dialog's Display text field, then its URL field.
    private fun linkField(index: Int) = composeRule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog()))[index]

    private fun settle() =
        repeat(FRAMES_TO_SETTLE) {
            composeRule.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
        }

    private fun keyboardShown(): Boolean {
        val keyboard = RuntimeEnvironment.getApplication().getSystemService(InputMethodManager::class.java)
        return shadowOf(keyboard).isSoftInputVisible
    }

    private fun assertSelection(
        start: Int,
        end: Int = start,
    ) {
        val field = field()
        assertEquals(start to end, field.selectionStart to field.selectionEnd)
    }

    // Every way of closing the bar (cancel, discard, send, save) ends with the screen leaving it out.
    @Test
    fun closing_hidesTheKeyboard() {
        show("Hello ")
        select(6)
        tap("Formatting")
        tap("Italic")
        assertTrue(keyboardShown())

        barShown = false
        composeRule.waitForIdle()

        assertFalse(keyboardShown())
    }

    @Test
    fun findWindow_findsTheActivityBehindWrappers() {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        assertSame(activity.window, ContextWrapper(ContextWrapper(activity)).findWindow())
        assertNull(RuntimeEnvironment.getApplication().findWindow())
    }

    @Test
    fun formattingBar_startsHiddenAndToggles() {
        show()
        composeRule.onNodeWithContentDescription("Italic").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Formatting").assertIsOff()

        tap("Formatting")
        composeRule.onNodeWithContentDescription("Formatting").assertIsOn()
        for (button in listOf("Italic", "Bold", "Strikethrough", "Spoiler", "Link")) {
            composeRule.onNodeWithContentDescription(button).assertIsEnabled()
        }

        tap("Formatting")
        composeRule.onNodeWithContentDescription("Italic").assertDoesNotExist()
    }

    @Test
    fun formattingButton_insertsAPairAtTheCursorAndKeepsTheFocus() {
        show("Hello ")
        select(6)

        tap("Formatting")
        tap("Italic")

        assertEquals("Hello **", replyText)
        assertSelection(7)
        assertTrue(field().hasFocus())
    }

    @Test
    fun formattingButton_wrapsTheSelectionAndUnwrapsItAgain() {
        show("Hello world")
        select(6, 11)
        tap("Formatting")

        tap("Bold")
        assertEquals("Hello **world**", replyText)
        assertSelection(8, 13)

        tap("Spoiler")
        assertEquals("Hello **>!world!<**", replyText)

        tap("Spoiler")
        tap("Bold")
        assertEquals("Hello world", replyText)
        assertSelection(6, 11)
    }

    @Test
    fun linkDialog_startsWithTheSelectionAndInsertsTheLink() {
        show("Read the docs now")
        select(9, 13)
        tap("Formatting")

        openLinkDialog()
        linkField(0).assertTextEquals("docs")
        linkField(1).assertIsFocused().performTextInput("https://e.com/a (b)")
        composeRule.onNodeWithText("Insert").performClick()
        settle()

        val link = "[docs](https://e.com/a%20%28b%29)"
        assertEquals("Read the $link now", replyText)
        assertSelection(9 + link.length)
        assertTrue(field().hasFocus())
        assertTrue(keyboardShown())
    }

    @Test
    fun linkDialog_insertsTheLabelsOfEmptyFields() {
        show("See ")
        select(4)
        tap("Formatting")

        openLinkDialog()
        linkField(0).assertIsFocused()
        composeRule.onNodeWithText("Insert").assertIsEnabled().performClick()
        settle()

        assertEquals("See [display text](url)", replyText)
    }

    @Test
    fun linkDialog_cancelLeavesTheText() {
        show("See ")
        tap("Formatting")

        openLinkDialog()
        composeRule.onNodeWithText("Cancel").performClick()
        settle()

        composeRule.onNodeWithText("Insert link").assertDoesNotExist()
        assertEquals("See ", replyText)
        assertTrue(field().hasFocus())
        assertTrue(keyboardShown())
    }

    // Like the link dialog, the preview's dialog keeps Robolectric's Compose from going idle.
    private fun openPreview() {
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Preview").performClick()
        settle()
    }

    private fun inPreview(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    @Test
    fun preview_showsTheRenderedReplyInADialog_overTheField() {
        show("Some bold and [a link](https://kotlinlang.org)")
        select(5, 9)
        tap("Formatting")
        tap("Bold")
        assertTrue(keyboardShown())

        openPreview()

        inPreview("Some bold and a link").assertExists()
        assertFalse(keyboardShown())
        assertEquals("Some **bold** and [a link](https://kotlinlang.org)", field().text.toString())

        // Links don't open, so a mistap doesn't leave the reply.
        inPreview("Some bold and a link")
            .performFirstLinkClick({ link: AnnotatedString.Range<LinkAnnotation> -> true })
        assertEquals(emptyList<String>(), navigation.calls)

        composeRule.onNodeWithText("Close").performClick()
        settle()
        composeRule.onNodeWithText("Some bold and a link").assertDoesNotExist()
        assertSelection(7, 11)
        assertTrue(field().hasFocus())
        assertTrue(keyboardShown())
    }

    @Test
    fun preview_ofNothing_saysSo_andCantBeSent() {
        show()
        tap("Formatting")

        openPreview()

        inPreview("Nothing to preview").assertExists()
        inPreview("Send").assertIsNotEnabled()
    }

    @Test
    fun preview_canBeSent() {
        show("Done")
        tap("Formatting")
        openPreview()

        inPreview("Send").performClick()
        settle()

        assertEquals(listOf("Done"), sent)
        composeRule.onNodeWithText("Close").assertDoesNotExist()
    }

    private val photo = ImageFile("photo.png", "image/png", byteArrayOf(1, 2, 3))

    private fun images() =
        ReplyImageActions(
            images = listOf(ReplyImage("img-1", ReplyImageStatus.Uploading, photo)),
            disabledReason = null,
            attachImage = { _, _, _ -> null },
        )

    @Test
    fun preview_showsImagesFromTheDevice() {
        show("Look:\n\n![image](img-1)", images = images())
        tap("Formatting")
        fakeImages.requested.clear()

        openPreview()

        // The thumbnail in the tray asks for the same bytes, so the preview's request is told apart by its count.
        assertEquals(1, fakeImages.requested.count { it === photo.bytes })
        assertTrue(fakeImages.requested.none { it == previewImageUrl("img-1") })
    }

    @Test
    fun preview_leavesOutImagesStillBeingRead() {
        val reading = images().copy(images = listOf(ReplyImage("img-1", ReplyImageStatus.Reading)))
        show("Look:\n\n![image](img-1)", images = reading)
        tap("Formatting")
        fakeImages.requested.clear()

        openPreview()

        inPreview("Look:").assertExists()
        assertEquals(emptyList<Any>(), fakeImages.requested)
    }
}

private const val FRAMES_TO_SETTLE = 10

// Text with a link in a dialog is laid out again once it's drawn, and Robolectric doesn't draw a dialog's window, so
// that layout would stay pending and Compose would never get idle. While the tests wait for Compose to get idle, this
// lays out each window's Compose views, as drawing them would on a device. The preview's text shows up whenever its
// markdown is parsed, off the main thread, so it can't be done once at a fixed point in a test.
private class DialogLayoutRule : TestWatcher() {
    private val layOut =
        object : IdlingResource {
            override fun getName() = "DialogLayout"

            override fun isIdleNow(): Boolean {
                val windowManager =
                    ReflectionHelpers.callStaticMethod<Any>(Class.forName("android.view.WindowManagerGlobal"), "getInstance")
                ReflectionHelpers.getField<List<View>>(windowManager, "mViews").forEach { window ->
                    window.composeViews().forEach { it.measureAndLayoutForTest() }
                }
                return true
            }

            override fun registerIdleTransitionCallback(callback: IdlingResource.ResourceCallback?) = Unit
        }

    override fun starting(description: Description) {
        IdlingRegistry.getInstance().register(layOut)
    }

    override fun finished(description: Description) {
        IdlingRegistry.getInstance().unregister(layOut)
    }

    private fun View.composeViews(): List<ViewRootForTest> =
        when (this) {
            is ViewRootForTest -> listOf(this)
            is ViewGroup -> children.flatMap { it.composeViews() }.toList()
            else -> emptyList()
        }
}
