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

    private fun lint(code: String): List<Finding> =
        KotlinAnalysisApiEngine().use {
            val file =
                it.compile(
                    code = imports + code,
                    dependencyCodes = stubs,
                    jvmClasspathRoots = environment.jvmClasspathRoots,
                    allowCompilationErrors = false,
                )
            rule.visitFile(file, LanguageVersionSettingsImpl.DEFAULT).onEach { finding ->
                val range = finding.entity.location.text
                assertEquals(finding.derivationText(), file.text.substring(range.start, range.end))
            }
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

        assertEquals(
            "`state.selectedVerses.size` computes a value from `state` in a composable. Add it to `State` as a " +
                "computed property, such as `val selectedVerseCount: Int get() = selectedVerses.size`, and read " +
                "that property here.",
            findings.single().message,
        )
    }

    @Test
    fun reportsEachListedCheckOnAChainFromTheStateOnceAtItsFirstListedLink() {
        val findings =
            lint(
                """
                open class ScreenModel : ViewModel()

                class Base : ScreenModel() {
                    open class State(val notes: List<Note> = emptyList())
                }

                class Special : Base.State()

                @Composable
                fun Screen(viewModel: ReaderViewModel, state: State, special: Special) {
                    audit(viewModel.state.value.notes.count())
                    Sheet(shows = state.notes.isEmpty())
                    Sheet(shows = !state.notes.isEmpty())
                    Sheet(shows = state.title.isNotBlank())
                    Sheet(shows = state.confirmation.isNullOrEmpty())
                    Sheet(shows = state.confirmation!!.isBlank())
                    audit((state.titles).indexOfFirst { it == "a" })
                    audit(state.notes[0].title.length)
                    audit(state.confirmation?.length ?: 0)
                    Sheet(shows = state.pairs.containsKey("a"))
                    Sheet(notes = state.notes.filter { it.isNew })
                    audit(state.notes.filterNot { it.isNew }.map { it.verse }.size)
                    Sheet(shows = state.lines.any { it.isVisible })
                    Sheet(shows = state.notes.isNotEmpty())
                    Sheet(shows = state.confirmation.isNullOrBlank())
                    Sheet(shows = state.titles.contains("a"))
                    audit(state.labels.indexOf(1))
                    Sheet(notes = state.notes.map { it })
                    Sheet(shows = state.lines.all { it.isVisible })
                    Sheet(shows = state.lines.none { it.isVisible })
                    when (1) {
                        in state.selected -> NoteRow(Note())
                        !in state.labels -> NoteRow(Note())
                        else -> NoteRow(Note())
                    }
                    Sheet(shows = 1 in state.selected)
                    Sheet(shows = 1 !in state.selectedVerses)
                    Sheet(shows = 1 in state.labels.filter { it > 0 })
                    audit(special.notes.size)
                    Text(stringResource(1, state.drafts.size))
                    Modifier.zIndex(state.labels.size.toFloat())
                    LaunchedEffect(state.titles.size) {}
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "viewModel.state.value.notes.count()",
                "state.notes.isEmpty()",
                "state.notes.isEmpty()",
                "state.title.isNotBlank()",
                "state.confirmation.isNullOrEmpty()",
                "state.confirmation!!.isBlank()",
                "(state.titles).indexOfFirst { it == \"a\" }",
                "state.notes[0].title.length",
                "state.confirmation?.length",
                "state.pairs.containsKey(\"a\")",
                "state.notes.filter { it.isNew }",
                "state.notes.filterNot { it.isNew }",
                "state.lines.any { it.isVisible }",
                "state.notes.isNotEmpty()",
                "state.confirmation.isNullOrBlank()",
                "state.titles.contains(\"a\")",
                "state.labels.indexOf(1)",
                "state.notes.map { it }",
                "state.lines.all { it.isVisible }",
                "state.lines.none { it.isVisible }",
                "in state.selected",
                "!in state.labels",
                "1 in state.selected",
                "1 !in state.selectedVerses",
                "state.labels.filter { it > 0 }",
                "special.notes.size",
                "state.drafts.size",
                "state.labels.size",
                "state.titles.size",
            ),
            findings.map { it.derivationText() },
        )
    }

    @Test
    fun doesNotReportReadsOnTheStateItselfUnlistedCallsOrOtherValues() {
        val findings =
            lint(
                """
                class Counted : ViewModel() {
                    class State(val notes: List<Note> = emptyList()) : List<Note> by notes {
                        val isReady: Boolean get() = notes.isNotEmpty()
                    }

                    class StateMachineState(val notes: List<Note> = emptyList())
                }

                @Composable
                fun Screen(state: State, counted: Counted.State, playback: Counted.StateMachineState, other: Other, plain: Plain.State) {
                    audit(counted.size)
                    Sheet(shows = counted.isEmpty())
                    Sheet(shows = Note() in counted)
                    Sheet(shows = counted.isReady)
                    audit(state.selectedVerseCount)
                    Text(state.titles.joinToString())
                    Text(state.date.format(Formatter()))
                    Text(state.notes.first().title)
                    state.notes.forEach { NoteRow(it) }
                    val verses = state.selectedVerses
                    audit(verses.size)
                    audit(other.notes.size)
                    audit(playback.notes.size)
                    audit(plain.notes.size)
                    val count by remember { derivedStateOf { 1 } }
                    audit(listOf(count).size)
                    Sheet(shows = 1 in listOf(state.selectedVerseCount))
                }

                fun summary(state: State): Int = state.notes.size
                """.trimIndent(),
            )

        assertEquals(emptyList(), findings.map { it.derivationText() })
    }

    @Test
    fun checksComposeComposablesWithTheirDefaultsAndANestedOneOnItsOwn() {
        val findings =
            lint(
                """
                annotation class Composable

                @Composable
                fun Summary(state: State) {
                    audit(state.labels.size)
                }

                @androidx.compose.runtime.Composable
                fun Screen(state: State, count: Int = state.notes.size) {
                    @androidx.compose.runtime.Composable
                    fun Inner() {
                        audit(state.drafts.size)
                    }
                    val showsTitle = { state.title.isEmpty() }
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf("state.drafts.size", "state.notes.size", "state.title.isEmpty()"),
            findings.map { it.derivationText() }.sorted(),
        )
    }

    private companion object {
        val imports =
            """
            import androidx.compose.runtime.*
            import androidx.compose.ui.Modifier
            import androidx.compose.ui.zIndex
            import androidx.lifecycle.*
            import androidx.compose.ui.res.stringResource
            import ReaderViewModel.State


            """.trimIndent()

        val runtimeStub =
            """
            package androidx.compose.runtime

            import kotlin.reflect.KProperty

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

            fun <T> derivedStateOf(calculation: () -> T): State<T> = stateOf(calculation())

            @Composable
            fun LaunchedEffect(key: Any?, block: suspend () -> Unit) {}
            """.trimIndent()

        val uiStub =
            """
            package androidx.compose.ui

            interface Modifier {
                companion object : Modifier
            }

            fun Modifier.zIndex(zIndex: Float): Modifier = this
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

            fun <T> StateFlow<T>.collectAsStateWithLifecycle(): State<T> = stateOf(value)
            """.trimIndent()

        val appStub =
            """
            import androidx.compose.runtime.Composable
            import androidx.lifecycle.StateFlow
            import androidx.lifecycle.ViewModel

            class Note(val title: String = "", val verse: Int = 0, val isNew: Boolean = false)

            class Line(val isVisible: Boolean = true)

            class Formatter

            class Date {
                fun format(formatter: Formatter): String = ""
            }

            class Other(val notes: List<Note> = emptyList())

            class Plain {
                class State(val notes: List<Note> = emptyList())
            }

            class ReaderViewModel : ViewModel() {
                val state: StateFlow<State> =
                    object : StateFlow<State> {
                        override val value: State = State()
                    }

                class State(
                    val notes: List<Note> = emptyList(),
                    val drafts: List<Note> = emptyList(),
                    val labels: List<Int> = emptyList(),
                    val titles: List<String> = emptyList(),
                    val lines: List<Line> = emptyList(),
                    val selected: Set<Int> = emptySet(),
                    val selectedVerses: List<Int> = emptyList(),
                    val pairs: Map<String, String> = emptyMap(),
                    val title: String = "",
                    val confirmation: String? = null,
                    val selectedVerseCount: Int = 0,
                    val date: Date = Date(),
                )
            }

            fun audit(value: Int) {}

            @Composable fun Text(text: String) {}

            @Composable fun NoteRow(note: Note) {}

            @Composable fun VerseActionSheet(selectedCount: Int) {}

            @Composable fun Sheet(shows: Boolean = false, notes: List<Note> = emptyList()) {}
            """.trimIndent()

        val resourcesStub =
            """
            package androidx.compose.ui.res

            import androidx.compose.runtime.Composable

            @Composable
            fun stringResource(id: Int, vararg formatArgs: Any): String = ""
            """.trimIndent()

        val stubs = listOf(runtimeStub, uiStub, lifecycleStub, resourcesStub, appStub)
    }
}
