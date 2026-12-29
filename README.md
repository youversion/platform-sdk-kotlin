
![Platform Kotlin SDK](./assets/github-kotlin-sdk-banner.png)

![Platform](https://img.shields.io/badge/Platform-Android-green)
[![License](https://img.shields.io/badge/license-Apache-blue.svg)](LICENSE)
[![Coverage](https://img.shields.io/endpoint?url=https://raw.githubusercontent.com/youversion/platform-sdk-kotlin/badges/coverage.json)](./RELEASING.md)

# YouVersion Platform SDK for Kotlin

A Kotlin SDK for integrating with the YouVersion Platform, enabling developers to display Scripture 
content and implement user authentication in any Android environment. Multiplatform support is 
currently not available.

## Table of Contents
- [Features](#features)
- [Requirements](#requirements)
- [Installation](#installation)
  - [Which Modules Do I Need?](#which-modules-do-i-need)
  - [With Version Catalog](#with-version-catalog)
  - [Without Version Catalog](#without-version-catalog)
  - [Mixed Versions](#mixed-versions)
- [Getting Started](#getting-started)
- [Usage](#usage)
  - [Displaying Scripture](#displaying-scripture)
  - [Bible Reader](#bible-reader)
  - [Displaying Verse of the Day](#displaying-verse-of-the-day)
  - [Authentication](#authentication)
  - [Highlights](#highlights)
  - [Search API](#search-api)
  - [Verse Images API](#verse-images-api)
  - [Videos API](#videos-api)
  - [Audio Bibles API](#audio-bibles-api)
  - [Notes API](#notes-api)
  - [Building SDK Models in Tests](#building-sdk-models-in-tests)
- [Sample App](#sample-app)
- [For Different Use Cases](#-for-different-use-cases)
- [Development Setup](#development-setup)
- [Contributing](#contributing-starting-early-2026)
- [Documentation](#documentation)
- [Support](#support)
- [License](#license)

    

## Features
- 📖 **Scripture Display** - Easy-to-use Jetpack Compose components for displaying Bible verses, chapters, and passages with `BibleText`
- 📕 **Bible Reader** - A complete Bible reading experience inside your app with `BibleReader`
- 🔍 **Search** - Built-in search in `BibleReader`, plus API access to verse, topic, image, and video search, unified search (verses, topics, images, and videos in one request), and suggested and trending queries
- 🖼️ **Verse Images** - API access to verse art, filtered by passage and language
- 🎬 **Videos** - API access to an organization's playlists and to video metadata, thumbnails, and playback streams
- 🎧 **Audio Bibles** - API access to the Audio Bible catalog, each recording's indexed books and chapters, and a chapter's playback sources and verse timings
- 📝 **Notes** - API access to list, create, update, and delete the signed-in user's notes, attached to verses
- 🖍️ **Highlights** - The signed-in user's YouVersion highlights are rendered in `BibleText` and can be created, recolored, and removed from the reader
- 🔐 **User Authentication** - Seamless "Sign In with YouVersion" integration using `SignInWithYouVersionButton`, with a top-level toggle to disable all sign-in UI
- 🌅 **Verse of the Day** - Built-in `VerseOfTheDay` component and API access to VOTD data
- 🚀 **Modern Kotlin** - Built with coroutines, Jetpack Compose, and Material Theming
- 💾 **Smart Caching** - Automatic local caching for improved performance

## Requirements

- Android 6.0+ (API 23)
- compileSdk 36+
- Android Studio Narwhal 3 Feature Drop (2025.1.3)+
- Android Gradle Plugin 8.13.2+
- Gradle 8.13+
- Kotlin 2.2.0+
- A YouVersion Platform API key ([Register here](https://platform.youversion.com/))

Kotlin, AGP, Gradle, compileSdk and minSdk are verified on every relevant PR by [`examples/consumer-baseline`](examples/consumer-baseline/gradle/libs.versions.toml).


## Installation

Be sure you have `mavenCentral()` in your `repositories` block.
```kotlin
// settings.gradle.kts
repositories {
    google()
    mavenCentral()
}
```

### Which Modules Do I Need?

The Platform SDK is broken into three main modules:
- `platform-core`: Provides the core functionality for accessing the YouVersion Platform API.
- `platform-ui`: Provides UI components for displaying Bible content.
- `platform-reader`: Provides a full Bible Reader experience.

---
**I want to only access the Bible API's and build my own integrations**

You will only need `platform-core`.

**I want to display Bible content or authenticate with YouVersion in my app but with my own styling**

You will need `platform-ui` and `platform-core`.

**I want a full, batteries included, drop-in Bible Reader experience**

You will need `platform-reader`, `platform-ui`, and `platform-core`.

---

Great! Now that you know which modules you need, you can proceed with installation.

The modules always ship together on the same version. Declare `platform-bom` with the version once and list the modules you need without one; the BOM keeps them aligned.

### With Version Catalog

```toml
# gradle/libs.versions.toml
[versions]
youVersionPlatform = "3.3.0"

[libraries]
youversion-platform-bom = { module = "com.youversion.platform:platform-bom", version.ref = "youVersionPlatform" }
youversion-platform-core = { module = "com.youversion.platform:platform-core" }
youversion-platform-ui = { module = "com.youversion.platform:platform-ui" }
youversion-platform-reader = { module = "com.youversion.platform:platform-reader" }
```

```kotlin
// app/build.gradle.kts
implementation(platform(libs.youversion.platform.bom))
implementation(libs.youversion.platform.core)
implementation(libs.youversion.platform.ui)
implementation(libs.youversion.platform.reader)
```

### Without Version Catalog

```kotlin
val youVersionPlatform = "3.3.0"
implementation(platform("com.youversion.platform:platform-bom:$youVersionPlatform"))
implementation("com.youversion.platform:platform-core")
implementation("com.youversion.platform:platform-ui")
implementation("com.youversion.platform:platform-reader")
```

### Mixed Versions

If your build asks for more than one version of the SDK modules — for example, another library brings in a newer `platform-core` — Gradle moves every module up to the newest version requested. Run `./gradlew :app:dependencies` to see where that happened; an upgraded module shows as `platform-ui:2.1.0 -> 2.6.0`.

## Getting Started

1. **Get Your API Key**: Register your app with [YouVersion Platform](https://platform.youversion.com/) to acquire an app key
2. **Configure the SDK**: Add the following to your app's initialization:

```kotlin
class MainApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        YouVersionPlatformConfiguration.configure(
            context = this,
            appKey = TODO("YOUR_APP_KEY_HERE"),
        )
    }
}
```

## Usage

### Displaying Scripture

Display a single verse:
```kotlin
@Composable
fun Demo() {
    BibleText(
        reference = BibleReference(versionId = 3034, bookUSFM = "JHN", chapter = 3, verse = 16)
    )
}
```

Display a verse range:
```kotlin
@Composable
fun Demo() {
    BibleText(
        reference = BibleReference(versionId = 3034, bookUSFM = "JHN", chapter = 3, verseStart = 16, verseEnd = 20)
    )
}
```

Or display a full chapter:
```kotlin
@Composable
fun Demo() {
    BibleText(
        reference = BibleReference(versionId = 3034, bookUSFM = "JHN", chapter = 3)
    )
}
```

> **Note**: For longer passages, wrap `BibleText` in a `verticalScroll`. The SDK automatically fetches Scripture from YouVersion servers and maintains a local cache for improved performance.

When the user is signed in and has granted the `highlights` permission, `BibleText` also renders their YouVersion highlights behind the verse text. See [Highlights](#highlights).

#### Marking Verse Numbers

To mark some verse numbers, for example the verses your app has saved something for, pass `verseIndicatorStyle`. It returns a style for a verse, or null to leave its number as it is. Pass `onVerseIndicatorTap` to make the marked numbers tappable:

```kotlin
BibleText(
    reference = BibleReference(versionId = 3034, bookUSFM = "JHN", chapter = 3),
    verseIndicatorStyle = { verse ->
        if (verse in savedVerses) BibleVerseIndicatorStyle(backgroundColor = Color(0xFFFFE08A)) else null
    },
    onVerseIndicatorTap = { verse -> openSavedItem(verse) },
)
```

A marked number gets a rounded fill drawn over any highlight. Its tap area is at least 48dp (`minimumTouchTargetSize`), wins over a tap on the verse text around it, and goes to the nearest number where two overlap. TalkBack reads the verse number unless you set `contentDescription`. The style is read on every recomposition, so Compose state it reads, such as `savedVerses` above, updates the marks.

#### Marking Verses with Notes

Pass `onNoteIndicatorTap` to `BibleText` to mark every verse the signed-in user has a note on, in the displayed Bible version: blue on a plain verse, translucent gray over a highlight. It receives the tapped verse and every note attached to it, newest first. The markers are verse indicators, so this can't be combined with `verseIndicatorStyle` or `onVerseIndicatorTap`:

```kotlin
BibleText(
    reference = BibleReference(versionId = 3034, bookUSFM = "JHN", chapter = 3),
    onNoteIndicatorTap = { verse, notes -> showNotes(verse, notes) },
)
```

Notes load only for a signed-in user who granted `YouVersionPermissions.READ_NOTES`. A note created, updated, or deleted through `YouVersionApi.notes` reloads the marks and the chapter's highlights. `BibleReader` shows these marks itself, and tapping one opens a list of that verse's saved notes, without the composer. To add a note, readers select verses and choose Save.

### Bible Reader

Displays a full Bible reading experience, very similar to the YouVersion Bible app, ready to be added as a tab in your app.

```kotlin
@Composable
fun ReaderTab() {
    BibleReader()
}
```

The sign-in prompt the reader presents to a signed-out user names your app and shows your own reason for asking. Both come from configuration:

```kotlin
YouVersionPlatformConfiguration.configure(
    context = this,
    appKey = "YOUR_APP_KEY_HERE",
    appName = "Your App Name",
    signInPromptMessage = "Sign in to see your **YouVersion** highlights and notes in **Your App Name**",
)
```

`signInPromptMessage` is optional and supports `**bold**` markdown. `appName` is optional too — leave it out and the prompt names your app by its launcher label — but set it when that label is not the name you want a reader to see before granting account access.

To open to a specific passage:

```kotlin
BibleReader(
    bibleReference = BibleReference(versionId = 3034, bookUSFM = "PSA", chapter = 23),
)
```

To offer your own fonts in the reader's font settings sheet, or to render a bottom bar beneath the reader, pass `fontDefinitionProvider` and `bottomBar`.

#### Verse Actions

Selecting verses opens an action sheet that offers Highlight, Save, Copy, and Share by default. Pass `verseActions` to reorder them, leave some out, or add your own:

```kotlin
BibleReader(
    verseActions =
        listOf(
            BibleReaderVerseAction(id = "bookmark", label = stringResource(R.string.bookmark), icon = Icons.Outlined.BookmarkBorder) { references ->
                saveBookmark(references)
            },
        ) + BibleReaderVerseAction.defaults,
)
```

A custom action's callback receives the selected verses, sorted and merged into ranges, once the sheet has closed and the selection has cleared. Labels come from your app and should already be localized. IDs must be unique, and a repeated ID throws `IllegalArgumentException`. An empty list shows no sheet. Highlight is left out for a signed-out reader when sign-in is disabled.

#### Saving Notes

The verse action sheet's Save action opens a notes composer for the selected verses, where the reader adds optional text, a color, and Private or Public visibility. A save with no text saves the passage alone. Saving needs `YouVersionPermissions.WRITE_NOTES`, so the reader's sign-in requests `READ_NOTES` and `WRITE_NOTES` along with its other permissions, and a reader who signed in before your app asked for notes is sent to sign in again. Leave `BibleReaderVerseAction.Save` out of `verseActions` to hide it.

#### Audio

When a chapter has an Audio Bible, the reader's toolbar shows a Play button. Pass `audioMode` to choose how the audio is presented:

```kotlin
BibleReader(
    audioMode = BibleReaderAudioMode.Drawer,
    audioBibleSelection = { _, audioBibles -> audioBibles.sortedBy { it.isDramatized } },
)
```

- `BibleReaderAudioMode.Lyrics`, the default when `audioMode` is omitted, opens a focused view of the narrated verse over the playback controls.
- `BibleReaderAudioMode.Drawer` keeps the full chapter in the reader and opens the playback controls in a drawer that collapses while the audio plays on. A bar in the text's margin marks the narrated verse, and the text scrolls to keep that verse in view until the user scrolls away from it.

`audioBibleSelection` is optional and works with both modes. It orders the narrators offered for a chapter, and leaves out any you do not return.

#### Search

`BibleReader` includes search with nothing to configure. The magnifying glass in the reader header opens a full-height search sheet:

- Before the user types, the sheet offers trending queries and their most recent searches. Recent searches are kept on the device.
- As the user types, it offers suggested queries.
- Submitting a query searches the version being read. Results load more pages as the user scrolls, and can be narrowed to the Old or New Testament.
- Tapping a result navigates to that verse and dims the rest of the chapter around it until the user scrolls or taps.

Trending and suggested queries are in the language of the version being read, when the version declares one. To build your own search UI instead, see the [Search API](#search-api).

#### Disabling Sign-In

By default, a signed-out user who taps a verse is prompted to sign in with YouVersion. To suppress all sign-in UI, including that prompt and the header menu's sign-in option, set `isSignInEnabled` to `false` during configuration:

```kotlin
YouVersionPlatformConfiguration.configure(
    context = this,
    appKey = "YOUR_APP_KEY_HERE",
    isSignInEnabled = false,
)
```

When sign-in is disabled, the reader hides the highlight colors from a signed-out user rather than offering a control that could never work. A user who is already signed in keeps their highlight colors, since they need nothing further.

#### Filtering Available Languages

By default, the version picker offers Bible versions in every available language. To restrict it to a specific set of languages, pass `permittedLanguageTags` during configuration. For example, to make only English versions available:

```kotlin
YouVersionPlatformConfiguration.configure(
    context = this,
    appKey = "YOUR_APP_KEY_HERE",
    permittedLanguageTags = setOf("en"),
)
```

Tags follow [BCP 47](https://www.rfc-editor.org/rfc/bcp/bcp47.txt) (e.g. `"en"` for English, `"es"` for Spanish). When the resulting list contains versions in only one language, the language button in the version picker is hidden automatically.

#### Filtering Available Versions

To restrict the version picker to a specific set of Bible versions, pass `permittedVersionIds` during configuration:

```kotlin
YouVersionPlatformConfiguration.configure(
    context = this,
    appKey = "YOUR_APP_KEY_HERE",
    permittedVersionIds = setOf(12, 111, 1588),
)
```

IDs are the YouVersion Bible version IDs (e.g. `111` for NIV, `1588` for AMP). Combines with `permittedLanguageTags` — a version must satisfy both filters to be shown.

#### Excluding Specific Versions

To withhold particular Bible versions while leaving everything else available, pass `excludedVersionIds` during configuration:

```kotlin
YouVersionPlatformConfiguration.configure(
    context = this,
    appKey = "YOUR_APP_KEY_HERE",
    excludedVersionIds = setOf(206),
)
```

Excluded versions are withheld from the version picker, other version listings, and automatic fallbacks. Exclusion takes precedence over `permittedVersionIds` — a version named by both is not shown.

### Displaying Verse of the Day

Use the built-in VOTD component:

```kotlin
@Composable
fun Demo() {
    CompactVerseOfTheDay()
    // Or
    VerseOfTheDay()
}
```

Or fetch VOTD data for custom UI:

```kotlin
suspend fun fetchVotd(): YouVersionVerseOfTheDay {
    val dayOfTheYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
    return YouVersionApi.votd.verseOfTheDay(dayOfTheYear)
}
```

To show verse art, pass `languageRanges` and fetch the image that day names:

```kotlin
val votd = YouVersionApi.votd.verseOfTheDay(dayOfTheYear, languageRanges = listOf("en"))
val image = votd.imageId?.let { YouVersionApi.verseImages.verseImage(imageId = it) }
```

`imageId` is `null` when no image is available for that day and language, so plan for a text-only fallback. `verseOfTheDays(languageRanges)` returns every day of the year, and each day carries its own `imageId`, which is `null` when that day has no image.

### Authentication

Integrating "Sign In with YouVersion" is straightforward. The SDK handles the entire authentication flow, including launching the sign-in screen, handling the redirect, and managing tokens.

#### 1. Configure the Manifest

To handle the redirect from the YouVersion authentication, you need to add an intent filter to your main activity in your `AndroidManifest.xml` file. The SDK will use this to receive the authentication result.

```xml
<!-- AndroidManifest.xml -->
<activity
    android:name=".MainActivity"
    android:exported="true">
    <!-- ... existing intent filters -->

    <!-- Handle OAuth callback -->
    <intent-filter>
        <action android:name="android.intent.action.VIEW" />
        <category android:name="android.intent.category.DEFAULT" />
        <category android:name="android.intent.category.BROWSABLE" />

        <data
            android:scheme="youversionauth"
            android:host="callback" />
    </intent-filter>
</activity>
```

#### 2. Update Your Main Activity

Your main activity must extend `SignInWithYouVersionActivity`. This allows the SDK to automatically handle the result from the sign-in process.

```kotlin
// MainActivity.kt
import com.youversion.platform.ui.signin.SignInWithYouVersionActivity

class MainActivity : SignInWithYouVersionActivity() {
    // ...
}
```

#### 3. Add the Sign-In Button to Your UI

Use the `SignInWithYouVersionButton` composable in your UI. You can use the `SignInViewModel` to check if the user is already signed in and conditionally display the button.

Permissions are raw string values, and `YouVersionPermissions` names the ones this SDK version knows. Sign-in sends `openid`, `profile`, `email`, `read_notes` and `write_notes` as OAuth scopes and any other value as an optional permission the user may decline, so a new optional permission can be passed as a string before the SDK names it, but a new OAuth scope needs an SDK update:

- `YouVersionPermissions.PROFILE`: To access the user's name and profile picture.
- `YouVersionPermissions.EMAIL`: To access the user's email address.
- `YouVersionPermissions.HIGHLIGHTS`: To read and write the user's Bible highlights. See [Highlights](#highlights).
- `YouVersionPermissions.READ_NOTES` and `WRITE_NOTES`: To read and to change the user's notes. See [Notes API](#notes-api).

The `SignInWithYouVersionPermission` enum is deprecated and no longer gains new values; use the string APIs instead.

```kotlin
// ProfileScreen.kt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.youversion.platform.core.users.model.YouVersionPermissions
import com.youversion.platform.ui.signin.SignInViewModel
import com.youversion.platform.ui.views.SignInWithYouVersionButton

@Composable
fun ProfileScreen() {
    val signInViewModel = viewModel<SignInViewModel>()
    val state by signInViewModel.state.collectAsStateWithLifecycle()

    if (state.isSignedIn) {
        Column {
            Text("Welcome, ${state.userName ?: "User"}!")
            Text("Your email is ${state.userEmail ?: "not available"}.")
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = { signInViewModel.onAction(SignInViewModel.Action.SignOut()) }) {
                Text("Sign Out")
            }
        }
    } else {
        SignInWithYouVersionButton(
            permissions = setOf(YouVersionPermissions.PROFILE, YouVersionPermissions.EMAIL),
        )
    }
}
```

The `SignInViewModel` automatically updates its state when authentication completes, and your UI will recompose to reflect the user's authentication status.

### Highlights

Highlights belong to the user's YouVersion account, so a highlight created in your app appears in the YouVersion Bible app and in any other app the user has granted access to.

`BibleReader` provides the full experience with no extra work: tapping a verse opens the verse action sheet with a color picker, choosing a color highlights the selected verses, and choosing the color a verse already has removes the highlight. On dark reader themes the colors are dimmed automatically so the verse text stays readable. `BibleText` renders the same highlights, so a custom reading UI built on `platform-ui` stays in sync with the reader.

#### Highlight Permissions

Reading and writing highlights requires the user to be signed in **and** to have granted `YouVersionPermissions.HIGHLIGHTS`. `BibleReader` asks for it at the moment it is needed, taking one of two routes:

- A **signed-out** user is offered sign-in, with the highlights permission included in the requested permissions. The grant rides along with the sign-in.
- A **signed-in** user who has not granted it yet is shown a confirmation dialog and then the YouVersion permission page. This is the data exchange flow, and it exists so the user does not have to sign in again just to grant one more permission.

Both routes return through the same `youversionauth://callback` deep link used by sign-in, so highlights only work end to end once your app has completed the [Authentication](#authentication) setup — the manifest intent filter *and* a main activity extending `SignInWithYouVersionActivity`. Without that setup the grant never reaches the SDK and highlights stay unavailable.

To check whether the permission has been granted:

```kotlin
val hasHighlightsPermission = YouVersionApi.hasPermission(YouVersionPermissions.HIGHLIGHTS)
```

#### Requesting the Permission Yourself

Apps that need to start the same permission flow themselves can do it from Compose with `rememberDataExchangeWithPermissionValues`:

```kotlin
import com.youversion.platform.core.users.model.YouVersionPermissions
import com.youversion.platform.ui.dataexchange.rememberDataExchangeWithPermissionValues

@Composable
fun AllowHighlightsButton() {
    val requestDataExchange = rememberDataExchangeWithPermissionValues()
    val coroutineScope = rememberCoroutineScope()

    Button(
        onClick = {
            coroutineScope.launch {
                val result = requestDataExchange(setOf(YouVersionPermissions.HIGHLIGHTS))
                if (result?.grants(YouVersionPermissions.HIGHLIGHTS) == true) {
                    // The grant is already persisted; highlights load on the next read.
                }
            }
        }
    ) {
        Text("Allow highlights")
    }
}
```

Outside Compose, use `DataExchangeHandler(activityResultRegistry).requestDataExchangeWithPermissionValues(...)` directly. Either way the granted permission is persisted for you before the call returns, so a later `YouVersionApi.hasPermission(...)` reflects it without any extra work.

> **Note**: Data exchange only works for a user who is **already signed in** — it mints its token from the existing access token. For a signed-out user nothing is presented at all (the result is `DataExchangeStatus.NotStarted`); request `YouVersionPermissions.HIGHLIGHTS` as part of sign-in instead. `rememberDataExchangeWithPermissionValues` and `DataExchangeHandler` live in `platform-ui`.

#### Highlights API

Apps using only `platform-core` can read and write highlights directly through `YouVersionApi.highlights`. All four calls are suspend functions and require the signed-in user to have granted the highlights permission.

```kotlin
// Read a chapter's highlights
val highlights = YouVersionApi.highlights.highlights(versionId = 111, passageId = "JHN.3")

// Create, recolor, and remove a highlight on a single verse
YouVersionApi.highlights.createHighlight(versionId = 111, passageId = "JHN.3.16", color = "ffec5b")
YouVersionApi.highlights.updateHighlight(versionId = 111, passageId = "JHN.3.16", color = "b4ffc1")
YouVersionApi.highlights.deleteHighlight(versionId = 111, passageId = "JHN.3.16")
```

Colors are hex strings without a leading `#`. The palette the reader offers is `ffec5b` (yellow), `b4ffc1` (green), `bbf4ff` (blue), `ffdca7` (orange), `ffcff8` (pink), and `dfdcff` (purple). The reader mixes whichever color it is given — palette or not — into the active theme background before drawing it, so highlights stay legible on the dark themes.

All four calls throw `YouVersionNetworkException` with reason `NOT_PERMITTED` when the user has not granted highlights access; that request will not succeed on retry. The read call also throws `MISSING_AUTHENTICATION` when the request was unauthenticated, which a sign-in or token refresh may resolve. The create, update, and delete calls report an unauthenticated request as a `false` return instead of throwing, so check their `Boolean` result too — `false` means the write did not happen.

### Search API

Apps building their own search UI can call the search endpoints directly through `YouVersionApi.search`, which is part of `platform-core`. All calls are suspend functions and need only a configured app key — the user does not have to be signed in.

Several calls take `languageRanges`: [BCP 47](https://www.rfc-editor.org/rfc/bcp/bcp47.txt) tags such as `"en"` or `"es"`, in order of preference. The platform answers in the first language it supports.

#### Suggested and Trending Queries

```kotlin
// Queries many readers are running right now, to offer before the user has typed anything
val trending = YouVersionApi.search.trendingQueries(languageRanges = listOf("en"))

// Queries matching what the user has typed so far
val suggested = YouVersionApi.search.suggestedQueries(query = "love one", languageRanges = listOf("en"))

suggested.forEach { println(it.text) }
```

Both return an empty list when the platform has nothing to offer.

#### Verses

```kotlin
val firstPage = YouVersionApi.search.verses(query = "love your neighbor", bibleId = 3034)
firstPage.references.forEach { reference ->
    // Each result is a single-verse BibleReference, ready to pass to BibleText
}

val secondPage =
    firstPage.nextPageToken?.let { token ->
        YouVersionApi.search.verses(query = "love your neighbor", bibleId = 3034, pageToken = token)
    }
```

`bibleId` is the same Bible version id the rest of the SDK calls `versionId`. Results come back in rank order, a page at a time: pass `pageSize` (1–99) to choose how many, and repeat the search with the previous page's `nextPageToken` to continue. `nextPageToken` is `null` on the last page.

Alongside the references, the results carry:

- `userIntent` — what the platform inferred the user is looking for, when it names one. See [User Intent](#user-intent).
- `didYouMean` — alternative spellings offered alongside results for the query as written.
- `searchInsteadFor` — present only when the platform corrected the query and searched for the correction. It holds the user's original wording, so you can offer to search for that instead.

#### Images

```kotlin
val firstPage = YouVersionApi.search.images(query = "peace", bibleId = 3034, pageSize = 20)
firstPage.images.forEach { result ->
    val image = YouVersionApi.verseImages.verseImage(imageId = result.id)
}

val secondPage =
    firstPage.nextPageToken?.let { token ->
        YouVersionApi.search.images(query = "peace", bibleId = 3034, pageSize = 20, pageToken = token)
    }
```

Each result is a `SearchImage`, the same type `unified` returns. Image results page like verse results, but a page token only works with the same `query`, `bibleId` and `pageSize` that produced it. Change any of them and the request fails, so start again without a token. `nextPageToken` is `null` on the last page, and a search with no matches returns an empty page.

#### Topics

```kotlin
val results = YouVersionApi.search.topics(query = "anxiety", languageRanges = listOf("en"))
results.topics.forEach { topic ->
    println("${topic.text}: ${topic.subtopics.joinToString()}")
}
```

Topic results do not page — there is no page token and no total count. They carry `didYouMean` and `searchInsteadFor` like verse results.

#### Videos

```kotlin
val firstPage =
    YouVersionApi.search.videos(
        query = "prodigal son",
        organizationIds = listOf("11111111-1111-1111-1111-111111111111"),
        languageRanges = listOf("es", "en"),
    )
firstPage.videos.forEach { video ->
    println("${video.title} (${video.runtimeSeconds}s)")
}

val secondPage =
    firstPage.nextPageToken?.let { token ->
        YouVersionApi.search.videos(
            query = "prodigal son",
            organizationIds = listOf("11111111-1111-1111-1111-111111111111"),
            languageRanges = listOf("es", "en"),
            pageToken = token,
        )
    }
```

Each result is a full `Video`, the same type `YouVersionApi.videos.video` returns (see [Videos API](#videos-api)). `organizationIds` are organization UUIDs; leave it empty to search every organization. `languageRanges` defaults to `"en"` and is sent as the `Accept-Language` header, with a descending quality value on every range after the first; only the first ten are sent, and a blank range throws `IllegalArgumentException`. A page token only works with the same `query`, `organizationIds`, and `languageRanges`, but `pageSize` may change between pages. A page with no videos can still carry a `nextPageToken`, so keep paging until it is `null`. Thumbnail URLs in search results carry no `size`, so the platform serves its default rendition.

#### Unified Search

`unified` returns verses, topics, images, and videos from a single request:

```kotlin
val results =
    YouVersionApi.search.unified(
        query = "peace",
        bibleId = 3034,
        languageRanges = listOf("en"),
        fields = listOf("verses", "topics", "images", "videos"),
    )
```

`fields` names the kinds of result to return — any of `"verses"`, `"topics"`, `"images"`, and `"videos"`; leave it empty for every kind. Ask only for the kinds you display. Unified results do not page.

Each `SearchImage` carries only an `id` and the `passageId` it illustrates — a single verse or a verse range such as `"1CO.13.4-7"`. Pass the `id` to `YouVersionApi.verseImages.verseImage` to get the image's URL, size and attribution (see [Fetching One Image](#fetching-one-image)). `images` is empty wherever the platform does not yet offer image results.

Each `SearchVideo` carries only an `id`. Pass it to `YouVersionApi.videos.video` for the title, thumbnail, and playback streams.

#### User Intent

`verses` and `unified` accept a `userIntent` to help rank results, and report the intent the platform inferred. `SearchUserIntent` names `reference`, `text`, `topical`, and `unknown`, but the set is open: the platform may return an intent this version of the SDK does not name, and it arrives intact in `rawValue` rather than failing the search. A `when` over it therefore needs an `else` branch:

```kotlin
val heading =
    when (results.userIntent) {
        SearchUserIntent.reference -> "Passages"
        SearchUserIntent.topical -> "Topics"
        else -> "Results"
    }
```

#### Search Error Handling

- Invalid arguments throw `IllegalArgumentException` before any request is made. A `query` must be 1–100 grapheme clusters (characters as the user sees them, so an emoji counts as one) for `verses`, `images`, `topics`, `videos`, and `unified`, and non-empty for `suggestedQueries`. `bibleId` must be greater than zero, each `organizationIds` entry a UUID, `pageSize` between 1 and 99, and each `languageRanges` entry a well-formed tag or `"*"` to request all languages, with at least one given.
- A request that fails throws `YouVersionNetworkException`: `NOT_PERMITTED` when the app key is invalid or lacks access, `RATE_LIMITED` (429) or `SERVER_ERROR` (5xx), which a later retry may resolve, `REQUEST_REJECTED` for any other 4xx, which a retry usually will not, `REQUEST_FAILED` for any other error response, and `INVALID_RESPONSE` when the response cannot be read.
- For an error response, the exception also carries `statusCode`, `serverMessage` when the server explains the failure, `retryAfter` when the server asks the app to wait before retrying, and `validationIssues` listing any request parameters the server found invalid.
- A response with no content (HTTP 204) reports no matches. `trendingQueries` and `suggestedQueries` return an empty list, and `verses`, `images`, `topics`, `videos`, and `unified` return empty results.

### Verse Images API

Verse art — images featuring the text of a verse or verse range — is available through `YouVersionApi.verseImages`, which is part of `platform-core`. Both calls are suspend functions and need only a configured app key — the user does not have to be signed in.

#### Listing Images

```kotlin
val firstPage =
    YouVersionApi.verseImages.verseImages(
        passageId = "JHN.3.16",
        languageRanges = listOf("en"),
    )
firstPage.data.forEach { image ->
    println("${image.imageUrl} (${image.attribution})")
}

val secondPage =
    firstPage.nextPageToken?.let { token ->
        YouVersionApi.verseImages.verseImages(passageId = "JHN.3.16", languageRanges = listOf("en"), pageToken = token)
    }
```

Every filter is optional:

- `passageId` — a single verse (`"JHN.3.16"`) or verse range (`"1CO.13.4-7"`). A whole chapter such as `"JHN.3"` is not accepted.
- `languageRanges` — [BCP 47](https://www.rfc-editor.org/rfc/bcp/bcp47.txt) ranges in order of preference; `"*"` matches every language. Leave it empty for no language filter.
- `pageSize` (1–99) and `pageToken` page through the results the same way as verse search. `totalSize` is reported only when `passageId` is given.

A filter that matches nothing returns an empty page rather than failing.

#### Fetching One Image

```kotlin
val image = YouVersionApi.verseImages.verseImage(imageId = searchImage.id)
```

Image ids come from search results and the verse of the day. Treat them as opaque, and fetch them fresh rather than storing them.

#### Displaying an Image

A `VerseImage` is metadata only; load the picture itself from `imageUrl` with your image loader of choice. Append `?size=thumb`, `?size=card`, or `?size=full` to `imageUrl` for a resized rendition. `width`, `height`, and `aspectRatio` describe the original, so you can reserve the right amount of space before it loads. Show `attribution` alongside the image.

#### Verse Images Error Handling

- Invalid arguments throw `IllegalArgumentException` before any request is made: `passageId`, `pageToken`, and `imageId` must not be blank, and `pageSize` must be between 1 and 99.
- A request that fails throws `YouVersionNetworkException`: `NOT_PERMITTED` when the app key is invalid or lacks access, `RATE_LIMITED` (429) or `SERVER_ERROR` (5xx), which a later retry may resolve, `REQUEST_REJECTED` for any other 4xx — including a chapter-level `passageId` — which a retry usually will not, `REQUEST_FAILED` for any other error response, and `INVALID_RESPONSE` when the response cannot be read.
- For an error response, the exception also carries `statusCode`, `serverMessage` when the server explains the failure, `retryAfter` when the server asks the app to wait before retrying, and `validationIssues` listing any request parameters the server found invalid.

### Videos API

An organization's playlists and videos are available through `YouVersionApi.videos`, which is part of `platform-core`. All calls are suspend functions and need only a configured app key — the user does not have to be signed in.

#### Playlists

```kotlin
val firstPage = YouVersionApi.videos.playlists(organizationId = organizationId, pageSize = 20)
firstPage.data.forEach { playlist ->
    println("${playlist.title}: ${playlist.total} videos")
}

val secondPage =
    firstPage.nextPageToken?.let { token ->
        YouVersionApi.videos.playlists(organizationId = organizationId, pageSize = 20, pageToken = token)
    }

val playlist = YouVersionApi.videos.playlist(organizationId = organizationId, id = 7)
```

- `fields` names the playlist fields to return — any of `"id"`, `"title"`, `"description"`, `"type"`, `"total"`, and `"videos"`. Fields left out are `null`. Naming one to three fields without a `pageSize` returns every remaining playlist in one page.
- `pageSize` (1–99) and `pageToken` page through the playlists. Keep the same `fields` and `pageSize` when continuing. An organization with no playlists returns an empty page.
- `languageRanges` chooses the language of titles and descriptions for `playlists` and `playlist`. It is sent as `Accept-Language`, with a descending quality value on every range after the first; only the first ten are sent, and blank ranges are dropped, so a list with no non-blank range leaves the header off. It defaults to the device's language, then that language without its region, then `"en"` (for example `es-MX, es, en`), because a request without the header can currently return an empty page even when playlists exist.
- `videoIds` lists the playlist's videos in order; pass each to `video`.

#### Listing Every Video

```kotlin
val page = YouVersionApi.videos.videos(pageSize = 20, languageRanges = listOf("es"))
page.data.forEach { video -> println(video.title) }
val next = page.nextPageToken?.let { YouVersionApi.videos.videos(pageSize = 20, pageToken = it, languageRanges = listOf("es")) }
```

`videos` lists every video the app can access, across all publishers. Only videos in `languageRanges` are returned, and `totalSize` counts them across all pages. Keep `languageRanges` the same when continuing; follow `nextPageToken` until it is `null`, even past an empty page.

#### Fetching One Video

```kotlin
val video = YouVersionApi.videos.video(id = videoId, thumbnailSize = VideoThumbnailSize.card, languageRanges = listOf("es"))
val stream = video.playbackSources.firstOrNull { it.format == "hls" }
```

A `Video` carries the `organizationId` that publishes it, its title, description, the `passageIds` it is about (USFM books, chapters, verses or ranges), `runtimeSeconds`, a `thumbnail`, the full-length `playbackSources`, the `playbackPreviewSources`, and a `shareUrl`. Video ids are opaque and are reissued with each response, so use the latest one rather than storing it.

`video` finds a video only when one of its `languageRanges` is the video's language, so pass the ranges you listed it with. They default to the device's language, then that language without its region, then `"en"`.

`thumbnailSize` picks the thumbnail rendition — `VideoThumbnailSize.thumb`, `card`, or `full` — by setting `size` on `thumbnail.url`. Leave it `null` to remove `size`, so the platform serves its default rendition. `thumbnail.width`, `height`, and `aspectRatio` describe the original image.

#### Videos Error Handling

- Invalid arguments throw `IllegalArgumentException` before any request is made: `organizationId` and `id` must not be empty, `fields` must not be empty or name an unknown field, and `pageSize` must be between 1 and 99.
- A request that fails throws `YouVersionNetworkException`: `NOT_PERMITTED` when the app key is invalid or lacks access, `RATE_LIMITED` (429) or `SERVER_ERROR` (5xx), which a later retry may resolve, `REQUEST_REJECTED` for any other 4xx, which a retry usually will not, `REQUEST_FAILED` for any other error response, and `INVALID_RESPONSE` when the response cannot be read. An unreadable thumbnail URL makes `video` throw `INVALID_RESPONSE`, while `videos` leaves that video out of the page.

### Audio Bibles API

Audio Bible recordings, their indexed text, and their playable chapters are available through `YouVersionApi.audioBibles`, which is part of `platform-core`. All calls are suspend functions and need only a configured app key. The user does not have to be signed in.

#### Listing Recordings

```kotlin
val languageRanges = listOf("es-MX", "en")
val firstPage = YouVersionApi.audioBibles.audioBibles(versionId = 111, languageRanges = languageRanges, pageSize = 20)
firstPage.data.forEach { recording -> println("${recording.title} (${recording.languageTag})") }

val secondPage =
    firstPage.nextPageToken?.let { token ->
        YouVersionApi.audioBibles.audioBibles(
            versionId = 111,
            languageRanges = languageRanges,
            pageSize = 20,
            pageToken = token,
        )
    }
```

- `versionId` returns only recordings of that Bible version. Leave it `null` to list recordings of every version.
- `languageRanges` are in preference order. The server returns recordings from the first range that matches any, and `*` matches every language. An empty list does not filter by language.
- `stableIds` filters to recordings matching any of up to 50 opaque `AudioBible.stableId` values, and can be combined with `versionId` and `languageRanges`. Each value is sent unchanged; the server answers `422` for a malformed value or for more than 50.
- `pageSize` (1 to 99) and `pageToken` page through the recordings. Send the same `stableIds`, the same `versionId`, and the same `languageRanges` in the same order with each `pageToken`. The server answers `400` when they differ. Follow `nextPageToken` until it is `null`. `totalSize` counts recordings across all pages when the server includes it.
- Each `AudioBible` carries `stableId`, `versionIds`, the Bible versions whose text it reads, plus `languageTag`, `isDramatized`, `hasTimings`, `copyright`, and `organizationId`.

Recording `id` values are opaque and can change between catalog responses. Save `stableId` (when non-null) to find or recognize a recording later, and use the current `id` from the response in hand for playback and other recording requests.

#### Reading a Recording's Books and Chapters

```kotlin
val recording = YouVersionApi.audioBibles.audioBible(audioBibleId = recordingId)
val index = YouVersionApi.audioBibles.index(audioBibleId = recordingId)
val books = YouVersionApi.audioBibles.books(audioBibleId = recordingId)
val john = YouVersionApi.audioBibles.book(audioBibleId = recordingId, bookId = "JHN")
val chapters = YouVersionApi.audioBibles.chapters(audioBibleId = recordingId, bookId = "JHN")
```

`index`, `books`, `book`, and `chapters` return the `BibleVersionIndex`, `BibleBook`, and `BibleChapter` types. A partly recorded book can list chapters that have no audio, so ask `chapter` whether a chapter plays.

#### Playing a Chapter

```kotlin
val chapter = YouVersionApi.audioBibles.chapter(audioBibleId = recordingId, bookId = "JHN", chapterId = "3")
val stream = chapter?.playbackSources?.firstOrNull { it.format == "hls" }
val firstSpanStart = chapter?.timings?.firstOrNull()?.startMilliseconds
```

`chapter` returns `null` when the server answers `404` because the recording or chapter is not available to the app. `playbackSources` holds the chapter's audio, one entry per format such as `hls` or `mp3`. Load each `url` exactly as given. Playback does not add an app key. `timings` holds the verse spans in playback order, in milliseconds, or is `null` when the recording has no timings for the chapter. A timing's `passageId` can combine verses, as in `JHN.3.16+JHN.3.18`, or name a range, as in `JHN.3.19-20`.

#### Audio Bibles Error Handling

- Invalid arguments throw `IllegalArgumentException` before any request is made: `versionId` must be positive, `languageRanges` must not contain a blank value, `pageSize` must be between 1 and 99, `pageToken` must not be blank, and each recording, book, and chapter id must not be blank, `.`, or `..`.
- A request that fails throws `YouVersionNetworkException`: `NOT_PERMITTED` when the app key is invalid or lacks access, `RATE_LIMITED` (429) or `SERVER_ERROR` (5xx), which a later retry may resolve, `REQUEST_REJECTED` for any other 4xx, including a `404` from any call except `chapter`, `REQUEST_FAILED` for any other error response, including a `204` from any call except `audioBibles`, and `INVALID_RESPONSE` when the response cannot be read.

### Notes API

The signed-in user's notes are available through `YouVersionApi.notes`, which is part of `platform-core`. All calls are suspend functions that need a configured app key and a signed-in user.

#### Notes Permissions

Reading notes needs `YouVersionPermissions.READ_NOTES`, and creating, updating, and deleting them need `WRITE_NOTES`. Both are OAuth scopes, so request them when the user signs in; existing sign-ins do not gain them, and the data exchange flow does not grant them.

```kotlin
SignInWithYouVersionButton(
    permissions =
        setOf(
            YouVersionPermissions.PROFILE,
            YouVersionPermissions.READ_NOTES,
            YouVersionPermissions.WRITE_NOTES,
        ),
)
```

Call `YouVersionApi.hasValidToken()` before a notes call to refresh an access token that is about to expire.

#### Listing Notes

```kotlin
val notes = mutableListOf<Note>()
var pageToken: String? = null
do {
    val page = YouVersionApi.notes.notes(versionId = 111, pageSize = 50, pageToken = pageToken)
    notes += page.data
    pageToken = page.nextPageToken
} while (pageToken != null)

val john3 = YouVersionApi.notes.notes(references = listOf(BibleReference(111, "JHN", 3, 16)))
```

- `versionId` returns only notes attached to that version; leave it `null` for every note, including notes with no attachment.
- `references` returns the notes attached to any of the given verses, ranges, or whole chapter, which must all be in one version, book, and chapter. Set `isAnyVersion = true` to match those verses in every version.
- Notes come newest first. `pageSize` (1–99) and `pageToken` page through them. Keep following `nextPageToken` until it is `null`, even past an empty page, and keep the same filters on every page.
- A `Note` carries its `content`, `title`, `color`, `tags`, `languageTag`, `status` (`NoteStatus.PRIVATE` or `PUBLIC`), timestamps, and the `references` it is attached to. Attached verses from one chapter keep their gaps, so verses 1–3 and 7 come back as two references. A note whose attachment cannot be read still loads, with `references` set to `null`.

#### Creating, Updating, and Deleting Notes

```kotlin
val request = NoteCreateRequest(
    content = "For God so loved the world",
    status = NoteStatus.PRIVATE,
    references = listOf(BibleReference(111, "JHN", 3, 16)),
)
val note = YouVersionApi.notes.createNote(request)

val updated = YouVersionApi.notes.updateNote(
    id = note.id,
    update = NoteUpdate(title = NoteUpdate.Field.Clear, tags = NoteUpdate.Field.Value(listOf("faith"))),
)

YouVersionApi.notes.deleteNote(note.id)
```

An empty `content` saves the attached passage without text.

- Retry a failed create with the same `NoteCreateRequest`: its `requestId` stays the same, so the server creates the note at most once.
- `NoteUpdate` changes only the fields it names. A `null` field is left unchanged, `Field.Clear` removes the value, and `Field.Value` replaces it. Use `Field.Clear`, not an empty list, to remove a note's attachment.

#### Notes Error Handling

- Invalid arguments throw `IllegalArgumentException` before any request is made: ids must not be empty, `pageSize` must be between 1 and 99, references must be nonempty and in one version, book, and chapter, an attachment cannot be a whole chapter, `content` must not be empty, and an update must change something.
- A request that fails throws `YouVersionNetworkException`: `MISSING_AUTHENTICATION` when no user is signed in or the server answers 401, which a sign-in or token refresh may resolve (an invalid app key also answers 401); `NOT_PERMITTED` when the server answers 403 because the user has not granted the notes permission the call needs; `RATE_LIMITED` (429) or `SERVER_ERROR` (5xx), which a later retry may resolve; `REQUEST_REJECTED` for any other 4xx, such as deleting a note that no longer exists (`statusCode` 404); and `INVALID_RESPONSE` when the response cannot be read.
- A request that never gets a response, such as when the device is offline, throws the HTTP client's own exception, such as an `IOException`, rather than `YouVersionNetworkException`.

### Building SDK Models in Tests

Models the SDK returns, such as `BibleVersion` and `SearchResults`, have no public constructor, so that adding a field to one in a later release does not break your code. If a test or a Compose preview needs one, opt in to `PlatformInternalApi` and call its constructor:

```kotlin
@OptIn(PlatformInternalApi::class)
val version = BibleVersion(id = 111, abbreviation = "NIV")
```

These constructors have no compatibility promise and can change in any release, so use them only in tests and previews, not production code.

## Sample App

Explore the [examples directory](./examples) for a complete sample app demonstrating:
- Scripture display with various reference types
- The full `BibleReader` experience, including highlights
- User authentication flows
- VOTD integration
- Best practices for token storage

To run the sample app:
1. Open the `platform-sdk-kotlin` directory in Android Studio
2. Wait for Gradle sync to complete (File → Sync Project with Gradle Files if needed)
3. Add your API key to `examples/sample-android/src/main/java/com/youversion/platform/MainApplication.kt`
4. Select `sample-android` from the run configuration dropdown
5. Create an emulator if needed (Tools → Device Manager → Create Device)
6. Click Run

## 🎯 For Different Use Cases

### 📱 Kotlin SDK

Building an Android application? This Kotlin SDK provides native Jetpack Compose components including `BibleText`, `BibleReader`, `VerseOfTheDay`, and `SignInWithYouVersionButton` using modern language features.

### 🔧 API Integration

Need direct access to YouVersion Platform APIs? See [our comprehensive API documentation](https://developers.youversion.com/overview) for advanced integration patterns and REST endpoints.

### 🤖 LLM Integration

Building AI applications with Bible content? Access YouVersion's LLM-optimized endpoints and structured data designed for language models. See [our LLM documentation](https://developers.youversion.com/for-llms) for details.

## Development Setup

After cloning the repo, install Node.js dependencies to enable git hooks (commit message linting):

```bash
npm install
```

This installs [husky](https://typicode.github.io/husky/) and [commitlint](https://commitlint.js.org/), which enforce [Conventional Commits](https://www.conventionalcommits.org/) on every commit. Without this step, commits with non-conforming messages will pass locally but fail in CI.

### Localization guardrails

User-facing strings in `platform-ui` and `platform-reader` must come from synced string resources (platform-localization), not hardcoded Kotlin literals.

```bash
# Fail on hardcoded UI strings in platform-ui and platform-reader
./gradlew verifyNoHardcodedUiStrings

# Root check also runs the guardrail task
./gradlew check
```

Greptile PR rules live in `.greptile/`. See [docs/localization-guardrails.md](./docs/localization-guardrails.md) for the full policy.

### Public API validation

`platform-core`, `platform-ui` and `platform-reader` ship to Maven Central, so a change to a signature an
already-released app links against breaks that app at runtime even though everything here still compiles and
passes. The recorded public API of each module lives in `<module>/api/<module>.api`, and CI fails a pull
request whose code no longer matches its dump.

```bash
# Fail if the public API has changed without the dump being updated
./gradlew apiCheck

# Re-record the dump after an intentional API change
./gradlew apiDump
```

When `apiCheck` fails, read the diff it prints before reaching for `apiDump`. An unexpected removal or
signature change there is a break for existing consumers; regenerating the dump only hides it. When the
change *is* intended, run `apiDump` and commit the updated `.api` files alongside the change, so the break
is visible in review.

The check compares compiled signatures only. It catches a removed constructor or a changed parameter type;
it cannot see a function that keeps its signature and starts behaving differently.

Two things are deliberately outside the protected surface. Declarations marked `@PlatformInternalApi` are
left out of the dump entirely — the annotation is an error-level opt-in, so consumers cannot link against
them and they stay free to change. Compose's generated `ComposableSingletons$...` lambda holders, by
contrast, *are* recorded, because the plugin matches exclusions by exact class name and any list of them
would go stale as soon as someone adds a file. Adding or removing a `@Composable` lambda — a `@Preview`
included — therefore shows up as a `getLambda$...` line in the dump. Those lines are compiler bookkeeping,
not API: regenerate with `apiDump` and move on.

## Contributing (Starting Early 2026)

See [CONTRIBUTING.md](./CONTRIBUTING.md) for details on how to get started.

## Documentation

- [API Documentation](https://developers.youversion.com/overview) - Complete API reference
- [LLM Integration Guide](https://developers.youversion.com/for-llms) - AI/ML integration docs
- [Release Process](./RELEASING.md) - Contribution and release guidelines
- [Release Runbook](./docs/RELEASE-RUNBOOK.md) - Recovery procedures when a release fails partway
- [Sample Code](./examples) - Working examples and best practices

## Support

- **Issues**: [GitHub Issues](https://github.com/youversion/platform-sdk-kotlin/issues)
- **Questions**: Open a [discussion](https://github.com/youversion/platform-sdk-kotlin/discussions)
- **Platform Support**: [YouVersion Platform](https://platform.youversion.com/)

## License

This SDK is licensed under the Apache License 2.0. See [LICENSE](./LICENSE) for details.

---

Made with ❤️ by [YouVersion](https://www.youversion.com)


