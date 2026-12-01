package com.youversion.platform.core.videos.models

import com.youversion.platform.core.api.invalidResponse
import com.youversion.platform.core.di.PlatformInternalApi
import io.ktor.http.URLBuilder
import io.ktor.http.URLParserException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A video's metadata and the streams the app may play.
 *
 * @property id The id issued with this response. Use the latest one returned for later requests; it is not a
 *     stable identity.
 * @property organizationId The id of the organization that publishes the video, or `null` when it is not known.
 * @property title The display title.
 * @property description The display description.
 * @property passageIds The Bible passages the video is about, each a book, chapter, verse or verse range in USFM such
 *     as `GEN.1`, `JHN.3.16` or `1CO.13.4-5`, or `null` when it has none.
 * @property languageTag The BCP 47 language tag of the video.
 * @property runtimeSeconds The running time in seconds.
 * @property orientation The video's orientation, as the platform names it.
 * @property thumbnail The still image to show before playback.
 * @property playbackSources The full-length streams.
 * @property playbackPreviewSources The preview streams.
 * @property shareUrl The public link to share.
 */
@Serializable
public class Video
    @PlatformInternalApi
    constructor(
        @SerialName("id") public val id: String,
        @SerialName("organization_id") public val organizationId: String? = null,
        @SerialName("title") public val title: String? = null,
        @SerialName("description") public val description: String? = null,
        @SerialName("passage_ids") public val passageIds: List<String>? = null,
        @SerialName("language_tag") public val languageTag: String? = null,
        @SerialName("runtime") public val runtimeSeconds: Int? = null,
        @SerialName("orientation") public val orientation: String? = null,
        @SerialName("thumbnail") public val thumbnail: VideoThumbnail? = null,
        @SerialName("playback_sources") public val playbackSources: List<VideoPlaybackSource>,
        @SerialName("playback_preview_sources") public val playbackPreviewSources: List<VideoPlaybackSource>,
        @SerialName("share_url") public val shareUrl: String? = null,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Video) return false
            return id == other.id &&
                organizationId == other.organizationId &&
                title == other.title &&
                description == other.description &&
                passageIds == other.passageIds &&
                languageTag == other.languageTag &&
                runtimeSeconds == other.runtimeSeconds &&
                orientation == other.orientation &&
                thumbnail == other.thumbnail &&
                playbackSources == other.playbackSources &&
                playbackPreviewSources == other.playbackPreviewSources &&
                shareUrl == other.shareUrl
        }

        override fun hashCode(): Int {
            var result = id.hashCode()
            result = 31 * result + organizationId.hashCode()
            result = 31 * result + title.hashCode()
            result = 31 * result + description.hashCode()
            result = 31 * result + passageIds.hashCode()
            result = 31 * result + languageTag.hashCode()
            result = 31 * result + (runtimeSeconds ?: 0)
            result = 31 * result + orientation.hashCode()
            result = 31 * result + thumbnail.hashCode()
            result = 31 * result + playbackSources.hashCode()
            result = 31 * result + playbackPreviewSources.hashCode()
            result = 31 * result + shareUrl.hashCode()
            return result
        }

        override fun toString(): String =
            "Video(id=$id, organizationId=$organizationId, title=$title, description=$description, " +
                "passageIds=$passageIds, languageTag=$languageTag, runtimeSeconds=$runtimeSeconds, " +
                "orientation=$orientation, thumbnail=$thumbnail, playbackSources=$playbackSources, " +
                "playbackPreviewSources=$playbackPreviewSources, shareUrl=$shareUrl)"

        /**
         * Replaces every `size` query item on the thumbnail URL with [size], or drops them when [size] is `null`.
         *
         * @throws com.youversion.platform.core.api.YouVersionNetworkException with `INVALID_RESPONSE` when the
         *     thumbnail URL cannot be parsed.
         */
        internal fun withThumbnailSize(size: String?): Video {
            val thumbnail = thumbnail ?: return this
            val builder =
                try {
                    URLBuilder(thumbnail.url ?: return this)
                } catch (e: URLParserException) {
                    throw invalidResponse(e)
                }
            val url =
                builder
                    .apply {
                        encodedParameters.remove("size")
                        size?.let { encodedParameters.append("size", it) }
                    }.buildString()
            return Video(
                id,
                organizationId,
                title,
                description,
                passageIds,
                languageTag,
                runtimeSeconds,
                orientation,
                VideoThumbnail(url, thumbnail.width, thumbnail.height),
                playbackSources,
                playbackPreviewSources,
                shareUrl,
            )
        }
    }

/**
 * A video's still image and the source image's native size.
 *
 * @property url Where the image is served.
 *     [VideosApi.video][com.youversion.platform.core.videos.api.VideosApi.video] sets its `size` to the requested
 *     [VideoThumbnailSize], or removes it when none is requested. Video search results always remove it. Without a
 *     `size`, the platform serves its default rendition.
 * @property width The native width in pixels.
 * @property height The native height in pixels.
 */
@Serializable
public class VideoThumbnail
    @PlatformInternalApi
    constructor(
        @SerialName("url") public val url: String? = null,
        @SerialName("width") public val width: Int? = null,
        @SerialName("height") public val height: Int? = null,
    ) {
        /** [width] divided by [height], or `null` unless both are known and positive. */
        public val aspectRatio: Double?
            get() = if (width != null && height != null && width > 0 && height > 0) width.toDouble() / height else null

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is VideoThumbnail) return false
            return url == other.url && width == other.width && height == other.height
        }

        override fun hashCode(): Int {
            var result = url.hashCode()
            result = 31 * result + (width ?: 0)
            result = 31 * result + (height ?: 0)
            return result
        }

        override fun toString(): String = "VideoThumbnail(url=$url, width=$width, height=$height)"
    }

/**
 * One stream of a video.
 *
 * @property url Where the stream is served.
 * @property format The stream's format as the platform names it, such as `hls`, `webm`, `mp4` or `mp3`.
 */
@Serializable
public class VideoPlaybackSource
    @PlatformInternalApi
    constructor(
        @SerialName("url") public val url: String,
        @SerialName("format") public val format: String,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is VideoPlaybackSource) return false
            return url == other.url && format == other.format
        }

        override fun hashCode(): Int = 31 * url.hashCode() + format.hashCode()

        override fun toString(): String = "VideoPlaybackSource(url=$url, format=$format)"
    }
