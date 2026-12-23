package com.karmakameleon.android.notifications

import android.Manifest
import android.content.Context
import androidx.annotation.RequiresPermission
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.karmakameleon.shared.data.api.AuthManager
import com.karmakameleon.shared.data.repository.MessageRepository
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.domain.model.InboxFilter
import com.karmakameleon.shared.domain.model.NotificationInterval
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.context.GlobalContext
import java.util.concurrent.TimeUnit

class InboxNotificationWorker(
    private val context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    private val messageRepository: MessageRepository by inject()
    private val authManager: AuthManager by inject()
    private val settingsRepository: SettingsRepository by inject()

    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    override suspend fun doWork(): Result {
        if (settingsRepository.notificationInterval.value == NotificationInterval.OFF) return Result.success()
        if (!authManager.isLoggedIn()) return Result.success()

        val unread = messageRepository.getInbox(InboxFilter.UNREAD).getOrNull() ?: return Result.success()
        InboxNotifier.onUnreadLoaded(context, unread)

        return Result.success()
    }

    companion object {
        const val WORK_NAME = "inbox_notification_worker"

        fun schedule(context: Context) {
            val workManager = WorkManager.getInstance(context)
            val koin = GlobalContext.get()
            val authManager = koin.get<AuthManager>()
            val settingsRepository = koin.get<SettingsRepository>()
            // Null when notifications are off.
            val intervalMinutes = settingsRepository.notificationInterval.value.minutes

            if (!authManager.isLoggedIn() || intervalMinutes == null) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }

            val request =
                PeriodicWorkRequestBuilder<InboxNotificationWorker>(
                    intervalMinutes,
                    TimeUnit.MINUTES,
                ).build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                request,
            )
        }
    }
}
