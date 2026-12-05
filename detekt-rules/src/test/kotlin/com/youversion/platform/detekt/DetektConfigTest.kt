package com.youversion.platform.detekt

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
        listOf(
            "platform-ui/src/main/java/com/youversion/platform/ui/views/deep",
            "platform-reader/src/main/java/com/youversion/platform/reader",
            "platform-core/src/main/java/com/youversion/platform/core",
            "examples/sample-android/src/main/java/com/youversion/platform/ui/content",
        ).forEach { directory ->
            File(projectDir.root, "$directory/ProbeViewModel.kt").apply {
                parentFile.mkdirs()
                writeText(
                    """
                    package probe

                    internal class ProbeViewModel : ViewModel() {
                        fun exposed() {}
                    }

                    """.trimIndent(),
                )
            }
        }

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
        assertEquals(
            setOf("platform-ui", "platform-reader"),
            result.container!!
                .issues
                .filter { it.ruleInstance.id == "MviViewModelSurface" }
                .map {
                    it.location.path
                        .toString()
                        .removePrefix("${projectDir.root}/")
                        .substringBefore("/")
                }.toSet(),
        )
    }
}
