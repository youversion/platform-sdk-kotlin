package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.test.lint
import org.junit.Test
import kotlin.test.assertEquals

class SwallowedCancellationTest {
    private val rule = SwallowedCancellation(Config.empty)

    @Test
    fun reportsACancellationCatchThatNeitherRethrowsNorEnsuresActive() {
        val findings =
            rule.lint(
                """
                fun swallow() {
                    try { work() } catch (e: CancellationException) { log(e) }
                }

                fun wrap() {
                    try { work() } catch (e: kotlinx.coroutines.CancellationException) { throw IllegalStateException(e) }
                }

                fun rethrow() {
                    try { work() } catch (cancellation: CancellationException) { throw cancellation }
                }

                suspend fun retryWhenActive() {
                    try { work() } catch (_: CancellationException) { currentCoroutineContext().ensureActive() }
                }
                """.trimIndent(),
            )

        assertEquals(listOf(2, 6), findings.map { it.entity.location.source.line })
    }

    @Test
    fun reportsACatchAllInACoroutineThatSwallowsCancellation() {
        val findings =
            rule.lint(
                """
                suspend fun inSuspendFunction() {
                    try { work() } catch (e: Exception) { log(e) }
                }

                fun inLaunch(scope: CoroutineScope) {
                    scope.launch {
                        try { work() } catch (_: Throwable) { }
                    }
                }

                @Composable
                fun InLaunchedEffect() {
                    LaunchedEffect(Unit) {
                        listOf(1).forEach {
                            try { work() } catch (_: Exception) { }
                        }
                    }
                }

                fun outsideACoroutine() {
                    try { work() } catch (_: Exception) { }
                }

                suspend fun handledFirst() {
                    try { work() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                }

                suspend fun ensuresActive() {
                    try { work() } catch (_: Exception) { ensureActive() }
                }

                suspend fun rethrows() {
                    try { work() } catch (e: Exception) { throw e }
                }

                suspend fun narrowCatch() {
                    try { work() } catch (_: IOException) { }
                }

                suspend fun rethrowsOnlyOtherFailures() {
                    try { work() } catch (e: Exception) { if (e is IOException) throw e; log(e) }
                }

                suspend fun ensuresActiveOnlySometimes(shouldRetry: Boolean) {
                    try { work() } catch (_: Exception) { if (shouldRetry) currentCoroutineContext().ensureActive() }
                }

                suspend fun ensuresActiveOnContext() {
                    try { work() } catch (_: Exception) { currentCoroutineContext().ensureActive() }
                }

                suspend fun rethrowsCancellationOnlySometimes(shouldRethrow: Boolean) {
                    try { work() } catch (e: CancellationException) { if (shouldRethrow) throw e }
                }

                suspend fun rethrowsWhenThisCoroutineIsCancelled() {
                    try { work() } catch (e: CancellationException) { if (!currentCoroutineContext().isActive) throw e }
                }

                suspend fun rethrowsOnlyWhileActive() {
                    try { work() } catch (e: CancellationException) { if (currentCoroutineContext().isActive) throw e }
                }

                suspend fun rethrowsWhenInactiveOrRetrying(shouldRetry: Boolean) {
                    try { work() } catch (e: CancellationException) { if (!shouldRetry || isActive) throw e }
                }

                suspend fun rethrowsWhenInactiveInABlock() {
                    try { work() } catch (e: CancellationException) { if (!isActive) { throw e } }
                }
                """.trimIndent(),
            )

        assertEquals(listOf(2, 7, 15, 41, 45, 53, 61, 65), findings.map { it.entity.location.source.line })
    }
}
