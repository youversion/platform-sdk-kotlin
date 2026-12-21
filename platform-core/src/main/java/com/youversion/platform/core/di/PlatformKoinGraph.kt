package com.youversion.platform.core.di

import org.koin.core.KoinApplication
import org.koin.core.context.KoinContext
import org.koin.core.module.Module
import org.koin.dsl.koinApplication

/**
 * The SDK's own Koin dependency graph, kept apart from any Koin graph the host app starts.
 */
@PlatformInternalApi
public object PlatformKoinGraph {
    /**
     * The running graph. Throws [IllegalStateException] when the graph has not been started or has been stopped.
     */
    public val koinApplication: KoinApplication
        get() = PlatformKoinContext.koinApplication

    /**
     * Starts the graph with [modules] and creates their eager instances. When a graph is already running, it stays
     * in place and [modules] are not added to it.
     */
    public fun start(modules: List<Module>) {
        PlatformKoinContext
            .startKoin(
                koinApplication {
                    modules(modules.toList())
                },
            )
    }

    /** Closes the running graph, if any, so that [start] can start a new one. */
    public fun stop(): Unit = PlatformKoinContext.stopKoin()

    internal fun getContext(): KoinContext = PlatformKoinContext
}
