package com.karmakameleon.android.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * How far a [CollapsingHeaderLayout]'s header has scrolled away. Scrolling the content down first scrolls the header
 * off the top. Scrolling it up only brings the header back once the content is back at its top, like a header that's
 * the first item of the list, so what's left over goes on to an outer pull to refresh.
 */
@Stable
internal class CollapsingHeaderState(
    initialOffset: Float = 0f,
) {
    /** How far the header is scrolled up, from 0 (all of it shown) down to minus its height (none of it). */
    var offset by mutableFloatStateOf(initialOffset)
        private set

    // The header's height when it was last measured, which is as far as it can scroll away.
    internal var headerHeight = 0f

    /** Shows all of the header again. */
    fun expand() {
        offset = 0f
    }

    internal val nestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (available.y < 0) scrollBy(available.y) else Offset.Zero

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (available.y > 0) scrollBy(available.y) else Offset.Zero
        }

    // Moves the header by up to [delta] and returns how much of it that used.
    private fun scrollBy(delta: Float): Offset {
        val current = offset.coerceAtLeast(-headerHeight)
        val new = (current + delta).coerceIn(-headerHeight, 0f)
        offset = new
        return Offset(0f, new - current)
    }

    companion object {
        val Saver: Saver<CollapsingHeaderState, Float> = Saver(save = { it.offset }, restore = { CollapsingHeaderState(it) })
    }
}

/** A [CollapsingHeaderState] that's kept while the screen is in the back stack, like the lists' scroll positions. */
@Composable
internal fun rememberCollapsingHeaderState(): CollapsingHeaderState =
    rememberSaveable(saver = CollapsingHeaderState.Saver) { CollapsingHeaderState() }

/**
 * [header] above [content], which gets the rest of the height. Scrolling [content] scrolls the header away and back as
 * [state] describes, so a scrolled list gets all of the height.
 */
@Composable
internal fun CollapsingHeaderLayout(
    state: CollapsingHeaderState,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        contents = listOf(header, content),
        modifier = modifier.clipToBounds().nestedScroll(state.nestedScrollConnection),
    ) { (headerMeasurables, contentMeasurables), constraints ->
        val headerPlaceables =
            headerMeasurables.map { it.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)) }
        val headerHeight = headerPlaceables.maxOfOrNull { it.height } ?: 0
        state.headerHeight = headerHeight.toFloat()
        // The header can get shorter, like on a tab without a sort button, so it can't stay scrolled further than it is high.
        val shownHeight = (headerHeight + state.offset.coerceAtLeast(-headerHeight.toFloat())).roundToInt()
        val contentHeight = (constraints.maxHeight - shownHeight).coerceAtLeast(0)
        val contentPlaceables =
            contentMeasurables.map { it.measure(constraints.copy(minHeight = contentHeight, maxHeight = contentHeight)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            headerPlaceables.forEach { it.place(0, shownHeight - headerHeight) }
            contentPlaceables.forEach { it.place(0, shownHeight) }
        }
    }
}
