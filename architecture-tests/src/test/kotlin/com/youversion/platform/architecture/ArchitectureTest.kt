package com.youversion.platform.architecture

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.container.KoScope
import com.lemonappdev.konsist.api.declaration.KoParentDeclaration
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.core.exception.KoAssertionFailedException
import com.lemonappdev.konsist.core.exception.KoPreconditionFailedException
import org.junit.Test
import kotlin.test.assertFailsWith

/**
 * Checks class-level structure across the SDK's production code with Konsist. detekt checks function bodies and
 * anything that needs a baseline; Konsist has no baseline, so every rule here holds for all production code today.
 *
 * Each rule also runs on the files in `src/test/fixtures`, which break it or keep it, so a rule that stops reporting
 * fails its own test. A rule also fails when its scope holds nothing it checks, so a scope that matched no files cannot
 * pass. The reader rule selects platform-reader's files by their path from the project root, because Konsist's
 * module lookups depend on the checkout folder's name: `scopeFromProduction("platform-reader")` finds nothing in a
 * folder such as `platform-sdk-kotlin (1)`, and `resideInModule("platform-reader")` finds nothing in a folder named
 * `platform-reader`.
 */
class ArchitectureTest {
    @Test
    fun viewModelsImportNoAndroidFrameworkTypes() {
        assertViewModelsImportNoAndroidFrameworkTypes(Konsist.scopeFromProduction())
    }

    @Test
    fun viewModelsImportNoAndroidFrameworkTypes_failsOnViewModelsImportingContextOrALogMember() {
        assertFailsWith<KoAssertionFailedException> {
            assertViewModelsImportNoAndroidFrameworkTypes(fixture("ContextHolder"))
        }
        assertFailsWith<KoAssertionFailedException> {
            assertViewModelsImportNoAndroidFrameworkTypes(fixture("ScreenHolder", "ReaderHolder"))
        }
        assertFailsWith<KoAssertionFailedException> {
            assertViewModelsImportNoAndroidFrameworkTypes(fixture("LogMemberHolder"))
        }
        assertFailsWith<KoAssertionFailedException> {
            assertViewModelsImportNoAndroidFrameworkTypes(fixture("AliasedViewModelHolder"))
        }
    }

    @Test
    fun viewModelsImportNoAndroidFrameworkTypes_failsOnAScopeWithoutViewModels() {
        assertFailsWith<KoPreconditionFailedException> {
            assertViewModelsImportNoAndroidFrameworkTypes(
                fixture("PlainHolder"),
            )
        }
    }

    @Test
    fun viewModelsImportNoAndroidFrameworkTypes_passesAViewModelLoggingThroughKermit() {
        assertViewModelsImportNoAndroidFrameworkTypes(fixture("KermitLoggingViewModel"))
    }

    @Test
    fun readerComposablesImportNoApiClientsOrRepositories() {
        assertComposablesImportNoApiClientsOrRepositories(
            Konsist.scopeFromProduction().slice {
                it.projectPath
                    .replace(
                        '\\',
                        '/',
                    ).startsWith("/platform-reader/src/")
            },
        )
    }

    @Test
    fun readerComposablesImportNoApiClientsOrRepositories_failsOnAComposableImportingEither() {
        listOf(
            "ComposableImportingYouVersionApi",
            "ComposableImportingNotesApi",
            "ComposableImportingRepository",
            "ComposableImportingClientMember",
            "ComposableImportingEndpoints",
            "ComposableGetterImportingRepository",
            "ReadOnlyComposableGetterImportingRepository",
            "UseSiteComposableGetterImportingRepository",
        ).forEach { name ->
            assertFailsWith<KoAssertionFailedException>(
                name,
            ) { assertComposablesImportNoApiClientsOrRepositories(fixture(name)) }
        }
    }

    @Test
    fun readerComposablesImportNoApiClientsOrRepositories_failsOnAScopeWithoutComposables() {
        assertFailsWith<KoPreconditionFailedException> {
            assertComposablesImportNoApiClientsOrRepositories(fixture("RepositoryViewModel"))
        }
    }

    @Test
    fun readerComposablesImportNoApiClientsOrRepositories_passesModelsAnnotationsAndNonComposables() {
        assertComposablesImportNoApiClientsOrRepositories(
            fixture("ComposableImportingModelsAndAnnotations", "RepositoryViewModel"),
        )
        assertComposablesImportNoApiClientsOrRepositories(fixture("ComposableImportingLowercaseMembers"))
        assertComposablesImportNoApiClientsOrRepositories(
            fixture("PlainGetterWithComposableComment", "ComposableImportingModelsAndAnnotations"),
        )
    }

    private fun assertViewModelsImportNoAndroidFrameworkTypes(scope: KoScope) {
        scope
            .classes()
            .filter { viewModel ->
                viewModel.parents(indirectParents = true).any { parent ->
                    parent.writtenName.endsWith("ViewModel") || parent.aliasedName?.endsWith("ViewModel") == true
                }
            }.assertFalse(
                strict = true,
                additionalMessage =
                    "A ViewModel imports no Context, Resources or android.util.Log. Log with " +
                        "co.touchlab.kermit.Logger, and resolve strings and resources in the composable from " +
                        "values on State.",
            ) { viewModel ->
                viewModel.containingFile.imports.any { import ->
                    androidFrameworkImports.any { import.name == it || import.name.startsWith("$it.") }
                }
            }
    }

    private fun assertComposablesImportNoApiClientsOrRepositories(scope: KoScope) {
        scope
            .files
            .filter { file ->
                file.functions().any { it.hasAnnotationWithName("Composable") } ||
                    file.properties().any { property ->
                        property.hasAnnotationWithName("Composable") ||
                            property.getter
                                ?.text
                                ?.substringBefore("get(")
                                .orEmpty()
                                .lineSequence()
                                .any { line -> composableAnnotation.containsMatchIn(line.substringBefore("//")) }
                    }
            }.assertFalse(
                strict = true,
                additionalMessage =
                    "A screen's composables get data from the screen ViewModel's State. Move this API client or " +
                        "repository into the ViewModel's constructor, and expose what the composable needs on State.",
            ) { file ->
                file.imports.any { it.name.isApiClientOrRepository() }
            }
    }

    private val KoParentDeclaration.writtenName: String
        get() = name.substringBefore('<')

    private val KoParentDeclaration.aliasedName: String?
        get() =
            containingFile.imports
                .firstOrNull { it.alias?.name == writtenName }
                ?.name
                ?.substringAfterLast('.')

    private fun String.isApiClientOrRepository(): Boolean {
        val segments = split('.')
        return segments.withIndex().any { (index, segment) ->
            segment.first().isUpperCase() &&
                (
                    segment.endsWith("Repository") ||
                        (apiClientSuffixes.any { segment.endsWith(it) } && "api" in segments.take(index))
                )
        }
    }

    private fun fixture(vararg names: String): KoScope =
        Konsist.scopeFromFiles(names.map { "architecture-tests/src/test/fixtures/$it.kt" })

    private companion object {
        val apiClientSuffixes = listOf("Api", "Endpoints")
        val composableAnnotation = Regex("@Composable\\b")
        val androidFrameworkImports =
            setOf("android.content.Context", "android.content.res.Resources", "android.util.Log")
    }
}
