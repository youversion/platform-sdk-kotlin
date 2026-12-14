package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.test.lint
import org.junit.Test
import kotlin.test.assertEquals

class ComposableDerivesStateTest {
    private val rule = ComposableDerivesState(Config.empty)

    @Test
    fun reportsACountOfCollectedStateComputedInAComposable() {
        val findings =
            rule.lint(
                """
                @Composable
                fun BibleScreen(viewModel: BibleReaderViewModel) {
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val selectedCount = state.selectedVerses.size
                    VerseActionSheet(selectedCount = selectedCount)
                }
                """.trimIndent(),
            )

        assertEquals(listOf("state.selectedVerses.size"), findings.map { it.entity.ktElement.text })
        assertEquals(
            "`state.selectedVerses.size` computes a value from `state` in a composable. Add it to `State` as a " +
                "computed property, such as `val selectedVerseCount: Int get() = selectedVerses.size`, and read " +
                "that property here.",
            findings.single().message,
        )
    }

    @Test
    fun reportsCallsAndDerivedPropertiesOnEveryKindOfStateReference() {
        val findings =
            rule.lint(
                """
                @Composable
                fun Screen(viewModel: ReaderViewModel, sheetState: ReaderViewModel.State, plain: State) {
                    val lifecycleState by viewModel.state.collectAsStateWithLifecycle()
                    val collected by viewModel.state.collectAsState()
                    val holder = viewModel.state.collectAsState()
                    val hasSelection = remember(lifecycleState) { lifecycleState.selectedVerses.isNotEmpty() }
                    val titles by remember { derivedStateOf { collected.notes.map { it.title } } }
                    Sheet(count = holder.value.notes.count())
                    Sheet(count = viewModel.state.value.notes.size)
                    Sheet(last = sheetState.items.lastIndex)
                    Sheet(first = plain.items?.firstOrNull())
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "lifecycleState.selectedVerses.isNotEmpty()",
                "collected.notes.map { it.title }",
                "holder.value.notes.count()",
                "viewModel.state.value.notes.size",
                "sheetState.items.lastIndex",
                "plain.items?.firstOrNull()",
            ),
            findings.map { it.entity.ktElement.text },
        )
    }

    @Test
    fun reportsAChainOnceEvenWhenItsLambdaReadsStateAgain() {
        val findings =
            rule.lint(
                """
                @Composable
                fun Screen(state: State) {
                    Sheet(notes = state.notes.filter { state.selected.contains(it.verse) })
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf("state.notes.filter { state.selected.contains(it.verse) }"),
            findings.map { it.entity.ktElement.text },
        )
    }

    @Test
    fun reportsAnEffectBodyPassedAsATrailingOrNamedLambda() {
        val findings =
            rule.lint(
                """
                @Composable
                fun Screen(state: State) {
                    LaunchedEffect(Unit) { save(state.notes.filter { it.isNew }) }
                    LaunchedEffect(Unit, block = { save(state.drafts.filter { it.isNew }) })
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf("state.notes.filter { it.isNew }", "state.drafts.filter { it.isNew }"),
            findings.map { it.entity.ktElement.text },
        )
    }

    @Test
    fun reportsACallbackInsideAModifierChain() {
        val findings =
            rule.lint(
                """
                @Composable
                fun Screen(state: State, onSelect: (List<Note>) -> Unit) {
                    Box(modifier = Modifier.height(state.notes.size.dp).clickable { onSelect(state.notes.filter { it.isNew }) })
                    LaunchedEffect(run { state.drafts.size }) {}
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf("state.notes.filter { it.isNew }", "state.drafts.size"),
            findings.map { it.entity.ktElement.text },
        )
    }

    @Test
    fun reportsAChainFromANameThatIsNotAModifier() {
        val findings =
            rule.lint(
                """
                @Composable
                fun Screen(state: State, sizeModifier: Int, modifier: Modifier = Modifier) {
                    Text(sizeModifier.coerceAtLeast(state.notes.size).toString())
                    val labelModifier = "x"
                    Text(labelModifier.padStart(state.drafts.size))
                    if (state.isReady) {
                        val modifier = state.titles
                        Text(modifier.take(state.labels.size).toString())
                    }
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf("state.notes.size", "state.drafts.size", "state.labels.size"),
            findings.map { it.entity.ktElement.text },
        )
    }

    @Test
    fun matchesEachNameToItsNearestDeclaration() {
        val findings =
            rule.lint(
                """
                @Composable
                fun Screen(state: State, models: List<ReaderViewModel>) {
                    models.forEach { model -> Text(model.state.value.notes.size.toString()) }
                    state.titles.forEach { state -> Text(state.length.toString()) }
                    if (state.isReady) {
                        val state = "title"
                        Text(state.length.toString())
                    }
                    Text(state.titles.contains(stringResource(R.string.title)).toString())
                    Text(state.labels.containsKey(stringResource(R.string.title)).toString())
                    fun count() = state.notes.size
                    if (state.isReady) {
                        val state = state.drafts.size
                    }
                    for (state in state.titles) {
                        Text(state.length.toString())
                    }
                    when (val state = state.titles.first()) {
                        else -> Text(state.length.toString())
                    }
                    for ((_, state) in state.labels) {
                        Text(state.length.toString())
                    }
                    state.labels.forEach { (_, state) -> Text(state.length.toString()) }
                    if (state.isReady) {
                        val (_, state) = state.labels.entries.single()
                        Text(state.length.toString())
                    }
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "model.state.value.notes.size",
                "state.titles.contains(stringResource(R.string.title))",
                "state.labels.containsKey(stringResource(R.string.title))",
                "state.notes.size",
                "state.drafts.size",
                "state.titles.first()",
                "state.labels.entries.single()",
            ),
            findings.map { it.entity.ktElement.text },
        )
    }

    @Test
    fun allowsReadsLayoutAnimationFormattingAndRendering() {
        val findings =
            rule.lint(
                """
                @Composable
                fun Screen(
                    viewModel: ReaderViewModel,
                    state: ReaderViewModel.State,
                    modifier: Modifier = Modifier,
                    contentModifier: Modifier = Modifier,
                ) {
                    val collected by viewModel.state.collectAsStateWithLifecycle()
                    val holder = viewModel.state.collectAsState()
                    Sheet(count = collected.selectedVerseCount, shows = collected.isSignedIn || state.isSignInEnabled)
                    Sheet(notes = holder.value.notes)
                    Text(pluralStringResource(R.plurals.verses, collected.selectedVerses.size, collected.title))
                    Text(stringResource(R.string.count, state.notes.size))
                    Text(String.format("%d", state.notes.size))
                    val alpha by animateFloatAsState(if (state.notes.isEmpty()) 0f else 1f)
                    Box(modifier = Modifier.height(state.notes.size.dp))
                    Box(modifier = modifier.padding(state.notes.size.dp))
                    Box(modifier = contentModifier.height(state.notes.size.dp))
                    val rowModifier = Modifier.fillMaxWidth()
                    val paddedModifier = rowModifier.padding(8.dp)
                    Box(modifier = paddedModifier.height(state.notes.size.dp))
                    LaunchedEffect(state.notes.size) { scroll() }
                    LazyColumn { items(state.notes.size) { Row() } }
                    state.notes.forEach { Note(it) }
                    state.notes.forEachIndexed { index, note -> Note(note) }
                    state.confirmation?.let { Dialog(it) }
                    Text(state.title.toString())
                    Text(state.date.format(formatter))
                    Text(state.bookAndChapter(stringResource(R.string.intro_chapter_label)))
                    Text(state.title(pluralStringResource(R.plurals.verses, 2)))
                }

                fun notComposable(state: State) = state.notes.size

                @Composable
                fun Generic(state: State<List<Int>>, other: Other) {
                    Text(state.value.size.toString())
                    Text(other.notes.size.toString())
                }

                @Composable
                fun FromOtherFlows(viewModel: ReaderViewModel) {
                    val events by viewModel.events.collectAsState()
                    Text(events.items.size.toString())
                }
                """.trimIndent(),
            )

        assertEquals(emptyList(), findings.map { it.entity.ktElement.text })
    }
}
