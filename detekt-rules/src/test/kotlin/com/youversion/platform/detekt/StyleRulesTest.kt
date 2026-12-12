package com.youversion.platform.detekt

import dev.detekt.api.Config
import dev.detekt.api.Finding
import dev.detekt.test.lint
import org.junit.Test
import kotlin.test.assertEquals

class StyleRulesTest {
    @Test
    fun propertiesBeforeFunctions_reportsPropertiesAfterAFunctionAtTopLevelAndInBodies() {
        val findings =
            PropertiesBeforeFunctions(Config.empty).lint(
                """
                val first = 1

                fun screen() {}

                private val chapterButtonHeight = 48

                class Holder {
                    val before = 1
                    fun read() = before
                    val after = 2

                    companion object {
                        fun create() = Holder()
                        const val TAG = "Holder"
                    }
                }

                class Ordered {
                    val value = 1
                    fun read() = value
                }
                """.trimIndent(),
            )

        assertEquals(
            setOf("chapterButtonHeight", "after", "TAG"),
            findings.texts { it.substringAfter("val ").substringBefore(" ") }.toSet(),
        )
    }

    @Test
    fun commentInFunctionBody_reportsCommentsInBodiesAccessorsAndTheirLambdas() {
        val findings =
            CommentInFunctionBody(Config.empty).lint(
                """
                // Above a function.
                fun load() {
                    // in body
                    listOf(1).map { /* in lambda */ it }
                }

                /** KDoc on a function. */
                fun local() {
                    /** KDoc on a local. */
                    val value = 1
                }

                class Holder {
                    // In a class body.
                    val size: Int
                        get() {
                            // in accessor
                            return 1
                        }
                }

                val handler = { /* top-level lambda */ }
                """.trimIndent(),
            )

        assertEquals(listOf(3, 4, 17), findings.map { it.entity.location.source.line })
        assertEquals(
            "Remove this comment. Rename the code it explains so the names say it, and move any why into the " +
                "function's KDoc.",
            findings.first().message,
        )
    }

    @Test
    fun rememberUpdatedStateReference_reportsOnlyFunctionReferences() {
        val findings =
            RememberUpdatedStateReference(Config.empty).lint(
                """
                fun Screen(onDone: () -> Unit, draft: String) {
                    val byReference by rememberUpdatedState(::shuffle)
                    val byLambda by rememberUpdatedState<(Float) -> Unit> { direction -> shuffle(direction) }
                    val byValue by rememberUpdatedState(onDone)
                    val byDraft by rememberUpdatedState(draft)
                }
                """.trimIndent(),
            )

        assertEquals(listOf("rememberUpdatedState(::shuffle)"), findings.texts())
    }

    @Test
    fun drawableResource_reportsDrawableReferencesThroughRAndItsImportAliases() {
        val findings =
            DrawableResource(Config.empty).lint(
                """
                import com.example.R as Resources
                import com.youversion.platform.ui.R as UiR
                import com.example.Colors as BAR
                import com.example.R.drawable
                import com.example.R.drawable.ic_star
                import com.example.R.string
                import com.example.drawable.Shapes

                fun Icon() {
                    painterResource(R.drawable.ic_search)
                    painterResource(UiR.drawable.ic_close)
                    painterResource(Resources.drawable.ic_info)
                    painterResource(com.example.R.drawable.ic_share)
                    stringResource(R.string.search)
                    Icon(Icons.Default.Search, null)
                    val layer = shape.drawable
                    val mipmap = R.mipmap.ic_launcher
                    val unaliased = OtherR.drawable
                    val notResources = BAR.drawable
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "com.example.R.drawable",
                "com.example.R.drawable",
                "R.drawable",
                "UiR.drawable",
                "Resources.drawable",
                "com.example.R.drawable",
            ),
            findings.texts(),
        )
    }

    @Test
    fun timeNameUnitSuffix_requiresAUnitUnlessTheTypeIsDuration() {
        val findings =
            TimeNameUnitSuffix(Config.empty).lint(
                """
                class Video(val runtime: Int?, val runtimeSeconds: Int?)

                const val CLOSE_TIMEOUT_MILLIS = 1_000L
                const val CLOSE_TIMEOUT = 1_000L
                val requestTimeoutMs = 5_000L
                val msTimeout = 5_000L
                val retryTimeout: Duration = 5.seconds
                val cacheDuration = 7.days
                val nullableTimeout: kotlin.time.Duration? = null

                fun animate(animationDuration: Int, delayMillis: Int) {}
                """.trimIndent(),
            )

        assertEquals(
            listOf("runtime", "CLOSE_TIMEOUT", "msTimeout", "animationDuration"),
            findings.texts {
                it
                    .substringAfter(
                        "val ",
                    ).substringAfter("const ")
                    .substringBefore(":")
                    .substringBefore(" ")
            },
        )
    }

    @Test
    fun suspendApiKDocTags_requiresReturnAndThrowsOnPublicSuspendApiFunctions() {
        val findings =
            SuspendApiKDocTags(Config.empty).lint(
                """
                interface VideosApi {
                    /**
                     * @return The video.
                     * @throws YouVersionNetworkException for any invalid request or response.
                     */
                    suspend fun video(id: Int): Video

                    /** @throws IllegalArgumentException when [id] is negative. */
                    suspend fun playlist(id: Int): Playlist

                    /** @return The playlists. */
                    suspend fun playlists(): List<Playlist>

                    /** @throws YouVersionNetworkException for any invalid request or response. */
                    suspend fun delete(id: Int)

                    /** @throws YouVersionNetworkException for any invalid request or response. */
                    suspend fun clear(): Unit

                    fun cached(id: Int): Video?

                    suspend fun undocumented(): Video
                }

                internal interface CacheApi {
                    suspend fun read(): Video
                }

                object VideosEndpoints : VideosApi {
                    override suspend fun video(id: Int): Video = TODO()
                }

                class VideoRepository {
                    suspend fun video(id: Int): Video = TODO()
                }
                """.trimIndent(),
            )

        assertEquals(
            listOf(
                "Document playlist with @return.",
                "Document playlists with @throws.",
                "Document undocumented with @return and @throws.",
            ),
            findings.map { it.message },
        )
    }

    private fun List<Finding>.texts(transform: (String) -> String = { it }) =
        map {
            transform(
                it.entity.ktElement.text
                    .trim(),
            )
        }
}
