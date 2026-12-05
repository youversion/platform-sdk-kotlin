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
                    fun signIn() {}
                }

                class ListViewModel : BaseViewModel<State>() {
                    fun refresh() {}
                }
                """.trimIndent(),
            )

        assertEquals(listOf("signIn", "refresh"), findings.names())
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
                    @Suppress("MviViewModelSurface")
                    fun openNote() {}
                    fun closeNote() {}
                }
                """.trimIndent(),
            )

        assertEquals(listOf("closeNote"), findings.names())
    }

    private fun List<Finding>.names() = map { (it.entity.ktElement as KtNamedDeclaration).name }
}
