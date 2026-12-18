package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.utils.KotlinAnalysisApiEngine
import dev.detekt.test.utils.createEnvironment
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.junit.Test
import kotlin.test.assertEquals

class ComposableDerivesStateTest {
    private val rule = ComposableDerivesState(Config.empty)
    private val environment = createEnvironment()

    private fun lint(
        code: String,
        allowsCompilationErrors: Boolean = false,
    ): List<Finding> =
        KotlinAnalysisApiEngine().use {
            val file =
                it.compile(
                    code = imports + code,
                    dependencyCodes = stubs,
                    jvmClasspathRoots = environment.jvmClasspathRoots,
                    allowCompilationErrors = allowsCompilationErrors,
                )
            rule.visitFile(file, LanguageVersionSettingsImpl.DEFAULT)
        }

    private fun Finding.derivationText() = message.removePrefix("`").substringBefore("` computes a value")

    @Test
    fun reportsACountOfCollectedStateComputedInAComposable() {
        val findings =
            lint(
                """
                @Composable
                fun BibleScreen(viewModel: ReaderViewModel) {
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val selectedCount = state.selectedVerses.size
                    VerseActionSheet(selectedCount = selectedCount)
                }
                """.trimIndent(),
            )

        assertEquals(listOf("state.selectedVerses.size"), findings.map { it.derivationText() })
        assertEquals(
            "`state.selectedVerses.size` computes a value from `state` in a composable. Add it to `State` as a " +
                "computed property, such as `val selectedVerseCount: Int get() = selectedVerses.size`, and read " +
                "that property here.",
            findings.single().message,
        )
    }

    @Test
    fun reportsMembershipChecksAndReadsThroughALocalAlias() {
        val findings =
            lint(
                """
                class Counted : ViewModel() {
                    class State(val notes: List<Note> = emptyList(), val matches: () -> Boolean = { true }) {
                        val size: Int get() = notes.size
                    }
                }

                class Ids : ViewModel() {
                    class State(val ids: Set<Int> = emptySet(), val pick: () -> Boolean = { true }) : Set<Int> by ids
                }

                @Composable
                fun Screen(
                    state: State,
                    counted: Counted.State,
                    compiled: com.youversion.platform.detekt.fixtures.CompiledSizeViewModel.State,
                    ids: Ids.State,
                ) {
                    Sheet(shows = 1 in state.selectedVerses)
                    Sheet(shows = 1 !in state.selected)
                    Sheet(shows = state.selectedVerseCount in state.labels.indices)
                    Sheet(shows = state.selectedVerseCount in listOf(1, 2))
                    val verses = state.selectedVerses
                    Sheet(count = verses.size)
                    Sheet(shows = 2 in verses)
                    val count = state.notes.size
                    Sheet(count = count)
                    var mutable = state.drafts
                    Sheet(count = mutable.size)
                    val delegated by lazy { state.items }
                    Sheet(count = delegated.size)
                    Sheet(count = counted.size)
                    Sheet(count = counted.notes.size)
                    val wrapped = (state.selectedVerses)
                    Sheet(count = wrapped.size)
                    val confirmation = state.confirmation!!
                    Sheet(count = confirmation.length)
                    val rendered = state.title.let { listOf(1, 2) }
                    Sheet(count = rendered.size)
                    val matches = counted.matches
                    Sheet(shows = matches())
                    when (state.selectedVerseCount) {
                        in state.selected -> Text("selected")
                        !in verses -> Text("other")
                        in listOf(1, 2) -> Text("listed")
                        else -> Text("none")
                    }
                    Sheet(count = compiled.size)
                    Sheet(shows = 2 in ids)
                    when (2) {
                        in ids -> Text("in")
                        else -> Text("out")
                    }
                    val format = ids.pick
                    Sheet(shows = format())
                    val key = state.selectedVerseCount
                    Sheet(shows = key in verses)
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "verses.size",
                "state.notes.size",
                "counted.notes.size",
                "wrapped.size",
                "confirmation.length",
                "in state.selected",
                "matches()",
                "format()",
                "1 in state.selectedVerses",
                "1 !in state.selected",
                "state.selectedVerseCount in state.labels.indices",
                "2 in verses",
                "2 in ids",
                "key in verses",
                "!in verses",
                "in ids",
            ),
            findings.map { it.derivationText() },
        )
        assertEquals(
            "`!in verses` computes a value from `verses`",
            findings.single { it.derivationText() == "!in verses" }.message.substringBefore(" in a composable"),
        )
        assertEquals(
            "`key in verses` computes a value from `verses`",
            findings.single { it.derivationText() == "key in verses" }.message.substringBefore(" in a composable"),
        )
    }

    @Test
    fun reportsMembershipChecksByWhatTheyReadInsideOtherCalls() {
        val findings =
            lint(
                """
                class Renderer : ViewModel() {
                    class State(val slot: @Composable (Boolean) -> Unit = {})
                }

                class Paired : ViewModel() {
                    class State(val items: List<Int> = emptyList()) {
                        operator fun Pair<Int, Int>.contains(value: Int): Boolean = value in items
                    }
                }

                class SetHolder : ViewModel() {
                    class State(val ids: Set<Int> = emptySet()) : Set<Int> by ids
                }

                class Slots

                @Composable
                operator fun Slots.get(index: Int) {}

                operator fun Unit.contains(value: Int): Boolean = true

                class Nested : ViewModel() {
                    class State(
                        val slots: Slots = Slots(),
                        val groups: List<List<Int>> = emptyList(),
                        val provider: () -> List<Int> = { emptyList() },
                        val child: State? = null,
                        val items: List<Int> = emptyList(),
                    )
                }

                @Composable
                fun State.Screen(
                    other: State,
                    renderer: Renderer.State,
                    paired: Paired.State,
                    nested: Nested.State,
                    sets: List<SetHolder.State>,
                ) {
                    when (1) {
                        in other.let { 0..2 } -> Row()
                        else -> Row()
                    }
                    Sheet(shows = 1 in other.let { 0..2 })
                    Sheet(shows = other.selectedVerseCount in selectedVerses)
                    val format = renderer.slot
                    format(1 in other.items)
                    when (2) {
                        in other.selectedVerseCount..10 -> Row()
                        else -> Row()
                    }
                    val key = other.selectedVerseCount
                    Sheet(shows = 1 in selectedVerses.drop(key))
                    when (2) {
                        in nested.groups[1] -> Row()
                        else -> Row()
                    }
                    val groups = nested.provider
                    Sheet(shows = 3 in groups())
                    Sheet(shows = 5 in nested.child!!.items)
                    Sheet(shows = 6 in nested.groups[0])
                    Sheet(shows = 8 in nested.slots[0])
                    Sheet(shows = 9 in sets[0])
                    LazyColumn { items(nested.items.filter { it > 3 }) { Row() } }
                    LazyColumn { items(items = nested.items) { Row() } }
                    when (7) {
                        in nested.items.filter { it > 2 }.let { it } -> Row()
                        else -> Row()
                    }
                    with(paired) {
                        Sheet(shows = 9 in (1 to 2))
                        when (10) {
                            in 1 to 2 -> Row()
                            else -> Row()
                        }
                    }
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "`nested.items.filter { it > 3 }` computes a value from `nested`",
                "`nested.items.filter { it > 2 }` computes a value from `nested`",
                "`other.selectedVerseCount in selectedVerses` computes a value from `this`",
                "`1 in other.items` computes a value from `other`",
                "`1 in selectedVerses.drop(key)` computes a value from `this`",
                "`3 in groups()` computes a value from `groups`",
                "`5 in nested.child!!.items` computes a value from `nested`",
                "`6 in nested.groups[0]` computes a value from `nested`",
                "`9 in sets[0]` computes a value from `sets[0]`",
                "`9 in (1 to 2)` computes a value from `this`",
                "`in 1 to 2` computes a value from `this`",
                "`in nested.groups[1]` computes a value from `nested`",
            ),
            findings.map { it.message.substringBefore(" in a composable") },
        )
    }

