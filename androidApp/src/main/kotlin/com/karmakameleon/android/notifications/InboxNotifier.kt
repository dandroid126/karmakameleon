package com.karmakameleon.android.notifications

import android.Manifest
import android.content.Context
import androidx.annotation.RequiresPermission
import androidx.core.content.edit
import com.karmakameleon.shared.data.repository.SeenUnread
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Message

/**
 * Decides when the inbox notification shows, and remembers which unread messages it has already dealt with. The
 * background worker and the poller that runs while the app is open both go through it. When each remembered messages on
 * its own, a message the worker had notified about was new to the poller, which polls as soon as the app opens: tapping
 * the notification removed it, and the poller put it straight back.
 */
object InboxNotifier {
    private const val PREFS_NAME = "inbox_notification_prefs"
    private const val KEY_KNOWN_IDS = "known_message_ids"
    private const val KEY_KNOWN_BACK_TO = "known_back_to"
    private const val KEY_FIRST_RUN = "first_run"

    /**
     * Updates the notification for the [unread] messages just loaded. The first time, there's nothing to compare them
     * with, so they're only remembered, unless the caller knows that some are new ([hasNewMessages]).
     */
    @Synchronized
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun onUnreadLoaded(
        context: Context,
        unread: Listing<Message>,
        hasNewMessages: Boolean = false,
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val isFirstRun = prefs.getBoolean(KEY_FIRST_RUN, true)
        val knownIdsRaw = prefs.getString(KEY_KNOWN_IDS, null).orEmpty()
        val seen =
            SeenUnread(
                ids = if (knownIdsRaw.isEmpty()) emptySet() else knownIdsRaw.split(",").toSet(),
                backTo = if (prefs.contains(KEY_KNOWN_BACK_TO)) prefs.getLong(KEY_KNOWN_BACK_TO, 0) else null,
            )
        val current = SeenUnread(unread)
        prefs.edit {
            putString(KEY_KNOWN_IDS, current.ids.joinToString(","))
            putBoolean(KEY_FIRST_RUN, false)
            current.backTo?.let { putLong(KEY_KNOWN_BACK_TO, it) } ?: remove(KEY_KNOWN_BACK_TO)
        }
        if (isFirstRun && !hasNewMessages) return

        // One notification shows every unread message. A new message alerts. Otherwise one that's still showing
        // only follows the messages read since, and goes away once none are unread.
        when {
            seen.hasNewIn(unread) -> {
                NotificationHelper.showNotifications(context, unread.items, unread.hasMore)
            }

            current.ids != seen.ids && NotificationHelper.isShowing(context) -> {
                NotificationHelper.showNotifications(context, unread.items, unread.hasMore, silent = true)
            }
        }
    }
}
