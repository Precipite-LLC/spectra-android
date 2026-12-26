package com.precipite.spectra.wallets

import com.precipite.spectra.models.DisplayedError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a submit answers touches only the form that submitted it, and closing a form drops its secrets. */
@OptIn(ExperimentalCoroutinesApi::class)
class WalletImportSessionTest {
    @Test
    fun anOldSuccessCannotCloseOrClearANewForm() = runTest {
        val session = WalletImportSession()
        session.begin { it.walletName = "old" }
        val oldGate = CompletableDeferred<Unit>()
        val newGate = CompletableDeferred<Unit>()
        var committed = false
        val old = async {
            session.submit {
                oldGate.await()
                committed = true
                "old notice"
            }
        }
        runCurrent()
        session.close()
        session.begin { it.walletName = "new" }
        val current = async {
            session.submit {
                newGate.await()
                "new notice"
            }
        }
        runCurrent()
        oldGate.complete(Unit)
        assertFalse(old.await())
        assertTrue("Closing a form does not erase a core commit", committed)
        assertTrue(session.isPresented)
        assertTrue("The old submit's end does not free the new one", session.isBusy)
        assertEquals("new", session.draft.walletName)
        assertNull(session.error)
        newGate.complete(Unit)
        assertTrue(current.await())
        assertFalse(session.isPresented)
        assertFalse(session.isBusy)
        assertEquals("new notice", session.error)
        assertEquals("", session.draft.walletName)
    }

    @Test
    fun anOldFailureCannotOverwriteANewError() = runTest {
        val session = WalletImportSession()
        session.begin { }
        val gate = CompletableDeferred<Unit>()
        val old = async {
            session.submit {
                gate.await()
                throw DisplayedError("obsolete")
            }
        }
        runCurrent()
        session.close()
        session.begin { it.walletName = "new" }
        session.error = "current error"
        gate.complete(Unit)
        assertFalse(old.await())
        assertEquals("current error", session.error)
        assertEquals("new", session.draft.walletName)
        assertTrue(session.isPresented)
    }

    @Test
    fun aFailureKeepsTheFormForRetryAndClosingDropsItsSecrets() = runTest {
        val session = WalletImportSession()
        session.begin {
            it.walletName = "retry"
            it.overridePassphrase = "sensitive passphrase"
            it.privateKeyInput = "sensitive key"
        }
        assertFalse(session.submit { throw DisplayedError("failure") })
        assertEquals("failure", session.error)
        assertTrue(session.isPresented)
        assertFalse(session.isBusy)
        assertEquals("retry", session.draft.walletName)
        assertEquals("sensitive key", session.draft.privateKeyInput)
        session.close()
        assertEquals("", session.draft.overridePassphrase)
        assertEquals("", session.draft.privateKeyInput)
    }
}
