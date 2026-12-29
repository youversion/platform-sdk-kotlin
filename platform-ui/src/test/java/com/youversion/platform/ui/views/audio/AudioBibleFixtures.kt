package com.youversion.platform.ui.views.audio

import com.youversion.platform.core.api.PaginatedResponse
import com.youversion.platform.core.audiobibles.models.AudioBible
import com.youversion.platform.core.audiobibles.models.AudioBibleChapter
import com.youversion.platform.core.audiobibles.models.AudioBiblePlaybackSource
import com.youversion.platform.core.audiobibles.models.AudioBibleTiming

internal fun audioBible(
    id: String,
    versionId: Int = 111,
    hasTimings: Boolean = true,
    isDramatized: Boolean = false,
    title: String = "Narrator",
    stableId: String? = null,
): AudioBible =
    AudioBible(
        id = id,
        title = title,
        isDramatized = isDramatized,
        hasTimings = hasTimings,
        versionIds = listOf(versionId),
        languageTag = "en",
        stableId = stableId,
    )

internal fun audioBiblePage(
    vararg audioBibles: AudioBible,
    nextPageToken: String? = null,
): PaginatedResponse<AudioBible> = PaginatedResponse(data = audioBibles.toList(), nextPageToken = nextPageToken)

internal fun audioChapter(
    url: String,
    timings: List<AudioBibleTiming>? = listOf(AudioBibleTiming("GEN.1.1", 200, 3_250)),
    passageId: String = "GEN.1",
    durationMilliseconds: Int = 6_000,
    format: String = "mp3",
    playbackSources: List<AudioBiblePlaybackSource> = listOf(AudioBiblePlaybackSource(url, format)),
): AudioBibleChapter =
    AudioBibleChapter(
        id = "1",
        passageId = passageId,
        durationMilliseconds = durationMilliseconds,
        playbackSources = playbackSources,
        timings = timings,
    )
