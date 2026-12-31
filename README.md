<img src="KarmaKameleon.png" alt="Logo" width="100" height="100">

# Karma Kameleon - Modern Reddit Client for Android

A modern, feature-rich Reddit client built with Kotlin Multiplatform (KMP) and Jetpack Compose. Inspired by Reddit is Fun (RIF) but rebuilt with modern Android development practices.

## How Changes Are Checked

The code in this repo is written by AI, which produces more of it than a human can review line by line. An extensive set of automated checks has to catch what breaks before it's merged. Changes go through pull requests, and these checks run on each one.

**Required to merge:**

| Check | What it covers |
|---|---|
| Tests | Unit tests and screenshot tests that compare the UI with recorded images |
| Coverage | At least 80% of changed lines and 60% of the branches on them, and at least 80% of all lines in each of `shared` and `androidApp` |
| Builds | Debug and release builds, and a release APK that grows by no more than 5% unless the PR is labeled as intended growth |
| Quality gate | Architecture tests (Konsist) for the rules in [CLAUDE.md](CLAUDE.md), static analysis (Detekt, Android Lint), formatting (ktlint), duplicated code (PMD CPD), unused dependencies, and workflow file checks (actionlint, zizmor) |
| CodeQL | Security analysis of the Kotlin code and the workflow files |
| Dependency review | Known vulnerabilities in any dependency, and license compatibility for the ones that ship in the app |
| Gitleaks | Secrets in the PR's commits |

**Advisory only:**

- **Claude Review**: an AI review that looks for logic bugs, poor abstractions and weak tests. It isn't deterministic, so it doesn't block a merge. It skips drafts, forks and Dependabot PRs.
- **PR size**: a warning above 500 changed lines.

The required checks and one approval are set in a branch ruleset on `main`, and only the maintainer has access to merge. GitHub doesn't let authors approve their own PRs, so the maintainer reviews those and merges them as admin once the checks pass. No PR has ever been merged with a failing required check.

[docs/code-quality-plan.md](docs/code-quality-plan.md) explains each check, its thresholds and the reasons behind them.

## Features

### Core Reddit Functionality
- **Feed Browsing** - Browse Reddit's front page, popular, all, and subreddit feeds with customizable sorting
- **Post Viewing** - View posts with full comment threads and nested comments
- **Voting & Saving** - Upvote, downvote, and save posts/comments with instant feedback
- **Comment System** - Reply to posts and comments, edit/delete own comments, draft support
- **Subreddit Management** - Browse, search, subscribe to, and favorite subreddits, and see their description and subscriber count
- **User Profiles** - View user profiles, karma, post history, and comment history
- **Inbox & Messages** - Read and reply to private messages, comment replies, and mentions, with notifications for new ones
- **Search** - Search for posts with sort and time filters, and for subreddits
- **OAuth2 Authentication** - Secure Reddit login with proper token management

### Advanced Features
- **Rich Media Support** - Images, GIFs, videos (including HLS streams), and YouTube integration
- **Full-Screen Media** - Immersive image and video viewing with gesture controls
- **Web Browser** - Built-in browser for external links
- **Markdown Rendering** - Complete markdown support including tables, code blocks, spoilers, and nested elements
- **NSFW Controls** - Granular NSFW preview and history settings
- **Notifications** - Background inbox polling with configurable intervals
- **Video Caching** - Smart video caching for improved performance
- **Quoting & Sharing** - Quote selected text in a reply, and copy links to posts and comments to share them
- **Themes** - Light and dark themes that follow the system setting, with accent colors from the wallpaper on Android 12+
- **Settings** - Compact feed, inline images, blocked users and subreddits, and exporting and importing app data

## Tech Stack

### Shared (Kotlin Multiplatform)
- **Ktor 3.6.3** - HTTP client for API requests with logging
- **Kotlinx Serialization 1.13.0** - JSON parsing and serialization
- **Kotlinx Coroutines 1.11.0** - Async operations and concurrency
- **Koin 4.2.2** - Dependency injection across platforms
- **Multiplatform Settings 1.3.0** - Key-value storage
- **Napier 2.7.1** - Multiplatform logging
- **Lifecycle ViewModel 2.11.0** - KMP-compatible ViewModels

### Android
- **Jetpack Compose BOM 2026.12.00** - Modern declarative UI framework
- **Material 3** - Latest Material Design components and theming
- **Coil 3.7.0** - Image loading with GIF support and Ktor integration
- **Navigation Compose 2.10.2** - Navigation between screens
- **Media3 1.11.1** - ExoPlayer for video playback and HLS streaming
- **WorkManager 2.12.0** - Background processing and notifications
- **Android YouTube Player 13.1.0** - Native YouTube video integration

### Testing & Quality
- **Automated Tests** - 1,900+ tests covering repositories, ViewModels, utilities, the Compose UI, and architecture rules, all run by the PR checks
- **Robolectric and Roborazzi** - UI and screenshot tests that run without an emulator
- **Konsist** - Architecture tests
- **Kover** - Code coverage reports and minimums for `shared` and `androidApp`
- **Ktor Mock Client** - HTTP client mocking for API testing
- **Integration Tests** - Tests against the real Reddit API, run locally with a client ID (the PR checks have none, so they do nothing there)

