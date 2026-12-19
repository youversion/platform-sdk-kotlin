# Localization Guardrails

These rules are **advisory** in Greptile PR review. The merge gate is the Gradle task `verifyNoHardcodedUiStrings`.

## Hardcoded UI strings (platform-ui, platform-reader)

- Flag string literals used for user-visible UI: `Text(...)`, `BasicText(...)`, `title = "..."`, `contentDescription = "..."`, `Toast.makeText(...)`, and enum labels rendered as tabs or section headers.
- Prefer `stringResource(R.string.*)` or `pluralStringResource()` backed by synced `yv_*` keys from platform-localization.
- Do not suggest suppressing violations — wire existing keys or add keys in platform-localization and sync.

## Protected localization files

Do not edit synced catalogs in feature PRs:

- `**/strings_i18n.xml`
- `**/values/strings_aliases.xml`
- `**/values-*/strings_i18n.xml`

Add or change keys in **platform-localization**, then sync into this repo.

## Exclusions (do not flag)

| Category | Examples / paths |
|----------|------------------|
| Sample app | `examples/sample-android/**` (entire tree) |
| Font display names | `ReaderFontSettings.kt` — Untitled Serif, Serif, System Default, etc. |
| Brand / proper names | YouVersion, YouVersion Logo, Bible Logo (`BibleCard.kt`, `VerseOfTheDay.kt`, `SignInWithYouVersionButton.kt`) |
| Formal name fallbacks | `"English"` default for `activeLanguageName` in `BibleVersionsViewModel.kt` |
| `@Preview` / `@CombinedPreview` | Compose preview scaffolding only |
| `testTag` strings | `Modifier.testTag("...")` — UI test selectors |
| Log messages | `Log.*`, `logger.*` |
| USFM / CSS constants | Markup/format tokens in reader rendering |
| Storage keys | SharedPreferences / DataStore key strings |
| Navigation routes | Compose Navigation route constants (e.g. `BibleReaderDestination`) |

## References

- Full policy: `docs/localization-guardrails.md`
- Local check: `./gradlew verifyNoHardcodedUiStrings`

# SDK conventions

These rules are **advisory** in Greptile PR review. No merge gate enforces them.

## AGENTS.md index contract

`AGENTS.md` is an index of 100 lines or fewer. The workflow-name ban and the `CLAUDE.md` ban come from [YPE-5957](https://lifechurch.atlassian.net/browse/YPE-5957). That ticket's check rejects the substring `.yml`, and the ticket forbids mentioning `CLAUDE.md`. Flag a change that does either, pastes localization policy instead of the single pointer to `docs/localization-guardrails.md`, or says `platform-reader` depends on both `platform-core` and `platform-ui` with `api()`. The split stays `api()` for `platform-core` and `implementation` for `platform-ui`.

## Permission grants are not revoked

A grant cannot be revoked while the same user stays signed in. Flag a new clear of `grantedPermissionValues` outside the three existing sites: `configure` when `!keepsStoredSession`, `saveAuthData` when the tokens name a different session, and `clearAuthData` on sign-out.

## KDoc and PR-body claims match the code

Every KDoc and every claim in the PR body states what the code does now. Flag a KDoc added or changed in the diff, or a KDoc on a declaration whose behavior the diff changes, that describes behavior the code does not have. Flag a PR-body claim about what the diff changes that the diff does not support, such as a claim that the diff adds a test it does not add, changes a behavior it does not change, or changes a file it does not touch.

## Each side of a fallback is tested

Apply this rule only to files under `platform-*/src/main/**`, `build-logic/src/main/**`, `detekt-rules/src/main/**`, and `scripts/**`. Every new or behaviorally changed branch or fallback has a test for each side. A rename or refactor that keeps each side's behavior does not count. Flag a new or behaviorally changed `?:`, `else`, `catch`, or empty case, or a null or blank check, whose sides are not each covered by a test that would fail if that side changed. When one check accepts both null and blank, such as `isNullOrBlank()`, null and blank each need their own test. CI's diff coverage counts lines, so a one-line fallback reads as covered when only one side runs.

## Test what a narrowing lets through

Apply this rule only to files under `build-logic/**`, `config/**`, `detekt-rules/**`, `scripts/**`, and `platform-*/src/main/**`. A change that narrows a pattern, adds an exclusion, or skips a case, such as a tighter regex, a skipped directory, an ignored string type, or an allowed name, comes with a test that puts the excluded thing somewhere that must still be checked. Flag a narrowing whose tests cover only the case it targeted. For example, narrowing a `compose` match to skip the prose "Jetpack Compose" needs a test that `androidx.activity:activity-compose` in a `platform-core` dependency still fails.

## Swift parity line

The PR body's **Swift parity** line is filled in. Flag a PR body whose Swift parity line is empty or still the template comment, or that states a divergence from platform-sdk-swift without naming the level that wins from the parity order in `AGENTS.md`: correctness or security, accessibility, or Android convention. Greptile cannot read the Swift repo, so check only this line, not whether the Swift code matches.
