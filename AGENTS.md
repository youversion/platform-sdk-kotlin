# Agent instructions for `platform-sdk-kotlin`

Public Android library at https://github.com/youversion/platform-sdk-kotlin. Third-party apps integrate YouVersion Bible text through API helpers and Jetpack Compose, up to a drop-in `BibleReader`. Multiplatform is not available.
Consumer docs: README.md and https://developers.youversion.com/sdks/kotlin.
`CONTEXT.md` is the glossary. Use each defined term's canonical name, not a wording listed under `_Avoid_`.

## Read these, do not copy them

- Setup, build, tests, sample app, formatting, public API dumps, and branch workflow: CONTRIBUTING.md
- Versions and publishing: RELEASING.md
- Failed release recovery: docs/RELEASE-RUNBOOK.md
- CI: the `.github/workflows` directory
- JDK 21 for Gradle; oldest-consumer build in `examples/consumer-baseline`: CONTRIBUTING.md
- User-facing strings: docs/localization-guardrails.md

## Modules

- `platform-core`: Audio Bibles, Bible, VOTD, Highlights, Languages, Users, Data Exchange, Notes, Organizations, Search, Verse Images, and Videos clients; `YouVersionPlatformConfiguration`; highlights domain (`BibleHighlightsRepository` offline-first queue, `BibleHighlightCache` process-wide cache for the highlight UI); Koin; models. No UI.
- `platform-ui`: Compose components plus `rememberSignInWithPermissionValues`, `rememberDataExchangeWithPermissionValues`, and `SignInWithYouVersionActivity`. Depends on `platform-core`.
- `platform-reader`: main entry for apps. `api()` on `platform-core` because `BibleReader` takes a `BibleReference`. `implementation` on `platform-ui` because `platform-ui` never appears in public signatures.
- `platform-bom`: bill of materials that constrains `platform-core`, `platform-ui`, and `platform-reader` to one version. Each SDK module depends on it via `api(platform(...))`.
- `examples/sample-android` demonstrates the SDK.
- `examples/consumer-baseline`: standalone build on the oldest supported consumer toolchain. It resolves the SDK from Maven Local, and CI builds it on pull requests that change the build and before every release.
- `detekt-rules`: the project's own detekt rules, which `check` runs on every module. Not published. Static Analysis in CONTRIBUTING.md covers the configuration, rules, and baseline policy.
- Flow: `platform-core` ← `platform-ui` ← `platform-reader` ← `sample-android`.

## Architecture

- `platform-core` has no Compose or Android UI. `platform-ui` never depends on `platform-reader`.
- `platform-reader`'s public API names no `platform-ui` types. A composable that takes a `platform-ui` type and must be public belongs in `platform-ui`.
- `examples/sample-android` compiles against the public API only. Only its tests may opt in to `PlatformInternalApi`.
- `./gradlew verifyModuleBoundaries`, part of every SDK module's `check`, enforces the three rules above and `platform-reader`'s `api()` and `implementation` rules in Modules.
- Account and session guards go in the Reader layer, because only the caller knows who wrote a draft.
- Screens use MVI, shaped like `BibleReaderSearchViewModel`: one `StateFlow<State>`, user input only through `onAction(action: Action)` with a sealed `Action`, and one-off effects, when needed, through a `Channel<Event>`, all nested in the ViewModel. A value derived from state is a computed property on `State`, not a ViewModel function. When you touch a ViewModel that breaks this, move what you touch into the pattern.
- Composables render state and send `Action`s; they hold no business logic, following Google's UI layer guide (https://developer.android.com/topic/architecture/ui-layer/stateholders). A count like `selectedVerses.size` is a derived value: put it on `State`. Do not reuse a sign-in check found in a composable; move it to the ViewModel.
- ViewModels hold no `Context`, `Resources` or `android.util.Log`; log with kermit's `Logger`.
- What the user entered, such as a selection or a draft, survives process death through `SavedStateHandle` or `rememberSaveable`.
- `State` is immutable: `val`s of read-only types, and every type passed to a composable is stable or `@Immutable`.
- The detailed Compose and ViewModel rules, with the check that enforces each, are in @.claude/rules/compose-and-viewmodels.md. Amp and Claude Code load it once you read or edit a file in `platform-ui` or `platform-reader`.
- No guardrail is checked by two tools: detekt checks function bodies and anything that needs a baseline, and Konsist in `architecture-tests` checks class structure. The pre-PR skill covers what neither can check. CONTRIBUTING.md's Static Analysis section lists the checks.

## Swift parity

- Before building a feature, read its Swift implementation in https://github.com/youversion/platform-sdk-swift.
- When Swift and Android differ, the first that applies wins: fix correctness and security bugs here and file a Swift ticket; then accessibility minimums (48dp targets, TalkBack roles and labels, 4.5:1 contrast); then Android conventions; then Swift.

## Initialization

