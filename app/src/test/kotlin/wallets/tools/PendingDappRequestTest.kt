package com.precipite.spectra.wallets.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uniffi.spectra_core.DappApproval
import uniffi.spectra_core.DappApprovalRequest
import uniffi.spectra_core.DappGenesisReview
import uniffi.spectra_core.DappGenesisWallet

/** An approval goes to core with the digest of what the user picked, signed by the wallet it names. */
class PendingDappRequestTest {
    private fun pending(request: DappApprovalRequest) = PendingDappRequest(
        order = 0,
        origin = "https://app.example",
        request = "{}",
        approval = DappApproval(request = request, digest = "request", signs = true),
        reply = {},
    )

    @Test
    fun aGenesisConnectionIsApprovedForTheWalletPicked() {
        val savings = DappGenesisWallet(walletId = "2", name = "Savings", address = "bbn1b", digest = "savings")
        val request = pending(
            DappApprovalRequest.ConnectGenesis(
                listOf(DappGenesisWallet(walletId = "1", name = "Rewards", address = "bbn1a", digest = "rewards"), savings),
            ),
        )
        assertEquals("The first until the user picks", "rewards", request.digest)
        assertEquals("1", request.signingWalletId)
        request.genesisWallet = savings
        assertEquals("savings", request.digest)
        assertEquals("2", request.signingWalletId)
    }

    @Test
    fun aGenesisTransactionIsSignedByTheWalletItsReviewNames() {
        val review = DappGenesisReview(
            walletId = "3", walletName = "Rewards", address = "bbn1a", fee = "0.004", memo = null, messages = emptyList(),
        )
        val request = pending(DappApprovalRequest.SignGenesis(review))
        assertEquals("request", request.digest)
        assertEquals("3", request.signingWalletId)
    }

    @Test
    fun anyOtherRequestIsTheBrowsersWallets() {
        val request = pending(DappApprovalRequest.ConnectGovernance)
        assertEquals("request", request.digest)
        assertNull(request.signingWalletId)
    }
}
