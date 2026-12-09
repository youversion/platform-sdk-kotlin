package com.youversion.platform.buildlogic

import com.android.build.api.dsl.LibraryExtension
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

/**
 * Configures a published SDK module: Android library, publishing, formatting, and an 85% line-coverage floor.
 *
 * Explicit API mode is on, so every public declaration has to state its visibility and return type.
 *
 * SDK modules opt in to each other's `@PlatformInternalApi` declarations. Sample apps deliberately do not,
 * so that they compile against the same surface a consumer sees.
 *
 * `check` depends on two root-project tasks, so each runs once per build: `verifyNoHardcodedUiStrings`, which
 * scans `platform-ui` and `platform-reader`, and `verifyModuleBoundaries`, which checks the module rules,
 * including the sample app's. `platform-bom` and the sample app do not wire them into their own `check`.
 *
 * Lint reads the root `config/lint/lint.xml`, which skips `MissingTranslation` on the generated
 * `strings_aliases.xml`.
 */
class SdkLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("youversion.android.library")
            pluginManager.apply("youversion.publishing")
            pluginManager.apply("youversion.spotless")
            pluginManager.apply("youversion.detekt")
            pluginManager.apply("org.jetbrains.kotlinx.kover")

            extensions.configure<KotlinAndroidProjectExtension> {
                explicitApi()
                compilerOptions.optIn.add("com.youversion.platform.core.di.PlatformInternalApi")
            }

            extensions.configure<LibraryExtension> {
                lint.lintConfig = rootProject.file("config/lint/lint.xml")
            }

            extensions.configure<KoverProjectExtension> {
                reports.verify.rule { minBound(85, CoverageUnit.LINE) }
            }

            tasks.named("check") {
                dependsOn(":verifyNoHardcodedUiStrings", ":verifyModuleBoundaries")
            }
        }
    }
}
