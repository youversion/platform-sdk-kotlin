package com.youversion.platform.buildlogic

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ModuleBoundariesCheckerTest {
    private val tempRoots = mutableListOf<File>()

    @After
    fun tearDown() {
        tempRoots.forEach { it.deleteRecursively() }
        tempRoots.clear()
    }

    @Test
    fun cleanProject_hasNoViolations() {
        assertTrue(ModuleBoundariesChecker(cleanProject()).violations().isEmpty())
    }

    @Test
    fun coreDependingOnCompose_isFlagged() {
        val root = cleanProject()
        root.write(
            "platform-core/build.gradle.kts",
            "dependencies {\n    implementation(libs.androidx.compose.ui)\n" +
                "    implementation(\"androidx.activity:activity-compose:1.13.0\")\n" +
                "    implementation(libs.androidx.activityCompose)\n" +
                "    implementation(libs.activityComposeUi)\n" +
                "    implementation(libs.composeMaterial3)\n}\n" +
                "android { buildFeatures { compose = true } }\n" +
                "android { buildFeatures.compose = true }\n",
        )

        val violations = ModuleBoundariesChecker(root).violations()

        assertEquals(
            listOf(
                "platform-core/build.gradle.kts:2",
                "platform-core/build.gradle.kts:3",
                "platform-core/build.gradle.kts:4",
                "platform-core/build.gradle.kts:5",
                "platform-core/build.gradle.kts:6",
                "platform-core/build.gradle.kts:8",
                "platform-core/build.gradle.kts:9",
            ),
            violations.map { "${it.relativePath}:${it.lineNumber}" },
        )
    }

    @Test
    fun coreDependingOnPlatformUi_isFlagged() {
        val root = cleanProject()
        root.write("platform-core/build.gradle.kts", "dependencies {\n    implementation(projects.platformUi)\n}\n")

        assertEquals(1, ModuleBoundariesChecker(root).violations().size)
    }

    @Test
    fun uiDependingOnPlatformReader_isFlagged() {
        val root = cleanProject()
        root.write(
            "platform-ui/build.gradle.kts",
            "dependencies {\n    api(projects.platformCore)\n    implementation(projects.platformReader)\n}\n",
        )

        val violations = ModuleBoundariesChecker(root).violations()

        assertEquals(listOf("platform-ui/build.gradle.kts:3"), violations.map { "${it.relativePath}:${it.lineNumber}" })
    }

    @Test
    fun readerExposingPlatformUiWithApi_isFlagged() {
        val root = cleanProject()
        root.write(
            "platform-reader/build.gradle.kts",
            "dependencies {\n    add(\"api\", projects.platformCore)\n    api(projects.platformUi)\n" +
                "    debugApi(projects.platformUi)\n    add(\"api\", projects.platformUi)\n    \"api\"(projects.platformUi)\n}\n",
        )

        val violations = ModuleBoundariesChecker(root).violations()

        assertEquals(listOf(3, 4, 5, 6), violations.map { it.lineNumber })
    }

    @Test
    fun readerHidingPlatformCoreWithImplementation_isFlaggedAsMissingApi() {
        val root = cleanProject()
        root.write(
            "platform-reader/build.gradle.kts",
            "dependencies {\n    implementation(projects.platformCore)\n    implementation(projects.platformUi)\n}\n",
        )

        val violations = ModuleBoundariesChecker(root).violations()

        assertEquals(
            listOf("1: platform-reader declares api(projects.platformCore)"),
            violations.map { "${it.lineNumber}: ${it.rule}" },
        )
    }

    @Test
    fun readerApiDumpNamingPlatformUiType_isFlagged() {
        val root = cleanProject()
        root.write(
            "platform-reader/api/platform-reader.api",
            "public final class com/youversion/platform/reader/BibleReaderKt {\n" +
                "\tpublic static final fun BibleReader (Lcom/youversion/platform/ui/views/BibleTextOptions;)V\n}\n",
        )

        val violations = ModuleBoundariesChecker(root).violations()

        assertEquals(1, violations.size)
        assertEquals(2, violations.first().lineNumber)
    }

    @Test
    fun sampleMainAndDebugSourcesOptingInToInternalApi_areFlaggedInTestNamedPackages() {
        val root = cleanProject()
        root.write(
            "examples/sample-android/src/main/java/com/example/testing/Screen.kt",
            "@OptIn(PlatformInternalApi::class)\nfun Screen() {}\n",
        )
        root.write(
            "examples/sample-android/src/debug/java/com/example/androidTestTools/DebugScreen.kt",
            "@OptIn(PlatformInternalApi::class)\nfun DebugScreen() {}\n",
        )

        assertEquals(
            listOf(
                "examples/sample-android/src/debug/java/com/example/androidTestTools/DebugScreen.kt",
                "examples/sample-android/src/main/java/com/example/testing/Screen.kt",
            ),
            ModuleBoundariesChecker(root).violations().map { it.relativePath },
        )
    }

    @Test
    fun sampleBuildScriptOptingInToInternalApi_isFlagged() {
        val root = cleanProject()
        root.write(
            "examples/sample-android/build.gradle.kts",
            "kotlin { compilerOptions.optIn.add(\"com.youversion.platform.core.di.PlatformInternalApi\") }\n",
        )

        assertEquals(1, ModuleBoundariesChecker(root).violations().size)
    }

    @Test
    fun sampleTestSourceOptingInToInternalApi_isAllowed() {
        val root = cleanProject()
        root.write(
            "examples/sample-android/src/test/java/com/example/ScreenTest.kt",
            "@OptIn(PlatformInternalApi::class)\nclass ScreenTest\n",
        )
        root.write(
            "examples/sample-android/src/androidTest/java/com/example/ScreenUiTest.kt",
            "@OptIn(PlatformInternalApi::class)\nclass ScreenUiTest\n",
        )

        assertTrue(ModuleBoundariesChecker(root).violations().isEmpty())
    }

    @Test
    fun ruleNamedOnlyInComments_isNotFlagged() {
        val root = cleanProject()
        root.write(
            "platform-core/build.gradle.kts",
            "// No Compose here: platform-ui owns it.\ndependencies {\n    api(libs.kotlin.coroutines) // not compose\n}\n",
        )
        root.write(
            "examples/sample-android/src/main/java/com/example/Screen.kt",
            "/**\n * Never opts in to PlatformInternalApi.\n */\nfun Screen() {}\n",
        )

        assertTrue(ModuleBoundariesChecker(root).violations().isEmpty())
    }

    @Test
    fun readerMultilineApiOfPlatformUi_isFlaggedAtItsFirstLine() {
        val root = cleanProject()
        root.write(
            "platform-reader/build.gradle.kts",
            "dependencies {\n    api(\n        projects.platformCore,\n    )\n    api(\n        projects.platformUi,\n    )\n}\n",
        )

        assertEquals(listOf(5), ModuleBoundariesChecker(root).violations().map { it.lineNumber })
    }

    @Test
    fun projectPathNotation_isFlagged() {
        val root = cleanProject()
        root.write(
            "platform-reader/build.gradle.kts",
            "dependencies {\n    api(project(\":platform-core\"))\n    api(project(path = \":platform-ui\"))\n}\n",
        )
        root.write(
            "platform-core/build.gradle.kts",
            "dependencies {\n    implementation(project(\":platform-ui\"))\n}\n",
        )
        root.write(
            "platform-ui/build.gradle.kts",
            "dependencies {\n    implementation(project(\":platform-reader\"))\n}\n",
        )

        assertEquals(
            listOf(
                "platform-core/build.gradle.kts:2",
                "platform-reader/build.gradle.kts:3",
                "platform-ui/build.gradle.kts:2",
            ),
            ModuleBoundariesChecker(root).violations().map { "${it.relativePath}:${it.lineNumber}" },
        )
    }

    @Test
    fun ruleNamedOnlyInBlockComments_isNotFlagged() {
        val root = cleanProject()
        root.write(
            "platform-core/build.gradle.kts",
            "/* No Compose dependencies here. */\ndependencies {\n    /*\n    No Compose either.\n    */\n" +
                "    api(libs.kotlin.coroutines)\n}\n",
        )

        assertTrue(ModuleBoundariesChecker(root).violations().isEmpty())
    }

    @Test
    fun violationBetweenTwoGlobStrings_isFlagged() {
        val root = cleanProject()
        root.write(
            "platform-core/build.gradle.kts",
            "tasks.test { exclude(\"**/*Test*\") }\n" +
                "dependencies {\n    implementation(libs.androidx.compose.ui)\n}\n" +
                "kover { filters { excludes { classes(\"**/BuildConfig*\") } } }\n",
        )

        assertEquals(listOf(3), ModuleBoundariesChecker(root).violations().map { it.lineNumber })
    }

    @Test
    fun violationAfterBlockCommentAndGlobString_keepsItsLineNumber() {
        val root = cleanProject()
        root.write(
            "platform-core/build.gradle.kts",
            "/* Core only. */\nkover { excludes(\"**/*Test*\") }\ndependencies {\n" +
                "    implementation(projects.platformUi)\n}\n/* End. */\n",
        )

        assertEquals(listOf(4), ModuleBoundariesChecker(root).violations().map { it.lineNumber })
    }

    @Test
    fun proseInPomDescriptions_isIgnored() {
        val root = cleanProject()
        root.write(
            "platform-core/build.gradle.kts",
            "evaluationDependsOn(\":platform-ui\")\npom {\n    description =\n        \"\"\"\n" +
                "        Contains no androidx.compose dependency; platform-ui owns Compose.\n" +
                "        \"\"\".trimIndent()\n" +
                "    description.set(\"No androidx.compose here.\")\n}\n",
        )
        root.write(
            "platform-reader/build.gradle.kts",
            "dependencies {\n    implementation(projects.platformCore)\n    implementation(projects.platformUi)\n}\n" +
                "pom {\n    description = \"\"\"Declares api(projects.platformCore).\"\"\"\n" +
                "    description = \"Declares api(projects.platformCore).\"\n}\n",
        )

        assertEquals(
            listOf("platform-reader/build.gradle.kts:1: platform-reader declares api(projects.platformCore)"),
            ModuleBoundariesChecker(root).violations().map { "${it.relativePath}:${it.lineNumber}: ${it.rule}" },
        )
    }

    @Test
    fun tripleQuotedDependencyValues_areFlagged() {
        val root = cleanProject()
        root.write(
            "platform-core/build.gradle.kts",
            "dependencies {\n    implementation(\"\"\"androidx.activity:activity-compose:1.13.0\"\"\")\n}\n",
        )
        root.write(
            "examples/sample-android/build.gradle.kts",
            "kotlin { compilerOptions.optIn.add(\"\"\"com.youversion.platform.core.di.PlatformInternalApi\"\"\") }\n",
        )

        assertEquals(
            listOf("examples/sample-android/build.gradle.kts:1", "platform-core/build.gradle.kts:2"),
            ModuleBoundariesChecker(root).violations().map { "${it.relativePath}:${it.lineNumber}" },
        )
    }

    @Test
    fun missingCheckedFile_isFlagged() {
        val root = cleanProject()
        root.resolve("examples/sample-android/build.gradle.kts").delete()

        assertEquals(
            listOf("examples/sample-android/build.gradle.kts:1"),
            ModuleBoundariesChecker(root).violations().map { "${it.relativePath}:${it.lineNumber}" },
        )
    }

    private fun cleanProject(): File {
        val root = createTempDirectory("module-boundaries").toFile().also(tempRoots::add)
        root.write(
            "platform-core/build.gradle.kts",
            "description = \"Bible data for apps with or without Jetpack Compose.\"\n" +
                "tasks.register(\"checkNoRecompose\") { group = \"composer\" }\n" +
                "android { buildFeatures { compose = false } }\n" +
                "android { buildFeatures.compose = false }\n" +
                "dependencies {\n    api(libs.kotlin.coroutines)\n}\n",
        )
        root.write(
            "platform-ui/build.gradle.kts",
            "dependencies {\n    api(projects.platformCore)\n    api(libs.androidx.compose.ui)\n}\n",
        )
        root.write(
            "platform-reader/build.gradle.kts",
            "dependencies {\n    api(projects.platformCore)\n    implementation(projects.platformUi)\n}\n",
        )
        root.write(
            "platform-reader/api/platform-reader.api",
            "public final class com/youversion/platform/reader/BibleReaderKt {\n" +
                "\tpublic static final fun BibleReader (Lcom/youversion/platform/core/bibles/domain/BibleReference;)V\n}\n",
        )
        root.write(
            "examples/sample-android/build.gradle.kts",
            "dependencies {\n    implementation(projects.platformReader)\n}\n",
        )
        root.write("examples/sample-android/src/main/java/com/example/Screen.kt", "fun Screen() {}\n")
        return root
    }

    private fun File.write(
        path: String,
        content: String,
    ) {
        resolve(path).apply { parentFile.mkdirs() }.writeText(content)
    }
}
