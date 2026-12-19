package com.youversion.platform.detekt

import dev.detekt.api.Issue
import dev.detekt.test.utils.createEnvironment
import dev.detekt.tooling.api.AnalysisMode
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
            import androidx.compose.runtime.Composable
            import androidx.lifecycle.ViewModel

            internal class ProbeViewModel : ViewModel() {
                class State(val selectedVerses: List<Int>)
            }

            @Composable
            internal fun ProbeScreen(state: ProbeViewModel.State) {
                println(state.selectedVerses.size)
            }

            """.trimIndent(),
        )

        File(projectDir.root, "stubs/ViewModel.kt").apply {
            parentFile.mkdirs()
            writeText("package androidx.lifecycle\n\nabstract class ViewModel\n")
        }
        File(projectDir.root, "stubs/Composable.kt").writeText(
            "package androidx.compose.runtime\n\nannotation class Composable\n",
        )

        assertEquals(setOf("platform-ui", "platform-reader"), modulesReporting("ComposableDerivesState"))
    }

    @Test
    fun composeAndCoroutineRules_checkEveryModule() {
        writeInEachModule(
            "Probe.kt",
            """
            import androidx.compose.runtime.Composable
            import kotlinx.coroutines.Dispatchers
            import kotlinx.coroutines.GlobalScope
            import kotlinx.coroutines.launch

            @Composable
            fun Probe() {
                Text("probe")
            }

            fun start() {
                GlobalScope.launch {}
            }

            val dispatcher = Dispatchers.IO

            """.trimIndent(),
        )
        File(projectDir.root, "stubs/Dispatchers.kt").apply {
            parentFile.mkdirs()
            writeText(
                "package kotlinx.coroutines\n\nabstract class CoroutineDispatcher\n\n" +
                    "object Dispatchers {\n    val IO: CoroutineDispatcher = TODO()\n}\n",
            )
        }

        val everyModule = setOf("platform-ui", "platform-reader", "platform-core", "examples")
        assertEquals(everyModule, modulesReporting("ModifierMissing"))
        assertEquals(everyModule, modulesReporting("GlobalCoroutineUsage"))
        assertEquals(everyModule, modulesReporting("InjectDispatcher"))
    }

    private fun writeInEachModule(
        fileName: String,
        source: String,
    ) {
        moduleDirectories.forEachIndexed { index, directory ->
            File(projectDir.root, "$directory/$fileName").apply {
                parentFile.mkdirs()
                writeText("package probe$index\n\n$source")
            }
        }
    }

    private fun modulesReporting(ruleId: String): Set<String> =
        issues()
            .filter { it.ruleInstance.id == ruleId }
            .map {
                it.location.path
                    .getName(0)
                    .toString()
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
                            analysisMode = AnalysisMode.Full
                        }
                        config {
                            configPaths = listOf(Path(System.getProperty("detektConfig")))
                            shouldValidateBeforeAnalysis = true
                        }
                        compiler { classpath = createEnvironment().jvmClasspathRoots }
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