    @Test
    fun reportsCallsAndDerivedPropertiesOnEveryKindOfStateReference() {
        val findings =
            lint(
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
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun reportsAChainOnceEvenWhenItsLambdaReadsStateAgain() {
        val findings =
            lint(
                """
                @Composable
                fun Screen(state: State) {
                    Sheet(notes = state.notes.filter { state.selected.contains(it.verse) })
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf("state.notes.filter { state.selected.contains(it.verse) }"),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun reportsAnEffectBodyPassedAsATrailingOrNamedLambda() {
        val findings =
            lint(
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
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun reportsACallbackInsideAModifierChain() {
        val findings =
            lint(
                """
                @Composable
                fun Screen(state: State, onSelect: (List<Note>) -> Unit) {
                    Box(modifier = Modifier.height(state.notes.size.dp).clickable { onSelect(state.notes.filter { it.isNew }) })
                    LaunchedEffect(run { state.drafts.size }) {}
                    Box(modifier = (if (state.isReady) { audit(state.labels.size); Modifier } else Modifier).padding(state.items.size.dp))
                    Box(modifier = Modifier.then((if (state.isReady) { audit(state.titles.size); Modifier } else Modifier).padding(8.dp)))
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf("state.notes.filter { it.isNew }", "state.drafts.size", "state.labels.size", "state.titles.size"),
            findings.map { it.derivationText() },
        )
    }

    @Test(timeout = 15_000)
    fun resolvesALongRunOfModifierAliases() {
        val aliases =
            (1..2000).joinToString("\n") { index ->
                "    val alias$index = if (ready) alias${index - 1}.padding(1.dp) else alias${index - 1}"
            }
        val findings =
            lint(
                "@Composable\nfun Screen(state: State, ready: Boolean) {\n    val alias0 = Modifier\n$aliases\n" +
                    "    Box(modifier = alias2000.height(state.notes.size.dp))\n}",
            )

        assertEquals(emptyList(), findings.map { it.derivationText() })
    }

    @Test
    fun reportsAChainFromANameThatIsNotAModifier() {
        val findings =
            lint(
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
                    val mixedModifier = if (state.isReady) Modifier else "titles"
                    Text(mixedModifier.equals(state.items.size).toString())
                    val mixedWhen =
                        when (state.mode) {
                            Mode.Wide -> Modifier
                            else -> "titles"
                        }
                    Text(mixedWhen.equals(state.notes.lastIndex).toString())
                    val titlesOrExit = state.titles ?: return
                    Text(titlesOrExit.equals(state.drafts.lastIndex).toString())
                    val modifierPair = modifier to Modifier
                    Text(modifierPair.equals(state.labels.lastIndex).toString())
                    Text(modifier.toString().padStart(state.items.lastIndex))
                    val modifierHash = modifier.hashCode() ?: return
                    Text(modifierHash.coerceAtLeast(state.titles.size).toString())
                    Text(modifier.let { it.toString() }.padStart(state.drafts.indices.last))
                    Text(modifier.run { toString() }.padStart(state.labels.indices.last))
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "state.notes.size",
                "state.drafts.size",
                "modifier.take(state.labels.size)",
                "state.items.size",
                "state.notes.lastIndex",
                "state.drafts.lastIndex",
                "state.labels.lastIndex",
                "state.items.lastIndex",
                "state.titles.size",
                "state.drafts.indices",
                "state.labels.indices",
            ),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun decidesWhatIsAModifierFromItsType() {
        val findings =
            lint(
                """
                @Composable
                fun Screen(state: State, builder: Modifier.(Int) -> Modifier, modifier: Modifier = Modifier) {
                    val remembered = remember { Modifier.fillMaxWidth() }
                    Box(modifier = remembered.height(state.notes.size.dp))
                    Box(modifier = with(modifier) { padding(state.notes.size.dp) })
                    Box(modifier = modifier.run { let { it.padding(8.dp) } }.height(state.notes.size.dp))
                    val nullableModifier = if (state.isReady) modifier else null
                    Box(modifier = nullableModifier?.padding(state.notes.size.dp) ?: Modifier)
                    Box(modifier = modifier then paddingFor(state.notes.size))
                    Box(modifier = Modifier.then(paddingFor(state.notes.size)))
                    Text(modifier.run { total() }.coerceAtLeast(state.drafts.size).toString())
                    Text(modifier.let { return@let 1 }.coerceAtLeast(state.labels.size).toString())
                    Text(modifier.run { this@run.hashCode() }.coerceAtLeast(state.items.size).toString())
                    fun error(message: String) = message
                    val labelOrModifier = if (state.isReady) Modifier else error("missing layout")
                    Text(labelOrModifier.equals(state.titles.size).toString())
                    Text((total() then paddingFor(state.rows.size)).toString())
                    Text((modifier == paddingFor(state.drafts.lastIndex)).toString())
                    Text((modifier to paddingFor(state.labels.lastIndex)).toString())
                    Box(modifier = total() over state.items.lastIndex)
                    Box(modifier = Modifier.then((if (state.isReady) { audit(state.titles.lastIndex); Modifier } else Modifier) then Modifier))
                    Box(modifier = nullableModifier ?: paddingFor(state.rows.lastIndex))
                    Box(modifier = factory(state.items.indices.last)(0))
                    Text(modifier.equals(state.drafts.indices).toString())
                    Text(modifier.foldIn(state.labels.indices.first) { total, _ -> total }.toString())
                    Box(modifier = modifier.then(factory(state.notes.count())(0)))
                    Box(modifier = modifier.padding((paddingFor(state.drafts.count()) sum 0).dp))
                    Box(modifier = with(modifier) { clickable(fun() { audit(state.labels.count()) }) })
                    Box(modifier = modifier.lookup(state.items.count()) ?: Modifier)
                    Box(modifier = modifier.then(optionalPadding(state.notes.size) ?: Modifier))
                    Box(modifier = Modifier.then(holder(state.rows.count()).callable(0)))
                    Box(modifier = Modifier.then(builder(paddingFor(state.titles.count()), 0)))
                    Box(modifier = builder(modifier, state.notes.size))
                    Box(modifier = Modifier + state.notes.size)
                    Box(modifier = Modifier[state.notes.size])
                    Box(modifier = Modifier.then((if (state.notes.isEmpty()) Modifier else Modifier).decorated))
                    Box(modifier = builder.invoke(modifier, state.labels.size))
                    Box(modifier = Modifier.then(builder.invoke(paddingFor(state.labels.first()), 0)))
                    Box(modifier = Modifier.then(+paddingFor(state.items.first())))
                    Box(modifier = factory(1)(state.notes.size))
                    Box(modifier = Modifier.then(if (builder.equals(paddingFor(state.rows.size))) Modifier else modifier))
                    var assigned: Modifier = Modifier
                    assigned += state.notes.size
                    Box(modifier = Modifier.then(paddingFor(state.rows.first()).calculated(0)))
                    val slots = arrayOf<Modifier>(Modifier)
                    slots[state.selectedVerses.size] += state.notes.size
                    Box(modifier = Modifier.padding(when (1) { in paddingFor(state.selectedVerses.count()) -> 4.dp; else -> 8.dp }))
                    Box(modifier = Modifier.then((paddingFor(state.selectedVerses.lastIndex)::padding)(4.dp)))
                }

                class Scope : Modifier {
                    fun String.align(count: Int): String = this

                    @Composable
                    fun Content(state: State) {
                        Box(modifier = Modifier.padding(state.titles.first().align(0).length.dp))
                    }
                }

                class Sizes : ViewModel() {
                    class State(val size: Any)
                }

                @Composable
                fun Sized(state: Sizes.State) {
                    if (state.size is Modifier) Box(modifier = Modifier.then(state.size.then(Modifier)))
                }

                fun paddingFor(count: Int): Modifier = Modifier

                fun total(): Int = 0

                infix fun Int.then(other: Modifier): Int = this

                infix fun Int.over(other: Int): Modifier = Modifier

                class CallableModifier : Modifier {
                    operator fun invoke(value: Int): Modifier = this
                }

                fun factory(count: Int): CallableModifier = CallableModifier()

                infix fun Modifier.sum(count: Int): Int = count

                fun Modifier.lookup(count: Int): Modifier? = null

                fun optionalPadding(count: Int): Modifier? = null

                class Holder {
                    val callable = CallableModifier()
                }

                fun holder(count: Int): Holder = Holder()

                operator fun Modifier.plus(count: Int): Modifier = this

                operator fun Modifier.get(count: Int): Modifier = this

                operator fun Modifier.unaryPlus(): Modifier = this

                operator fun Modifier.contains(value: Int): Boolean = true

                val Modifier.decorated: Modifier get() = this

                val Modifier.calculated: (Int) -> Modifier get() = { this }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "state.drafts.size",
                "state.labels.size",
                "state.items.size",
                "state.titles.size",
                "state.rows.size",
                "state.drafts.lastIndex",
                "state.labels.lastIndex",
                "state.items.lastIndex",
                "state.titles.lastIndex",
                "state.rows.lastIndex",
                "state.items.indices",
                "state.drafts.indices",
                "state.labels.indices",
                "state.notes.count()",
                "state.drafts.count()",
                "state.labels.count()",
                "state.items.count()",
                "state.rows.count()",
                "state.titles.count()",
                "state.notes.isEmpty()",
                "state.labels.first()",
                "state.items.first()",
                "state.rows.first()",
                "state.selectedVerses.size",
                "state.selectedVerses.count()",
                "state.selectedVerses.lastIndex",
            ),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun checksReadsInCodeThatDoesNotCompile() {
        val findings =
            lint(
                """
                @Composable
                fun Screen(state: State, modifier: Modifier = Modifier) {
                    Box(modifier = modifier.padding(state.notes.size.dp, 0))
                    Text(unresolved.padding(state.notes.lastIndex.dp))
                    Box(modifier = Modifier.then(Modifier.padding(state.labels.size.dp, 0)))
                    Box(modifier = Modifier.then(paddingFor(state.rows.size).missing()))
                    Box(modifier = missing(Modifier.padding(state.drafts.size.dp)))
                    Text(stringResource(state.items.size, notAParameter = true))
                    Box(modifier = Modifier.then(paddingFor(state.titles.size) missingInfix Modifier))
                    Box(modifier = Modifier.padding(state.lines.size.dp).missing())
                    Box(modifier = Modifier.padding(state.selected.size.dp) missingInfix 4)
                    Box(modifier = Modifier.layout(state.notes.count(123)))
                    when (1) {
                        in Modifier.height(state.selectedVerses.size.dp) -> Unit
                        else -> Unit
                    }
                    state.labels.forEach(123)
                    Text(state.rows.noSuchMethod(stringResource(R.string.title)))
                    missing { Box(modifier = Modifier.padding(state.lines.lastIndex.dp)) }
                    Box(modifier = Modifier.delayed(state.rows.lastIndex))
                    Box(modifier = Modifier.legacy(state.drafts.lastIndex))
                    state OldRow 1
                    state.OldRow(2)
                }

                @Deprecated("Use Row", level = DeprecationLevel.ERROR)
                @Composable
                infix fun State.OldRow(index: Int) {}

                fun paddingFor(count: Int): Modifier = Modifier

                fun Modifier.layout(count: Int): Modifier = this

                suspend fun Modifier.delayed(count: Int): Modifier = this

                @Deprecated("Use padding", level = DeprecationLevel.ERROR)
                fun Modifier.legacy(count: Int): Modifier = this
                """.trimIndent(),
                allowsCompilationErrors = true,
            )

        assertEquals(
            listOf(
                "state.notes.size",
                "state.notes.lastIndex",
                "state.labels.size",
                "state.rows.size",
                "state.drafts.size",
                "state.items.size",
                "state.titles.size",
                "state.lines.size",
                "state.selected.size",
                "state.notes.count(123)",
                "state.selectedVerses.size",
                "state.labels.forEach(123)",
                "state.rows.noSuchMethod(stringResource(R.string.title))",
                "state.lines.lastIndex",
                "state.rows.lastIndex",
                "state.drafts.lastIndex",
                "state.OldRow(2)",
                "state OldRow 1",
            ),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun reportsImplicitStateReadsAndParameterDefaults() {
        val findings =
            lint(
                """
                class ListViewModel : ViewModel() {
                    class State(val notes: List<Note> = emptyList()) : List<Note> by notes {
                        val calculate: () -> Int = { notes.size }

                        fun snapshot(): State = this

                        fun String.isTagged(): Boolean = isNotEmpty()

                        infix fun hasNote(id: Int): Boolean = id < size
                    }
                }

                @Composable
                fun Screen(
                    state: ListViewModel.State,
                    other: ListViewModel.State,
                    compute: ListViewModel.State.() -> Int,
                    slot: @Composable ListViewModel.State.() -> Unit,
                    item: String,
                    count: Int = other.notes.lastIndex,
                ) {
                    listOf(1).forEach { length -> audit(length) }
                    with(listOf(1)) { audit(size) }
                    with(state) {
                        NoteRow(snapshot().notes.first())
                        audit(this.size)
                        audit(calculate())
                        audit(size)
                        Header()
                        audit((notes).size)
                        audit((snapshot()).size)
                        audit(if (item.isTagged()) 1 else 0)
                    }
                    state.Header()
                    audit(state.noteCount())
                    audit(compute.invoke(state))
                    state.slot()
                    state.renderIt { Unit }
                    audit(state.renderIt { 1 })
                    if (state.showOrNull() != null) Row()
                    audit(if (state hasNote 1) 1 else 0)
                    NoteRow(state[0])
                    NoteRow(state.notes[0])
                    audit(listOf(1)[0] shl 2)
                    audit(compute(state))

                    @Composable
                    fun Child(total: Int = state.notes.count()) {
                        audit(total)
                    }
                    Child()
                }

                @Composable
                fun ListViewModel.State.Header() {}

                @Composable
                fun ListViewModel.State.noteCount(): Int = notes.size

                @Composable
                fun <T> ListViewModel.State.renderIt(block: () -> T): T = block()

                @Composable
                fun ListViewModel.State.showOrNull(): Unit? = null

                object Fakes {
                    annotation class Composable
                }

                typealias Render = androidx.compose.runtime.Composable

                @Fakes.Composable
                fun Fake(state: ListViewModel.State) {
                    audit(state.notes.size)
                }

                @Render
                fun Aliased(state: ListViewModel.State) {
                    audit(state.notes.lastIndex)
                }

                @Composable
                fun ListViewModel.State.Summary() {
                    audit((this.notes).size)
                    val text = size::toString
                    Text(text())
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "state.notes.count()",
                "other.notes.lastIndex",
                "snapshot()",
                "this.size",
                "(notes).size",
                "snapshot()",
                "item.isTagged()",
                "state.noteCount()",
                "compute.invoke(state)",
                "state.renderIt { 1 }",
                "state.showOrNull()",
                "calculate()",
                "compute(state)",
                "size",
                "state hasNote 1",
                "state[0]",
                "state.notes[0]",
                "notes.size",
                "state.notes.lastIndex",
                "(this.notes).size",
                "size",
            ),
            findings.map { it.derivationText() },
        )
        assertEquals(
            "`compute(state)` computes a value from `state`",
            findings.single { it.derivationText() == "compute(state)" }.message.substringBefore(" in a composable"),
        )
        assertEquals(
            "`compute.invoke(state)` computes a value from `state`",
            findings.single { it.derivationText() == "compute.invoke(state)" }.message.substringBefore(
                " in a composable",
            ),
        )
    }

    @Test
    fun reportsThroughNotNullAssertionsAndEndsAtRenderingOperators() {
        val findings =
            lint(
                """
                @Composable
                fun Screen(state: State, count: Int) {
                    audit(state.confirmation!!.length)
                    audit(state.notes.let { listOf(42) }[0])
                    NoteRow(state.notes.filter { it.isNew }[0])
                    state Show 1
                    Text(mapOf(state.title to count).toString())
                    Text(mapOf(state.title.to(count)).toString())
                    audit(state.notes.let { 1 } shl 2)
                    state["show"]
                    audit(state[1])
                    audit(state.to())
                    if (state let 2) Row()
                }

                @Composable
                infix fun State.Show(value: Int) {}

                @Composable
                operator fun State.get(key: String) {}

                @Composable
                operator fun State.get(index: Int): Int = index

                fun State.to(): Int = notes.size

                infix fun State.let(count: Int): Boolean = notes.size >= count
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "state.confirmation!!.length",
                "state.to()",
                "state let 2",
                "state.notes.filter { it.isNew }[0]",
                "state[1]",
            ),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun followsResourceLabelsAndDestructuredStateThroughLocalValues() {
        val findings =
            lint(
                """
                class Paired : ViewModel() {
                    data class State(
                        val notes: List<Note> = emptyList(),
                        val titles: List<String> = emptyList(),
                        val data: Pair<List<Int>, Int> = emptyList<Int>() to 0,
                    )
                }

                @Composable
                fun Screen(state: State, paired: Paired.State) {
                    val introLabel = stringResource(R.string.intro_chapter_label)
                    Text(state.bookAndChapter(introLabel))
                    val countLabel = pluralStringResource(R.plurals.verses, 2)
                    Text(state.title(countLabel))
                    val titleLabel = stringResource(R.string.title)
                    Text(state.titles.contains(titleLabel).toString())
                    var mutableLabel = stringResource(R.string.title)
                    Text(state.bookAndChapter(mutableLabel))
                    val plainLabel = "intro"
                    Text(state.bookAndChapter(plainLabel))
                    Text(state.bookAndChapter((introLabel)))
                    val forwardedLabel = introLabel
                    Text(state.bookAndChapter(forwardedLabel))
                    Text(state.titles.lastIndexOf(titleLabel).toString())
                    Text(state.pairs.get(titleLabel).toString())
                    Text(state.pairs.getValue(titleLabel))
                    Text(state.titles.binarySearch(titleLabel).toString())
                    Text(state.pairs.`get`(titleLabel).toString())
                    Text(state.titles.`lastIndexOf`(titleLabel).toString())
                    val qualifiedLabel = androidx.compose.ui.res.stringResource(R.string.title)
                    Text(state.bookAndChapter(qualifiedLabel))
                    Text(state.pairs.getOrDefault(qualifiedLabel, "missing"))
                    Text(state.pairs.getOrElse(titleLabel) { "missing" })
                    val backtickedLabel = `stringResource`(R.string.title)
                    Text(state.bookAndChapter(backtickedLabel))
                    val memberLabel = Strings.stringResource(R.string.title)
                    Text(state.bookAndChapter(memberLabel))
                    val extensionLabel = R.string.title.stringResource()
                    Text(state.bookAndChapter(extensionLabel))
                    val (pieceLabel) = introLabel
                    Text(state.bookAndChapter(pieceLabel))
                    val (pairedNotes) = paired
                    audit(pairedNotes.size)
                    val (_, pairedTitles) = (paired)
                    audit(pairedTitles.count())
                    var (mutableNotes) = paired
                    audit(mutableNotes.size)
                    val (left) = Pair(listOf(1), 2)
                    audit(left.size)
                    val (rows) = paired.data
                    audit(rows.size)
                }

                object Strings {
                    fun stringResource(id: Int): String = ""
                }

                fun Int.stringResource(): String = ""

                operator fun String.component1(): String = this

                @Composable
                fun Injected(
                    state: State,
                    stringResource: (Int) -> String,
                    LaunchedEffect: (Int) -> Boolean,
                    animateValue: (Int) -> Boolean,
                ) {
                    val parameterLabel = stringResource(R.string.title)
                    Text(state.bookAndChapter(parameterLabel))
                    Text(stringResource(state.notes.size))
                    audit(if (LaunchedEffect(state.drafts.size)) 1 else 0)
                    audit(if (animateValue(state.rows.size)) 1 else 0)
                    Text(state.bookAndChapter(`stringResource`(R.string.title)))
                }

                @Composable
                fun Backticked(state: State) {
                    Text(`stringResource`(R.string.count, state.labels.size))
                    Text(androidx.compose.ui.res.stringResource(R.string.count, state.items.size))
                    `LaunchedEffect`(state.titles.size) { scroll() }
                    Text(Strings.stringResource(state.lines.size))
                    fun format(value: Int) = "%d".format(value)
                    Text(format(state.selectedVerses.size))
                    val animator =
                        object {
                            fun animateAlpha(value: Int) = value
                        }
                    audit(animator.animateAlpha(state.selected.size))
                    Text(state.lines.lastIndex.stringResource())
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "state.titles.contains(titleLabel)",
                "state.bookAndChapter(mutableLabel)",
                "state.bookAndChapter(plainLabel)",
                "state.titles.lastIndexOf(titleLabel)",
                "state.pairs.get(titleLabel)",
                "state.pairs.getValue(titleLabel)",
                "state.titles.binarySearch(titleLabel)",
                "state.pairs.`get`(titleLabel)",
                "state.titles.`lastIndexOf`(titleLabel)",
                "state.pairs.getOrDefault(qualifiedLabel, \"missing\")",
                "state.pairs.getOrElse(titleLabel) { \"missing\" }",
                "state.bookAndChapter(memberLabel)",
                "state.bookAndChapter(extensionLabel)",
                "state.bookAndChapter(pieceLabel)",
                "pairedNotes.size",
                "pairedTitles.count()",
                "rows.size",
                "state.bookAndChapter(parameterLabel)",
                "state.notes.size",
                "state.drafts.size",
                "state.rows.size",
                "state.bookAndChapter(`stringResource`(R.string.title))",
                "state.lines.size",
                "state.lines.lastIndex",
            ),
            findings.map { it.derivationText() },
        )
        assertEquals(
            "`pairedNotes.size` computes a value from `pairedNotes`",
            findings.single { it.derivationText() == "pairedNotes.size" }.message.substringBefore(" in a composable"),
        )
    }

    @Test
    fun matchesRenderingAndDecidingCallsByTheFunctionTheyResolveTo() {
        val findings =
            lint(
                """
                import kotlin.collections.forEach
                import kotlin.collections.forEach as forEachNote
                import kotlin.collections.joinToString as first
                import kotlin.text.contains
                import kotlin.text.contains as containsText

                class Lookup : ViewModel() {
                    class State(val titles: List<String> = emptyList()) {
                        val contains: (String) -> Boolean = titles::contains
                    }
                }

                @Composable
                fun Screen(state: State, lookup: Lookup.State) {
                    val label = stringResource(R.string.title)
                    Text(lookup.contains(label).toString())
                    state.notes.forEach { NoteRow(it) }
                    state.notes.forEachNote { NoteRow(it) }
                    Text(state.titles.first(label))
                    Text(state.title.contains(label).toString())
                    Text(state.title.containsText(label).toString())
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "lookup.contains(label)",
                "state.title.contains(label)",
                "state.title.containsText(label)",
            ),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun namesAnInvokedValueOrAConstructorAsWritten() {
        val findings =
            lint(
                """
                object TitleCheck : (State, String) -> Boolean {
                    override fun invoke(state: State, label: String) = label in state.titles
                }

                enum class TitleMatch : (State, String) -> Boolean {
                    EXACT;

                    override fun invoke(state: State, label: String) = label in state.titles
                }

                object contains

                class Lookup : ViewModel() {
                    data class State(val contains: (String) -> Boolean, val formatLabel: (String) -> String)
                }

                class Check : ViewModel() {
                    class State(val titles: List<String>) {
                        operator fun contains.invoke(label: String) = label in titles
                    }
                }

                class Formats : ViewModel() {
                    class State(val allowedFormats: Set<String>) {
                        operator fun String.invoke() = this in allowedFormats
                    }
                }

                class Counts : ViewModel() {
                    class State(val count: Int) {
                        operator fun String.invoke() = format(count)
                    }
                }

                class Titles : ViewModel() {
                    class State(val titles: List<String>) {
                        inner class contains(label: String) {
                            val matched = label in titles
                        }
                    }
                }

                fun hasTitle(state: State, label: String) = label in state.titles

                fun format(state: State): String = "%,d".format(state.selectedVerseCount)

                @Composable
                fun Check.State.Content() {
                    Sheet(shows = contains(stringResource(R.string.title)))
                }

                @Composable
                fun Formats.State.Content(format: String) {
                    val candidate = format
                    Sheet(shows = candidate())
                }

                @Composable
                fun Counts.State.Content(pattern: String) {
                    val format = pattern
                    Text(format())
                }

                @Composable
                fun Screen(state: State, lookup: Lookup.State, titles: Titles.State) {
                    val label = stringResource(R.string.title)
                    val format: State.() -> String = ::format
                    Text(state.format())
                    Sheet(shows = titles.contains(label).matched)
                    val predicate = lookup.contains
                    val contains = predicate
                    Sheet(shows = contains(label))
                    val formats = lookup.formatLabel
                    val renderFirst = formats
                    Text(renderFirst(label))
                    if (state.isReady) {
                        val (contains) = lookup
                        Sheet(shows = contains(label))
                    }
                    if (state.isReady) {
                        val contains: State.(String) -> Boolean = { hasTitle(this, it) }
                        Sheet(shows = state.contains(label))
                    }
                    if (state.isReady) {
                        val contains: State.(String) -> Boolean = TitleCheck
                        Sheet(shows = state.contains(label))
                    }
                    if (state.isReady) {
                        val contains: State.(String) -> Boolean = TitleMatch.EXACT
                        Sheet(shows = state.contains(label))
                    }
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "candidate()",
                "contains(label)",
                "contains(label)",
                "contains(stringResource(R.string.title))",
                "state.contains(label)",
                "state.contains(label)",
                "state.contains(label)",
                "titles.contains(label)",
            ),
            findings.map { it.derivationText() }.sorted(),
        )
    }

    @Test
    fun findsTheStateByItsType() {
        val findings =
            lint(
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
                    Text(state.pairs.containsKey(stringResource(R.string.title)).toString())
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
                    for ((_, state) in state.pairs) {
                        Text(state.length.toString())
                    }
                    state.pairs.forEach { (_, state) -> Text(state.length.toString()) }
                    if (state.isReady) {
                        val (_, state) = state.pairs.entries.single()
                        Text(state.length.toString())
                    }
                    val shared = java.util.concurrent.atomic.AtomicReference(state).get()
                    audit(shared.labels.size)
                    with(state) { audit(rows.size) }
                    with(state) { audit(countNotes()) }
                    with(state) { audit(toString().length) }
                }

                @Composable
                fun State.Content() {
                    audit(items.size)
                    audit(this.drafts.count())
                }

                class StatusViewModel : ViewModel() {
                    open class State(val notes: List<Note> = emptyList())

                    class Ready : State()
                }

                @Composable
                fun Status(state: StatusViewModel.State) {
                    if (state is StatusViewModel.Ready) audit(state.notes.count())
                }

                @Composable
                fun ReadyStatus(state: StatusViewModel.Ready) {
                    audit(state.notes.size)
                }

                interface Marker

                @Composable
                fun Marked(input: Any) {
                    if (input is StatusViewModel.State) {
                        if (input is Marker) audit(input.notes.lastIndex)
                    }
                }

                @Composable
                fun Outer() {
                    @Composable
                    fun Inner(state: State) {
                        audit(state.titles.count())
                    }
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "model.state.value.notes.size",
                "state.titles.contains(stringResource(R.string.title))",
                "state.pairs.containsKey(stringResource(R.string.title))",
                "state.notes.size",
                "state.drafts.size",
                "state.titles.first()",
                "state.pairs.entries.single()",
                "shared.labels.size",
                "rows.size",
                "countNotes()",
                "items.size",
                "this.drafts.count()",
                "state.notes.count()",
                "state.notes.size",
                "input.notes.lastIndex",
                "state.titles.count()",
            ),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun allowsReadsLayoutAnimationFormattingAndRendering() {
        val findings =
            lint(
                """
                @Composable
                fun Screen(
                    viewModel: ReaderViewModel,
                    state: ReaderViewModel.State,
                    modifier: Modifier = Modifier,
                    contentModifier: Modifier = Modifier,
                    optionalModifier: Modifier? = null,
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
                    val enabledModifier = if (state.isReady) Modifier.fillMaxWidth() else Modifier
                    Box(modifier = enabledModifier.height(state.notes.size.dp))
                    val modeModifier =
                        when (state.mode) {
                            Mode.Wide -> { rowModifier.fillMaxWidth() }
                            else -> (Modifier)
                        }
                    Box(modifier = modeModifier.height(state.notes.size.dp))
                    val fallbackModifier = optionalModifier ?: Modifier
                    Box(modifier = fallbackModifier.height(state.notes.size.dp))
                    val requiredModifier = optionalModifier ?: throw IllegalStateException()
                    Box(modifier = requiredModifier.height(state.notes.size.dp))
                    val readyModifier = if (state.isReady) Modifier.fillMaxWidth() else return
                    Box(modifier = readyModifier.height(state.notes.size.dp))
                    val wideModifier =
                        when (state.mode) {
                            Mode.Wide -> Modifier.fillMaxWidth()
                            else -> { return }
                        }
                    Box(modifier = wideModifier.height(state.notes.size.dp))
                    val safeModifier = optionalModifier?.padding(state.notes.size.dp) ?: Modifier
                    Box(modifier = safeModifier.height(state.notes.size.dp))
                    val checkedModifier = if (state.isReady) Modifier else (throw IllegalStateException())
                    Box(modifier = checkedModifier.height(state.notes.size.dp))
                    val nullableModifier = (if (state.isReady) Modifier else null) ?: Modifier
                    Box(modifier = nullableModifier.height(state.notes.size.dp))
                    for (line in state.lines) {
                        val visibleModifier = if (line.isVisible) Modifier else continue
                        Box(modifier = visibleModifier.height(state.notes.size.dp))
                        val shownModifier = if (line.isShown) Modifier else break
                        Box(modifier = shownModifier.height(state.notes.size.dp))
                    }
                    Box(modifier = modifier.let { if (state.isReady) it.fillMaxWidth() else it }.height(state.notes.size.dp))
                    Box(modifier = Modifier.let(block = { it }).height(state.notes.size.dp))
                    Box(modifier = modifier.let { base -> base.padding(8.dp) }.height(state.notes.size.dp))
                    Box(modifier = modifier.run { if (state.isReady) fillMaxWidth() else this }.height(state.notes.size.dp))
                    Box(modifier = (modifier then Modifier.fillMaxWidth()).height(state.notes.size.dp))
                    val errorModifier = if (state.isReady) Modifier else error("missing layout")
                    Box(modifier = errorModifier.height(state.notes.size.dp))
                    LaunchedEffect(state.notes.size) { scroll() }
                    LazyColumn { items(state.notes.size) { Row() } }
                    state.notes.forEach { NoteRow(it) }
                    state.notes.forEachIndexed { index, note -> NoteRow(note) }
                    state.confirmation?.let { Dialog(it) }
                    Text(state.title.toString())
                    Text(state.date.format(Formatter()))
                    Text(state.bookAndChapter(stringResource(R.string.intro_chapter_label)))
                    Text(state.title(pluralStringResource(R.plurals.verses, 2)))
                }

                fun notComposable(state: State) = state.notes.size

                @Composable
                fun Generic(
                    state: androidx.compose.runtime.State<List<Int>>,
                    other: Other,
                    plainState: Plain.State,
                    action: ReaderViewModel.Action,
                ) {
                    Text(state.value.size.toString())
                    Text(other.notes.size.toString())
                    Text(plainState.notes.size.toString())
                    Text(action.notes.size.toString())
                }

                @Composable
                fun FromOtherFlows(viewModel: ReaderViewModel) {
                    val events by viewModel.events.collectAsState()
                    Text(events.items.size.toString())
                }
                """.trimIndent(),
            )

        assertEquals(emptyList(), findings.map { it.derivationText() })
    }

    private companion object {
        val imports =
            """
            import androidx.compose.runtime.*
            import androidx.compose.ui.*
            import androidx.lifecycle.*
            import ReaderViewModel.State


            """.trimIndent()

        val uiStub =
            """
            package androidx.compose.ui

            interface Modifier {
                infix fun then(other: Modifier): Modifier = other

                fun <R> foldIn(initial: R, operation: (R, Modifier) -> R): R = initial

                companion object : Modifier
            }

            class Dp

            val Int.dp: Dp get() = Dp()

            fun Modifier.height(height: Dp): Modifier = this

            fun Modifier.padding(all: Dp): Modifier = this

            fun Modifier.fillMaxWidth(): Modifier = this

            fun Modifier.clickable(onClick: () -> Unit): Modifier = this
            """.trimIndent()

        val runtimeStub =
            """
            package androidx.compose.runtime

            import kotlin.reflect.KProperty

            @Target(AnnotationTarget.FUNCTION, AnnotationTarget.TYPE)
            annotation class Composable

            interface State<out T> {
                val value: T
            }

            operator fun <T> State<T>.getValue(thisRef: Any?, property: KProperty<*>): T = value

            fun <T> stateOf(initial: T): State<T> =
                object : State<T> {
                    override val value: T = initial
                }

            fun <T> remember(calculation: () -> T): T = calculation()

            fun <T> remember(key: Any?, calculation: () -> T): T = calculation()

            fun <T> derivedStateOf(calculation: () -> T): State<T> = stateOf(calculation())

            fun LaunchedEffect(key: Any?, block: suspend () -> Unit) {}
            """.trimIndent()

        val lifecycleStub =
            """
            package androidx.lifecycle

            import androidx.compose.runtime.State
            import androidx.compose.runtime.stateOf

            abstract class ViewModel

            interface StateFlow<out T> {
                val value: T
            }

            fun <T> StateFlow<T>.collectAsState(): State<T> = stateOf(value)

            fun <T> StateFlow<T>.collectAsStateWithLifecycle(): State<T> = stateOf(value)
            """.trimIndent()

        val appStub =
            """
            import androidx.compose.runtime.Composable
            import androidx.compose.ui.Modifier
            import androidx.lifecycle.StateFlow
            import androidx.lifecycle.ViewModel

            class Note(val title: String = "", val verse: Int = 0, val isNew: Boolean = false)

            class Line(val isVisible: Boolean = true, val isShown: Boolean = true)

            enum class Mode { Wide, Narrow }

            class Formatter

            class Date {
                fun format(formatter: Formatter): String = ""
            }

            class Events(val items: List<Int> = emptyList())

            class Other(val notes: List<Note> = emptyList())

            class Plain {
                class State(val notes: List<Note> = emptyList())
            }

            fun <T> flowOf(initial: T): StateFlow<T> =
                object : StateFlow<T> {
                    override val value: T = initial
                }

            class ReaderViewModel : ViewModel() {
                val state: StateFlow<State> = flowOf(State())
                val events: StateFlow<Events> = flowOf(Events())

                class Action(val notes: List<Note> = emptyList())

                class State(
                    val notes: List<Note> = emptyList(),
                    val drafts: List<Note> = emptyList(),
                    val labels: List<Int> = emptyList(),
                    val items: List<Int> = emptyList(),
                    val titles: List<String> = emptyList(),
                    val rows: List<Int> = emptyList(),
                    val lines: List<Line> = emptyList(),
                    val selected: Set<Int> = emptySet(),
                    val selectedVerses: List<Int> = emptyList(),
                    val pairs: Map<String, String> = emptyMap(),
                    val isReady: Boolean = false,
                    val isSignedIn: Boolean = false,
                    val isSignInEnabled: Boolean = false,
                    val mode: Mode = Mode.Wide,
                    val title: String = "",
                    val confirmation: String? = null,
                    val selectedVerseCount: Int = 0,
                    val date: Date = Date(),
                ) {
                    fun bookAndChapter(label: String): String = label

                    fun title(label: String): String = label

                    fun countNotes(): Int = notes.size
                }
            }

            object R {
                object string {
                    const val title = 1
                    const val count = 2
                    const val intro_chapter_label = 3
                }

                object plurals {
                    const val verses = 4
                }
            }

            fun stringResource(id: Int, vararg formatArgs: Any): String = ""

            fun pluralStringResource(id: Int, count: Int, vararg formatArgs: Any): String = ""

            fun save(notes: List<Note>) {}

            fun audit(value: Int) {}

            fun scroll() {}

            class LazyListScope {
                fun items(count: Int, itemContent: (Int) -> Unit) {}

                fun <T> items(items: List<T>, itemContent: (T) -> Unit) {}
            }

            @Composable fun LazyColumn(content: LazyListScope.() -> Unit) {}

            @Composable fun Text(text: String) {}

            @Composable fun Box(modifier: Modifier = Modifier) {}

            @Composable fun Row() {}

            @Composable fun NoteRow(note: Note) {}

            @Composable fun Dialog(message: String) {}

            @Composable fun VerseActionSheet(selectedCount: Int) {}

            @Composable fun animateFloatAsState(targetValue: Float): androidx.compose.runtime.State<Float> =
                androidx.compose.runtime.stateOf(targetValue)

            @Composable fun Sheet(
                count: Int = 0,
                shows: Boolean = false,
                notes: List<Note> = emptyList(),
                last: Int = 0,
                first: Any? = null,
                modifier: Modifier = Modifier,
            ) {}
            """.trimIndent()

        val resourcesStub =
            """
            package androidx.compose.ui.res

            fun stringResource(id: Int, vararg formatArgs: Any): String = ""
            """.trimIndent()

        val stubs = listOf(uiStub, runtimeStub, lifecycleStub, resourcesStub, appStub)
    }
}
