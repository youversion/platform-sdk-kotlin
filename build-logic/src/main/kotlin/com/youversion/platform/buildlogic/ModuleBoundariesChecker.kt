package com.youversion.platform.buildlogic

import java.io.File

internal data class ModuleBoundaryViolation(
    val relativePath: String,
    val lineNumber: Int,
    val lineContent: String,
    val rule: String,
)

/**
 * Checks the module rules in AGENTS.md's Architecture section by reading the files that state them:
 * each module's build script, `platform-reader`'s public API dump, and the sample app's main sources.
 *
 * It reads declared dependencies, not the resolved graph, so it catches the edit that breaks a rule
 * rather than every way a dependency could arrive transitively.
 */
internal class ModuleBoundariesChecker(
    private val projectRoot: File,
) {
    private val checks =
        listOf(
            Check(
                rule = "platform-core has no Compose, platform-ui or platform-reader dependency",
                paths = { listOf(it.resolve("platform-core/build.gradle.kts")) },
                pattern = Regex("""compose|projects\.platformUi|projects\.platformReader""", RegexOption.IGNORE_CASE),
            ),
            Check(
                rule = "platform-ui never depends on platform-reader",
                paths = { listOf(it.resolve("platform-ui/build.gradle.kts")) },
                pattern = Regex("""projects\.platformReader"""),
            ),
            Check(
                rule = "platform-reader uses api() for platform-core and implementation for platform-ui",
                paths = { listOf(it.resolve("platform-reader/build.gradle.kts")) },
                pattern = Regex("""\bapi\(projects\.platformUi\)|\bimplementation\(projects\.platformCore\)"""),
            ),
            Check(
                rule = "platform-reader's public API names no platform-ui type",
                paths = { listOf(it.resolve("platform-reader/api/platform-reader.api")) },
                pattern = Regex("""com/youversion/platform/ui/"""),
            ),
            Check(
                rule = "the sample app compiles against the public API, without opting in to PlatformInternalApi",
                paths = { root ->
                    listOf(root.resolve("examples/sample-android/build.gradle.kts")) +
                        root
                            .resolve("examples/sample-android/src/main")
                            .walkTopDown()
                            .filter { it.isFile && it.extension == "kt" }
                },
                pattern = Regex("""PlatformInternalApi"""),
            ),
        )

    /**
     * Returns every line that breaks a module rule, sorted by file and line. Comment lines are skipped.
     */
    fun violations(): List<ModuleBoundaryViolation> =
        checks
            .flatMap { check ->
                check.paths(projectRoot).filter { it.isFile }.flatMap { file ->
                    file.readLines().mapIndexedNotNull { index, line ->
                        val code = line.substringBefore("//")
                        if (line.trim().startsWith("*") || !check.pattern.containsMatchIn(code)) {
                            null
                        } else {
                            ModuleBoundaryViolation(
                                relativePath = file.relativeTo(projectRoot).invariantSeparatorsPath,
                                lineNumber = index + 1,
                                lineContent = line.trim(),
                                rule = check.rule,
                            )
                        }
                    }
                }
            }.sortedWith(compareBy({ it.relativePath }, { it.lineNumber }))

    private class Check(
        val rule: String,
        val paths: (File) -> List<File>,
        val pattern: Regex,
    )
}
