plugins {
    alias(libs.plugins.kotlin.jvm)
    id("youversion.spotless")
}

dependencies {
    testImplementation(libs.konsist)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.junit)
}

tasks.test {
    inputs
        .files(
            rootProject.fileTree(rootDir) {
                include("**/src/**/*.kt")
                exclude("build/**", "*/build/**", "examples/*/build/**", "build-logic/**")
            },
        ).withPropertyName("kotlinSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs
        .dir("src/test/fixtures")
        .withPropertyName("fixtures")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
