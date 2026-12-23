package com.karmakameleon.android.ui.post

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Puts one item of a list at a place on screen, sliding it there, and keeps it there while content above it changes
 * size by itself, like inline images loading. Without this, the list keeps the item first on screen in place, so
 * everything below a growing image, the item included, moves down.
 *
 * Each move asks the list to lay itself out from the item at its offset, before the next frame: on each frame of the
 * slide, and from [keepInPlace] when content is about to change size. The list does that in the same layout as the
 * change, so no frame shows the item anywhere else. Moving the list after it has drawn would show a frame with the
 * item out of place.
 *
 * The end of a tap releases the item, and so does the start of a drag, so the list never holds it against the user's
 * own scrolling or a change they made. Not the start of a tap: an image that loads while a finger is on Next would
 * then move the comment, and Next would put the next comment where the moved one is.
 *
 * Near the end of the list there may be too little below the item for it to go that far up, so the list ends with
 * [endSpace]: a screen's height while sliding, then only as much as is on screen, which goes once it's scrolled away.
 * Only Next and the like make room past the end; the user can't scroll further into it than where they were left.
 */
@Stable
internal class PinnedItem(
    private val listState: LazyListState,
    private val minEndSpace: Int,
) {
    private var key: Any? = null
    private var index = 0
    private var offset = 0
    private var slide: Job? = null
    private var sliding by mutableStateOf(false)

    // How tall the space at the end of the list is, in pixels.
    var endSpace by mutableIntStateOf(minEndSpace)
        private set

    /** Slides the item with [key], at [index] in the list, from [from] pixels down the list to [to], and pins it there. */
    suspend fun slide(
        key: Any,
        index: Int,
        from: Int,
        to: Int,
    ) {
        slide?.cancel()
        val job = currentCoroutineContext()[Job]
        slide = job
        sliding = true
        try {
            endSpace = maxOf(endSpace, listState.layoutInfo.viewportSize.height)
            moveTo(key, index, from)
            animate(from.toFloat(), to.toFloat(), animationSpec = SLIDE) { value, _ -> moveTo(key, index, value.roundToInt()) }
        } finally {
            // A cancelled slide gets here only once the one that cancelled it is already sliding, so it ends only itself.
            if (slide === job) sliding = false
        }
    }

    /** Puts the item with [key], at [index] in the list, at the top without sliding, and pins it there. */
    fun jumpTo(
        key: Any,
        index: Int,
    ) {
        slide?.cancel()
        moveTo(key, index, offset = 0)
    }

    // A negative offset starts the item that far down the list, with the items above it laid out above it.
    private fun moveTo(
        key: Any,
        index: Int,
        offset: Int,
    ) {
        this.key = key
        this.index = index
        this.offset = offset
        listState.requestScrollToItem(index, -offset)
    }

    fun release() {
        key = null
        slide?.cancel()
    }

    fun keepInPlace() {
        val key = key ?: return
        // While sliding in from off screen, the item isn't on screen yet.
        val index =
            listState.layoutInfo.visibleItemsInfo
                .find { it.key == key }
                ?.index ?: index.takeIf { sliding }
        if (index == null) release() else moveTo(key, index, offset)
    }

    // Releases the item when a finger lifts inside, before what it tapped hears of it, without taking it from anything.
    fun Modifier.releaseOnTapEnd(): Modifier =
        pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.any { !it.pressed && it.previousPressed }) release()
                }
            }
        }

    /** Releases the item when the user starts dragging the list, and trims [endSpace]. Runs until cancelled. */
    suspend fun followList() =
        coroutineScope {
            launch { listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) release() } }
            snapshotFlow { listState.layoutInfo.takeUnless { sliding } }.collect { it?.let(::trimEndSpace) }
        }

    // Down to the part on screen, which leaves everything where it is, and to the minimum once none of it is.
    private fun trimEndSpace(layoutInfo: LazyListLayoutInfo) {
        val space = layoutInfo.visibleItemsInfo.find { it.key == END_SPACE_KEY }
        val onScreen = space?.let { layoutInfo.viewportEndOffset - it.offset } ?: 0
        endSpace = onScreen.coerceIn(minEndSpace, maxOf(minEndSpace, endSpace))
    }

    companion object {
        const val END_SPACE_KEY = "#end"

        private val SLIDE = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    }
}