- Apps call `YouVersionPlatformConfiguration.configure()` with an `appKey` from `Application.onCreate()`, which starts Koin (`startYouVersionPlatform()`).
- Koin provides `HttpClient` (Ktor), `Store` (SharedPreferences), and `Logger`.
- Call sites use `YouVersionApi` (`audioBibles`, `bible`, `dataExchange`, `highlights`, `languages`, `notes`, `organizations`, `search`, `users`, `verseImages`, `videos`, `votd`). Network calls are suspend functions.
- Configuration: `platform-core/src/main/java/com/youversion/platform/core/YouVersionPlatformConfiguration.kt`
- DI: `platform-core/src/main/java/com/youversion/platform/core/utilities/koin/`
- API entry: `platform-core/src/main/java/com/youversion/platform/core/api/YouVersionApi.kt`
- Highlights domain: `platform-core/src/main/java/com/youversion/platform/core/highlights/domain/`

## Permissions

- Permissions are raw strings. `YouVersionPermissions` names them: `OPENID`, `PROFILE`, `EMAIL`, `HIGHLIGHTS`, `READ_NOTES`, `WRITE_NOTES`.
- `SignInWithYouVersionPermission` is deprecated and frozen at `OPENID`, `PROFILE`, `EMAIL`, `HIGHLIGHTS`. Add a new permission to `YouVersionPermissions` only, never to the enum.
- A String method next to a deprecated enum overload takes its own name ending in `WithPermissionValues`, so a call such as `signIn(emptySet())` stays unambiguous.
- Sign-in sends `openid`, `profile`, `email`, `read_notes`, and `write_notes` as OAuth scopes and every other value as an optional permission. A new OAuth scope needs `UsersEndpoints` updated.
- A grant cannot be revoked from the app. Do not design a flow that loses a permission.
- A signed-out user grants inside `rememberSignInWithPermissionValues`. A signed-in user grants an optional permission such as `HIGHLIGHTS` through `rememberDataExchangeWithPermissionValues`, which needs an access token or `dataExchangeTokenWithPermissionValues()` throws `MISSING_AUTHENTICATION`. Both return on `youversionauth://callback`, handled by `SignInWithYouVersionActivity`.
- Data exchange cannot grant an OAuth scope such as `READ_NOTES` or `WRITE_NOTES`; the server rejects it with `422`. A signed-in user gains a scope only by signing in again with it.
- Grants follow the session.
- `configure()` and `saveAuthData()` drop stored grants when the given tokens name a different session.
- `configure()` does not fill omitted tokens from storage in that case.
- `configure()` compares each given token with its own stored counterpart rather than comparing session ids.
- An id built from a partial token set never matches one built from a full set.
- A host managing its own tokens usually passes no ID token.
- A data-exchange grant belongs to the session that requested it.
- `DataExchangeHandler` records that session before opening the browser.
- Both callback routes save through `DataExchangeHandler.persistGrantedPermissions`.
- That save drops the grant if another user is signed in when it returns.
- A host driving its own account switching can replace the session while the permission page is open.
- A grant that returns after process death has no recorded session and is kept.
- Highlights load only for a signed-in user who has `HIGHLIGHTS`. `BibleText` skips the fetch when either is missing.

## Kotlin

- Follow https://developer.android.com/kotlin/style-guide. Do not make whitespace-only changes.
- Prefer suspend functions over callback-based APIs. An asynchronous function that returns a value is a noun phrase and does not start with "get", "load", or "request".
- Suspend functions are main-safe (https://developer.android.com/kotlin/coroutines/coroutines-best-practices). Code that blocks or does heavy work switches to a `CoroutineDispatcher` the class takes as a constructor parameter, never a hardcoded `Dispatchers.IO` or `Dispatchers.Default`, and callers never wrap a suspend call in `withContext`. detekt's `InjectDispatcher` reports hardcoded dispatchers.
- Document new non-private functions. Do not add inline comments inside functions, and do not delete existing ones.
- Use the strictest access. Prefer `val`. Properties come before functions. Do not leave unused code or commented-out code.
- A Boolean starts with "is", "has", "should", "shows", or "showing". A non-Boolean name ends with its type, as in `shadowColor`.
- Do not write an unnecessary `this.`. A class is `open` only when it is meant to be subclassed. Prefer a data class or a value class over an open class, but a new public type is a plain class with hand-written `equals`, `hashCode`, and `toString`.
- Types are PascalCase. Properties and functions are camelCase. Avoid abbreviations.
- A KDoc states what the code does. When you change behavior, reread the KDoc on everything you changed.

## Tests

- Every behavior change and bug fix has a test that fails when the change is reverted. Prove it: revert, run the test, see it fail, restore.
- Test each side of every branch and fallback: `?:`, `else`, `catch`, empty, and null and blank as separate cases.

## Pull requests

- Before opening a PR and before every push to one, follow `.agents/skills/pre-pr-self-review/SKILL.md`.
- Fill in every line of `.github/pull_request_template.md`. Each claim in the PR body must match the diff.
- The PR title becomes the squash commit subject. It is a conventional commit whose type is at least the highest `feat`, `fix`, `perf`, or `!` in the branch's commits. A revert of a commit outside the branch counts as a `fix`, and a commit the branch reverts and does not re-apply does not count. The Check PR Title job enforces this. Never title SDK code changes `chore`, `docs`, or `ci` unless the title is breaking, as in `chore!:`.
- Design: Tim Watson approves a new UI surface, or a variant Figma does not show, before merge. Brenden approves smaller deviations from Figma. The sample app is exempt.
