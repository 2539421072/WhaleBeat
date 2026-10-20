package com.whalebeat.tv.api

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * UI commands originating from the LAN API. The server can run while Compose is
 * not composed yet, so commands are delivered through a buffered flow that the
 * app collects once its view-model is available.
 */
object ApiNavigation {
    private val _openNowPlaying = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val openNowPlaying = _openNowPlaying.asSharedFlow()

    fun requestNowPlaying() {
        _openNowPlaying.tryEmit(Unit)
    }
}
