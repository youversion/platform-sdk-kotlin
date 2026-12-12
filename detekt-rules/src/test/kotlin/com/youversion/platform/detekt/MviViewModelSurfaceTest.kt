package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lint
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.junit.Test
import kotlin.test.assertEquals

class MviViewModelSurfaceTest {
    private val rule = MviViewModelSurface(Config.empty)

    @Test
    fun reportsEveryCallerReachableMemberBesidesStateEventsAndOnAction() {
        val findings =
            rule.lint(
                """
                class ReaderViewModel(
                    val repository: Repository,
                    internal var draft: String,
                    private val store: Store,
                    count: Int,
                ) : ViewModel() {
                    val state: StateFlow<State> = TODO()
                    val events: Flow<Event> = TODO()
                    internal val selection: Int = 0
                    private val cache = mutableListOf<Int>()
                    protected val token = ""

                    fun onAction(action: Action) {}
                    fun switchToVersion(id: Int) {}
                    internal fun reset() {}
                    private fun load() {}
                    override fun onCleared() {}

                    data class State(val title: String)
                    sealed interface Action { fun describe(): String }
                    sealed interface Event
                    companion object {
                        fun factory(): Factory = TODO()
                    }
                }
                """.trimIndent(),
            )

        assertEquals(
            setOf("repository", "draft", "selection", "switchToVersion", "reset"),
            findings.names().toSet(),
        )
    }

    @Test
    fun recognizesAndroidViewModelAndGenericSupertypes() {
        val findings =
            rule.lint(
                """
                class SignInViewModel(application: Application) : AndroidViewModel(application) {
                    val state: StateFlow<State> = TODO()
                    fun signIn() {}
                }

                class ListViewModel : BaseViewModel<State>() {
                    val state: StateFlow<State> = TODO()
                    fun refresh() {}
                }
                """.trimIndent(),
            )

        assertEquals(listOf("signIn", "refresh"), findings.names())
        assertEquals(
            "`signIn` is part of SignInViewModel's surface. Make it private, then take its input as an `Action` " +
                "through `onAction`, or expose its value as a property on `State`.",
            findings.first().message,
        )
    }

    @Test
    fun secondaryConstructorsAreNotPartOfTheSurface() {
        val findings =
            rule.lint(
                """
                class SignInViewModel internal constructor(
                    application: Application,
                    private val hasUnsyncedHighlights: () -> Boolean,
                ) : AndroidViewModel(application) {
                    val state: StateFlow<State> = TODO()

                    constructor(application: Application) : this(application, { false })

                    fun signOut() {}
                }
                """.trimIndent(),
            )

        assertEquals(listOf("signOut"), findings.names())
    }

    @Test
    fun ignoresClassesThatAreNotViewModels() {
        val findings =
            rule.lint(
                """
                class ViewModelFactory : Factory {
                    fun create(): Any = TODO()
                }
                """.trimIndent(),
            )

        assertEquals(emptyList(), findings)
    }

    @Test
    fun suppressionWithTheRuleNameSilencesOneMember() {
        val findings =
            rule.lint(
                """
                class ReaderViewModel : ViewModel() {
                    val state: StateFlow<State> = TODO()
                    @Suppress("MviViewModelSurface")
                    fun openNote() {}
                    fun closeNote() {}
                }
                """.trimIndent(),
            )

        assertEquals(listOf("closeNote"), findings.names())
    }

    @Test
    fun stateIsAValDeclaredAsStateFlow() {
        assertMessages(listOf("ProbeViewModel has no `state`"), lintViewModel("val events: Flow<Event> = TODO()"))
        assertMessages(
            listOf("ProbeViewModel has no `state`"),
            lintViewModel("", constructor = "state: StateFlow<State>"),
        )
        assertMessages(
            listOf("ProbeViewModel has no `state`"),
            lintViewModel("private val state: StateFlow<State> = TODO()"),
        )
        assertMessages(
            listOf("ProbeViewModel has no `state`"),
            lintViewModel("protected val state: StateFlow<State> = TODO()"),
        )
        listOf(
            "val state = MutableStateFlow(State())",
            "var state: StateFlow<State> = TODO()",
            "val state: Flow<State> = TODO()",
            "val state: MutableStateFlow<State> = TODO()",
            "val state: StateFlow<State>? = null",
            "fun state(): StateFlow<State> = TODO()",
        ).forEach {
            assertMessages(
                listOf("Declare `state` as `val state: StateFlow<State>`, with its type written out."),
                lintViewModel(it),
                it,
            )
        }
        assertMessages(
            listOf("Declare `state` as `val state: StateFlow<State>`, with its type written out."),
            lintViewModel("", constructor = "var state: StateFlow<State>"),
        )
        listOf(
            "val state: StateFlow<State> = TODO()",
            "val state: kotlinx.coroutines.flow.StateFlow<State> = TODO()",
            "val state: StateFlow<SignInViewState> by lazy { TODO() }",
            "override val state: StateFlow<State> = TODO()",
            "internal val state: StateFlow<State> = TODO()",
        ).forEach { assertMessages(emptyList(), lintViewModel(it), it) }
        assertMessages(emptyList(), lintViewModel("", constructor = "val state: StateFlow<State>"))
    }

