package com.youversion.platform.buildlogic

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ConventionPluginsTest {
    private val projectDir = createTempDirectory("convention-plugins").toFile()
    private var catalog: File = versionCatalog

    @After
    fun tearDown() {
        projectDir.deleteRecursively()
    }

    @Test
    fun publishing_setsGroupAndFallsBackToCatalogVersion() {
        writePublishingFixture()

        val pom = generatedPom()

        assertTrue(pom, pom.contains("<groupId>com.youversion.platform</groupId>"))
        assertTrue(pom, pom.contains("<version>${catalogVersion("youversionPlatform")}</version>"))
    }

    @Test
    fun publishing_usesSdkVersionPropertyWhenSet() {
        writePublishingFixture()

        val pom = generatedPom("-PsdkVersion=9.9.9")

        assertTrue(pom, pom.contains("<version>9.9.9</version>"))
    }

    @Test
    fun sdkLibrary_checkDependsOnRootVerificationTasks() {
        writeSdkLibraryFixture()

        val output = build(":sdk:check", "--dry-run").output

        assertTrue(output, output.contains(":verifyNoHardcodedUiStrings SKIPPED"))
        assertTrue(output, output.contains(":verifyModuleBoundaries SKIPPED"))
    }

    /** Checks `check` runs detekt with type resolution on the debug variant only. */
    @Test
    fun sdkLibrary_checkRunsDetektOnTheDebugVariant() {
        writeSdkLibraryFixture()

        val output = build(":sdk:check", "--dry-run").output

        assertTrue(output, output.contains(":sdk:detektDebug SKIPPED"))
        assertFalse(output, output.contains(":sdk:detektRelease"))
    }

    @Test
    fun sdkLibrary_enforcesLineCoverageMinimumOf85() {
        writeSdkLibraryFixture()

        val output = runner(":sdk:koverVerify").buildAndFail().output

        assertTrue(output, output.contains("expected minimum is 85"))
    }

    /** Checks the release Kotlin compile follows `kotlinStdlibFloor` and keeps the pre-2.4 module name. */
    @Test
    fun androidLibrary_compilesForFloorKotlinConsumers() {
        catalog = catalogWith("kotlinStdlibFloor" to "2.3.0")
        writeSdkLibraryFixture()
        File(projectDir, "sdk/build.gradle.kts").appendText(
            """

            tasks.register("printKotlinOptions") {
                val compile = tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileReleaseKotlin")
                val languageVersion = compile.flatMap { it.compilerOptions.languageVersion }
                val apiVersion = compile.flatMap { it.compilerOptions.apiVersion }
                val moduleName = compile.flatMap { it.compilerOptions.moduleName }
                doLast {
                    println("languageVersion=${'$'}{languageVersion.get().version}")
                    println("apiVersion=${'$'}{apiVersion.get().version}")
                    println("moduleName=${'$'}{moduleName.get()}")
                }
            }
            """.trimIndent(),
        )

        val output = build(":sdk:printKotlinOptions").output
        val lines = output.lines()

        assertTrue(output, "languageVersion=2.3" in lines)
        assertTrue(output, "apiVersion=2.3" in lines)
        assertTrue(output, "moduleName=sdk_release" in lines)
    }

    /** Checks the AAR metadata's `minCompileSdk` follows the catalog's `compileSdk`. */
    @Test
    fun androidLibrary_stampsCompileSdkAsAarMinCompileSdk() {
        catalog = catalogWith("compileSdk" to "35")
        writeSdkLibraryFixture()

        build(":sdk:writeReleaseAarMetadata")
        val metadataDir = "sdk/build/intermediates/aar_metadata/release/writeReleaseAarMetadata"
        val metadata = File(projectDir, "$metadataDir/aar-metadata.properties").readLines()

        assertTrue(metadata.toString(), "minCompileSdk=35" in metadata)
    }

    /** Checks the POM's kotlin-stdlib dependency is the catalog's `kotlinStdlibFloor`. */
    @Test
    fun androidLibrary_publishesStdlibFloorInPom() {
        catalog = catalogWith("kotlinStdlibFloor" to "2.3.0")
        writeSdkLibraryFixture()

        build(":sdk:generatePomFileForMavenPublication")
        val pom = File(projectDir, "sdk/build/publications/maven/pom-default.xml").readText()

        assertTrue(
            pom,
            Regex("<artifactId>kotlin-stdlib</artifactId>\\s*<version>2.3.0</version>").containsMatchIn(pom),
        )
    }

    private fun writePublishingFixture() {
        writeSettings("lib")
        write("build.gradle.kts", "")
        write(
            "lib/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("youversion.publishing")
            }
            """.trimIndent(),
        )
    }

    private fun writeSdkLibraryFixture() {
        writeSettings("sdk", "detekt-rules")
        write("detekt-rules/build.gradle.kts", "plugins { `java-library` }")
        System.getProperty("androidSdkDir")?.let { sdkDir ->
            write("local.properties", "sdk.dir=${File(sdkDir).invariantSeparatorsPath}")
        }
        write(
            "gradle.properties",
            """
            android.builtInKotlin=false
            android.newDsl=false
            """.trimIndent(),
        )
        write(
            "build.gradle.kts",
            """
            plugins {
                id("youversion.hardcoded-ui-strings")
                id("youversion.module-boundaries")
            }
            """.trimIndent(),
        )
        write(
            "sdk/build.gradle.kts",
            """
            plugins {
                id("youversion.sdk.library")
            }

            android {
                namespace = "com.youversion.platform.fixture"
            }

            mavenPublishing {
                coordinates(artifactId = "sdk")
            }
            """.trimIndent(),
        )
        write(
            "sdk/src/main/kotlin/Uncovered.kt",
            """
            public fun uncovered(): Int = 1
            """.trimIndent(),
        )
    }

    private fun writeSettings(vararg modules: String) {
        write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositories {
                    google()
                    mavenCentral()
                }
                versionCatalogs {
                    create("libs") {
                        from(files("${catalog.invariantSeparatorsPath}"))
                    }
                }
            }

            ${modules.joinToString("\n") { "include(\":$it\")" }}
            """.trimIndent(),
        )
    }

    private fun catalogWith(vararg versions: Pair<String, String>): File =
        File(projectDir, "fixture.versions.toml").apply {
            writeText(
                versions.fold(versionCatalog.readText()) { toml, (alias, value) ->
                    toml.replace(Regex("""(?m)^($alias\s*=\s*)"[^"]*""""), "$1\"$value\"")
                },
            )
        }

    private fun write(
        path: String,
        content: String,
    ) {
        File(projectDir, path).apply {
            parentFile.mkdirs()
            writeText(content)
        }
    }

    private fun generatedPom(vararg arguments: String): String {
        build(":lib:generatePomFileForMavenPublication", *arguments)
        return File(projectDir, "lib/build/publications/maven/pom-default.xml").readText()
    }

    private fun build(vararg arguments: String): BuildResult = runner(*arguments).build()

    private fun runner(vararg arguments: String): GradleRunner =
        GradleRunner
            .create()
            .withProjectDir(projectDir)
            .withPluginClasspath()
            .withEnvironment(System.getenv() + ("CI" to "true"))
            .withArguments(*arguments)

    private fun catalogVersion(alias: String): String =
        versionCatalog
            .readLines()
            .first { it.startsWith("$alias ") || it.startsWith("$alias=") }
            .substringAfter("\"")
            .substringBefore("\"")

    private companion object {
        val versionCatalog = File(System.getProperty("versionCatalog"))
    }
}
