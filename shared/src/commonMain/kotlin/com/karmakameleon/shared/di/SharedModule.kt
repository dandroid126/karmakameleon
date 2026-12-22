package com.karmakameleon.shared.di

import com.karmakameleon.shared.data.api.AuthManager
import com.karmakameleon.shared.data.api.HttpClientFactory
import com.karmakameleon.shared.data.api.RedditApi
import com.karmakameleon.shared.data.api.createHttpClientWithConfig
import com.karmakameleon.shared.data.backup.BackupFileStore
import com.karmakameleon.shared.data.repository.AccountCreatedRepository
import com.karmakameleon.shared.data.repository.ActionRepository
import com.karmakameleon.shared.data.repository.BackupRepository
import com.karmakameleon.shared.data.repository.BlockedUsersRepository
import com.karmakameleon.shared.data.repository.CommentDraftRepository
import com.karmakameleon.shared.data.repository.CommentImageRepository
import com.karmakameleon.shared.data.repository.CommentRepository
import com.karmakameleon.shared.data.repository.InboxPoller
import com.karmakameleon.shared.data.repository.MessageRepository
import com.karmakameleon.shared.data.repository.PostRepository
import com.karmakameleon.shared.data.repository.ReadPostsRepository
import com.karmakameleon.shared.data.repository.SettingsRepository
import com.karmakameleon.shared.data.repository.SubredditRepository
import com.karmakameleon.shared.data.repository.UserRepository
import com.karmakameleon.shared.util.markdown.MarkdownParser
import com.russhwolf.settings.Settings
import org.koin.core.qualifier.named
import org.koin.dsl.module

// The settings that hold the login tokens, which each platform keeps out of backups.
val TOKEN_SETTINGS = named("tokenSettings")

// The settings that hold the cache of when authors' accounts were made, which can be rebuilt, so each platform keeps it out
// of backups.
val ACCOUNT_CACHE_SETTINGS = named("accountCacheSettings")

val sharedModule =
    module {
        single { createHttpClientWithConfig(get()) }
        single { Settings() }
        single { AuthManager(get(), get(), get(TOKEN_SETTINGS)) }
        single { SettingsRepository(get()) }
        single {
            RedditApi(get(), get(), get(), createShareLinkClient = { get<HttpClientFactory>().create(followRedirects = false) })
        }

        // Repositories
        single { PostRepository(get(), get()) }
        single { ActionRepository(get(), get(), get(), get<UserRepository>().isLoggedIn) }
        single { BlockedUsersRepository(get(), get<UserRepository>().currentAccount) }
        single { SubredditRepository(get(), get()) }
        single { UserRepository(get(), get()) }
        single { CommentRepository(get(), get()) }
        single { CommentImageRepository(get(), get(), get()) }
        single { MessageRepository(get()) }
        single { InboxPoller(get(), get()) }
        single { ReadPostsRepository(get()) }
        single { AccountCreatedRepository(get(), get(ACCOUNT_CACHE_SETTINGS)) }
        single { CommentDraftRepository(get()) }
        single { BackupFileStore(get(), get()) }
        single { BackupRepository(get(), get(), get(), get(), get(), get()) }
        single { MarkdownParser() }
    }
