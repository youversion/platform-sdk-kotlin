## [3.3.0](https://github.com/youversion/platform-sdk-kotlin/compare/3.2.0...3.3.0) (2026-12-17)

### Features

* **core:** add Platform Audio Bible reads ([#278](https://github.com/youversion/platform-sdk-kotlin/issues/278)) ([f1c7c4b](https://github.com/youversion/platform-sdk-kotlin/commit/f1c7c4b79b6ddce5f8924e837e7b799676d6ccfc))
* **reader:** add Reader Lyrics playback (YPE-6985) ([#288](https://github.com/youversion/platform-sdk-kotlin/issues/288)) ([1d590d6](https://github.com/youversion/platform-sdk-kotlin/commit/1d590d64983cd16ae4129d7075abc713188c303a))
* **ui:** add opt-in play and pause on Bible cards (YPE-6943) ([#285](https://github.com/youversion/platform-sdk-kotlin/issues/285)) ([e8aa84a](https://github.com/youversion/platform-sdk-kotlin/commit/e8aa84a99a51a62457e80ad4307d82b3181c0a44))

### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([#284](https://github.com/youversion/platform-sdk-kotlin/issues/284)) ([f9e7ce5](https://github.com/youversion/platform-sdk-kotlin/commit/f9e7ce594dbf0b7052567e52ca29adcd5722329e))

## [3.2.0](https://github.com/youversion/platform-sdk-kotlin/compare/3.1.0...3.2.0) (2026-12-11)

### Features

* **reader:** add More and Less to long saved notes ([4ac41d9](https://github.com/youversion/platform-sdk-kotlin/commit/4ac41d9517afeb047f81bfa2df17d8c81d117c69))
* **reader:** show the saved-note count on Save ([792e4ea](https://github.com/youversion/platform-sdk-kotlin/commit/792e4ea217daaaa989ee7b7eb5b292300eab73a3))
* **ui:** show the version copyright on the VerseOfTheDay cards ([2d2906e](https://github.com/youversion/platform-sdk-kotlin/commit/2d2906ec1ebcf172deca05fc37527d1b83427025))

### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([a3f7716](https://github.com/youversion/platform-sdk-kotlin/commit/a3f7716739cd62460267ac4f603d1c1dff767e1b))
* **i18n:** sync kotlin localization from platform-localization ([32941e9](https://github.com/youversion/platform-sdk-kotlin/commit/32941e961d213eb7e40b9d067a26e5f89085cfdf))
* **i18n:** sync kotlin localization from platform-localization ([#267](https://github.com/youversion/platform-sdk-kotlin/issues/267)) ([b32ec35](https://github.com/youversion/platform-sdk-kotlin/commit/b32ec3574900105bba0bfac840dd50e280184879))
* **i18n:** sync kotlin localization from platform-localization ([#279](https://github.com/youversion/platform-sdk-kotlin/issues/279)) ([e454e14](https://github.com/youversion/platform-sdk-kotlin/commit/e454e14e98040a667bf85cca7949e9e1f11c4385))
* **ui:** lay out the VerseOfTheDay copyright in the version's direction ([0d71dd2](https://github.com/youversion/platform-sdk-kotlin/commit/0d71dd27f008d757e3eae76b855c3f88c1ef6407))

## [3.1.0](https://github.com/youversion/platform-sdk-kotlin/compare/3.0.0...3.1.0) (2026-12-02)

### Features

* add videos, notes, verse markers, and configurable verse actions ([3471633](https://github.com/youversion/platform-sdk-kotlin/commit/347163342c403eaeb61020c0a4a749ea3321afec))
* **core:** list every accessible video and pass a language to video() ([064e43a](https://github.com/youversion/platform-sdk-kotlin/commit/064e43ade6215c8263ed55f25253b15999ea86f3))
* **ui:** mark notes with BibleText's onNoteIndicatorTap ([9ba8498](https://github.com/youversion/platform-sdk-kotlin/commit/9ba8498c2024ffdd0d770327d2015c6dae105e63))

### Bug Fixes

* **core:** read a video's passages from passage_ids ([9490e0e](https://github.com/youversion/platform-sdk-kotlin/commit/9490e0e76f348f6cde7a9bc9c1c2bd23883b976e))
* **i18n:** sync kotlin localization from platform-localization ([d673d05](https://github.com/youversion/platform-sdk-kotlin/commit/d673d0529798ad26fd7376f5b05b6766e4ce7a1a))
* **i18n:** sync kotlin localization from platform-localization ([ae57684](https://github.com/youversion/platform-sdk-kotlin/commit/ae576845bddd138770d5b48847ac8f36d8b60dc9))
* **i18n:** sync kotlin localization from platform-localization ([04bddec](https://github.com/youversion/platform-sdk-kotlin/commit/04bddec13a84dea83db1c86f1e1e7c0320a7bb40))
* **i18n:** sync kotlin localization from platform-localization ([627213a](https://github.com/youversion/platform-sdk-kotlin/commit/627213aa3229f42ee092a9a0e4fe3c775c819661))
* **i18n:** sync kotlin localization from platform-localization ([c718444](https://github.com/youversion/platform-sdk-kotlin/commit/c718444717fb5eab2848b405dfd16a9d0e693709))
* **reader:** name the line-spacing button for screen readers ([#246](https://github.com/youversion/platform-sdk-kotlin/issues/246)) ([e1ea666](https://github.com/youversion/platform-sdk-kotlin/commit/e1ea666c08948ee6aaa501adc95b0bf6c256257f))

## [3.0.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.8.1...3.0.0) (2026-11-12)

### ⚠ BREAKING CHANGES

* public model classes are no longer data classes.

`copy()` is gone. Build the changed value yourself from the properties you need.

Destructuring is gone. Replace `val (id, abbreviation) = version` with property access:
`version.id` and `version.abbreviation`.

`equals`, `hashCode` and `toString` otherwise behave as before, except that `toString` no longer
prints secrets or email: tokens in `SignInWithYouVersionResult`, `DataExchangeToken` and `Config`,
the app key in `Config`, email in `SignInWithYouVersionResult` and `SignInViewState`, and the intent
in `SignInViewModel.Action.ProcessAuthCallback`.

To move a `BibleReference` to another version, where you previously called
`reference.copy(versionId = newId)`:

```kotlin
val start = reference.verseStart
val end = reference.verseEnd
val moved =
    if (start != null && end != null) {
        BibleReference(newId, reference.bookUSFM, reference.chapter, start, end)
    } else {
        BibleReference(newId, reference.bookUSFM, reference.chapter)
    }
```

Models the SDK returns no longer have a public constructor. A test or preview that builds one
needs `@OptIn(com.youversion.platform.core.di.PlatformInternalApi::class)`; these constructors have
no compatibility promise. Types you create yourself, such as `BibleReference` and
`SearchUserIntent`, keep theirs. The affected types:

- platform-core: `Config`, `PaginatedResponse`, `BibleTextNode`, `BibleBook`, `BibleBookIntro`,
  `BibleChapter`, `BiblePassage`, `BibleVerse`, `BibleVersion`, `BibleVersionIndex`,
  `DataExchangeToken`, `OperationResult`, `BibleHighlight`, `Highlight`, `Language`,
  `Organization`, `ImageSearchResults`, `SearchImage`, `SearchQuery`, `SearchResults`,
  `SearchTopic`, `TopicSearchResults`, `VerseSearchResults`, `SignInWithYouVersionResult`,
  `YouVersionUserInfo`, `VerseImage`, `YouVersionVerseOfTheDay`
- platform-ui: `BibleTextBlock`, `DataExchangeResult`, `DataExchangeStatus.Unknown`,
  `SignInViewModel.SignInViewState`

`SignInWithYouVersionResult.create` needs the same opt-in.

`BibleTextNode.text` and `BibleTextNode.children` are now read-only; `children` is a `List`.

These types are no longer part of the public API: `HighlightChange` (with `HighlightChange.Remove`
and `HighlightChange.SetColor`), `PendingHighlightOperation`, `BibleVersionsViewModel.State`,
`BibleVersionsViewModel.Event`, `BibleVersionsViewModel.Action` (with `VersionSelected`,
`VersionInfoTapped` and `VersionDismissed`), `BibleTextFonts` and `BibleTextCategory`.

In the reader, moving to the next or previous chapter now lands on the whole chapter, with no verse
range or selection carried over. Opening a book intro drops the verse range too; the verse selection
is kept, as before.

* test: close data-class gate gap and cover review follow-ups

- Match a plain `fun copy (` in check-no-public-data-classes.sh
- Test that BibleTextNode.children can't be mutated
- Test that opening an intro keeps the verse selection
* **ui,reader:** the library drawable resources are removed in favour of
ImageVector icons. Consumers referencing these R.drawable ids must supply
their own assets.
platform-ui: ic_chevron_forward, ic_material_footnotes, ic_material_language,
ic_material_lock, ic_material_share, ic_material_warning, ic_votd,
ic_wifi_exclamation, yv_bibleapp_dm, yv_bibleapp_icon, yv_bibleapp_lm,
yv_platform_dm, yv_platform_lm
platform-reader: ic_circle, ic_copy, ic_i_icon, ic_pending, ic_sync,
ic_wifi_exclamation
* **core:** YouVersionNetworkException.Reason is a class instead of an
enum, so a `when` over it needs an `else` branch. CANNOT_DOWNLOAD is renamed
to REQUEST_FAILED, INVALID_DOWNLOAD and `failure` are removed, and a 401 from
the data exchange token request is reported as MISSING_AUTHENTICATION instead
of NOT_PERMITTED.

* fix(core): keep server details on 401 and 403 responses

- Route 401 and 403 responses through requestFailure with an explicit reason
- Document the internal error-response helpers

* fix(core): harden failure details from review

- Rename requestFailure to failureException
- Keep a body read failure as the cause, skip null loc segments
- Treat blank messages as missing and cap them at 1,000 characters
- Make Reason and ValidationIssue serializable, store retryAfter as millis
- Give ValidationIssue value equality and unmodifiable lists
- Name the new reasons and details in DataExchangeApi's @throws
* **build:** Koin and Compose material3 are no longer on the compile classpath of apps through the SDK.
Apps that use these libraries directly must declare the ones they use (`androidx.compose.*` versions via the Compose BOM):
- `io.insert-koin:koin-core`
- `androidx.compose.material3:material3`
- `androidx.compose.foundation:foundation`
- `androidx.compose.material:material-ripple`
- `androidx.compose.animation:animation`, `androidx.compose.animation:animation-core`, and `androidx.collection:collection`, previously re-exported through foundation
`PaddingValues` still resolves through platform-ui. Runtime behavior is unchanged.

### Features

* **core:** report failed responses with specific reasons and details ([c976086](https://github.com/youversion/platform-sdk-kotlin/commit/c97608684fa824bab3616ca3c22a3ed8da2f4ab2))

### Bug Fixes

* **build:** correct api and implementation dependency scopes ([0e30e2d](https://github.com/youversion/platform-sdk-kotlin/commit/0e30e2d66374342162c52601f4974246a33466de))
* **i18n:** sync kotlin localization from platform-localization ([b6b5a57](https://github.com/youversion/platform-sdk-kotlin/commit/b6b5a571b6ad84aaa514657d2061e1c86eae1211))
* **ui,reader:** convert XML drawables to ImageVector icons ([9212f50](https://github.com/youversion/platform-sdk-kotlin/commit/9212f50b0b15ba00159bfd9b4e245ac050bf9715))

### Code Refactoring

* replace public data classes with plain classes ([095694b](https://github.com/youversion/platform-sdk-kotlin/commit/095694bc87be31b401c058ff89ea65f58f610d75))

## [2.8.1](https://github.com/youversion/platform-sdk-kotlin/compare/2.8.0...2.8.1) (2026-11-10)

### Bug Fixes

* **core:** return empty results on HTTP 204 for verse images and search ([87d4860](https://github.com/youversion/platform-sdk-kotlin/commit/87d486024e5831805b7b970df1c7e753e0c36c57))
* **i18n:** sync kotlin localization from platform-localization ([a0f1e94](https://github.com/youversion/platform-sdk-kotlin/commit/a0f1e94fbad7ca6ec131c0fc7ee8ddc16c56f9bc))

## [2.8.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.7.0...2.8.0) (2026-11-05)

### Features

* **core:** add paginated image search and verse of the day images ([a6b3f02](https://github.com/youversion/platform-sdk-kotlin/commit/a6b3f02a32c671c3a0987519f7aa2487d1306047))
* **ui:** make verses targetable on screen ([b346915](https://github.com/youversion/platform-sdk-kotlin/commit/b34691518afffd3994400cdbd4f1e09eaf0c9a8c))
* **ui:** render agreed phase 3 typography styles ([a4d6354](https://github.com/youversion/platform-sdk-kotlin/commit/a4d6354004fc4e5fb53455de576e4e6e410f47e8))
* **ui:** render right-to-left Bible versions right to left ([c7f1cc7](https://github.com/youversion/platform-sdk-kotlin/commit/c7f1cc7fa7257150deaf6b47dc6edb029cb5ee9f))

### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([cd9ff08](https://github.com/youversion/platform-sdk-kotlin/commit/cd9ff08a677c41a2e46362798d0948990379ad7f))
* **i18n:** sync kotlin localization from platform-localization ([0f6aa93](https://github.com/youversion/platform-sdk-kotlin/commit/0f6aa93e66867619a78ec6c2d8e23bcb926293eb))

## [2.7.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.6.0...2.7.0) (2026-10-26)

### Features

* **core:** add verse images API ([841b76e](https://github.com/youversion/platform-sdk-kotlin/commit/841b76e243b2218a9e77987dd2f94676116e4504))
* **core:** return images from unified search ([7b12c77](https://github.com/youversion/platform-sdk-kotlin/commit/7b12c77928bc9589c3dd07b6eccb74589b8092a3))

### Bug Fixes

* **core:** honor wildcard Search language ranges ([2331c28](https://github.com/youversion/platform-sdk-kotlin/commit/2331c28d82fb8c47aae46753d92d93f12171d129))
* **i18n:** sync kotlin localization from platform-localization ([4de202b](https://github.com/youversion/platform-sdk-kotlin/commit/4de202b05e556a90593aaf4d9c73bb69678af891))

## [2.6.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.5.0...2.6.0) (2026-10-12)

### Features

* **build:** publish platform-bom to keep SDK module versions aligned ([bd33092](https://github.com/youversion/platform-sdk-kotlin/commit/bd33092bfc5bba079d835f9aad2ebd4e3f248ae5))

### Bug Fixes

* **core:** reject a bare "*" in search languageRanges ([14d072c](https://github.com/youversion/platform-sdk-kotlin/commit/14d072c26e27f719f68783565e3843befd926bc7))
* **i18n:** sync kotlin localization from platform-localization ([d83a9aa](https://github.com/youversion/platform-sdk-kotlin/commit/d83a9aaf617a2221a6a7bf54bf6baaa25184a325))
* **i18n:** sync kotlin localization from platform-localization ([#211](https://github.com/youversion/platform-sdk-kotlin/issues/211)) ([5859589](https://github.com/youversion/platform-sdk-kotlin/commit/58595898170e1060e3a9a3102302deb9dce5648e))

## [2.5.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.4.0...2.5.0) (2026-10-02)

### Features

* **reader:** recent and trending searches in the search sheet ([28108f9](https://github.com/youversion/platform-sdk-kotlin/commit/28108f9170370089eb17f6a0e4533380cd933853))
* **ui:** six default highlight colors mixed into the reader theme ([47b5ab3](https://github.com/youversion/platform-sdk-kotlin/commit/47b5ab31b98e1e96fe644fb2c514ab138aabde1b)), closes [#AARRGGBB](https://github.com/youversion/platform-sdk-kotlin/issues/AARRGGBB)

### Bug Fixes

* **core:** fetch every page of versions in fullVersions ([1d39343](https://github.com/youversion/platform-sdk-kotlin/commit/1d39343216766895383b9ff26bf5fb1a9496b238))
* **i18n:** sync kotlin localization from platform-localization ([c45cb2d](https://github.com/youversion/platform-sdk-kotlin/commit/c45cb2d3cc6705dd66703136cb88fd24c59b3a85))
* **i18n:** sync kotlin localization from platform-localization ([1fe9cee](https://github.com/youversion/platform-sdk-kotlin/commit/1fe9cee6bde7494658a10bb6ff5587cadd082dc5))

## [2.4.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.3.0...2.4.0) (2026-09-24)

### Features

* **core:** send Accept-Language when fetching languages ([374d55e](https://github.com/youversion/platform-sdk-kotlin/commit/374d55ebc3d5cbadeda23d41a3bb9b7f99049cd2))

### Bug Fixes

* **reader:** never open in an excluded or non-permitted version ([808f7ce](https://github.com/youversion/platform-sdk-kotlin/commit/808f7cef1dd4843454a337040dfc8b0c9042f565))

## [2.3.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.2.0...2.3.0) (2026-09-23)

### Features

* **ui:** support 30 new typography and layout classes ([7a652e2](https://github.com/youversion/platform-sdk-kotlin/commit/7a652e2b0d92a0d59c9367ed02193ea540405048))

## [2.2.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.1.3...2.2.0) (2026-09-23)

### Features

* **reader:** add search to the reader ([1674b2d](https://github.com/youversion/platform-sdk-kotlin/commit/1674b2dba8694c9efdf81e95ff2497082bc2a026))

## [2.1.3](https://github.com/youversion/platform-sdk-kotlin/compare/2.1.2...2.1.3) (2026-09-22)


### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([#197](https://github.com/youversion/platform-sdk-kotlin/issues/197)) ([63bb9dc](https://github.com/youversion/platform-sdk-kotlin/commit/63bb9dcb5428e968d1cfb81a8a1e2c587f5608b1))

## [2.1.2](https://github.com/youversion/platform-sdk-kotlin/compare/2.1.1...2.1.2) (2026-09-18)


### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([6576898](https://github.com/youversion/platform-sdk-kotlin/commit/6576898bac2eafd022af685cff1e1189e5428a05))

## [2.1.1](https://github.com/youversion/platform-sdk-kotlin/compare/2.1.0...2.1.1) (2026-09-17)


### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([6d24a23](https://github.com/youversion/platform-sdk-kotlin/commit/6d24a23c2e864a570ef2ffbe920e1ee288f45362))

# [2.1.0](https://github.com/youversion/platform-sdk-kotlin/compare/2.0.0...2.1.0) (2026-09-16)


### Features

* **core:** add search to the core layer ([16d6d49](https://github.com/youversion/platform-sdk-kotlin/commit/16d6d49f90bedc144b2032d3c2f4bcdb4030900d))

# [2.0.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.10.1...2.0.0) (2026-09-10)

2.0.0 breaks compatibility in all three modules. Changes are grouped by the
module they land in; the API-surface reduction described first applies across
all of them.


### Public API surface

The SDK's public API is now only its documented consumer surface. Declarations
that were public only by accident are now either `internal`, or still public but
annotated `@PlatformInternalApi`, whose opt-in level is `ERROR` — code that
touches one fails to compile until it opts in. `BibleText`, `BibleCard`,
`BibleReader` and the sign-in surface are unchanged.

`@PlatformInternalApi` declarations stay public only because platform-reader has
to reach them across a module boundary and Kotlin has no friend-module
visibility. They are not a consumer contract and may change or disappear in any
release. Using one means `@OptIn(PlatformInternalApi::class)`, from
`com.youversion.platform.core.di`, plus the opt-in compiler argument in your own
build. Each module's breaking-change list below names what it moved.


### platform-core

#### Features

* parse chapter-only passage strings as whole chapters ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))

#### Bug Fixes

* make half-specified Bible references unconstructible ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* repair half-specified references when decoding stored data ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* refuse passage strings whose verse range crosses chapters ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* share whole-chapter references as chapter links ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* ignore unsupported HTML nodes in the BibleTextNode parser ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))

`BibleVersion.shareUrl` keeps its signature, but a reference covering a whole
chapter — either shape, `verseEnd` 999 or no verses at all — now returns the
chapter URL (`.../GEN.3.NIV`) where 1.x returned a verse range
(`.../GEN.3.1-999.NIV`). Both forms resolve to the same passage, so existing
links keep working; assertions on the exact URL string may need updating.

#### BREAKING CHANGES

* **`BibleReference` construction.** `BibleReference` can no longer be built with
only one of `verseStart` and `verseEnd`, and the field-by-field constructor is no
longer public. Use `BibleReference(versionId, bookUSFM, chapter)` for a whole
chapter, the single-verse constructor for one verse, or pass both verses for a
range. The single-verse constructor's verse argument is also no longer nullable;
callers passing an `Int?` to mean "this verse, or the whole chapter if I have
none" must branch on the null themselves and pick the matching constructor.

  This breaks binary compatibility as well as source compatibility. Every
constructor descriptor a 1.x caller linked against is gone or private, so
anything compiled against 1.x fails with `NoSuchMethodError` and must be
recompiled. `copy()` keeps its signature and stays binary compatible, but now
throws `IllegalArgumentException` for a copy that would produce a
half-specified reference.

* **Chapter-only passage strings.** `BibleReference.unvalidatedReference` now
returns a whole chapter for a chapter-only passage string. `"GEN.1"` and
`"GEN.1-2"` previously returned verse 1 of that chapter, with `verseStart` and
`verseEnd` both 1; they now return a reference whose verses are both null.
Callers that read `verseStart` or `verseEnd` off a parsed chapter-only string
will see null where they saw 1, and equality against a hand-built verse-1
reference no longer holds.

* **Cross-chapter verse ranges.** `BibleReference.unvalidatedReference` now
returns null for a passage string whose verse range crosses a chapter boundary.
`"GEN.1.3-2.5"` and `"GEN.1.3-GEN.2.5"` previously returned a reference in the
first chapter that took its end verse from the second, which is a different
passage rather than a truncated one. Callers that passed such strings must
handle null, or split the range into one reference per chapter.

* **`BibleTextNode.parse` is stricter about HTML.** It keeps its signature.
Element names are lowercased, so case-sensitive matches on `node.name` now see
lowercase. Only `block`, `div`, `root`, `span`, `table`, `td`, `text` and `tr`
survive as nodes; any other element is dropped and its children hoisted into the
parent. All HTML void elements are self-closed rather than just `<br>`, so an
unclosed `<img>` no longer fails the XML parse, and runs of spaces are collapsed
when adjacent text nodes are joined.

* **Now `internal`.** `ApiResponse`, the `BiblesEndpoints`,
`HighlightsEndpoints`, `LanguagesEndpoints`, `OrganizationsEndpoints`,
`UsersEndpoints` and `VotdEndpoints` API objects, `SessionRepository`,
`TokenResponse`, `RefreshTokenResponse`, `SharedPreferencesStorage`,
`BibleVersionFileCache` with its temporary and persistent caches, and
`BibleVersionDownloadStatus`.

* **Now `@PlatformInternalApi`.** `PlatformKoinGraph` and the PKCE request
models. `PlatformKoinGraph.getContext()` did not come with it — it is now
`internal`, so it is unreachable even with the opt-in.

* **Now `private`.** `LanguageRepository.localeLanguageCode` and
`LanguageRepository.localeCountryCode`. Both read from `Locale.getDefault()`;
callers that used them can read the default locale directly.


### platform-ui

#### Features

* revamp Bible typography and line spacing ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))

#### Bug Fixes

* scale the footnote icon with the font size ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* render ord spans as passed instead of small caps ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))

#### BREAKING CHANGES

* **Line spacing is now a fraction.** `BibleTextOptions.lineSpacing: TextUnit?`
is replaced by `lineSpacingFraction: Float?`. The old value was an absolute line
height; the new one is extra leading expressed as a fraction of `fontSize`. Line
height is now `fontSize * (1.2 + fraction)`. Convert an explicit value with
`fraction = oldLineHeight / fontSize - 1.2`; if you passed `fontSize *
multiplier`, pass `multiplier - 1.2f`. The default when unset moves from
`fontSize * 1.5` to `fontSize * 1.6`, named by
`BibleTextOptions.DEFAULT_LINE_SPACING_FRACTION`.

* **`BibleTextBlock` indents and margins.** `headIndent` changed from `TextUnit`
to `Int` and is now an indent *level*, multiplied by 8.dp at render time. Two
required properties were added: `firstLineHeadIndent: Int` and
`marginBottom: Dp`.

* **Font plumbing is no longer public.** `BibleTextFontOption` is now `internal`
and its cases were replaced wholesale, with no one-to-one mapping.
`BibleTextFonts.styleFor()`, `.verseNumBaselineShift` and `.verseNumOpacity` are
now `internal`; `BibleTextFonts`, `fontFamily` and `baseSize` stay public.
`BibleVersionRendering.StateIn`, `StateDown` and `StateUp` are now `internal`.

* **Rendering changes with no compile error.** The default line height moves from
`fontSize * 1.5` to `fontSize * 1.6`; table cells now use the resolved line
height instead of falling back to `TextUnit.Unspecified`; verse numbers render in
a sans-serif face at 0.65x rather than the body family at 0.7x, no longer use
small caps, and shift by 0.2 x `baseSize`; footnote text uses the configured font
family rather than always sans-serif; and blocks carry an explicit `marginBottom`
that includes the extra leading, changing vertical rhythm between paragraphs and
headings.

* **Now `internal`.** `StandardPlaceholder`, `YouVersionAuthentication`,
`BibleVersionRow`, `BibleLanguageRow`, `BibleVersionPickingButton`,
`BibleVersionsStack`, `LanguageSelector`, `VersionInfoBottomSheet`, the reader
color and palette token objects, the `AktivGrotesk` family,
`BibleReference.Companion.fromAnnotation`,
`AnnotatedString.Builder.addTextCategoryAnnotation` and
`BibleTextOptions.inlineContentMap`.

* **Now `@PlatformInternalApi`.** `BibleIntroText`, `BibleVersionRendering`,
`BibleReferenceAttribute`, `BibleTextCategoryAttribute`, `PlatformUIKoinModule`,
`Int.convertToEnumeration`, the reader theming surface, `BibleReaderTopAppBar`,
`SearchBar`, `VersionsScreen`, `LanguagesScreen`, `LanguageRowItem`,
`BibleVersionsViewModel`, `SignInWithYouVersionPromptSheet`, `SignInErrorAlert`
and `SignOutConfirmationAlert`.


### platform-reader

#### Bug Fixes

* render footnote sheet content at a fixed size ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* pin intro footnote typography to the sheet size ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* keep fallback footnotes when the re-render filter matches none ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))
* reset the footnote fallback when the reference changes ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))

#### Performance Improvements

* render the footnotes sheet chapter once ([05f4484](https://github.com/youversion/platform-sdk-kotlin/commit/05f4484f8038b9d013dbc922942a19b45da20701))

#### BREAKING CHANGES

* **Now `internal`, with no consumer access.** `BibleReaderViewModel`,
`BibleReaderRepository`, `UserSettingsRepository`, `ReaderFontSettings`,
`CopyManager`, `ShareManager`, `ReferencesViewModel`, `ReferenceRow`, and the
reader's own chrome. Reach the reader through `BibleReader` instead, which is
unchanged.

* **Line-spacing settings renamed behind that boundary.** For 1.x callers who
reached these while they were still public:
`ReaderFontSettings.availableLineSpacings` becomes
`availableLineSpacingFractions`, with values moving from `[1.2f, 1.5f, 1.8f]` to
`[0.3f, 0.4f, 0.6f]`, and `DEFAULT_LINE_SPACING` (1.5f) becomes
`DEFAULT_LINE_SPACING_FRACTION` (0.4f). `nextLineSpacing` becomes
`nextLineSpacingFraction`, renamed precisely because `Float -> Float` would
otherwise compile against the new value set while meaning something different.
`BibleReaderViewModel.State.lineSpacing` and `BibleReaderFontSettingsSheet`'s
`lineSpacing` parameter both become `lineSpacingFraction`, and
`BibleReaderFootnotesSheet` no longer takes `textOptions`.

* **A saved line-spacing preference resets once.**
`UserSettingsRepository.readerLineSpacing` becomes `readerLineSpacingFraction`
and reads and writes a new storage key. A value written by 1.x is a multiplier,
so 2.0 starts fresh under the new key rather than converting on every read: on
first launch after upgrading, a user who had customized line spacing falls back
to the default, and their next adjustment persists normally. The old key is left
in place, so the 1.x value is still available to a host that wants to carry it
forward as `oldMultiplier - 1.2f`.

## [1.10.1](https://github.com/youversion/platform-sdk-kotlin/compare/1.10.0...1.10.1) (2026-09-02)


### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([#183](https://github.com/youversion/platform-sdk-kotlin/issues/183)) ([74f117c](https://github.com/youversion/platform-sdk-kotlin/commit/74f117c6e1181eed24a68801eac02c2272ee4df0))

# [1.10.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.9.0...1.10.0) (2026-08-26)


### Features

* **core:** obey cache-control headers for Bible content ([d482877](https://github.com/youversion/platform-sdk-kotlin/commit/d482877eaa238ccce10d3466c635dadd991ad9c3))

# [1.9.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.8.4...1.9.0) (2026-08-24)


### Features

* **core:** add excluded version ids configuration option ([4010532](https://github.com/youversion/platform-sdk-kotlin/commit/4010532ca4c522ad758beaf3f2743123b4e0b658))

## [1.8.4](https://github.com/youversion/platform-sdk-kotlin/compare/1.8.3...1.8.4) (2026-08-20)


### Bug Fixes

* **reader:** remove duplicate intro chapter headers (YPE-1654) ([6bd95e4](https://github.com/youversion/platform-sdk-kotlin/commit/6bd95e4fb2f999844cc657eb881499e835389d4d))

## [1.8.3](https://github.com/youversion/platform-sdk-kotlin/compare/1.8.2...1.8.3) (2026-08-19)


### Bug Fixes

* **ui:** update the bible app logo ([83af387](https://github.com/youversion/platform-sdk-kotlin/commit/83af387954bac9b8fb1f09014c30b18d16931ee4))

## [1.8.2](https://github.com/youversion/platform-sdk-kotlin/compare/1.8.1...1.8.2) (2026-08-19)


### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([fc939e3](https://github.com/youversion/platform-sdk-kotlin/commit/fc939e3a281053c1e8dd67f05a7291d85995e0ae))

## [1.8.1](https://github.com/youversion/platform-sdk-kotlin/compare/1.8.0...1.8.1) (2026-08-05)


### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([637ff57](https://github.com/youversion/platform-sdk-kotlin/commit/637ff574c2903c11d9f2339ddc4ff10633bebbfb))

# [1.8.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.7.1...1.8.0) (2026-08-05)


### Features

* add highlights ([6053b71](https://github.com/youversion/platform-sdk-kotlin/commit/6053b717390d42b07828c1eab122f7c82edc137b))

## [1.7.1](https://github.com/youversion/platform-sdk-kotlin/compare/1.7.0...1.7.1) (2026-07-29)


### Bug Fixes

* **i18n:** sync kotlin localization from platform-localization ([5339613](https://github.com/youversion/platform-sdk-kotlin/commit/5339613bc08a69a0e6be43cb80dd1167f6a79bb4))

# [1.7.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.6.1...1.7.0) (2026-07-16)


### Features

* **reader:** add line-spacing control to font settings sheet ([cd45d3e](https://github.com/youversion/platform-sdk-kotlin/commit/cd45d3ef4b52c8fd1fb6bdfeaf07fcadcad6f54f))

## [1.6.1](https://github.com/youversion/platform-sdk-kotlin/compare/1.6.0...1.6.1) (2026-07-15)


### Bug Fixes

* **ci:** allow bracketed [bot] form of platform-localization-pr-bot in guardrail ([#160](https://github.com/youversion/platform-sdk-kotlin/issues/160)) ([43b04de](https://github.com/youversion/platform-sdk-kotlin/commit/43b04de0dcffb19c65eb55f53e95f4ab5605cb30))

# [1.6.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.5.0...1.6.0) (2026-05-12)


### Features

* **core, ui:** filter versions by permitted languages and ids YPE-2359 ([#140](https://github.com/youversion/platform-sdk-kotlin/issues/140)) ([1ca3e10](https://github.com/youversion/platform-sdk-kotlin/commit/1ca3e10db7b1e17167152f7b62651869efadabe0))

# [1.5.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.4.1...1.5.0) (2026-05-12)


### Features

* **ui:** add search to language picker ([6e7580c](https://github.com/youversion/platform-sdk-kotlin/commit/6e7580c1f26ed5e42c5acfe31b8994064f56969f))

## [1.4.1](https://github.com/youversion/platform-sdk-kotlin/compare/1.4.0...1.4.1) (2026-05-11)


### Bug Fixes

* **ui:** respect BibleTextOptions.textColor in BibleText and BibleIntroText YPE-2346 ([#138](https://github.com/youversion/platform-sdk-kotlin/issues/138)) ([5d5a01c](https://github.com/youversion/platform-sdk-kotlin/commit/5d5a01c0be5f9d7f43a70ecb841c91e464630a9e))

# [1.4.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.3.0...1.4.0) (2026-05-11)


### Features

* **ui, reader:** add search to version picker ([8315746](https://github.com/youversion/platform-sdk-kotlin/commit/83157463d7b5fcf2951228dd59822e1c3abec5df))

# [1.3.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.2.0...1.3.0) (2026-05-06)


### Features

* **core:** send x-yvp-sdk header identifying SDK version YPE-2294 ([#137](https://github.com/youversion/platform-sdk-kotlin/issues/137)) ([ea67e4a](https://github.com/youversion/platform-sdk-kotlin/commit/ea67e4a3ea68c8eedfe04bdda492faf1b3619263))

# [1.2.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.1.2...1.2.0) (2026-05-04)


### Features

* **ui:** add version picker to BibleCard ([3ab6c92](https://github.com/youversion/platform-sdk-kotlin/commit/3ab6c92974bde83dad342f4a274779e2b50d11d7))

## [1.1.2](https://github.com/youversion/platform-sdk-kotlin/compare/1.1.1...1.1.2) (2026-04-28)


### Bug Fixes

* **reader:** prevent navigation from intro of first book YPE-1889 ([#135](https://github.com/youversion/platform-sdk-kotlin/issues/135)) ([06be46d](https://github.com/youversion/platform-sdk-kotlin/commit/06be46dfd696bf5d70fff880c5ea390fe14eac9f))

## [1.1.1](https://github.com/youversion/platform-sdk-kotlin/compare/1.1.0...1.1.1) (2026-04-12)


### Bug Fixes

* downgrade to kotlin version 2.2.21 ([24b1d2f](https://github.com/youversion/platform-sdk-kotlin/commit/24b1d2fc86f25936b5086387819fc797b938e10f))

# [1.1.0](https://github.com/youversion/platform-sdk-kotlin/compare/1.0.3...1.1.0) (2026-04-06)


### Features

* **tests:** test coverage for ReferencesScreen YPE-1677 ([#126](https://github.com/youversion/platform-sdk-kotlin/issues/126)) ([b0a4a85](https://github.com/youversion/platform-sdk-kotlin/commit/b0a4a85f8b8f4c9defd85dab8c9e828fc3477e84))

## [1.0.3](https://github.com/youversion/platform-sdk-kotlin/compare/1.0.2...1.0.3) (2026-03-25)


### Bug Fixes

* **test:** use UnconfinedTestDispatcher and remove resetMain to fix flaky test ([#118](https://github.com/youversion/platform-sdk-kotlin/issues/118)) ([d5b2564](https://github.com/youversion/platform-sdk-kotlin/commit/d5b256441b8c8a5d4e183a6cdacd83a0ac852c25))

## [1.0.2](https://github.com/youversion/platform-sdk-kotlin/compare/1.0.1...1.0.2) (2026-03-25)


### Bug Fixes

* **ci:** add production environment to release workflow ([#116](https://github.com/youversion/platform-sdk-kotlin/issues/116)) ([bdb97e9](https://github.com/youversion/platform-sdk-kotlin/commit/bdb97e9c81929d16b2816a4c72147c0d053220bc))
* commitlint config for broken release action ([#110](https://github.com/youversion/platform-sdk-kotlin/issues/110)) ([6aae41c](https://github.com/youversion/platform-sdk-kotlin/commit/6aae41c034d8bba2929bb9c848f5f86ba8a6bb07))
* **release:** sync SDK version with Maven Central ([#117](https://github.com/youversion/platform-sdk-kotlin/issues/117)) ([524e721](https://github.com/youversion/platform-sdk-kotlin/commit/524e7216a2788f2c6fd3f02f12fc4ed88be1ac20))

## [0.8.1](https://github.com/youversion/platform-sdk-kotlin/compare/0.8.0...0.8.1) (2026-03-25)


### Bug Fixes

* **ci:** add production environment to release workflow ([#116](https://github.com/youversion/platform-sdk-kotlin/issues/116)) ([bdb97e9](https://github.com/youversion/platform-sdk-kotlin/commit/bdb97e9c81929d16b2816a4c72147c0d053220bc))

# [0.8.0](https://github.com/youversion/platform-sdk-kotlin/compare/0.7.0...0.8.0) (2026-03-20)


### Bug Fixes

* **bible-screen:** update attribution text color styling using BibleReaderTheme ([f534c90](https://github.com/youversion/platform-sdk-kotlin/commit/f534c9056800df48ea41517611fdc986308221f2))
* commitlint config for broken release action ([#110](https://github.com/youversion/platform-sdk-kotlin/issues/110)) ([6aae41c](https://github.com/youversion/platform-sdk-kotlin/commit/6aae41c034d8bba2929bb9c848f5f86ba8a6bb07))
* **reader:** remove the spacing above the reference text in footnotes… ([0d48347](https://github.com/youversion/platform-sdk-kotlin/commit/0d48347fdeae3852c3132add4ab5a1ae1f1e29d1))
* Remove platform-foundation module in favor of InternalApi annotation ([#64](https://github.com/youversion/platform-sdk-kotlin/issues/64)) ([83cb040](https://github.com/youversion/platform-sdk-kotlin/commit/83cb0407e332834ed3ef054cea3f54d3c08076e2))
* **versions-screen:** adjust padding for BibleVersionRow component ([#62](https://github.com/youversion/platform-sdk-kotlin/issues/62)) ([fd3bcf1](https://github.com/youversion/platform-sdk-kotlin/commit/fd3bcf11550b449150ed3da0e673f4f4f4cd3453))


### Features

* **bible-version:** use default version for references ([#52](https://github.com/youversion/platform-sdk-kotlin/issues/52)) ([ac7e459](https://github.com/youversion/platform-sdk-kotlin/commit/ac7e459c2670e818a102bb7f658b09d530050e5e))
* **version-info:** Agreement UI and action buttons to match Figma ([8531551](https://github.com/youversion/platform-sdk-kotlin/commit/85315513e653fc8ad6c7e4d3820831c7804904e5))