    @Test
    fun eventsWhenPresentIsAValDeclaredAsFlow() {
        listOf(
            "val events = channel.receiveAsFlow()",
            "var events: Flow<Event> = TODO()",
            "val events: StateFlow<Event> = TODO()",
            "val events: Channel<Event> = TODO()",
            "val events: Flow<Event>? = null",
            "fun events(): Flow<Event> = TODO()",
        ).forEach {
            assertMessages(
                listOf("Declare `events` as `val events: Flow<Event>`, with its type written out."),
                lintViewModel(state + it),
                it,
            )
        }
        listOf(
            "",
            "val events: Flow<Event> = TODO()",
            "val events: kotlinx.coroutines.flow.Flow<Event> = TODO()",
        ).forEach { assertMessages(emptyList(), lintViewModel(state + it), it) }
    }

    @Test
    fun onActionTakesOneActionAndTheViewModelNestsASealedAction() {
        val sealedAction = "\nsealed interface Action"
        listOf(
            "fun onAction() {}",
            "fun onAction(action: Action, source: String) {}",
            "fun onAction(query: String) {}",
            "fun onAction(action: Event) {}",
            "fun onAction(action: Action?) {}",
            "fun onAction(vararg actions: Action) {}",
            "fun onAction(action: OtherViewModel.Action) {}",
            "fun onAction(action: com.example.Action) {}",
            "val onAction: (Action) -> Unit = {}",
        ).forEach {
            assertMessages(
                listOf("Make `onAction` a function taking exactly one parameter, `action: Action`."),
                lintViewModel(state + it + sealedAction),
                it,
            )
        }
        listOf(
            "",
            "\ninterface Action",
            "\nclass Action",
            "\ndata class State(val title: String) { sealed interface Action }",
        ).forEach {
            assertMessages(
                listOf(
                    "Nest a `sealed interface Action` in ProbeViewModel, because `onAction` takes its own `Action`.",
                ),
                lintViewModel(state + "fun onAction(action: Action) {}" + it),
                it,
            )
        }
        listOf(
            "fun onAction(action: Action) {}\nsealed interface Action",
            "fun onAction(action: Action) {}\nsealed class Action",
            "fun onAction(action: ProbeViewModel.Action) {}\nsealed interface Action",
            "fun onAction(action: com.example.ProbeViewModel.Action) {}\nsealed interface Action",
            "",
        ).forEach { assertMessages(emptyList(), lintViewModel(state + it), it) }
    }

    @Test
    fun companionObjectHoldsOnlyFactories() {
        listOf(
            "fun factory() = InitializerViewModelFactoryBuilder().build()",
            "fun create(): ProbeViewModel = TODO()",
            "const val TAG = \"Probe\"",
            "private const val TAG = \"Probe\"",
            "private fun helper(): Int = 0",
            "val factory: ViewModelProvider.Factory = TODO()",
            "fun factory(): ViewModelProvider.Factory.Builder = TODO()",
        ).forEach {
            assertMessages(
                listOf("ProbeViewModel's companion object holds only factories"),
                lintViewModel(state + "companion object {\n$it\n}"),
                it,
            )
        }
        listOf(
            "fun factory(): ViewModelProvider.Factory = TODO()",
            "fun factory(id: Int): Factory = TODO()",
            "fun factory(): androidx.lifecycle.ViewModelProvider.Factory = TODO()",
        ).forEach { assertMessages(emptyList(), lintViewModel(state + "companion object {\n$it\n}"), it) }
    }

    private val state = "val state: StateFlow<State> = TODO()\n"

    private fun lintViewModel(
        body: String,
        constructor: String = "",
    ) = rule.lint("class ProbeViewModel($constructor) : ViewModel() {\n$body\n}")

    private fun assertMessages(
        expectedPrefixes: List<String>,
        findings: List<Finding>,
        case: String = "",
    ) = assertEquals(
        expectedPrefixes,
        findings.map { finding -> expectedPrefixes.firstOrNull { finding.message.startsWith(it) } ?: finding.message },
        case,
    )

    private fun List<Finding>.names() = map { (it.entity.ktElement as KtNamedDeclaration).name }
}
