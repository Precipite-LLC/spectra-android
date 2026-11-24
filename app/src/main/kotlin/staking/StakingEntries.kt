package com.precipite.spectra.staking

import androidx.navigation3.runtime.EntryProviderScope
import com.precipite.spectra.app.Route
import com.precipite.spectra.app.Routes
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.wallets.tools.WithWallet

/** A wallet's staking page. Its validator list and confirmations are drawn over it, not pushed. */
fun EntryProviderScope<Route>.stakingEntries() {
    entry<Routes.WalletStaking> { route ->
        WithWallet(route.walletId, AppLocalization.string("Staking")) { WalletStakingView(it) }
    }
}
