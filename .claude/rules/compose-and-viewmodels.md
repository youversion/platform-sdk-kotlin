---
paths:
  - 'platform-ui/**'
  - 'platform-reader/**'
---

# Compose and ViewModel rules

These rules follow Google's UI layer guide (https://developer.android.com/topic/architecture/ui-layer/stateholders). Each rule names the check that enforces it; the pre-pr-self-review skill checks the rules that name none.

## Composables render state

- Composables render state and send `Action`s; they hold no business logic. Business logic runs before UI logic, in the state holder. Business logic is anything computed from app data: loading, filtering, counting, matching notes or highlights to a selection, and session or account guards. A screen's ViewModel runs it and calls the API clients or repositories for the data; it reaches the UI as `State`, never computed in a composable and sent back through an `Action`.
- Composables keep only UI logic: layout and measurement, animation, focus, scroll and sheet state, and formatting that needs the composition's locale or resources. A `remember`, `derivedStateOf`, or `LaunchedEffect` holding anything else is business logic in the wrong place.
- A count like `state.selectedVerses.size` is a derived value. Add it to `State` as a computed property, such as `val selectedVerseCount: Int get() = selectedVerses.size`, and read that property in the composable. The same goes for `isEmpty()`, `contains`, `filter` and `map` on state. detekt's `ComposableDerivesState` reports these when they are called directly on a chain read from state, such as `state.notes.isEmpty()`; it misses them through a local `val` or lambda parameter that holds a value read from state, such as `val verses = state.selectedVerses` or the `it` in `state.notes.let { it.size }`, so check those yourself.
- Do not reuse a sign-in or permission check you find in a composable. Move it into the ViewModel as a `State` property and an `Action`, the way `BibleReaderViewModel.State.showsHighlightColors` and `showsSaveAction` replaced BibleScreen's checks, and have the ViewModel ignore actions the state does not allow.
- A screen's composables in platform-reader import no API client or repository. The Konsist test `readerComposablesImportNoApiClientsOrRepositories` checks this.
- A reusable component, such as `BibleText`, gets no ViewModel. It takes its data as parameters, or loads through a repository in `platform-core` collected by a small `remember…` function, so the screen's ViewModel can use the same repository.
- Existing composables that compute data are not a pattern to copy. Move what you touch into the ViewModel or a repository, and remove its entry from `detekt-baseline.xml`.
- Compose API shape, such as a `modifier` parameter on every component, no ViewModel passed to a child composable, and no side effects during composition, follows Google's Compose API guidelines (https://developer.android.com/develop/ui/compose/api-guidelines). detekt's `Compose` rules from compose-rules check it.

## ViewModels

- A ViewModel follows MVI as AGENTS.md describes. detekt's `MviViewModelSurface` checks its surface.
- A ViewModel holds no Android framework types: no `Context`, `Resources` or `android.util.Log` (https://developer.android.com/topic/libraries/architecture/viewmodel). Log with kermit's `Logger`. Put a string resource ID or the values a string needs on `State`, and resolve the string in the composable. The Konsist test `viewModelsImportNoAndroidFrameworkTypes` checks the imports.
- State survives process death. What the user entered or chose, such as a selection or a draft, is restored through `SavedStateHandle` in the ViewModel or `rememberSaveable` in the composable (https://developer.android.com/topic/libraries/architecture/saving-states). A value the app can load again does not need saving.
- `State` is immutable. Its properties are `val`s of read-only types, such as `List` and `Set`, never `MutableList`, `MutableState` or arrays, and a type passed to a composable is stable or marked `@Immutable` (https://developer.android.com/develop/ui/compose/performance/stability). compose-rules' `MutableParams` reports mutable collection parameters.
