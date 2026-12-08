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
 * each module's build script, `platform-reader`'s public API dump, and the sample app's sources outside its
 * `test*` and `androidTest*` source sets.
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
                pattern =
                    Regex(
                        """[.:-]compose(?!\s*=)(\b|(?-i:(?=[A-Z])))|(?-i:[a-z]Compose(\b|(?=[A-Z])))""" +
                            """|\bcompose\s*=\s*true\b""" +
                            """|projects\.platform(Ui|Reader)\b""" +
                            """|project\([^)]*":platform-(ui|reader)"""",
                        RegexOption.IGNORE_CASE,
                    ),
            ),
            Check(
                rule = "platform-ui never depends on platform-reader",
                paths = { listOf(it.resolve("platform-ui/build.gradle.kts")) },
                pattern = Regex("""projects\.platformReader\b|project\([^)]*":platform-reader""""),
            ),
            Check(
                rule = "platform-reader declares api(projects.platformCore)",
                paths = { listOf(it.resolve("platform-reader/build.gradle.kts")) },
                pattern = Regex("""\bapi"?\s*[(,]\s*(projects\.platformCore\b|project\([^)]*":platform-core")"""),
                isRequired = true,
            ),
            Check(
                rule = "platform-reader uses implementation, not api(), for platform-ui",
                paths = { listOf(it.resolve("platform-reader/build.gradle.kts")) },
                pattern =
                    Regex(
                        """\b\w*api"?\s*[(,]\s*(projects\.platformUi\b|project\([^)]*":platform-ui")""",
                        RegexOption.IGNORE_CASE,
                    ),
            ),
            Check(
                rule = "platform-reader's public API names no platform-ui type",
                paths = { listOf(it.resolve("platform-reader/api/platform-reader.api")) },
                pattern = Regex("""com/youversion/platform/ui/"""),
            ),
            Check(
                rule = "the sample app compiles against the public API, without opting in to PlatformInternalApi",
                paths = { root ->
                    val sourceSetsDirectory = root.resolve("examples/sample-android/src")
                    listOf(root.resolve("examples/sample-android/build.gradle.kts")) +
                        sourceSetsDirectory
                            .walkTopDown()
                            .onEnter { directory ->
                                directory.parentFile != sourceSetsDirectory ||
                                    !(directory.name.startsWith("test") || directory.name.startsWith("androidTest"))
                            }.filter { it.isFile && it.extension == "kt" }
                },
                pattern = Regex("""PlatformInternalApi"""),
            ),
        )

    private val stringOrCommentPattern =
        Regex(
            "\\bdescription(\\s*=|\\.set\\()\\s*(\"\"\"[\\s\\S]*?\"\"\"|\"(\\\\.|[^\"\\\\\\n])*\")" +
                "|\"\"\"[\\s\\S]*?\"\"\"|\"(\\\\.|[^\"\\\\\\n])*\"|//[^\\n]*|/\\*[\\s\\S]*?\\*/",
        )

    /**
     * Returns every line where a declaration that breaks a module rule starts, sorted by file and line.
     * A declaration may span several lines. Comments and string values assigned to `description`, such as a
     * pom description, are skipped; other string literals are not, so `project(":platform-ui")` still counts.
     * A required declaration that is missing is reported at line 1 of its file, and a checked file that
     * is missing is reported at line 1 of its expected path.
     */
    fun violations(): List<ModuleBoundaryViolation> =
        checks
            .flatMap { check ->
                check.paths(projectRoot).flatMap { file ->
                    val relativePath = file.relativeTo(projectRoot).invariantSeparatorsPath
                    if (!file.isFile) {
                        return@flatMap listOf(
                            ModuleBoundaryViolation(relativePath, 1, "", "${check.rule}; the file is missing"),
                        )
                    }
                    val text = file.readText()
                    val lines = text.lines()
                    val code =
                        stringOrCommentPattern.replace(text) { match ->
                            val isString = match.value.startsWith("\"")
                            if (isString) match.value else match.value.replace(Regex("[^\n]"), " ")
                        }
                    val startIndexes =
                        check.pattern
                            .findAll(code)
                            .map { code.substring(0, it.range.first).count { char -> char == '\n' } }
                            .distinct()
                            .toList()
                    val violationIndexes =
                        when {
                            !check.isRequired -> startIndexes
                            startIndexes.isEmpty() -> listOf(0)
                            else -> emptyList()
                        }
                    violationIndexes.map { index ->
                        ModuleBoundaryViolation(
                            relativePath = relativePath,
                            lineNumber = index + 1,
                            lineContent = lines[index].trim(),
                            rule = check.rule,
                        )
                    }
                }
            }.sortedWith(compareBy({ it.relativePath }, { it.lineNumber }))

    private class Check(
        val rule: String,
        val paths: (File) -> List<File>,
        val pattern: Regex,
        val isRequired: Boolean = false,
    )
}
