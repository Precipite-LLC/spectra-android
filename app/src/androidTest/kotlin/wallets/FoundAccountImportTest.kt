package com.precipite.spectra.wallets

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.DerivationProfile
import uniffi.spectra_core.FundsFinderCandidate
import uniffi.spectra_core.TonWalletVersion
import uniffi.spectra_core.WalletSetupMethod
import uniffi.spectra_core.generateSeedPhrase

/**
 * An account a funds scan found is imported from its phrase and passphrase
 * exactly as they were scanned, deriving as it was found: by the single
 * import, by Import All, and by choosing it in the import's own list.
 */
@RunWith(AndroidJUnit4::class)
class FoundAccountImportTest {
    /** Carried as typed, surrounding spaces included: a trimmed one derives a different wallet. */
    private val passphrase = " correct horse "

    private fun words(chain: Chain, count: UInt): List<String> = generateSeedPhrase(chain, count).split(" ")

    private fun candidate(chain: Chain, profile: DerivationProfile?, account: UInt, version: TonWalletVersion? = null) =
        FundsFinderCandidate(
            chainId = chain, profile = profile, account = account, tonWalletVersion = version,
            derivationPath = "", address = "address",
        )

    @Test
    fun theSingleImportOpensOnTheFoundAccount() {
        val words = words(Chain.BITCOIN, 12u)
        val draft = WalletImportDraft()
        draft.configure(candidate(Chain.BITCOIN, DerivationProfile.TAPROOT, 2u), words, passphrase)
        assertEquals(WalletSetupMethod.IMPORT_PHRASE, draft.method)
        val commit = checkNotNull(draft.importCommit(name = ""))
        assertEquals(Chain.BITCOIN, commit.request.chain)
        assertEquals(words.joinToString(" "), commit.seedPhrase)
        assertEquals(passphrase, commit.derivationOverrides.passphrase)
        assertEquals("m/86'/0'/2'/0/0", commit.derivationPath)
        assertNull(commit.password)
    }

    @Test
    fun importAllSealsEachFoundAccountWithItsPassword() {
        val words = words(Chain.BITCOIN, 12u)
        val found = candidate(Chain.BITCOIN, DerivationProfile.NATIVE_SEG_WIT, 1u)
        val sealed = checkNotNull(WalletImportDraft.importCommit(found, words, passphrase, "a long enough password"))
        assertEquals("a long enough password", sealed.password)
        assertEquals("", sealed.request.walletName)
        assertEquals(words.joinToString(" "), sealed.seedPhrase)
        assertEquals(passphrase, sealed.derivationOverrides.passphrase)
        assertEquals("m/84'/0'/1'/0/0", sealed.derivationPath)
        assertNull(WalletImportDraft.importCommit(found, words, passphrase, "")?.password)
    }

    /** A network that derives without a path keeps the derivation its import starts with. */
    @Test
    fun aPathlessAccountKeepsTheNetworksDerivation() {
        val words = words(Chain.MONERO, 25u)
        val draft = WalletImportDraft()
        draft.configure(candidate(Chain.MONERO, null, 0u), words, "")
        assertEquals(words, draft.seedPhraseWords)
        assertNull(draft.derivationProfile)
        assertNull(checkNotNull(draft.importCommit(name = "")).derivationPath)
    }

    /** Choosing a used account changes how the import derives and nothing else the form holds. */
    @Test
    fun choosingAUsedAccountKeepsTheRestOfTheForm() {
        val words = words(Chain.BITCOIN, 12u)
        val draft = WalletImportDraft()
        draft.configure(Chain.BITCOIN, WalletSetupMethod.IMPORT_PHRASE, upgrading = "watched")
        draft.seedEntry.load(words, words.size)
        draft.overridePassphrase = passphrase
        draft.walletName = "Savings"
        draft.customDerivationPath = "m/84'/0'/9'/0/0"
        assertTrue(draft.derive(candidate(Chain.BITCOIN, DerivationProfile.LEGACY, 1u)))
        assertEquals("", draft.customDerivationPath)
        assertEquals(words, draft.seedPhraseWords)
        assertEquals(passphrase, draft.overridePassphrase)
        assertEquals("Savings", draft.walletName)
        assertEquals("watched", draft.upgradeWalletId)
        assertEquals("m/44'/0'/1'/0/0", draft.importCommit(name = "")?.derivationPath)
        assertFalse(
            "An account with neither a path nor a wallet version is not a choice",
            draft.derive(candidate(Chain.BITCOIN, null, 0u)),
        )
        assertEquals(DerivationProfile.LEGACY, draft.derivationProfile)
    }

    @Test
    fun aTonAccountIsImportedAtTheWalletVersionItWasFoundAt() {
        val draft = WalletImportDraft()
        draft.configure(candidate(Chain.TON, null, 0u, TonWalletVersion.V4R2), words(Chain.TON, 24u), "")
        assertEquals(TonWalletVersion.V4R2, draft.importCommit(name = "")?.tonWalletVersion)
    }
}
