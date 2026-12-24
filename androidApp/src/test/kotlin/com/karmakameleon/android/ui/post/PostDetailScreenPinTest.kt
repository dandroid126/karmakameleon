package com.karmakameleon.android.ui.post

import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import coil3.ColorImage
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.SuccessResult
import coil3.test.FakeImageLoaderEngine
import com.karmakameleon.android.testing.FakeRedditRule
import com.karmakameleon.android.testing.postListing
import com.karmakameleon.android.ui.theme.KarmaKameleonTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The comment Next went to stays where it is, on every frame, while images above it load. Each frame drawn records where
 * the comments are, so a list that moved the comment back a frame later would fail too: it would have drawn the frame
 * in between.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Tall enough for the post header and several comments.
@Config(qualifiers = "w360dp-h1400dp")
class PostDetailScreenPinTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val fakeReddit = FakeRedditRule()

    // Each image loads when the test opens its gate.
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()

    // Inline images remember their sizes by URL for the whole run, so each test has its own.
    private val run = System.nanoTime()

    private fun url(n: Int) = "https://preview.redd.it/pin$run-$n.png"

    private fun gate(n: Int) = gate(url(n))

    private fun gate(url: String) = gates.getOrPut(url) { CompletableDeferred() }

    @OptIn(DelicateCoilApi::class)
    @Before
    fun holdImages() {
        val engine =
            FakeImageLoaderEngine
                .Builder()
                .default(
                    Interceptor { chain ->
                        gate(chain.request.data.toString()).await()
                        SuccessResult(ColorImage(width = 100, height = 100), chain.request, DataSource.MEMORY)
                    },
                ).build()
        SingletonImageLoader.setUnsafe(
            ImageLoader
                .Builder(RuntimeEnvironment.getApplication())
                .components { add(engine) }
                // Loads on the test's thread, so an opened gate shows on the next frame.
                .coroutineContext(Dispatchers.Main.immediate)
                .build(),
        )
    }

    // Lets a slide a failed test left running finish, so it can't break the tests after it.
    @OptIn(DelicateCoilApi::class)
    @After
    fun finish() {
        recording = false
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        SingletonImageLoader.reset()
    }

    // Each top-level comment is "Comment N" with an image under it.
    private fun thread(listing: String): String {
        val root = Json.parseToJsonElement(listing).jsonArray
        val comments = root[1].jsonObject
        val commentsData = comments.getValue("data").jsonObject
        val template = commentsData.getValue("children").jsonArray[1].jsonObject
        val children =
            (1..COMMENTS).map { n ->
                val data =
                    template.getValue("data").jsonObject +
                        mapOf(
                            "id" to JsonPrimitive("pin$n"),
                            "name" to JsonPrimitive("t1_pin$n"),
                            "body" to JsonPrimitive("Comment $n\n\n![img](${url(n)})"),
                            "replies" to JsonPrimitive(""),
                        )
                JsonObject(template + ("data" to JsonObject(data)))
            }
        val newComments = JsonObject(comments + ("data" to JsonObject(commentsData + ("children" to JsonArray(children)))))
        return JsonArray(listOf(root[0], newComments)).toString()
    }

    // Where the top of each comment's text was on each frame drawn, in pixels, from when recording starts.
    private val drawn = mutableListOf<Map<Int, Float?>>()
    private var recording by mutableStateOf(false)

    private fun show() {
        fakeReddit.reddit.respond(POST_PATH, thread(postListing("post_with_comments.json")))
        composeRule.setContent {
            val root = LocalView.current as RootForTest
            // Read while drawing, so the screen draws on every frame while recording, as a moving list would.
            var frameTime by remember { mutableLongStateOf(0L) }
            LaunchedEffect(recording) { while (recording) withFrameNanos { frameTime = it } }
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    if (recording && frameTime > 0) drawn += (1..COMMENTS).associateWith { textTop(root, "Comment $it") }
                },
            ) {
                KarmaKameleonTheme(dynamicColor = false) {
                    PostDetailScreen(subreddit = "nba", postId = "threadpost", onBackClick = {})
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun textTop(
        root: RootForTest,
        text: String,
    ): Float? {
        fun find(node: SemanticsNode): SemanticsNode? =
            if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true) {
                node
            } else {
                node.children.firstNotNullOfOrNull(::find)
            }
        return find(root.semanticsOwner.unmergedRootSemanticsNode)?.boundsInRoot?.top
    }

    // Selects the first comment and goes to the next, then moves the clock frame by frame and records each frame.
    private fun goToSecondComment() {
        show()
        composeRule.onNodeWithText("Comment 1").performClick()
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        recording = true
        frames(FRAMES)
    }

    private fun frames(count: Int) =
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
        }

    private fun tops(comment: Int) = drawn.map { it[comment] }

    @Test
    fun imagesLoadingAboveTheCommentNextWentToDontMoveIt() {
        goToSecondComment()
        val start = drawn.size
        val secondTop = drawn.last()[2]

        gate(1).complete(Unit)
        frames(FRAMES)

        // The first comment's image did load and grow, upward.
        assertTrue(tops(1).last()!! < tops(1)[start - 1]!!)
        assertEquals(List(drawn.size) { secondTop }, tops(2))
    }

    // Up all the way, a little further on each frame, though an image above it loads on the way.
    @Test
    fun nextSlidesTheCommentUpToWhereThePreviousOneWas() {
        show()
        composeRule.onNodeWithText("Comment 1").performClick()
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        recording = true
        frames(FRAMES)
        val firstTop = drawn.last()[1]

        composeRule.onNodeWithText("Next").performClick()
        frames(FRAMES)
        gate(1).complete(Unit)
        frames(SETTLE_FRAMES)

        val slide = tops(2).map { checkNotNull(it) }.dropWhile { it == tops(2).first() }
        // A position on each of several frames, not a jump.
        assertTrue(slide.distinct().size > FRAMES)
        assertEquals(slide.sortedDescending(), slide)
        assertEquals(firstTop, slide.last())
    }

    @Test
    fun imagesBelowTheCommentStillMoveWhatsUnderThem() {
        goToSecondComment()
        val thirdTop = drawn.last()[3]!!

        gate(2).complete(Unit)
        frames(FRAMES)

        assertTrue(tops(3).last()!! > thirdTop)
    }

    // A finger on Next for a moment while an image above loads used to let the comment move first, so the next comment
    // landed where it had moved to.
    @Test
    fun anImageLoadingWhileNextIsPressedDoesntMoveWhereTheNextCommentLands() {
        goToSecondComment()
        val secondTop = drawn.last()[2]

        val next = composeRule.onNodeWithText("Next")
        next.performTouchInput { down(center) }
        gate(1).complete(Unit)
        frames(FRAMES)
        next.performTouchInput { up() }
        frames(SETTLE_FRAMES)

        assertEquals(secondTop, drawn.last()[3])
    }

    @Test
    fun afterATapImagesAboveMoveTheCommentAsUsual() {
        goToSecondComment()
        val secondTop = drawn.last()[2]!!

        // Somewhere that does nothing when tapped, so only the images move things.
        composeRule.onNodeWithText(POST_TITLE).performTouchInput {
            down(center)
            up()
        }
        gate(1).complete(Unit)
        frames(FRAMES)

        assertTrue(tops(2).last()!! > secondTop)
    }

    @Test
    fun afterADragImagesAboveMoveTheCommentAsUsual() {
        goToSecondComment()

        composeRule.onNodeWithText("Comment 3").performTouchInput {
            // Slowly, with a pause before lifting, so the list doesn't fling the comments off screen.
            down(center)
            repeat(DRAG_STEPS) { moveBy(Offset(0f, -DRAG / DRAG_STEPS), delayMillis = STEP_MILLIS) }
            advanceEventTime(STEP_MILLIS * DRAG_STEPS)
            up()
        }
        frames(SETTLE_FRAMES)
        val secondTop = drawn.last()[2]!!
        gate(1).complete(Unit)
        frames(FRAMES)

        assertTrue(tops(2).last()!! > secondTop)
    }

    private companion object {
        // Enough to fill the screen and more, so the list can scroll.
        const val COMMENTS = 20

        // Enough for the list to settle after each step.
        const val FRAMES = 10

        // Enough for a fling or a slide to stop.
        const val SETTLE_FRAMES = 100

        // Further than touch slop, so it scrolls the list.
        const val DRAG = 100f
        const val DRAG_STEPS = 10
        const val STEP_MILLIS = 50L
    }
}
