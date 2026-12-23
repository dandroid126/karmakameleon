package com.karmakameleon.android.notifications

import android.Manifest
import android.content.Context
import androidx.annotation.RequiresPermission
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.karmakameleon.shared.data.repository.InboxPoller
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Polls the inbox while the app is in the foreground, and notifies about the new messages that finds. */
class ForegroundInboxNotifications(
    private val context: Context,
    private val getPoller: () -> InboxPoller,
) : DefaultLifecycleObserver {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collection: Job? = null

    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    override fun onStart(owner: LifecycleOwner) {
        val poller = getPoller()
        // Before the poller starts, so its first poll isn't missed.
        collection =
            scope.launch {
                poller.newMessages.collect { unread -> InboxNotifier.onUnreadLoaded(context, unread, hasNewMessages = true) }
            }
        poller.start()
    }

    override fun onStop(owner: LifecycleOwner) {
        getPoller().stop()
        collection?.cancel()
        collection = null
    }
}
