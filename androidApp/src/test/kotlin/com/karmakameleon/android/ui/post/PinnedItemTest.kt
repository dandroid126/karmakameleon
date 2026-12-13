package com.karmakameleon.android.ui.post

import android.os.Looper
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PinnedItemTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var listState: LazyListState
    private lateinit var pinned: PinnedItem
    private lateinit var scope: CoroutineScope

    // ITEMS items, keyed by their index, ITEM_HEIGHT pixels each, then the pinned item's space.
    private fun show() {
        composeRule.setContent {
            listState = rememberLazyListState()
            pinned = remember { PinnedItem(listState, minEndSpace = 0) }
            scope = rememberCoroutineScope()
            LaunchedEffect(pinned) { pinned.followList() }
            val density = LocalDensity.current
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(ITEMS, key = { it }) { Spacer(Modifier.fillMaxWidth().height(with(density) { ITEM_HEIGHT.toDp() })) }
                item(key = PinnedItem.END_SPACE_KEY) { Spacer(Modifier.height(with(density) { pinned.endSpace.toDp() })) }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun frames(count: Int) =
        repeat(count) {
            composeRule.mainClock.advanceTimeByFrame()
            shadowOf(Looper.getMainLooper()).idle()
        }

    // Where the item is down the list's screen, or null when it isn't on it.
    private fun offsetOf(item: Int) =
        composeRule.runOnIdle {
            listState.layoutInfo.visibleItemsInfo
                .find { it.key == item }
                ?.offset
        }

    // The first slide ending once the second has started mustn't end the second too: the room at the end of the list
    // would go before the last item got to the top.
    @Test
    fun aSlideStartedDuringAnotherStillGetsThere() {
        show()

        scope.launch { pinned.slide(key = ITEMS - 2, index = ITEMS - 2, from = START, to = 0) }
        frames(FEW_FRAMES)
        scope.launch { pinned.slide(key = ITEMS - 1, index = ITEMS - 1, from = START, to = 0) }
        frames(SETTLE_FRAMES)

        assertEquals(0, offsetOf(ITEMS - 1))
    }

    private companion object {
        const val ITEMS = 30
        const val ITEM_HEIGHT = 100
        const val START = 400
        const val FEW_FRAMES = 3
        const val SETTLE_FRAMES = 100
    }
}
