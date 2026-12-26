package com.precipite.spectra.wallets

import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.spectra_core.WalletSetupMethod

/** A new phrase is verified straight after it is written down; the name and the password share the last page. */
class SetupFlowTest {
    @Test
    fun eachMethodWalksItsOwnPages() {
        for (method in WalletSetupMethod.entries) {
            val first = when (method) {
                WalletSetupMethod.CREATE_PHRASE -> listOf(WalletSetupPage.SEED_PHRASE, WalletSetupPage.BACKUP_VERIFICATION)
                WalletSetupMethod.IMPORT_PHRASE, WalletSetupMethod.IMPORT_PRIVATE_KEY -> listOf(WalletSetupPage.SEED_PHRASE)
                WalletSetupMethod.WATCH_ADDRESSES, WalletSetupMethod.WATCH_ACCOUNT_XPUB,
                WalletSetupMethod.WATCH_VIEW_KEY, WalletSetupMethod.WATCH_MULTISIG,
                -> listOf(WalletSetupPage.WATCH_ADDRESSES)
            }
            assertEquals(method.name, first + WalletSetupPage.WALLET_NAME, SetupFlow.forMethod(method).pages)
        }
    }
}
