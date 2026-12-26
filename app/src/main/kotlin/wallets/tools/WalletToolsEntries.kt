package com.precipite.spectra.wallets.tools

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope
import com.precipite.spectra.app.Route
import com.precipite.spectra.app.Routes
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.wallets.title
import uniffi.spectra_core.WalletAction
import uniffi.spectra_core.WalletState

/**
 * A wallet's tool pages, one per tool action, and the pages they open: each
 * transaction a tool builds, a multisig session, and the dapp browser. A
 * pending send's replacement opens from its transaction's page.
 */
fun EntryProviderScope<Route>.walletToolsEntries() {
    entry<Routes.WalletTool> { route ->
        WithWallet(route.walletId, route.action.title) { wallet -> WalletToolPage(wallet, route.action) }
    }
    entry<DeleteAccessKeyRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Delete Key")) { DeleteAccessKeyView(it, route.key) }
    }
    entry<RevokeApprovalRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Revoke Approval")) { RevokeApprovalView(it, route.approval) }
    }
    entry<MergeCoinsRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Merge Coins")) { MergeCoinsView(it, route.type) }
    }
    entry<MultisigSessionRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Multisig Transaction")) {
            MultisigSessionView(route.account, route.session)
        }
    }
    entry<ChangeSignersRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Change Signers")) { wallet ->
            route.account.signerRules?.let { ChangeSignersView(wallet, route, it) }
        }
    }
    entry<SafeExecutionRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Execute Transaction")) { SafeExecutionView(it, route) }
    }
    entry<MultisigCancellationRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Cancel Transfer")) { MultisigCancellationView(it, route) }
    }
    entry<ClaimStakingRewardsRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Claim Rewards")) { ClaimStakingRewardsView(it) }
    }
    entry<MwebTransactionRoute> { route ->
        WithWallet(route.walletId, WalletAction.MWEB_FUNDS.title) { MwebTransactionView(it, route.flow) }
    }
    entry<ShieldedTransactionRoute> { route ->
        WithWallet(route.walletId, WalletAction.SHIELDED_FUNDS.title) { ShieldedTransactionView(it, route.flow) }
    }
    entry<CloseAccountRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Close Account")) { CloseAccountView(it) }
    }
    entry<SafeDeploymentRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Deploy Safe")) { SafeDeploymentView(it, route) }
    }
    entry<InscribeBrc20Route> { route ->
        WithWallet(route.walletId, AppLocalization.string("Inscribe a Transfer")) { InscribeBrc20View(it) }
    }
    entry<TakeBackBrc20Route> { route ->
        WithWallet(route.walletId, AppLocalization.string("Take Back a First Payment")) { TakeBackBrc20View(it) }
    }
    entry<MoveBrc20Route> { route ->
        val title = AppLocalization.string(if (route.cancels) "Cancel Transfer" else "Send BRC-20 Tokens")
        WithWallet(route.walletId, title) { MoveBrc20View(it, route) }
    }
    entry<SendNftRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Send NFT")) { SendNftView(it, route.nft) }
    }
    entry<BitcoinReplacementRoute> { route ->
        val title = AppLocalization.string(if (route.cancel) "Cancel This Transaction" else "Speed Up This Transaction")
        WithWallet(route.walletId, title) { BitcoinReplacementView(it, route) }
    }
    entry<SendReplacementRoute> { route ->
        val title = AppLocalization.string(if (route.cancel) "Cancel This Transaction" else "Speed Up This Transaction")
        WithWallet(route.pending.walletId, title) { SendReplacementView(it, route) }
    }
    entry<ChildPaysForParentRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Speed Up With a Child Transaction")) {
            ChildPaysForParentView(it, route.coin)
        }
    }
    entry<DappBrowserRoute> { route ->
        WithWallet(route.walletId, WalletAction.DAPPS.title) { DappBrowserView(it, route.url) }
    }
    entry<CloseTokenAccountsRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Close Token Accounts")) { CloseTokenAccountsView(it) }
    }
    entry<RefundTokenStorageRoute> { route ->
        WithWallet(route.walletId, AppLocalization.string("Get Deposit Back")) { RefundTokenStorageView(it, route.deposit) }
    }
    entry<TrustLineChangeRoute> { route ->
        val title = AppLocalization.string(if (route.remove) "Remove Trust Line" else "Trust Asset")
        WithWallet(route.walletId, title) { TrustLineChangeView(it, route.asset, route.remove) }
    }
}

/** The page a wallet's tool action opens. */
@Composable
private fun WalletToolPage(wallet: WalletState, action: WalletAction) {
    when (action) {
        WalletAction.MULTISIG -> WalletMultisigView(wallet)
        WalletAction.STAKING_REWARDS -> WalletStakingRewardsView(wallet)
        WalletAction.SCAN_BLOCKS -> WalletBlockScanView(wallet)
        WalletAction.IMPORT_KEY_IMAGES -> MoneroKeyImagesView(wallet)
        WalletAction.PROOFS -> MoneroProofsView(wallet)
        WalletAction.COINS -> WalletCoinsView(wallet)
        WalletAction.HELD_TOKENS -> WalletHeldTokensView(wallet)
        WalletAction.TOKEN_APPROVALS -> WalletApprovalsView(wallet)
        WalletAction.NFTS -> WalletNftsView(wallet)
        WalletAction.BRC20_TRANSFERS -> WalletBrc20View(wallet)
        WalletAction.DAPPS -> WalletDappsView(wallet)
        WalletAction.DEPLOY_SAFE -> WalletDeploySafeView(wallet)
        WalletAction.SHIELDED_FUNDS -> WalletShieldedFundsView(wallet)
        WalletAction.MWEB_FUNDS -> WalletMwebFundsView(wallet)
        WalletAction.NETWORK_ACCOUNT -> WalletNetworkAccountView(wallet)
        WalletAction.ACCESS_KEYS -> WalletAccessKeysView(wallet)
        WalletAction.TOKEN_STORAGE -> WalletTokenStorageView(wallet)
        WalletAction.COIN_OBJECTS -> WalletCoinObjectsView(wallet)
        WalletAction.TOKEN_ACCOUNTS -> WalletTokenAccountsView(wallet)
        WalletAction.TRUST_LINES -> WalletTrustLinesView(wallet)
        WalletAction.SIGN_MESSAGE, WalletAction.VERIFY_MESSAGE ->
            WalletMessageView(wallet, canSign = action == WalletAction.SIGN_MESSAGE)
        // Not a tool: each of these has its own route or happens in place on
        // the wallet's page, which never opens one here. Drawn empty, as the
        // Apple app draws them.
        WalletAction.SEND, WalletAction.RECEIVE, WalletAction.HISTORY, WalletAction.OPEN_IN_EXPLORER,
        WalletAction.ADD_KEYS, WalletAction.STAKE, WalletAction.GET_TEST_COINS, WalletAction.ADD_TO_NETWORK,
        WalletAction.RENAME, WalletAction.REVEAL_PHRASE, WalletAction.REVEAL_PASSPHRASE, WalletAction.EXPORT_KEYS,
        WalletAction.DELETE,
        -> SpectraPage(title = action.title) {}
    }
}
