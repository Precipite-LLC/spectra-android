package com.precipite.spectra.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.spectra_core.TorStatus

/**
 * A reconnect answers with the status when it was asked; one the refresh
 * observer delivers before that answer lands is newer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TorStateTest {
    @Test
    fun aStatusTheObserverDeliversDuringAReconnectStays() = runTest {
        val answer = CompletableDeferred<TorStatus>()
        val tor = TorState(this) { answer.await() }
        tor.reconnect()
        runCurrent()
        tor.adopt(TorStatus.Ready)
        answer.complete(TorStatus.Bootstrapping(percent = 0u))
        runCurrent()
        assertEquals(TorStatus.Ready, tor.status)
    }

    @Test
    fun aReconnectsAnswerShowsWhenNothingNewerArrived() = runTest {
        val tor = TorState(this) { TorStatus.Bootstrapping(percent = 10u) }
        tor.adopt(TorStatus.Ready)
        tor.reconnect()
        runCurrent()
        assertEquals(TorStatus.Bootstrapping(percent = 10u), tor.status)
    }
}
