package com.youversion.platform.detekt

import dev.detekt.api.Issue
import dev.detekt.tooling.api.DetektProvider
import dev.detekt.tooling.api.spec.ProcessingSpec
import dev.detekt.tooling.api.spec.RulesSpec
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.io.path.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Runs the repository's `config/detekt/detekt.yml` on files laid out like the repository's modules. */
class DetektConfigTest {
    @get:Rule
    val projectDir = TemporaryFolder()

    @Test
    fun mviViewModelSurface_checksPlatformUiAndPlatformReaderOnly() {
        writeInEachModule(
            "ProbeViewModel.kt",
            """
            package probe

            internal class ProbeViewModel : ViewModel() {
                fun exposed() {}
            }

            """.trimIndent(),
        )

        assertEquals(setOf("platform-ui", "platform-reader"), modulesReporting("MviViewModelSurface"))
    }

    @Test
    fun composableDerivesState_checksPlatformUiAndPlatformReaderOnly() {
        writeInEachModule(
            "ProbeScreen.kt",
            """
            package probe

            @Composable
            internal fun ProbeScreen(state: ProbeViewModel.State, modifier: Modifier = Modifier) {
                Sheet(count = state.selectedVerses.size, modifier = modifier)
            }

            """.trimIndent(),
        )

        assertEquals(setOf("platform-ui", "platform-reader"), modulesReporting("ComposableDerivesState"))
    }

    @Test
    fun composeRulesAndGlobalCoroutineUsage_checkEveryModule() {
        writeInEachModule(
            "Probe.kt",
            """
            package probe

            import androidx.compose.runtime.Composable
            import kotlinx.coroutines.GlobalScope
            import kotlinx.coroutines.launch

            @Composable
            fun Probe() {
                Text("probe")
            }

            fun start() {
                GlobalScope.launch {}
            }

            """.trimIndent(),
        )

        val everyModule = setOf("platform-ui", "platform-reader", "platform-core", "examples")
        assertEquals(everyModule, modulesReporting("ModifierMissing"))
        assertEquals(everyModule, modulesReporting("GlobalCoroutineUsage"))
    }

    private fun writeInEachModule(
        fileName: String,
        source: String,
    ) {
        moduleDirectories.forEach { directory ->
            File(projectDir.root, "$directory/$fileName").apply {
                parentFile.mkdirs()
                writeText(source)
            }
        }
    }

    private fun modulesReporting(ruleId: String): Set<String> =
        issues()
            .filter { it.ruleInstance.id == ruleId }
            .map {
                it.location.path
                    .toString()
                    .removePrefix("${projectDir.root}/")
                    .substringBefore("/")
            }.toSet()

    private fun issues(): List<Issue> {
        val result =
            DetektProvider
                .load()
                .get(
                    ProcessingSpec {
                        project {
                            basePath = projectDir.root.toPath()
                            inputPaths = listOf(projectDir.root.toPath())
                        }
                        config {
                            configPaths = listOf(Path(System.getProperty("detektConfig")))
                            shouldValidateBeforeAnalysis = true
                        }
                        rules { failurePolicy = RulesSpec.FailurePolicy.NeverFail }
                    },
                ).run()
        assertNull(result.error)
        return result.container!!.issues
    }

    private companion object {
        val moduleDirectories =
            listOf(
                "platform-ui/src/main/java/com/youversion/platform/ui/views/deep",
                "platform-reader/src/main/java/com/youversion/platform/reader",
                "platform-core/src/main/java/com/youversion/platform/core",
                "examples/sample-android/src/main/java/com/youversion/platform/ui/content",
            )
    }
}
