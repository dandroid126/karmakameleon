package com.karmakameleon.android.notifications

import android.Manifest
import android.R.drawable
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.karmakameleon.android.MainActivity
import com.karmakameleon.shared.domain.model.Message
import com.karmakameleon.shared.domain.model.MessageType

object NotificationHelper {
    const val CHANNEL_ID = "inbox_notifications"
    const val EXTRA_OPEN_INBOX_UNREAD = "open_inbox_unread"
    private const val CHANNEL_NAME = "Inbox"
    private const val CHANNEL_DESCRIPTION = "Notifications for new inbox messages"
    private const val NOTIFICATION_ID = 0

    // How much of a message to show: one message's text and expanded text, and per line when several are grouped.
    private const val CONTENT_TEXT_MAX_CHARS = 200
    private const val BIG_TEXT_MAX_CHARS = 500
    private const val INBOX_LINE_MAX_CHARS = 80
    private const val MAX_INBOX_LINES = 5

    @RequiresApi(Build.VERSION_CODES.O)
    fun createChannel(context: Context) {
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = CHANNEL_DESCRIPTION
            }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
    }

    /**
     * Shows the unread messages in the app's one inbox notification, replacing what it showed before, the way other
     * apps show "2 new messages" rather than a notification per message. Several notifications would get bundled by
     * Android, and tapping the bundle opens the app without going to the inbox (#208). [hasMore] says Reddit has more
     * unread messages than [unreadMessages] holds. [silent] updates it without sound or vibration, for when nothing is
     * new. No messages removes the notification.
     */
    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    fun showNotifications(
        context: Context,
        unreadMessages: List<Message>,
        hasMore: Boolean = false,
        silent: Boolean = false,
    ) {
        val notificationManager = NotificationManagerCompat.from(context)
        if (unreadMessages.isEmpty()) {
            notificationManager.cancel(NOTIFICATION_ID)
            return
        }

        val builder =
            NotificationCompat
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(drawable.ic_dialog_email)
                .setContentIntent(openInboxIntent(context))
                .setAutoCancel(true)
                // Not setSilent: AndroidX does that by putting the notification in a group, which Android bundles.
                // The worker only updates silently while the notification shows, which is when this stays quiet.
                .setOnlyAlertOnce(silent)
        if (unreadMessages.size == 1 && !hasMore) {
            val message = unreadMessages.first()
            builder
                .setContentTitle(buildTitle(message))
                .setContentText(message.body.take(CONTENT_TEXT_MAX_CHARS))
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.body.take(BIG_TEXT_MAX_CHARS)))
        } else {
            val inboxStyle = NotificationCompat.InboxStyle()
            unreadMessages.take(MAX_INBOX_LINES).forEach { message ->
                inboxStyle.addLine("${buildTitle(message)}: ${message.body.take(INBOX_LINE_MAX_CHARS)}")
            }
            val more = unreadMessages.size - MAX_INBOX_LINES
            if (more > 0 || hasMore) inboxStyle.setSummaryText(if (hasMore) "+ more" else "+$more more")
            val count = if (hasMore) "${unreadMessages.size}+" else "${unreadMessages.size}"
            builder
                .setContentTitle("$count new inbox messages")
                .setContentText(unreadMessages.joinToString(", ") { buildTitle(it) }.take(CONTENT_TEXT_MAX_CHARS))
                .setStyle(inboxStyle)
                .setNumber(unreadMessages.size)
        }
        notificationManager.notify(NOTIFICATION_ID, builder.build())
    }

    /** Whether the inbox notification is still showing, rather than tapped or swiped away. */
    fun isShowing(context: Context): Boolean =
        context
            .getSystemService(NotificationManager::class.java)
            .activeNotifications
            .any { it.id == NOTIFICATION_ID }

    private fun openInboxIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_INBOX_UNREAD, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun buildTitle(message: Message): String {
        val author = message.author ?: "Unknown"
        return when (message.type) {
            MessageType.COMMENT_REPLY -> "u/$author replied to your comment"
            MessageType.POST_REPLY -> "u/$author replied to your post"
            MessageType.USERNAME_MENTION -> "u/$author mentioned you"
            MessageType.PRIVATE_MESSAGE -> "Message from u/$author"
            MessageType.MOD_MESSAGE -> "Mod message from u/$author"
        }
    }
}
