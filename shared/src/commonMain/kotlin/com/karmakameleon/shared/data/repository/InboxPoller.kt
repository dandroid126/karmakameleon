package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.data.api.AuthManager
import com.karmakameleon.shared.domain.model.InboxFilter
import com.karmakameleon.shared.domain.model.Listing
import com.karmakameleon.shared.domain.model.Message
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

class InboxPoller(
    private val messageRepository: MessageRepository,
    private val authManager: AuthManager,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
) {
    private var pollingJob: Job? = null

    private val _newMessages = MutableSharedFlow<Listing<Message>>(replay = 0)

    /** All the unread messages, each time a poll finds new ones among them. */
    val newMessages: SharedFlow<Listing<Message>> = _newMessages.asSharedFlow()

    private var knownIds: Set<String> = emptySet()
    private var initialized = false

    fun start(intervalSeconds: Long = FOREGROUND_INTERVAL_SECONDS) {
        pollingJob?.cancel()
        pollingJob =
            scope.launch {
                while (isActive) {
                    poll()
                    delay(intervalSeconds.seconds)
                }
            }
    }

    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
    }

    private suspend fun poll() {
        if (!authManager.isLoggedIn()) return
        val unread = messageRepository.getInbox(InboxFilter.UNREAD).getOrNull() ?: return
        val currentIds = unread.items.map { it.id }.toSet()
        if (!initialized) {
            knownIds = currentIds
            initialized = true
            return
        }
        val hasNewMessages = (currentIds - knownIds).isNotEmpty()
        knownIds = currentIds
        if (hasNewMessages) {
            _newMessages.emit(unread)
        }
    }

    companion object {
        const val FOREGROUND_INTERVAL_SECONDS = 60L
    }
}
