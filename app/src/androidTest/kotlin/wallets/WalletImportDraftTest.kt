package com.precipite.spectra.wallets

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.DerivationProfile
import uniffi.spectra_core.WalletDerivationOverrides
import uniffi.spectra_core.WalletImportCommit
import uniffi.spectra_core.WalletImportKind
import uniffi.spectra_core.WalletSetupMethod

/**
 * The network and the method are chosen before the form opens; the draft then
 * asks for, and imports, what that method takes on that network and nothing
 * else.
 */
@RunWith(AndroidJUnit4::class)
class WalletImportDraftTest {
    private val bitcoinAddress = "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4"

    private fun draft(chain: Chain, method: WalletSetupMethod) = WalletImportDraft().apply { configure(chain, method) }

    private fun WalletImportDraft.commit(): WalletImportCommit = checkNotNull(importCommit(name = ""))

    /** A created phrase is imported only once its backup quiz is answered; a restored one has no quiz. */
    @Test
    fun onlyACreatedPhraseNeedsItsBackupQuiz() {
        val draft = WalletImportDraft()
        draft.chain = Chain.ETHEREUM
        draft.seedEntry.paste("abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about")
        assertTrue(draft.canImportWallet)
        draft.mode = WalletDraftMode.Setup(WalletSetupMethod.CREATE_PHRASE)
        assertFalse(draft.canImportWallet)
        draft.backupVerificationWordIndices = listOf(0, 5, 11)
        draft.backupVerificationEntries = listOf("abandon", "abandon", "about")
        assertTrue(draft.canImportWallet)
        draft.updateBackupVerificationEntry(2, "abandon")
        assertFalse(draft.canImportWallet)
    }

    @Test
    fun aWatchImportCarriesOnlyItsMethodsField() {
        val draft = draft(Chain.BITCOIN, WalletSetupMethod.WATCH_ACCOUNT_XPUB)
        draft.watchOnlyInput = bitcoinAddress
        draft.accountXpubInput = "  xpub123  "
        assertEquals(WalletImportKind.WatchAccountXpub("xpub123"), draft.importKind)
        draft.configure(Chain.BITCOIN, WalletSetupMethod.WATCH_ADDRESSES)
        draft.watchOnlyInput = "$bitcoinAddress\n\n"
        assertEquals(WalletImportKind.WatchAddresses(listOf(bitcoinAddress)), draft.importKind)
        assertTrue(draft.canImportWallet)
        draft.configure(Chain.BITCOIN, WalletSetupMethod.WATCH_MULTISIG)
        assertFalse(draft.canImportWallet)
        draft.descriptorInput = "\n wsh(sortedmulti(2,…)) \n"
        assertEquals(WalletImportKind.WatchMultisig("wsh(sortedmulti(2,…))"), draft.importKind)
        assertTrue(draft.canImportWallet)
        draft.configure(Chain.ETHEREUM, WalletSetupMethod.IMPORT_PRIVATE_KEY)
        assertEquals(WalletImportKind.PrivateKey, draft.importKind)
    }

    /**
     * Monero's view key is watched with its wallet's address, from a height
     * that must be a block number. A Zcash viewing key names its own
     * addresses: one typed beside it goes nowhere.
     */
    @Test
    fun aViewKeyGoesWithAnAddressOnlyWhereTheNetworkTakesOne() {
        val draft = draft(Chain.MONERO, WalletSetupMethod.WATCH_VIEW_KEY)
        draft.watchOnlyInput = " 48ZFs… "
        assertFalse(draft.canImportWallet)
        draft.viewKeyInput = " ab5e… "
        assertEquals(WalletImportKind.WatchViewKey("48ZFs…", "ab5e…"), draft.importKind)
        assertTrue(draft.canImportWallet)
        draft.restoreHeightInput = "12a"
        assertFalse(draft.canImportWallet)
        draft.restoreHeightInput = "3000000"
        assertEquals(3_000_000uL, draft.commit().restoreHeight)
        draft.configure(Chain.ZCASH, WalletSetupMethod.WATCH_VIEW_KEY)
        draft.watchOnlyInput = "t1…"
        draft.viewKeyInput = " uview1… "
        assertEquals(WalletImportKind.WatchViewKey(null, "uview1…"), draft.importKind)
        assertTrue(draft.canImportWallet)
    }

