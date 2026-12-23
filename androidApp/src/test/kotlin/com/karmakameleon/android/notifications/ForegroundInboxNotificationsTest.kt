package com.karmakameleon.android.notifications

import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.testing.TestListenableWorkerBuilder
import com.karmakameleon.android.testing.testMessage
import com.karmakameleon.shared.data.repository.InboxPoller
import com.karmakameleon.shared.data.repository.MessageRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
class ForegroundInboxNotificationsTest {
    @get:Rule
    val dependencies = NotificationTestDependencies()

    private val context = RuntimeEnvironment.getApplication()
    private val notificationManager = context.getSystemService(NotificationManager::class.java)
    private val notifications get() = shadowOf(notificationManager).allNotifications

    private lateinit var foreground: ForegroundInboxNotifications

    @Before
    fun setUp() {
        val poller =
            InboxPoller(MessageRepository(dependencies.redditApi), dependencies.authManager, CoroutineScope(Dispatchers.Main.immediate))
        foreground = ForegroundInboxNotifications(context) { poller }
    }

    @After
    fun tearDown() = closeApp()

    // Opening the app polls the inbox right away.
    private fun openApp() = foreground.onStart(ProcessLifecycleOwner.get())

    private fun closeApp() = foreground.onStop(ProcessLifecycleOwner.get())

    private fun runWorker() {
        runBlocking { TestListenableWorkerBuilder<InboxNotificationWorker>(context).build().doWork() }
    }

    private fun unread(vararg ids: String) {
        dependencies.redditApi.unreadMessages = ids.map { testMessage(it) }
    }

    @Test
    fun tappedNotificationDoesNotComeBackWhenTheAppOpens() {
        unread("a")
        runWorker()
        openApp()
        closeApp()

        unread("a", "b")
        runWorker()
        assertEquals(1, notifications.size)

        // Android removes a tapped notification and opens the app, which was still in memory.
        notificationManager.cancelAll()
        openApp()

        assertTrue(notifications.isEmpty())
    }

    @Test
    fun messageNotifiedWhileTheAppIsOpenIsNotNotifiedAgainByTheWorker() {
        unread("a")
        runWorker()
        openApp()
        closeApp()

        unread("a", "b")
        openApp()
        assertEquals("2 new inbox messages", notifications.single().extras.getString(NotificationCompat.EXTRA_TITLE))

        notificationManager.cancelAll()
        closeApp()
        runWorker()

        assertTrue(notifications.isEmpty())
    }

    // With notifications off the worker never runs, so nothing is remembered yet.
    @Test
    fun newMessageWhileTheAppIsOpenNotifiesWithoutTheWorker() {
        unread("a")
        openApp()
        closeApp()
        assertTrue(notifications.isEmpty())

        unread("a", "b")
        openApp()

        assertEquals(1, notifications.size)
    }
}
