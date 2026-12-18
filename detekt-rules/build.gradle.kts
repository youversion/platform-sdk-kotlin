plugins {
    alias(libs.plugins.kotlin.jvm)
    id("youversion.spotless")
}

dependencies {
    compileOnly(libs.detekt.api)

    testImplementation(libs.detekt.test)
    testImplementation(libs.detekt.tooling)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit)
    testRuntimeOnly(libs.detekt.core)
    testRuntimeOnly(libs.detekt.rules)
    testRuntimeOnly(libs.compose.rules.detekt)
}

tasks.test {
    val detektConfig = rootProject.layout.projectDirectory.file("config/detekt/detekt.yml")
    inputs.file(detektConfig)
    systemProperty("detektConfig", detektConfig.asFile.absolutePath)
}
