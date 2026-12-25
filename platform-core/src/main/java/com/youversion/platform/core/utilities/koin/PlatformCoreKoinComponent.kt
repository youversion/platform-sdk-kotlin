package com.youversion.platform.core.utilities.koin

import com.youversion.platform.core.bibles.domain.BibleVersionRepository
import com.youversion.platform.core.di.PlatformKoinGraph
import com.youversion.platform.core.users.domain.SessionRepository
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import org.koin.core.Koin
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.qualifier.named

internal object PlatformCoreKoinComponent : KoinComponent {
    val httpClient: HttpClient
        get() = get()

    val sessionRepository: SessionRepository
        get() = get()

    val bibleVersionRepository: BibleVersionRepository
        get() = get()

    /** The dispatcher the SDK runs its own background work on, such as the launch sweep of expired content. */
    val backgroundDispatcher: CoroutineDispatcher
        get() = get(named("background"))

    override fun getKoin(): Koin = PlatformKoinGraph.getContext().get()
}
