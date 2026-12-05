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

- `platform-core`: Bible, VOTD, Highlights, Languages, Users, Data Exchange, Notes, Organizations, Search, Verse Images, and Videos clients; `YouVersionPlatformConfiguration`; highlights domain (`BibleHighlightsRepository` offline-first queue, `BibleHighlightCache` process-wide cache for the highlight UI); Koin; models. No UI.
- `platform-ui`: Compose components plus `rememberSignInWithPermissionValues`, `rememberDataExchangeWithPermissionValues`, and `SignInWithYouVersionActivity`. Depends on `platform-core`.
- `platform-reader`: main entry for apps. `api()` on `platform-core` because `BibleReader` takes a `BibleReference`. `implementation` on `platform-ui` because `platform-ui` never appears in public signatures.
- `platform-bom`: bill of materials that constrains `platform-core`, `platform-ui`, and `platform-reader` to one version. Each SDK module depends on it via `api(platform(...))`.
- `examples/sample-android` demonstrates the SDK.
- `examples/consumer-baseline`: standalone build on the oldest supported consumer toolchain. It resolves the SDK from Maven Local, and CI builds it on pull requests that change the build and before every release.
- `detekt-rules`: the project's own detekt rules, which `check` runs on every module with `config/detekt/detekt.yml` and each module's `detekt-baseline.xml`. Not published. Static analysis in CONTRIBUTING.md covers the rules and the baseline policy.
- Flow: `platform-core` ← `platform-ui` ← `platform-reader` ← `sample-android`.

## Initialization

- Apps call `YouVersionPlatformConfiguration.configure()` with an `appKey` from `Application.onCreate()`, which starts Koin (`startYouVersionPlatform()`).
- Koin provides `HttpClient` (Ktor), `Store` (SharedPreferences), and `Logger`.
- Call sites use `YouVersionApi` (`bible`, `dataExchange`, `highlights`, `languages`, `notes`, `organizations`, `search`, `users`, `verseImages`, `videos`, `votd`). Network calls are suspend functions.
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
- Document new non-private functions. Do not add inline comments inside functions, and do not delete existing ones.
- Use the strictest access. Prefer `val`. Properties come before functions. Do not leave unused code or commented-out code.
- A Boolean starts with "is", "has", "should", "shows", or "showing". A non-Boolean name ends with its type, as in `shadowColor`.
- Do not write an unnecessary `this.`. A class is `open` only when it is meant to be subclassed. Prefer a data class or a value class over an open class, but a new public type is a plain class with hand-written `equals`, `hashCode`, and `toString`.
- Types are PascalCase. Properties and functions are camelCase. Avoid abbreviations.
