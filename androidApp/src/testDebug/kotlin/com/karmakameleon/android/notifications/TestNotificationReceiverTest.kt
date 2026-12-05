package com.karmakameleon.android.notifications

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import androidx.core.app.NotificationCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class TestNotificationReceiverTest {
    private val context = RuntimeEnvironment.getApplication()
    private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    private fun send(count: String? = null) =
        TestNotificationReceiver().onReceive(
            context,
            Intent().apply { count?.let { putExtra(TestNotificationReceiver.EXTRA_COUNT, it) } },
        )

    private val title get() =
        notifications
            .single()
            .extras
            .getCharSequence(NotificationCompat.EXTRA_TITLE)
            .toString()

    @Test
    fun showsOneMessageByDefault() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        send()

        assertEquals("Message from u/tester", title)
    }

    @Test
    fun showsTheMessagesItIsAskedFor() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        send("3")

        assertEquals("3 new inbox messages", title)
    }

    @Test
    fun showsNothingWithoutPermission() {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        send()

        assertTrue(notifications.isEmpty())
    }
}
