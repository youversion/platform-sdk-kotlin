package com.youversion.platform.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

abstract class VerifyModuleBoundariesTask : DefaultTask() {
    @get:Internal
    abstract val projectRoot: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val checkedFiles: ConfigurableFileCollection

    @get:OutputFile
    abstract val resultFile: RegularFileProperty

    init {
        group = "verification"
        description = "Fails when a change breaks the module rules in AGENTS.md's Architecture section."
    }

    /**
     * Writes `ok` to [resultFile] when no module rule is broken, and otherwise fails listing each violation.
     */
    @TaskAction
    fun verify() {
        val outputFile = resultFile.get().asFile
        outputFile.delete()

        val violations = ModuleBoundariesChecker(projectRoot.get().asFile).violations()
        if (violations.isEmpty()) {
            logger.lifecycle("No module boundary violations found.")
            outputFile.parentFile?.mkdirs()
            outputFile.writeText("ok\n")
            return
        }

        val message =
            buildString {
                appendLine("Module boundary violations detected:")
                violations.forEach { violation ->
                    appendLine("  ${violation.relativePath}:${violation.lineNumber}: ${violation.rule}")
                    appendLine("    ${violation.lineContent}")
                }
                appendLine()
                appendLine("See the Architecture section of AGENTS.md.")
            }

        throw GradleException(message)
    }
}
