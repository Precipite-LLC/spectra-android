package com.precipite.spectra.wallets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.spectra_core.Chain
import uniffi.spectra_core.UnreadableWallet
import uniffi.spectra_core.WalletSigning

/** Resetting a store that cannot be read, and what its page says is lost. */
class UnreadableStoreTest {
    @Test
    fun aCompleteListIsDiscardedAfterOneQuestion() {
        val reset = UnreadableStoreReset()
        assertNull("Nothing was asked", reset.confirm(UnreadableStoreReset.Question.DELETE, complete = true))
        reset.ask()
        assertEquals(false, reset.confirm(UnreadableStoreReset.Question.DELETE, complete = true))
        assertNull(reset.question)
    }

    @Test
    fun unlistedWalletsAreGivenUpOnlyBySecondConfirmation() {
        val reset = UnreadableStoreReset()
        reset.ask()
        assertNull(reset.confirm(UnreadableStoreReset.Question.DELETE, complete = false))
        assertEquals(UnreadableStoreReset.Question.UNLISTED, reset.question)
        assertNull(
            "A second tap on the first question does not answer the second",
            reset.confirm(UnreadableStoreReset.Question.DELETE, complete = false),
        )
        assertEquals(true, reset.confirm(UnreadableStoreReset.Question.UNLISTED, complete = false))
        assertNull(reset.question)

        reset.ask()
        reset.confirm(UnreadableStoreReset.Question.DELETE, complete = false)
        reset.dismiss()
        assertNull(reset.confirm(UnreadableStoreReset.Question.UNLISTED, complete = false))
    }

    /** A lost path is told from none by the network, which goes with it. */
    @Test
    fun aPhraseWalletsPathIsLostOnlyWithItsRow() {
        val phrase = WalletSigning.SeedPhrase(passwordProtected = false)
        assertTrue(wallet(phrase, chain = null, path = null).hasLostPath)
        assertFalse(wallet(phrase, chain = Chain.MONERO, path = null).hasLostPath)
        assertFalse(wallet(phrase, chain = null, path = "m/44'/60'/0'/0/0").hasLostPath)
        assertFalse(wallet(WalletSigning.PrivateKey(passwordProtected = false), chain = null, path = null).hasLostPath)
        assertFalse(wallet(WalletSigning.WatchOnly, chain = null, path = null).hasLostPath)
    }

    private fun wallet(signing: WalletSigning, chain: Chain?, path: String?) = UnreadableWallet(
        id = "wallet", name = null, chainId = chain, address = null, derivationPath = path, signing = signing,
        hasPassphrase = false,
    )
}
