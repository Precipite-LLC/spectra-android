package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.precipite.spectra.app.runToCompletion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.spectra_core.MoneroSyncStatus

/**
 * A scan stopped and started again is a new run: the batch core still
 * finishes for the old one reports to nothing, and neither its failure nor
 * its end touches the new run's progress or password.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MoneroSyncStateTest {
    private fun status(height: ULong) = MoneroSyncStatus(
        walletId = "wallet", scannedHeight = height, targetHeight = 100uL, unlockedPiconeros = 0uL,
        complete = false, spendsKnown = true, usedSubaddresses = emptyList(),
    )

    @Test
    fun aCancelledBatchCannotOverwriteOrFinishTheNextScan() = runTest {
        val scan = MoneroSyncState()
        val passwords = mutableListOf<String?>()
        scan.status = status(0uL)
        scan.password.setTextAndPlaceCursorAtEnd("old password")
        scan.begin()
        val oldRequest = checkNotNull(scan.requestId)
        val oldBatch = CompletableDeferred<Unit>()
        val old = launch {
            scan.sync(oldRequest) { password, progress ->
                passwords += password
                // A batch core has started runs to its end after the page let it go.
                runToCompletion { oldBatch.await() }
                progress(status(10uL))
                "old failure"
            }
        }
        runCurrent()
        scan.cancel()
        old.cancel()
        scan.password.setTextAndPlaceCursorAtEnd("new password")
        scan.begin()
        val request = checkNotNull(scan.requestId)
        val batch = CompletableDeferred<Unit>()
        val current = launch {
            scan.sync(request) { password, progress ->
                passwords += password
                progress(status(20uL))
                batch.await()
                progress(status(30uL))
                null
            }
        }
        runCurrent()
        oldBatch.complete(Unit)
        old.join()
        assertEquals(listOf<String?>("old password", "new password"), passwords)
        assertEquals(request, scan.requestId)
        assertTrue(scan.isRunning)
        assertEquals("new password", scan.password.text.toString())
        assertEquals(20uL, scan.status?.scannedHeight)
        assertNull(scan.error)
        batch.complete(Unit)
        current.join()
        assertFalse(scan.isRunning)
        assertTrue("A finished scan forgets its password", scan.password.text.isEmpty())
        assertEquals(30uL, scan.status?.scannedHeight)
        assertNull(scan.error)
    }

    @Test
    fun aScanCancelledWhileQueuedNeverStarts() = runTest {
        val scan = MoneroSyncState()
        scan.begin()
        val request = checkNotNull(scan.requestId)
        scan.cancel()
        var started = false
        scan.sync(request) { _, _ ->
            started = true
            null
        }
        assertFalse(started)
        assertFalse(scan.isRunning)
    }
}
