package com.karmakameleon.android.notifications

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.karmakameleon.shared.domain.model.Message
import com.karmakameleon.shared.domain.model.MessageType

/**
 * Shows made-up unread messages in the inbox notification, the way the inbox worker does when it finds new ones, so
 * tapping it can be tested without new messages on the account. Debug builds only; see `src/debug/AndroidManifest.xml`
 * for the adb command. `count` is how many unread messages to show, 1 by default.
 */
class TestNotificationReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Notifications aren't allowed, so nothing was posted")
            return
        }
        // A string extra: adb's `-e` sends strings, and the int option starts with "--", which an XML comment can't hold.
        val count = intent.getStringExtra(EXTRA_COUNT)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val now = System.currentTimeMillis()
        NotificationHelper.showNotifications(context, (1..count).map { testMessage("test$now-$it", it) })
    }

    private fun testMessage(
        id: String,
        number: Int,
    ) = Message(
        id = id,
        name = "t4_$id",
        author = "tester",
        dest = "me",
        subject = "Test message $number",
        body = "Test message $number",
        bodyHtml = "",
        created = 0,
        createdUtc = 0,
        isNew = true,
        wasComment = false,
        context = null,
        subreddit = null,
        parentId = null,
        firstMessageName = null,
        replies = emptyList(),
        type = MessageType.PRIVATE_MESSAGE,
    )

    companion object {
        const val EXTRA_COUNT = "count"
        private const val TAG = "TestNotifications"
    }
}
