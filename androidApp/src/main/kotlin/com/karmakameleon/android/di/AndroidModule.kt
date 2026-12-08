package com.karmakameleon.android.di

import com.karmakameleon.android.data.ContentResolverBackupFiles
import com.karmakameleon.android.data.ContentResolverImageFiles
import com.karmakameleon.android.navigation.NavigationHandler
import com.karmakameleon.android.ui.components.TableColumnWidths
import com.karmakameleon.android.ui.menu.GlobalMenuManager
import com.karmakameleon.shared.data.backup.BackupFiles
import com.karmakameleon.shared.data.media.ImageFiles
import com.karmakameleon.shared.data.repository.CommentImageRepository
import com.karmakameleon.shared.di.platformModule
import com.karmakameleon.shared.di.sharedModule
import com.karmakameleon.shared.ui.comment.CommentViewModel
import com.karmakameleon.shared.ui.feed.FeedViewModel
import com.karmakameleon.shared.ui.inbox.InboxViewModel
import com.karmakameleon.shared.ui.post.PostDetailViewModel
import com.karmakameleon.shared.ui.profile.ProfileViewModel
import com.karmakameleon.shared.ui.report.ReportViewModel
import com.karmakameleon.shared.ui.search.SearchViewModel
import com.karmakameleon.shared.ui.subreddit.SubredditViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val androidModule =
    module {
        single { NavigationHandler() }
        single { GlobalMenuManager() }
        single { TableColumnWidths() }
        single<BackupFiles> { ContentResolverBackupFiles(androidContext().contentResolver) }
        single<ImageFiles> { ContentResolverImageFiles(androidContext().contentResolver) }
        // ViewModels (Android-specific registration using viewModel DSL)
        viewModel { FeedViewModel(get(), get(), get(), get()) }
        // A post screen's comments, which its view model holds.
        factory { CommentViewModel(get(), get(), get<CommentImageRepository>()) }
        viewModel { params -> PostDetailViewModel(params.get(), get(), get(), get(), get(), get(), get()) }
        viewModel { params -> SubredditViewModel(params.get(), get(), get(), get(), get(), get()) }
        viewModel { ProfileViewModel(get(), get(), get()) }
        viewModel { InboxViewModel(get(), get(), get(), get()) }
        viewModel { SearchViewModel(get(), get(), get(), get()) }
        viewModel { params -> ReportViewModel(params.get(), get(), get()) }
    }

// Every module the app starts Koin with.
val appModules = listOf(sharedModule, platformModule, androidModule)