## Project Structure

```
├── shared/                           # Kotlin Multiplatform shared code
│   ├── commonMain/                   # Common code for all platforms
│   │   ├── domain/model/             # Data models (Post, Comment, User, etc.)
│   │   ├── domain/markdown/          # Markdown domain models (Block, Inline)
│   │   ├── data/api/                 # Reddit API client, AuthManager, DTOs
│   │   ├── data/repository/          # Repository layer with caching logic
│   │   ├── ui/                       # Shared ViewModels and state management
│   │   ├── util/markdown/            # Custom markdown parser (Block, Inline)
│   │   ├── util/                     # Utilities (LinkParser, etc.)
│   │   └── di/                       # Dependency injection setup
│   ├── commonTest/                   # Shared unit tests
│   ├── androidHostTest/              # Android-only tests and Reddit API integration tests
│   └── androidMain/                  # Android-specific implementations
│
├── androidApp/                       # Android application
│   ├── src/test/                     # UI tests and recorded screenshots
│   └── src/main/
│       ├── kotlin/.../ui/            # Compose UI screens and components
│       │   ├── feed/                 # Feed browsing and post lists
│       │   ├── post/                 # Post detail and comment threads
│       │   ├── subreddit/            # Subreddit views and management
│       │   ├── profile/              # User profiles and history
│       │   ├── inbox/                # Messages and notifications
│       │   ├── search/               # Search functionality
│       │   ├── settings/             # App settings and preferences
│       │   ├── components/           # Reusable UI components
│       │   │   ├── MarkdownText.kt   # Markdown rendering component
│       │   │   ├── PostCard.kt       # Post list item
│       │   │   ├── CommentItem.kt    # Comment display
│       │   │   ├── VideoPlayer.kt    # Video playback
│       │   │   └── ...               # Media, notifications, etc.
│       │   └── theme/                # Material 3 theme and typography
│       └── res/                      # Android resources
│
├── sharedTesting/                    # Test helpers used by both modules' tests
├── konsistTest/                      # Architecture tests
├── config/                           # Detekt and duplication check configuration
├── docs/                             # Code quality plan, release process, markdown notes
├── .github/workflows/                # PR checks and release builds
└── gradle/                           # Gradle configuration and version catalog
```

## Setup

### Prerequisites
- Android Studio Rabbit 2 (2026.2.2) or later (minimum for AGP 9.5)
- JDK 25+
- Android SDK 37.1
- Gradle 9.6.0+ (the wrapper uses 9.9.4)

### Reddit API Setup
1. Visit https://www.reddit.com/prefs/apps
2. Click "Create App" or "Create Another App"
3. Select "installed app" type
4. Set redirect URI to `karmakameleon://oauth` (or reuse an existing app and enter its redirect URI on the app's sign-in screen)
5. Copy the client ID

### Test Configuration
Only the integration tests need this. The app asks for the client ID on its sign-in screen. Create a `.env` file in the project root:
```env
REDDIT_CLIENT_ID=your_client_id_here
```

### Build & Run
```bash
# Debug build
./gradlew :androidApp:assembleDebug

# Install debug APK
./gradlew :androidApp:installDebug

# Run tests
./gradlew :shared:testAndroidHostTest :androidApp:verifyRoborazziDebug

# Generate test coverage report
./gradlew :shared:koverHtmlReport
```

## Development

### Running Tests
```bash
# Run the shared module's tests
./gradlew :shared:testAndroidHostTest

# Run the app's tests and compare screenshots with the recorded ones
./gradlew :androidApp:verifyRoborazziDebug

# Run the static checks, including the architecture tests
./gradlew qualityGate

# Run specific test class
./gradlew :shared:testAndroidHostTest --tests "com.karmakameleon.shared.data.repository.PostRepositoryTest"

# Generate coverage report (outputs to shared/build/reports/kover/html/)
./gradlew :shared:koverHtmlReport

# Check the coverage of the lines changed since main, as the PR checks do
./gradlew diffCoverage
```

### Code Style
- Follow Kotlin official coding conventions
- Use Compose naming conventions for UI components
- Repository pattern for data access
- MVVM architecture with ViewModels
- Dependency injection with Koin

## AI Disclosure

The code in this repo is written by AI, including features, tests, refactoring, bug fixes and documentation. No one reviews it line by line. The PR checks are the gatekeeper, as described in [How Changes Are Checked](#how-changes-are-checked).

Humans are responsible for:

- **Features**: A human chooses every feature that is added to the app.
- **Architecture**: Humans make the architectural decisions, with advice from AI.
- **PR review**: A human looks over PRs, mostly to make sure those decisions are followed. The checks are relied on to catch what breaks.
- **Manual testing**: A human tests the functionality of every change on an emulator or a real device.
- **Assets**: Images, icons and other visual assets are created by humans, including the app's logo. AI never generates or designs them. This is a hard rule.

## License

GNU General Public License v3 (GPLv3) - see LICENSE file for details