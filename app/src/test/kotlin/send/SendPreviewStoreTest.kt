package com.precipite.spectra.send

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import uniffi.spectra_core.AssetHolding
import uniffi.spectra_core.Chain
import uniffi.spectra_core.OwnedSendPreview
import uniffi.spectra_core.SendFeeTerms
import uniffi.spectra_core.SendPreview
import uniffi.spectra_core.TokenStandard

/** A quote answers only for the wallet, the holding and the network it was made for. */
class SendPreviewStoreTest {
    private val sol = holding(id = "solana:native", chain = Chain.SOLANA)

    private fun holding(id: String, chain: Chain, standard: TokenStandard? = null, contract: String? = null) = AssetHolding(
        id = id, name = "Solana", symbol = "SOL", coingeckoId = "", chainId = chain,
        tokenStandard = standard, contractAddress = contract, amount = "1",
    )

    private val quote = OwnedSendPreview(
        walletId = "wallet", holdingKey = "solana:native", chainId = Chain.SOLANA, amount = "1",
        preview = SendPreview(
            estimatedNetworkFee = "0.000005", spendableBalance = "1", maxSendable = "0.999995",
            feeBasis = null, estimatedTransactionBytes = null, terms = SendFeeTerms.Flat,
        ),
        networkFeeValue = null, amountValue = null, shortcuts = mapOf(100u to "0.999994999"), recipient = null,
    )

    @Test
    fun aQuoteIsNotReusedForAnotherWalletHoldingOrNetwork() {
        val store = SendPreviewStore()
        store.apply(quote)
        assertEquals("0.999994999", store.quote("wallet", sol)?.shortcuts?.get(100u))
        assertNull(store.quote("another wallet", sol))
        assertNull(store.quote("wallet", holding("solana:spl:other", Chain.SOLANA, TokenStandard.SPL, "other")))
        assertNull(
            "A mainnet quote is none on a testnet, whatever the holding's key",
            store.quote("wallet", holding("solana:native", Chain.SOLANA_DEVNET)),
        )
        store.reset()
        assertNull(store.quote("wallet", sol))
    }
}
