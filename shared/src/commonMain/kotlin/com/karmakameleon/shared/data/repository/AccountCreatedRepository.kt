package com.karmakameleon.shared.data.repository

import com.karmakameleon.shared.data.api.RedditApi
import com.karmakameleon.shared.util.runSuspendCatching
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/**
 * When authors' accounts were made, for their cake days. Posts and comments don't say, so this looks them up in batches
 * by account fullname (t2_...) and keeps them on disk: an account's creation date never changes, and the authors seen
 * most, the regulars of the subreddits the user follows, are the ones that come back.
 *
 * The cache keeps the [MAX_ENTRIES] accounts used most recently. Accounts Reddit doesn't know, like deleted or
 * suspended ones, are remembered too, so they aren't asked for on every screen, but only for [MISSING_RECHECK_MILLIS],
 * since a suspended account can come back.
 */
class AccountCreatedRepository(
    private val redditApi: RedditApi,
    private val settings: Settings,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    // A cached account. [createdUtc] is null for an account Reddit doesn't know. [time] is when a known account was last
    // used, for eviction, or when an unknown one was looked up, for rechecking.
    private data class Entry(
        val createdUtc: Long?,
        val time: Long,
    )

    // Guards everything below it.
    private val mutex = Mutex()
    private val entries: MutableMap<String, Entry> = load()
    private val inFlight = mutableSetOf<String>()
    private val pending = mutableSetOf<String>()
    private var batchJob: Job? = null
    private var pausedUntil = 0L
    private var saveJob: Job? = null

    private val _createdUtc = MutableStateFlow(knownAccounts())

    /** When each account known so far was made, in seconds since the epoch (UTC), by account fullname. */
    val createdUtc: StateFlow<Map<String, Long>> = _createdUtc.asStateFlow()

    /**
     * Looks up, in the background, when the accounts with these fullnames were made, unless that's known or already
     * being looked up. The answers show up in [createdUtc]. Requests made within [BATCH_DELAY_MILLIS] of each other
     * are looked up together, so each username on a screen can ask for its own account.
     */
    fun request(fullnames: Collection<String?>) {
        val wanted = fullnames.filterNotNull().filter { it.startsWith(ACCOUNT_PREFIX) }
        if (wanted.isEmpty()) return
        scope.launch {
            mutex.withLock {
                pending += wanted
                if (batchJob == null) {
                    batchJob =
                        scope.launch {
                            delay(BATCH_DELAY_MILLIS)
                            lookUpPending()
                        }
                }
            }
        }
    }

    private suspend fun lookUpPending() {
        val missing =
            mutex.withLock {
                batchJob = null
                claim(pending.toList()).also { pending.clear() }
            }
        if (missing.isEmpty()) return
        val result = runSuspendCatching { redditApi.getAccountCreationTimes(missing) }
        mutex.withLock {
            inFlight -= missing.toSet()
            result
                .onSuccess { found -> record(missing, found) }
                .onFailure {
                    Napier.w("Looking up ${missing.size} accounts' creation dates failed", it)
                    // Every screen asks, so wait a while instead of asking again on the next one.
                    pausedUntil = nowMillis() + FAILURE_PAUSE_MILLIS
                }
        }
    }

    // Returns the fullnames that need looking up and marks them in flight. Marks the known ones as used.
    private fun claim(fullnames: List<String>): List<String> {
        val now = nowMillis()
        var touched = false
        val missing =
            fullnames.filter { fullname ->
                val entry = entries[fullname]
                when {
                    entry?.createdUtc != null -> {
                        // A day is fine-grained enough for eviction, and saves a write on every screen.
                        if (now - entry.time > TOUCH_INTERVAL_MILLIS) {
                            entries[fullname] = entry.copy(time = now)
                            touched = true
                        }
                        false
                    }

                    entry != null && now - entry.time < MISSING_RECHECK_MILLIS -> {
                        false
                    }

                    else -> {
                        fullname !in inFlight
                    }
                }
            }
        if (touched) scheduleSave()
        if (now < pausedUntil) return emptyList()
        inFlight += missing
        return missing
    }

    private fun record(
        requested: List<String>,
        found: Map<String, Long>,
    ) {
        val now = nowMillis()
        requested.forEach { entries[it] = Entry(found[it], now) }
        val excess = entries.size - MAX_ENTRIES
        if (excess > 0) {
            entries.entries
                .sortedBy { it.value.time }
                .take(excess)
                .forEach { entries.remove(it.key) }
        }
        _createdUtc.value = knownAccounts()
        scheduleSave()
    }

    private fun knownAccounts(): Map<String, Long> =
        entries.mapNotNull { (fullname, entry) -> entry.createdUtc?.let { fullname to it } }.toMap()

    // Saves after a pause, so a burst of lookups writes once. The job is cleared under the lock before it saves, so a
    // change made after that schedules another save, even while this job is still finishing.
    private fun scheduleSave() {
        if (saveJob != null) return
        saveJob =
            scope.launch {
                delay(SAVE_DELAY_MILLIS)
                mutex.withLock {
                    saveJob = null
                    save()
                }
            }
    }

    // Each entry is "fullname|createdUtc|time", with createdUtc empty for an unknown account.
    private fun save() {
        settings[KEY_ACCOUNTS] =
            entries.entries.joinToString(",") { (fullname, entry) -> "$fullname|${entry.createdUtc ?: ""}|${entry.time}" }
    }

    private fun load(): MutableMap<String, Entry> {
        val stored = settings.getStringOrNull(KEY_ACCOUNTS) ?: return mutableMapOf()
        return stored
            .split(",")
            .mapNotNull { raw ->
                val parts = raw.split("|")
                val time = parts.getOrNull(2)?.toLongOrNull()
                if (parts.size != ENTRY_FIELD_COUNT || time == null) return@mapNotNull null
                parts[0] to Entry(parts[1].toLongOrNull(), time)
            }.toMap(mutableMapOf())
    }

    private companion object {
        const val KEY_ACCOUNTS = "accounts"
        const val ENTRY_FIELD_COUNT = 3
        const val ACCOUNT_PREFIX = "t2_"

        // About 250 KB on disk.
        const val MAX_ENTRIES = 10_000
        const val MINUTE_MILLIS = 60 * 1000L
        const val DAY_MILLIS = 24 * 60 * MINUTE_MILLIS
        const val MISSING_RECHECK_MILLIS = 7 * DAY_MILLIS
        const val TOUCH_INTERVAL_MILLIS = DAY_MILLIS
        const val FAILURE_PAUSE_MILLIS = MINUTE_MILLIS
        const val SAVE_DELAY_MILLIS = 2_000L
        const val BATCH_DELAY_MILLIS = 100L
    }
}