    /**
     * A phrase derives along the network's first profile at account 0 unless
     * another is chosen; a custom path replaces both; a network that derives
     * without a path, and a private key, send none.
     */
    @Test
    fun theCommitCarriesTheChosenProfileAndAccount() {
        val draft = draft(Chain.BITCOIN, WalletSetupMethod.IMPORT_PHRASE)
        assertEquals("m/84'/0'/0'/0/0", draft.commit().derivationPath)
        draft.derivationProfile = DerivationProfile.TAPROOT
        draft.derivationAccount = 2u
        assertEquals("m/86'/0'/2'/0/0", draft.commit().derivationPath)
        draft.customDerivationPath = "m/84'/0'/9'/0/0"
        assertEquals("m/84'/0'/9'/0/0", draft.commit().derivationPath)
        draft.configure(Chain.MONERO, WalletSetupMethod.IMPORT_PHRASE)
        assertTrue(draft.derivationProfiles.isEmpty())
        assertNull(draft.commit().derivationPath)
        draft.configure(Chain.ETHEREUM, WalletSetupMethod.IMPORT_PRIVATE_KEY)
        assertNull(draft.commit().derivationPath)
    }

    /** A preview derives only once there is something to derive from, and never carries the password. */
    @Test
    fun thePreviewWaitsForACompleteSecretAndLeavesThePasswordOut() {
        val draft = draft(Chain.ETHEREUM, WalletSetupMethod.IMPORT_PRIVATE_KEY)
        draft.walletPassword.setTextAndPlaceCursorAtEnd("a long enough password")
        assertNull(draft.previewCommit)
        draft.privateKeyInput = "4c0883a69102937d6231471b5dbb6204fe5129617082792ae468d01a3f362318"
        val preview = draft.previewCommit
        assertNotNull(preview)
        assertNull(preview?.password)
        assertEquals(draft.privateKeyInput, preview?.privateKey)
        draft.configure(Chain.BITCOIN, WalletSetupMethod.WATCH_ADDRESSES)
        assertNull(draft.previewCommit)
        draft.watchOnlyInput = bitcoinAddress
        assertEquals(WalletImportKind.WatchAddresses(listOf(bitcoinAddress)), draft.previewCommit?.request?.kind)
        draft.configure(Chain.SOLANA, WalletSetupMethod.CREATE_PHRASE)
        assertEquals(draft.seedPhrase, draft.previewCommit?.seedPhrase)
    }

    /** A NEAR key import asks for a named account and carries it; another network, and creating, send none. */
    @Test
    fun aNamedAccountIsAskedForOnlyWhereTheNetworkHasThem() {
        val draft = draft(Chain.NEAR, WalletSetupMethod.IMPORT_PRIVATE_KEY)
        assertTrue(draft.asksNamedAccount)
        draft.namedAccountInput = "alice.near"
        assertEquals("alice.near", draft.commit().namedAccount)
        draft.configure(Chain.NEAR, WalletSetupMethod.CREATE_PHRASE)
        assertFalse(draft.asksNamedAccount)
        draft.configure(Chain.ETHEREUM, WalletSetupMethod.IMPORT_PHRASE)
        draft.namedAccountInput = "alice.near"
        assertFalse(draft.asksNamedAccount)
        assertNull(draft.commit().namedAccount)
    }

    /** A passphrase or an HMAC key derives another wallet with a space more or less: both go to core as typed. */
    @Test
    fun aPassphraseAndAnHmacKeyKeepTheirSpaces() {
        val draft = draft(Chain.ETHEREUM, WalletSetupMethod.IMPORT_PHRASE)
        draft.overridePassphrase = " secret "
        draft.overrideHmacKey = " key "
        assertEquals(WalletDerivationOverrides(passphrase = " secret ", hmacKey = " key "), draft.resolvedDerivationOverrides)
    }

    /** Creating generates a phrase core accepts at the length chosen; clearing leaves the form on no network. */
    @Test
    fun creatingGeneratesAPhraseAtTheChosenLengthAndClearingLeavesNoNetwork() {
        val draft = draft(Chain.BITCOIN, WalletSetupMethod.CREATE_PHRASE)
        assertTrue(draft.isCreateMode)
        assertEquals(12, draft.seedPhraseWords.size)
        assertTrue(draft.seedEntry.verdict.isValid)
        draft.selectedSeedPhraseWordCount = 24
        assertEquals(24, draft.seedPhraseWords.size)
        assertTrue(draft.seedEntry.verdict.isValid)
        draft.clear()
        assertNull(draft.chain)
        assertTrue(draft.seedPhraseWords.isEmpty())
        assertFalse(draft.canImportWallet)
    }

    /**
     * Backing out of a form gives the next one a new draft and leaves the one
     * its pages still show as it was: a created phrase emptied under its grid
     * while the page leaves would be read past its end.
     */
    @Test
    fun closingLeavesTheShownDraftIntact() {
        val session = WalletImportSession()
        session.begin { it.configure(Chain.BITCOIN, WalletSetupMethod.CREATE_PHRASE) }
        val shown = session.draft
        val words = shown.seedPhraseWords
        assertEquals(12, words.size)
        session.close()
        assertNotSame(shown, session.draft)
        assertNull(session.draft.chain)
        assertTrue(session.draft.seedPhraseWords.isEmpty())
        assertEquals(Chain.BITCOIN, shown.chain)
        assertEquals(words, shown.seedPhraseWords)
    }
}
