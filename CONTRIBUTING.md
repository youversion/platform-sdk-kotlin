# Contributing to YouVersion Platform Kotlin SDK

First, thank you for your interest in contributing to the YouVersion Platform Kotlin SDK! YouVersion
strives to make the Bible accessible to all people and that includes allowing you, a passionate developer,
to include the Bible in your own app!

For more information, please visit [the developer documentation](https://developers.youversion.com/overview).


## Quick Start (Run Sample App)

1. **Clone** the repository:
   ```bash
   git clone https://github.com/youversion/platform-sdk-kotlin.git
   ```

2. **Get an API key** from [platform.youversion.com](https://platform.youversion.com/)

3. **Add your API key** to `examples/sample-android/src/main/java/com/youversion/platform/MainApplication.kt`:
   ```kotlin
   appKey = "YOUR_API_KEY_HERE"
   ```

4. **Open in Android Studio**:
   - File → Open → select the `platform-sdk-kotlin` folder
   - File → Sync Project with Gradle Files (wait for sync to complete)

5. **Set up an emulator** (if needed):
   - Tools → Device Manager → Create Device
   - Select a phone (e.g., Pixel 8) and a system image (API 34+)

6. **Run the sample app**:
   - Select `sample-android` from the run configuration dropdown
   - Click Run


## How to Contribute

There are many ways you can help!
1. Open an issue to report a bug or suggest a feature.
2. Submit a pull request with a fix or new feature.
3. Update the documentation to improve the developer experience.


## Development Guidelines

All of our work is done inside of Android Studio. Please make sure you're using the [latest version](https://developer.android.com/studio).

### Building the Project

After cloning the repository to your machine, open it in Android Studio and sync the project. Once
complete, verify that the project builds.

```bash
# Tests and lint for every module. Coverage reports are under Writing Tests.
./gradlew build

# build-logic is an included build, so the root tasks don't reach it
./gradlew -p build-logic test
```

Point Gradle at your Android SDK with a `sdk.dir` entry in `local.properties` at the project root (the file is gitignored), or set the `ANDROID_HOME` environment variable.

Run Gradle on JDK 21. Unit tests run Robolectric against compileSdk 36, which needs JDK 21; Android Studio's bundled JDK works.

### Gradle and module dependencies

Inter-module dependencies use Gradle's type-safe project accessors (enabled in `settings.gradle.kts` via `TYPESAFE_PROJECT_ACCESSORS`). Shared library and plugin versions live in the version catalog at `gradle/libs.versions.toml`.

### Gradle commands

Command-line tasks complement the IDE workflow above. Public API checks and Spotless are documented in later sections. Use `testDebugUnitTest` when filtering with `--tests`.

```bash
# Clean build
./gradlew clean build

# Build a specific module
./gradlew :platform-core:build
./gradlew :platform-ui:build
./gradlew :platform-reader:build

# Run all tests
./gradlew test
./gradlew -p build-logic test

# Run tests for a specific module
./gradlew :platform-core:test
./gradlew :platform-core:testDebugUnitTest

# Run a single test class or method
./gradlew :platform-core:testDebugUnitTest --tests "com.youversion.platform.core.bibles.api.BiblesApiVersionsTests"
./gradlew :platform-core:testDebugUnitTest --tests "com.youversion.platform.core.bibles.api.BiblesApiVersionsTests.test versions success returns decoded version metadata"

# Sample app on a connected emulator or device
./gradlew :examples:sample-android:installDebug
./gradlew :examples:sample-android:installRelease
./gradlew :examples:sample-android:uninstallDebug
```

### Sample App

The library includes a sample app under `examples/sample-android` which is used to demo and test functionality in the
SDK. It requires a valid YouVersion API key to be added to `examples/sample-android/src/main/java/com/youversion/platform/MainApplication.kt`. 
If a key is not provided, the sample app will crash on launch.

#### Device builds on BrowserStack

When an approved collaborator on `platform-sdk-kotlin_automation` opens a PR
from a branch in this repository, **BrowserStack App Live PR Build** dispatches
the existing automation build for the PR's exact head commit. New commits do
not rebuild automatically. To upload the current PR head again, an approved
collaborator comments `/app-live <sha>` — naming the full 40-character sha of
the head commit being approved, and nothing else — on the open PR. On this
explicit rebuild path the
commenter authorizes that one same-repository revision; the PR author does not
also need access to the automation repository. The automation repository builds
the `sample-android` `.apk`, uploads it to BrowserStack App Live, and returns
the `bs://...` app id in the SDK workflow summary.
After a successful upload, `github-actions[bot]` creates or updates one PR
comment with the latest build details and the `/app-live` instruction.

Naming the commit is what binds the approval to a revision. Because a comment
event carries no head commit, the workflow has to read the head when it runs,
which is not when the comment was posted — so without the sha, a push landing
in between would inherit the approval and send an unreviewed revision into a
build that holds the automation repository's credentials. With the sha, a moved
head refuses the build and the workflow log names the sha to re-issue. Two
conveniences on top of that rule:

- A bare `/app-live` is accepted when the PR author is themselves an approved
  collaborator on `platform-sdk-kotlin_automation`, since winning that race
  would grant them nothing they cannot already do directly.
- Surrounding whitespace is ignored, and a comment that starts with
  `/app-live` but is not one of these two forms is refused with a notice in the
  workflow log rather than silently ignored.

The sha has to be all 40 characters. An abbreviation could only be compared as
a prefix, and a 7-character prefix is 28 bits — grinding a second commit that
shares it is ordinary vanity-hash work, and the author can pre-compute it
against their own commit's prefix before the approval is even posted. So
abbreviations are refused rather than resolved.

Builds are numbered per PR: the key is the branch's ticket key plus the PR
number, incrementing for each upload, for example `kotlin-YPE-3011-pr9-1`
and `kotlin-YPE-3011-pr9-2`. A sanitized 10-character branch label plus the
PR number is used when the branch has no ticket key, for example
`feature/rework-reader` becomes `kotlin-rework-rea-pr9-1`. The exact source
SHA is recorded separately in the workflow summary.

This initial bridge produces an App Live build only. It does not run the Hinqa
corpus or upload to App Automate.

### Consumer Baseline

`examples/consumer-baseline` is a standalone build that consumes the SDK the way the oldest supported app would, on the toolchain pinned in its version catalog. It resolves the SDK from Maven Local, so publish first:

```bash
./gradlew publishToMavenLocal -PsdkVersion=0.0.0-SNAPSHOT
./examples/consumer-baseline/gradlew -p examples/consumer-baseline :app:assembleDebug
```

CI runs the same build on PRs that change the build, and before every release. CI also builds a minified release and fails if R8 can't read a dependency's Kotlin metadata. To reproduce that step locally:

```bash
(
  cd examples/consumer-baseline
  set -o pipefail
  ./gradlew :app:minifyReleaseWithR8 --rerun :app:assembleRelease 2>&1 | tee r8.log
  grep -i "kotlin metadata" r8.log
)
```

Any `grep` output is the failure CI reports. `--rerun` forces R8 to run again, because Gradle doesn't replay an up-to-date task's warnings.

#### Raising the consumer floor

The baseline's version catalog is the source of truth for the oldest toolchain we support. When raising it, update these together in one PR:

1. `examples/consumer-baseline/gradle/libs.versions.toml`: `kotlin`, `agp`, `compileSdk`, `minSdk`. Regenerate the baseline's wrapper to the minimum Gradle version that AGP release requires, with its `distributionSha256Sum`.
2. README **Requirements**: Kotlin, AGP, Gradle, the minimum Android Studio for that AGP, compileSdk and the Android version.
3. `gradle/libs.versions.toml`: `kotlinStdlibFloor` (it also sets the SDK's Kotlin language and API version), `compileSdk` (also set as the AARs' `minCompileSdk`, so a consumer below it fails with a clear error) and `minSdk`.
4. The commit message. Decide whether an app on the old floor still builds after the raise:
   - **It fails to build: the raise is a major.** This covers raising `compileSdk` (it's stamped as the AARs' `minCompileSdk`), `minSdk` (manifest merging fails for apps below it), `kotlinStdlibFloor` to a higher language version (major.minor: older Kotlin compilers can't read the metadata, and old R8 metadata checks can fail), and a dependency whose AAR metadata requires a newer compileSdk or AGP. Mark it with a `BREAKING CHANGE:` footer holding the migration steps at the end of the last branch commit's message. The line must start with `BREAKING CHANGE:` in column 0; a bulleted `- BREAKING CHANGE:` produces no release. Squash merges keep the branch commit messages, not the PR description, and a `build:` subject alone doesn't bump. See [Breaking Changes](RELEASING.md#breaking-changes) and [Major version signoff](RELEASING.md#major-version-signoff).
   - **It still builds: no bump of its own.** A change to only the documented floor, a `kotlinStdlibFloor` patch on the same language version (`2.2.0` → `2.2.21` stays language `2.2`), the JDK, or this repo's own AGP, Gradle, or Android Studio pins goes in as a `build:` commit and ships with whatever else is in the release.

### Project Structure

The project is structured into several modules:

- **platform-core**
   - Core SDK logic which contains the API clients, configuration, caching, and data models.
- **platform-ui**
   - UI components library (Jetpack Compose) which provide the building blocks for rendering Bible content.
- **platform-reader**
   - High-level reader functionality which uses `platform-core` and `platform-ui` to provide a complete `BibleReader` experience.
- **platform-bom**
   - Bill of materials that keeps every published module on the same version.
- **examples/sample-android**
   - Sample Android app which demos using all of the components together.
- **examples/consumer-baseline**
   - Standalone app build on the oldest supported toolchain that CI uses to verify the published SDK still compiles for it.
- **detekt-rules**
   - The project's own detekt rules. Not published. See Static Analysis.
- **architecture-tests**
   - Konsist tests that check class-level structure across the SDK. Not published. See Static Analysis.

### Branches

Maintainers working in this repository: every change — including documentation, tooling, and small fixes — belongs on a branch named after its Jira ticket. Merge into `main` only through a pull request; do not push directly to `main`.

**Branch naming:** `<JIRA-TICKET>-<kebab-description>`

- Examples: `YPE-1187-implement-bible-highlights-repository`, `BA-1204-plans-update`, `BA-5678-bibles-cache-cleanup`
- Put the ticket prefix first. Do not use an initials prefix or a `feature/` prefix.
- If there is no ticket yet, create one in Jira before you start work.

**Standard workflow:**

1. Create a branch from `main`.
2. Make your changes on that branch.
3. Open a pull request into `main`. The PR title should match the first line of the commit message.

**Feature branches** (work that spans multiple sub-tickets, or risky changes that need isolation before merging to `main`):

1. Create an epic branch from `main`: `<EPIC-TICKET>-<kebab-description>` (for example, `YPE-1900-offline-search`).
2. Create task branches from the epic branch: `<TASK-TICKET>-<kebab-description>`.
3. Open pull requests from task branches into the epic branch.
4. When the epic is complete, open one pull request from the epic branch into `main`.

**Bringing `main` into an epic or task branch:**

- Merge `main` into the epic branch first.
- Then merge the updated epic branch into the task branch.
- Do not merge `main` directly into a task branch.

### Pull Requests

Contributions are made using GitHub [pull requests](https://help.github.com/en/articles/about-pull-requests):

1. Fork the platform-sdk-kotlin repository and work on your fork.
2. [Create](https://github.com/youversion/platform-sdk-kotlin/compare) a new PR with a request to merge to `main`
3. Ensure that the description is clear and refers to an existing issue/bug if applicable
4. When contributing a new feature, provide motivation and use-cases describing why
   the feature provides value to the SDK.
5. If the contribution requires updates to documentation (be it updating existing contents or creating new one), please include the changes in your PR.
6. Make sure any code contributed is covered by tests, no existing tests are broken and code is formatted.
7. All PRs are checked for failing tests and code formatting.
8. When you open a PR, assign yourself if you can.

### Writing Tests
Tests should be in the same module and package as the code they are testing. Follow existing patterns
that are used in the project when it comes to naming tests and writing assertions. All tests can be run
and coverage reported with:

```bash
./gradlew koverHtmlReport
./gradlew koverXmlReport
./gradlew koverVerify
```

`koverHtmlReport` is the local HTML review. `koverXmlReport` and `koverVerify` are the CI-style report and the per-module threshold check. Reports are under `build/reports/kover/`.

CI also fails a PR when under 85% of the lines it changes in `platform-*/src/main` are covered. After `koverXmlReport`, check your branch and list its uncovered lines with:

```bash
node scripts/check-diff-coverage.mjs --base origin/main
```

### Public API

The published modules (`platform-core`, `platform-ui`, `platform-reader`) have their public API recorded in
`<module>/api/<module>.api`. Because every test here is recompiled against the current code, a signature change
is invisible to the test suite — but it breaks apps already built against a released version. CI fails any PR
whose code no longer matches its dump.

```bash
./gradlew apiCheck
```

If your change is meant to alter the public API, re-record the dump and commit the updated `.api` files with it:

```bash
./gradlew apiDump
```

Read the diff `apiCheck` prints before regenerating. A removal or signature change you did not intend is a break
for existing consumers, and `apiDump` would only paper over it.

Not every dump change is a consumer-facing one. Adding or removing a `@Composable` lambda, including a
`@Preview`, moves a generated `ComposableSingletons$...getLambda$...` entry; that is compiler bookkeeping, so
run `apiDump` and carry on. Anything marked `@PlatformInternalApi` never reaches the dump at all.

New public types are plain classes with hand-written `equals`, `hashCode` and `toString`, not data classes: a data class's generated `copy` and `componentN` change whenever a property is added, which breaks apps already built against a release. CI runs `scripts/check-no-public-data-classes.sh` after `apiCheck` to enforce this.

Explicit API mode is on in the published modules, so every public declaration states its visibility and return type. A model the SDK returns has a `@PlatformInternalApi` constructor, so adding a field does not break an app's code. A type that keeps a public constructor, such as `BibleReference`, `BibleTextOptions` or `SearchUserIntent`, must keep its old constructor as a hidden overload (`@Deprecated(level = DeprecationLevel.HIDDEN)`) when a field is added; otherwise apps built against the old signature fail to link.

### Commit messages
* Commit messages should be written in English
* They should follow the [Conventional Commits](https://www.conventionalcommits.org/) specification

### Code Formatting

This project uses [Spotless](https://github.com/diffplug/spotless) with [ktlint](https://github.com/pinterest/ktlint) to enforce consistent code formatting across the codebase. As you contribute
to the project, please make sure your code is formatted correctly before submitting a pull request. Your PR will not be reviewed 
unless all checks pass.

#### Running the Formatter

To check if your code is formatted correctly:
```bash
./gradlew spotlessCheck
./gradlew -p build-logic spotlessCheck
```

To automatically format your code:
```bash
./gradlew spotlessApply
./gradlew -p build-logic spotlessApply
```

`build-logic` is an included build, so the root `spotlessCheck` doesn't reach it. CI runs both.

The `spotlessApply` action will automatically run locally during compilation.

#### IDE Integration

For the best development experience, we recommend installing the [KtLint plugin](https://plugins.jetbrains.com/plugin/15057-ktlint) for IntelliJ IDEA or Android Studio. This plugin will:
- Highlight formatting issues in real-time as you write code
- Provide quick fixes for common formatting problems
- Integrate seamlessly with your IDE's code formatting settings

**Installation:**
1. Open IntelliJ IDEA / Android Studio
2. Go to Settings → Plugins
3. Search for "ktlint"
4. Install the official KtLint plugin
5. Restart your IDE

With the plugin installed, you can format files using the standard IDE format shortcut (⌘+⌥+L on Mac, Ctrl+Alt+L on Windows/Linux), and it will automatically apply ktlint rules.

### Static Analysis

[detekt](https://detekt.dev) runs on every SDK module and the sample app as part of `check`, and blocks merge in CI. Only the rules in `config/detekt/detekt.yml` are on, and detekt resolves types, so it compiles the debug variant first.

detekt is on 2.0.0-alpha.7 because the last stable release, 1.23.8, targets Kotlin 2.0 and AGP 8. detekt only runs at build time and is never published with the SDK. When 2.0.0 stable ships, move `detekt` in `gradle/libs.versions.toml` to it and fix any rule API changes in `detekt-rules`.

```bash
./gradlew detekt
./gradlew :detekt-rules:test
```

Besides detekt's own rules, `config/detekt/detekt.yml` turns on:

- The `Compose` rules from [compose-rules](https://mrmans0n.github.io/compose-rules/rules/), which check Google's Compose API guidelines, such as a `modifier` parameter on every component and no ViewModels passed to child composables. compose-rules is pinned in `gradle/libs.versions.toml` to the release built against our detekt version; move both together.
- The `coroutines` rules `InjectDispatcher` and `GlobalCoroutineUsage`: a class takes its `CoroutineDispatcher` as a constructor parameter instead of naming `Dispatchers.IO` or `Dispatchers.Default`, and nothing launches in `GlobalScope`. `InjectDispatcher` needs type resolution, which `./gradlew detekt` and `DetektConfigTest` use.

The `youversion` rules live in `detekt-rules`:

- `MviViewModelSurface` (platform-ui and platform-reader only): a ViewModel exposes nothing public or internal besides `state`, `events` and `onAction`. `state` is a non-null `val state: StateFlow<…>`, which every ViewModel has; `events`, when present, is a non-null `val events: Flow<…>`; and `onAction` takes exactly one parameter of the ViewModel's own `Action`, a nested sealed type. Nested types are allowed, and the companion object holds only functions returning `ViewModelProvider.Factory`. Anything else needs `@Suppress("MviViewModelSurface")` with a reason.
- `ComposableDerivesState` (platform-ui and platform-reader only): a composable reads values from a ViewModel's `State` but computes nothing from them, so a count like `state.selectedVerses.size` or a check like `state.results.isEmpty()` becomes a computed property on `State`. It reports a fixed list of counts and checks, such as `size`, `isEmpty`, `contains`, `in`, `filter`, `map` and `any`, made on a dotted chain read from the state; the rule's KDoc has the full list. A listed name is reported wherever it appears, including inside a `Modifier`, `stringResource` or `LaunchedEffect` key. Nothing else is checked, including a local `val` or lambda parameter that holds a value read from the state but is not itself a `State`, such as `val verses = state.selectedVerses`, so review covers the rest. Keep the list short: a name is added only when a real false report or a missed derivation in this repo calls for it, not for code nobody writes.
- `DrawableResource`: icons are `ImageVector`s, so Kotlin never references `R.drawable`. `ForbiddenMethodCall` also blocks `getDrawable`.
- `PropertiesBeforeFunctions`, `CommentInFunctionBody`, `TimeNameUnitSuffix`, `SuspendApiKDocTags`, `SwallowedCancellation` and `RememberUpdatedStateReference` enforce the Kotlin rules in AGENTS.md and past review findings. Each class's KDoc says what it reports.

Every `youversion` rule's finding says what to change, such as "Move `x` above the first function", not only what is wrong, because agents act on the message text. A new rule's tests assert its full message.

[Konsist](https://docs.konsist.lemonappdev.com) checks class-level structure in `architecture-tests`, which `check` and CI run with `./gradlew :architecture-tests:test`:

- A ViewModel, any class with a direct or indirect supertype whose name ends in `ViewModel`, including one imported under an alias such as `ViewModel as ScreenModel`, imports no `Context`, `Resources` or `android.util.Log`, nor a member of one such as `android.util.Log.e`. Log with kermit's `Logger`.
- A composable in platform-reader, including a `@Composable get()` or a property marked `@get:Composable`, imports no API client (a class named `…Api` or `…Endpoints` in an `api` package, or a member of one; a function with a lowercase name such as `formatEndpoints` is allowed) and no repository; its screen's ViewModel loads the data. Reusable platform-ui components may load through a `platform-core` repository, as AGENTS.md describes.

No guardrail is checked by two tools. detekt checks function bodies and anything that needs a baseline; Konsist checks class structure and has no baseline, so a new Konsist rule holds for all production code the day it lands. Working rules are not moved between tools. Each Konsist rule also runs on files in `architecture-tests/src/test/fixtures` that break it and that keep it.

The detekt Gradle plugin keeps loaded rules in the Gradle daemon, so after changing `detekt-rules`, run `./gradlew --stop` before `./gradlew detekt`. `:detekt-rules:test` and CI always use the current rules.

Each module's `detekt-baseline.xml` records the findings that existed when detekt was added, so only new code fails. A PR that touches a baselined finding fixes it and removes its entry instead of re-recording it: the baseline only shrinks, and a PR that grows it says why. Renaming a baselined declaration or changing its signature makes it a new finding. To remove fixed entries, run `./gradlew detektBaseline` and check that the diff only deletes lines.

### Agent Guidance

AGENTS.md is an overview for coding agents and people. Detailed rules live in files it @-mentions, such as `.claude/rules/compose-and-viewmodels.md`, whose `paths` front matter loads them only once an agent reads or edits a matching file. Amp and Claude Code both read these files. Prefer a check over a rule: agents act on build failures and their messages more reliably than on guidance text.

#### Checking that agents follow a guidance change

Wording that reads clearly can still leave agents copying the code next to them, so check a significant change to AGENTS.md, a rules file, or the pre-PR skill before merging it:

1. Pick a task that tempts the mistake the change targets, such as adding a verse action that shows how many verses are selected. Do not tell the agents it is a test.
2. Start 6 agents on the same commit. In 3 of them, apply the guidance change locally as an uncommitted edit and reload the agent's configuration before giving the task. The other 3 run without it. Nothing needs to be pushed.
3. Compare where each agent put the logic: in the ViewModel's `State` or in a composable, and whether it reused a check it found nearby.
4. Keep the change when the agents with it do better than those without. Put the counts, such as "3 of 3 with the rule, 1 of 3 without", in the PR body. When both groups make the same mistake, the wording is not enough: add a check, or change the code agents copy.
