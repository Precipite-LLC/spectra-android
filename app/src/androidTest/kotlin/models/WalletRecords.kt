package com.precipite.spectra.models

import uniffi.spectra_core.AssetHolding
import uniffi.spectra_core.Chain
import uniffi.spectra_core.WalletDerivationFlags
import uniffi.spectra_core.WalletSigning
import uniffi.spectra_core.WalletState

/** [chain]'s own coin as a wallet holds it, under the id core gives it. */
internal fun nativeHolding(chain: Chain, name: String, amount: String) = AssetHolding(
    id = checkNotNull(chain.entry).nativeDeploymentId, name = name, symbol = chain.coinSymbol, coingeckoId = "",
    chainId = chain, tokenStandard = null, contractAddress = null, amount = amount,
)

/** A wallet with every field a test does not name left empty. The app never builds one; core returns them. */
internal fun walletState(
    name: String,
    chain: Chain,
    address: String? = null,
    signing: WalletSigning = WalletSigning.WatchOnly,
    holdings: List<AssetHolding> = emptyList(),
) = WalletState(
    id = "wallet-$name", name = name, signing = signing, chainId = chain, includeInPortfolioTotal = true,
    address = address, xpub = null, derivationPath = null, derivationProfile = null,
    derivationFlags = WalletDerivationFlags(passphrase = false, hmacKey = false, uniformExpansion = false),
    holdings = holdings, restoreHeight = null, hiddenHoldings = emptyList(), icpPrincipal = null,
    nearAccountKey = null, multisigPolicy = null,
)
