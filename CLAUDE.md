# Repo rules

## No AI-made assets

Hard rule: AI never generates, designs or redesigns an asset. That covers every image, icon, logo, vector drawable, illustration, animated artwork, font and sound, in any format, including art written as code, like SVG or vector paths. Plain UI code, like layouts, borders, table lines and transitions, isn't an asset.

- When a change needs a new or different asset, stop and ask the user for one made by a human. Don't make a placeholder.
- Icons from a published library, like the Material icons, are fine.
- Changing a human-made asset's file format is fine when it looks the same afterwards. Tell the user when you do. Making a variant of it, like a single-color version, is not, even when it only reuses the original's shapes.
- When a tool like Lint asks for a missing asset, suppress the finding with the reason instead of making the asset.
- Screenshots recorded by the tests aren't assets.

## Colors

All colors go in the color constants file, `androidApp/src/main/kotlin/com/karmakameleon/android/ui/theme/Theme.kt`. Never hardcode a color (`Color(0x...)`, `Color.Black`, `Color.White`, `Color.Gray`, etc.) anywhere else.

- Prefer a `MaterialTheme.colorScheme` role when one fits.
- Otherwise add a field to the matching colors class in `Theme.kt` (`VoteColors`, `PostFlairColors`, `CommentColors`, `MessageColors`, `MediaColors`, `ReadStateColors`), or add a new class there following the same pattern. Read it through its function, e.g. `mediaColors().onOverlayColor`; the function is `@Composable` only when the colors depend on the theme.
- `Color.Transparent` (no color) and `Color.Unspecified` (inherit) aren't colors, so they can be used anywhere.
- Tests should use these constants too where they can. Tests in the `shared` module can't see `Theme.kt`, so they may use literal values.

## Errors

In code that can suspend, use `runSuspendCatching` (`shared/.../util/RunSuspendCatching.kt`) instead of `catch (e: Exception)`, so coroutine cancellation isn't caught. Elsewhere, catch the specific exceptions the code can throw.

## Architecture

- `shared/src/commonMain` only uses multiplatform code. Android and JVM code (`android.*`, `java.*`, OkHttp) goes in `androidMain`. Android is the only target today, so platform code in `commonMain` compiles, but it would break as soon as another platform is added.
- UI code (screens and view models, in the `ui` packages) gets data through a repository, never from `RedditApi` or Ktor directly.
- Don't use `expect`/`actual`. Detekt can't match them across source sets, so it reports compiler errors and its type-aware rules miss findings (#68). Put platform code behind an interface in `commonMain`, and provide the implementation from the platform's Koin module, like `HttpClientFactory`.
- An action on a post, comment or message (vote, save, hide, reply, edit, delete, block, marking read) goes through `ActionRepository`, so it does the same thing wherever the user does it: the same request, the same instant update or wait for Reddit, the same error, and the result shows on every screen. Screens show what they loaded with its `changes` on top, and failures go to its `errors`, which the app shows in one place. Build a post's actions with `PostListCallbacks` and a comment's with `commentActions`. Behavior that differs on one screen needs a reason in a comment next to it, like a feed leaving out hidden posts.
- Test helpers that both `shared`'s and the app's tests use, like the fake Reddit server (`MockReddit`) and the saved Reddit responses, go in the `sharedTesting` module. Only tests depend on it.

## WebViews and backup

- Every WebView sets `allowContentAccess = false` and `allowFileAccess = false`. WebViews may enable JavaScript, so never call `addJavascriptInterface`: pages must not be able to call into the app.
- App data is backed up, except the login tokens (`auth_tokens.xml`) and the WebView's data (`app_webview/`). Anything else that holds tokens or session cookies has to be excluded too, in both `res/xml/data_extraction_rules.xml` and `res/xml/backup_rules.xml`.

## Rule tests

The rules above are checked by `konsistTest/src/test/kotlin/com/karmakameleon/konsist/ArchitectureTest.kt` and `BackupRulesTest.kt`, except `catch (e: Exception)`, which Detekt catches, and the rule on AI-made assets, which no test can check. When you add a rule to this file, add a test for it there too.

## Checks

Before committing, run `./gradlew qualityGate` (the static checks) and `./gradlew :shared:testAndroidHostTest diffCoverage :shared:koverVerify :androidApp:verifyRoborazziDebug :androidApp:koverVerifyDebug` (the unit tests; a check that at least 80% of the lines changed since `main`, in `shared` and the app, are covered by them, and at least 60% of the branches on those lines, not counting annotation lines; a check that at least 80% of all of `shared`'s lines are; the app's tests, which compare screenshots with the recorded ones; and a check that at least 80% of the app's lines are covered). The PR checks run the same tasks and must pass before a PR can merge. With a client ID in `.env`, the integration tests call Reddit and add coverage that CI doesn't get, so move `.env` aside to see CI's numbers. `diffCoverage` compares with `origin/main`, so fetch first if it's out of date.

The app's tests run on Robolectric, without an emulator. Screenshot tests save their images in `androidApp/src/test/screenshots/`. When a change to the UI is intended, run `./gradlew :androidApp:recordRoborazziDebug`, look at each changed image, and commit them with the change. When `verifyRoborazziDebug` fails, `androidApp/build/outputs/roborazzi/` has the new image and a comparison for each difference.

Fix what the checks report instead of adding it to a baseline or suppressing it. When a suppression really is right, put the reason next to it.

## Reproducing UI bugs

Reproduce a UI bug with a throwaway Robolectric test in `androidApp/src/test` rather than on a device. It's faster, it gives the same result every run, and it can't touch a real account. Set it up like the screen tests:

- `FakeRedditRule` answers each API path with what the test gives it (`fakeReddit.reddit.respond(path, body)`). Any action, like a delete, only records a request.
- `fakeReddit.loggedIn = true`, set before the screen is shown, stores a fake token. Set later, it does nothing, and the probe runs logged out.
- The data comes from the saved responses in `sharedTesting/fixtures` or helpers like `listingOf` and `subredditThing`. When you build data from a fixture copy, keep every field the parser needs, or the items silently don't show up.

Drive the screen the way the user did, print what's on screen (`isDisplayed()`, `getBoundsInRoot()`), and run only that test: `./gradlew :androidApp:testDebugUnitTest --tests '*ProbeTest' -i`. Afterwards, delete the test or turn it into the fix's regression test.

## PR size

Aim for PRs under about 500 changed lines, so the checks' findings and the review stay manageable. When a task looks bigger, propose a split into several PRs before starting. This is a guideline, not a rule: a bigger PR is fine when splitting it wouldn't make it easier to review, like a mechanical change across the codebase (#14 reformatted every file with ktlint). The `PR Size` job in the PR checks warns above 500 lines but doesn't fail.
