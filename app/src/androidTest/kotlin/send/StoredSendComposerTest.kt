package com.precipite.spectra.send

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.withIsolatedAppState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.StoredSends
import uniffi.spectra_core.UnreadableSend

/**
 * A stored send is resumed or discarded with no wallet that can send, so it
 * opens the composer by itself, on no wallet; with none stored, Send has
 * nothing to open.
 */
@RunWith(AndroidJUnit4::class)
class StoredSendComposerTest {
    @Test
    fun aStoredSendOpensTheComposerWithNoWalletToSendFrom() = withIsolatedAppState {
        assertFalse(app.canBeginSend)
        app.beginSend()
        assertFalse(app.sendFlow.isPresented)

        app.sendFlow.storedSends = StoredSends(
            sends = emptyList(),
            unreadable = listOf(
                UnreadableSend(id = "unreadable", walletId = null, chainId = null, holdsReservations = true, canDiscard = true),
            ),
        )
        assertTrue(app.canBeginSend)
        app.beginSend()
        assertTrue(app.sendFlow.isPresented)
        assertEquals("", app.sendFlow.walletId)
        app.cancelSend()
    }
}
