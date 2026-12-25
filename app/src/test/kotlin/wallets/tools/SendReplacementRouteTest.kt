package com.precipite.spectra.wallets.tools

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import uniffi.spectra_core.Chain
import uniffi.spectra_core.ReplaceableSend
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.SendArtifactReview
import uniffi.spectra_core.SendStage

/** A replacement core prices is built at the send's nonce where it has one, and of its coins elsewhere. */
class SendReplacementRouteTest {
    private val built = SendArtifact(
        id = "replacement", revision = 0uL, stage = SendStage.PREPARED, walletId = "wallet",
        chainId = Chain.FILECOIN, sender = "sender", recipient = "sender", memo = null, amount = "0",
        additionalPayments = emptyList(), asset = "FIL", symbol = "FIL", staking = null, operation = null,
        createdAt = 0.0, reviewDigest = "digest",
        review = SendArtifactReview(warnings = emptyList(), staking = null, transferTerms = null),
        preparedFields = emptyList(), signingPayloadHex = "", signedPayload = null, transactionHash = null,
        attempts = emptyList(), selectedEndpoints = emptyList(),
    )

    private fun pending(chain: Chain, nonce: Long?) = ReplaceableSend(
        transactionId = "send", walletId = "wallet", chainId = chain, symbol = chain.name, toAddress = "recipient",
        amount = "1", transactionHash = "hash", recordedNonce = nonce, canSpeedUp = nonce != null,
        feeRate = null, corePriced = true,
    )

    /** Which of core's builds the page asks for. */
    private suspend fun asked(route: SendReplacementRoute): List<String> {
        val calls = mutableListOf<String>()
        route.build(
            atNonce = { id, cancel ->
                calls += "at the nonce of $id, cancel $cancel"
                built
            },
            spendingItsCoins = { id ->
                calls += "spending the coins of $id"
                built
            },
        )
        return calls
    }

    @Test
    fun aSendIsReplacedByWhatHoldsItsPlace() = runTest {
        val filecoin = pending(Chain.FILECOIN, nonce = 0)
        assertEquals(listOf("at the nonce of send, cancel false"), asked(SendReplacementRoute(filecoin, cancel = false)))
        assertEquals(listOf("at the nonce of send, cancel true"), asked(SendReplacementRoute(filecoin, cancel = true)))
        val dogecoin = pending(Chain.DOGECOIN, nonce = null)
        assertEquals(listOf("spending the coins of send"), asked(SendReplacementRoute(dogecoin, cancel = true)))
    }
}
