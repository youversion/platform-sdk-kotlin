package com.youversion.platform.buildlogic

import dev.detekt.gradle.DetektCreateBaselineTask
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.withType

/**
 * Runs detekt with type resolution on the debug variant's production sources, with only the rules turned on in the
 * root `config/detekt/detekt.yml`, drawn from detekt's own rules, the project's rules from `:detekt-rules`, and the
 * Compose rules from `io.nlopez.compose.rules`.
 *
 * `detekt` and `detektBaseline` run `detektMain` and `detektBaselineMain` instead, so `check` and a re-recorded
 * baseline both use type resolution, which rules such as `BooleanPropertyNaming` need.
 *
 * Each module records today's findings in its `detekt-baseline.xml`, so only new code fails.
 */
class DetektConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("dev.detekt")

            extensions.configure<DetektExtension> {
                buildUponDefaultConfig.set(false)
                config.setFrom(rootProject.file("config/detekt/detekt.yml"))
                ignoredBuildTypes.set(listOf("release"))
            }

            dependencies {
                "detektPlugins"(project(":detekt-rules"))
                "detektPlugins"(libs.findLibrary("compose-rules-detekt").get())
            }

            tasks.withType<DetektCreateBaselineTask>().matching { it.name == "detektBaselineDebug" }.configureEach {
                baseline.set(layout.projectDirectory.file("detekt-baseline.xml"))
            }
            tasks.named("detekt") {
                enabled = false
                dependsOn("detektMain")
            }
            tasks.named("detektBaseline") {
                enabled = false
                dependsOn("detektBaselineMain")
            }
        }
    }
}
