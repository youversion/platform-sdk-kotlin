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
                include("**/*.kt")
                exclude { element ->
                    if (!element.isDirectory) return@exclude false
                    val segments = element.relativePath.segments
                    val sourceIndex = segments.indexOf("src").takeIf { it >= 0 } ?: segments.size
                    segments.withIndex().any { (index, segment) ->
                        segment.startsWith(".") ||
                            segment == "node_modules" ||
                            (index < sourceIndex && (segment == "build" || segment == "target"))
                    }
                }
            },
        ).withPropertyName("kotlinSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs
        .dir("src/test/fixtures")
        .withPropertyName("fixtures")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}
