package com.youversion.platform.reader.di

import android.os.SystemClock
import com.youversion.platform.core.api.YouVersionApi
import com.youversion.platform.core.audiobibles.api.AudioBiblesApi
import com.youversion.platform.core.bibles.domain.BibleChapterRepository
import com.youversion.platform.reader.BibleReaderAudioMode
import com.youversion.platform.reader.BibleReaderViewModel
import com.youversion.platform.reader.audio.ReaderLyricsViewModel
import com.youversion.platform.reader.domain.BibleReaderRepository
import com.youversion.platform.reader.domain.CopyManager
import com.youversion.platform.reader.domain.SearchRepository
import com.youversion.platform.reader.domain.ShareManager
import com.youversion.platform.reader.domain.UserSettingsRepository
import com.youversion.platform.ui.di.PlatformUIKoinModule
import com.youversion.platform.ui.views.audio.BibleAudioChapterLoader
import com.youversion.platform.ui.views.rendering.BibleVersionRendering
import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.module

internal val PlatformReaderKoinModule =
    module {
        includes(PlatformUIKoinModule)

        // Repositories
        single { BibleReaderRepository(storage = get(), bibleVersionRepository = get()) }
        factoryOf(::UserSettingsRepository)
        factoryOf(::CopyManager)
        factoryOf(::ShareManager)
        factoryOf(::SearchRepository)

        // View Models
        factory { params ->
            BibleReaderViewModel(
                bibleReference = params[0],
                fontDefinitionProvider = params[1],
                bibleVersionRepository = get(),
                bibleReaderRepository = get(),
                userSettingsRepository = get(),
                bibleChapterRepository = get(),
                languageRepository = get(),
                bibleHighlightsRepository = get(),
                copyManager = get(),
                shareManager = get(),
            )
        }

        factory { params ->
            val bibleChapterRepository: BibleChapterRepository = get()
            ReaderLyricsViewModel(
                transport = params.get(),
                loader = BibleAudioChapterLoader(getOrNull<AudioBiblesApi>() ?: YouVersionApi.audioBibles),
                selection = params.getOrNull(),
                passageHost = params.get(),
                bibleReaderRepository = get(),
                userSettingsRepository = get(),
                verseTexts = { reference -> BibleVersionRendering.verseTexts(bibleChapterRepository, reference) },
                elapsedRealtime = SystemClock::elapsedRealtime,
                audioMode = params.getOrNull() ?: BibleReaderAudioMode.Lyrics,
            )
        }
    }
