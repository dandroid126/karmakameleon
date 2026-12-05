package com.karmakameleon.android.notifications

import android.content.Context
import androidx.core.content.edit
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

    override suspend fun doWork(): Result {
        if (settingsRepository.notificationInterval.value == NotificationInterval.OFF) return Result.success()
        if (!authManager.isLoggedIn()) return Result.success()

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val knownIdsRaw = prefs.getString(KEY_KNOWN_IDS, null).orEmpty()
        val isFirstRun = prefs.getBoolean(KEY_FIRST_RUN, true)

        val knownIds =
            if (knownIdsRaw.isEmpty()) {
                emptySet()
            } else {
                knownIdsRaw.split(",").toSet()
            }

        val result = messageRepository.getInbox(InboxFilter.UNREAD)
        val listing = result.getOrNull() ?: return Result.success()
        val messages = listing.items

        val allCurrentIds = messages.map { it.id }.toSet()
        prefs.edit {
            putString(KEY_KNOWN_IDS, allCurrentIds.joinToString(","))
                .putBoolean(KEY_FIRST_RUN, false)
        }

        if (!isFirstRun) {
            // One notification shows every unread message. A new message alerts. Otherwise one that's still showing
            // only follows the messages read since, and goes away once none are unread.
            when {
                messages.any { it.id !in knownIds } -> {
                    NotificationHelper.showNotifications(context, messages, listing.hasMore)
                }

                allCurrentIds != knownIds && NotificationHelper.isShowing(context) -> {
                    NotificationHelper.showNotifications(context, messages, listing.hasMore, silent = true)
                }
            }
        }

        return Result.success()
    }

    companion object {
        private const val PREFS_NAME = "inbox_notification_prefs"
        private const val KEY_KNOWN_IDS = "known_message_ids"
        private const val KEY_FIRST_RUN = "first_run"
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
