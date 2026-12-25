package com.precipite.spectra.wallets.tools

import androidx.compose.runtime.Composable
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.Route
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.displayName
import uniffi.spectra_core.ReplaceableSend
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.WalletState

/** Speeding up or cancelling the pending send [pending] at the fee core sets. */
internal data class SendReplacementRoute(val pending: ReplaceableSend, val cancel: Boolean) : Route {
    /**
     * Core's build of the replacement: at the send's nonce where it has one,
     * else the cancel that spends its coins.
     */
    suspend fun build(
        atNonce: suspend (transactionId: String, cancel: Boolean) -> SendArtifact,
        spendingItsCoins: suspend (transactionId: String) -> SendArtifact,
    ): SendArtifact =
        if (pending.recordedNonce != null) atNonce(pending.transactionId, cancel) else spendingItsCoins(pending.transactionId)
}

/**
 * A replacement core prices, so nothing is asked for: on Filecoin and
 * Starknet a second transaction at the send's nonce, elsewhere the cancel
 * that spends the send's coins back to the wallet. Core builds it as the page
 * opens; it is signed and broadcast through the stages.
 */
@Composable
internal fun SendReplacementView(wallet: WalletState, route: SendReplacementRoute) {
    val app = LocalAppState.current
    WalletOperationPage(
        wallet = wallet,
        title = AppLocalization.string(if (route.cancel) "Cancel This Transaction" else "Speed Up This Transaction"),
        authenticationReason = AppLocalization.string("Authorize transaction signing"),
        submittedText = AppLocalization.format("Waiting for %@ to confirm this send.", wallet.chainId.displayName),
        build = {
            route.build(
                atNonce = { id, cancel -> app.bridge.ready().buildNonceReplacement(id, cancel) },
                spendingItsCoins = { id -> app.bridge.ready().buildSendCancel(id) },
            )
        },
    ) { artifact -> if (artifact != null) BuiltPaymentSummary(artifact) }
}
