package com.youversion.platform.ui.di

import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.bibles.models.BibleVersion
import com.youversion.platform.core.di.PlatformInternalApi
import com.youversion.platform.ui.views.audio.BibleAudioPlaybackController
import com.youversion.platform.ui.views.card.BibleCardViewModel
import com.youversion.platform.ui.views.versions.BibleVersionsViewModel
import com.youversion.platform.ui.views.votd.VerseOfTheDayViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/** The view models of `platform-ui`'s components, which each component loads into the SDK's Koin graph. */
@PlatformInternalApi
public val PlatformUIKoinModule: Module =
    module {

        // View Models
        factory { params ->
            BibleCardViewModel(
                reference = params[0],
                bibleVersion = params[1],
                bibleVersionRepository = get(),
                audioBiblesApi = getOrNull<AudioBiblesApi>() ?: YouVersionApi.audioBibles,
                playbackController = params.getOrNull<BibleAudioPlaybackController>() ?: get(),
            )
        }

        factory { params ->
            VerseOfTheDayViewModel(
                bibleVersionId = params[0],
                bibleVersionRepository = get(),
            )
        }

        factory { params ->
            BibleVersionsViewModel(
                initialVersionId = params.getOrNull<Int>(),
                onVersionChange = params.getOrNull<(BibleVersion) -> Unit>() ?: {},
                languageRepository = get(),
                bibleVersionRepository = get(),
            )
        }
    }
