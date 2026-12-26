package com.precipite.spectra.models

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.components.ChainPickerFilter
import com.precipite.spectra.components.ChainPickerOrder
import com.precipite.spectra.components.ChainSelectionDescriptor
import com.precipite.spectra.components.picked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.AssetHolding
import uniffi.spectra_core.CatalogColor
import uniffi.spectra_core.Chain
import uniffi.spectra_core.TokenStandard
import uniffi.spectra_core.TransactionKind
import uniffi.spectra_core.listAllBuiltinTokenDeployments

/** Names, colours and artwork follow core's catalog, never a name or a ticker a token gives itself. */
@RunWith(AndroidJUnit4::class)
class PresentationCatalogTest {
    /**
     * With test networks hidden, a search shows one only when it finds
     * nothing else: a test network asked for by name is the answer.
     */
    @Test
    fun aSearchShowsATestNetworkOnlyWhenItFindsNothingElse() {
        val rows = ChainSelectionDescriptor.popularOrder()
        fun found(query: String) = rows
            .picked(ChainPickerFilter.ALL, query, ChainPickerOrder.POPULAR, showsTestNetworks = false)
            .map { it.chain }
        assertTrue(Chain.PEERCOIN in found("Peercoin"))
        assertFalse(Chain.PEERCOIN_TESTNET in found("Peercoin"))
        assertEquals(listOf(Chain.ETHEREUM_SEPOLIA), found("Ethereum Sepolia"))
    }

    @Test
    fun aCoinsColourFollowsItsDeployment() {
        for (token in listAllBuiltinTokenDeployments()) {
            val color = token.color ?: continue
            assertEquals(token.deploymentId, color.color, AssetPresentationCatalog.color(token.deploymentId))
        }
        val ethereum = checkNotNull(Chain.ETHEREUM.entry)
        assertEquals(ethereum.color.color, AssetPresentationCatalog.color(ethereum.nativeDeploymentId))
        assertEquals(CatalogColor.GRAY.color, AssetPresentationCatalog.color("ethereum:erc-20:0xnot-in-the-catalog"))
    }

    /** A custom contract cannot borrow USDC's mark by copying its symbol: it draws its letter. */
    @Test
    fun anUnknownContractHasNoArtwork() {
        val unknown = AssetHolding(
            id = "ethereum:erc-20:0xdead", name = "USD Coin", symbol = "USDC", coingeckoId = "usd-coin",
            chainId = Chain.ETHEREUM, tokenStandard = TokenStandard.ERC20, contractAddress = "0xdead", amount = "0",
        )
        assertEquals("", unknown.artworkName)
    }

    /** A network's own coin has its name, so naming the pair always would read "Solana on Solana". */
    @Test
    fun aTransactionNamesItsNetworkOnlyWhenItIsNotTheAsset() {
        fun subtitle(asset: String, chain: Chain) =
            transactionRecord(TransactionKind.RECEIVE, asset, symbol = "SOL", chain = chain, amount = "0.1").subtitleText
        fun inWallet(asset: String) = AppLocalization.format("common.transactionSubtitleFormat", asset, "Main Wallet")
        fun onChain(asset: String, chain: Chain) = AppLocalization.format("common.assetOnChainFormat", asset, chain.displayName)

        assertEquals(inWallet("Solana"), subtitle("Solana", Chain.SOLANA))
        assertEquals(inWallet("solana"), subtitle("solana", Chain.SOLANA))
        assertEquals(inWallet(onChain("USD Coin", Chain.SOLANA)), subtitle("USD Coin", Chain.SOLANA))
        assertEquals(inWallet(onChain("Bitcoin", Chain.BITCOIN_TESTNET4)), subtitle("Bitcoin", Chain.BITCOIN_TESTNET4))
    }
}
