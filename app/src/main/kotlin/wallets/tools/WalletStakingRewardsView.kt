package com.precipite.spectra.wallets.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.LocalNavigator
import com.precipite.spectra.app.Route
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraLabel
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.wallets.title
import uniffi.spectra_core.StakingRewards
import uniffi.spectra_core.WalletAction
import uniffi.spectra_core.WalletOperation
import uniffi.spectra_core.WalletState

/** Claiming what a Babylon Genesis account's Bitcoin stakes have earned. */
internal data class ClaimStakingRewardsRoute(val walletId: String) : Route

/**
 * What the Bitcoin stakes registered from this Babylon Genesis account have
 * earned, as core reads it from a node; and claiming it: core builds the
 * claim as a send, and its page signs and broadcasts it through the same
 * stages.
 */
@Composable
internal fun WalletStakingRewardsView(wallet: WalletState) {
    val app = LocalAppState.current
    val navigator = LocalNavigator.current
    val rewards = remember(wallet.id) { ToolRead<StakingRewards>() }
    suspend fun load() = rewards.load { app.bridge.ready().walletStakingRewards(wallet.id) }
    LaunchedEffect(wallet.id) { load() }

    SpectraPage(title = WalletAction.STAKING_REWARDS.title, onRefresh = { load() }) {
        ToolReadSections(rewards) { read ->
            ToolSection(
                footer = AppLocalization.string(
                    "What the Bitcoin stakes registered from this account have earned in BABY and it has not claimed.",
                ),
            ) {
                SpectraValueRow(
                    label = AppLocalization.string("Rewards"),
                    value = app.amounts.formattedNativeAmount(read.rewards, wallet.chainId),
                )
                if (read.claimable) {
                    ToolRowButton(
                        text = AppLocalization.string("Claim Rewards"),
                        onClick = { navigator.push(ClaimStakingRewardsRoute(wallet.id)) },
                    )
                }
            }
            read.paidElsewhere?.let { address ->
                ToolSection {
                    SpectraLabel(
                        text = AppLocalization.format(
                            "This account's rewards go to %@, not to this wallet, so Spectra does not claim them.",
                            address,
                        ),
                        icon = Icons.Outlined.WarningAmber,
                        color = MaterialTheme.colorScheme.onSurface,
                        iconColor = SpectraColors.semantic.warning,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

/** Building, signing and broadcasting one claim. */
@Composable
internal fun ClaimStakingRewardsView(wallet: WalletState) {
    val app = LocalAppState.current
    WalletOperationPage(
        wallet = wallet,
        title = AppLocalization.string("Claim Rewards"),
        authenticationReason = AppLocalization.format("Authenticate to claim the rewards of %@", wallet.name),
        submittedText = AppLocalization.string("Submitted. The rewards arrive once it confirms."),
        build = { app.bridge.ready().buildStakingRewardClaim(wallet.id) },
    ) { artifact ->
        ToolSection(
            footer = AppLocalization.string(
                "The network pays everything the account has earned by the time this confirms. The network fee comes out of its balance.",
            ),
        ) {
            val claim = artifact?.operation as? WalletOperation.ClaimStakingRewards
            if (claim != null) {
                SpectraValueRow(
                    label = AppLocalization.string("Rewards"),
                    value = app.amounts.formattedNativeAmount(claim.rewards, wallet.chainId),
                )
            }
        }
    }
}
