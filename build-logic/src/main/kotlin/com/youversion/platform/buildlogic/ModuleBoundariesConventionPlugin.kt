package com.youversion.platform.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register

/**
 * Registers `verifyModuleBoundaries` on the root project, which checks the module rules in AGENTS.md's
 * Architecture section.
 */
class ModuleBoundariesConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            tasks.register<VerifyModuleBoundariesTask>("verifyModuleBoundaries") {
                projectRoot.set(layout.projectDirectory)
                checkedFiles.setFrom(
                    "platform-core/build.gradle.kts",
                    "platform-ui/build.gradle.kts",
                    "platform-reader/build.gradle.kts",
                    "platform-reader/api/platform-reader.api",
                    "examples/sample-android/build.gradle.kts",
                    fileTree("examples/sample-android/src") {
                        include("**/*.kt")
                        exclude("test*/**", "androidTest*/**")
                    },
                )
                resultFile.set(layout.buildDirectory.file("verifyModuleBoundaries/result.txt"))
            }
        }
    }
}
