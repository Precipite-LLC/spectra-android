package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraLabel
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.breakableAnywhere
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.models.AmountPresentation
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.coinSymbol
import uniffi.spectra_core.Chain
import uniffi.spectra_core.DappAnchor
import uniffi.spectra_core.DappBabylonAction
import uniffi.spectra_core.DappBabylonReview
import uniffi.spectra_core.DappDrepAction
import uniffi.spectra_core.DappDrepChange
import uniffi.spectra_core.DappGenesisMessage
import uniffi.spectra_core.DappGenesisReview
import uniffi.spectra_core.DappGovernanceItem
import uniffi.spectra_core.DappListedCoin
import uniffi.spectra_core.DappListingReview
import uniffi.spectra_core.DappProposalKind
import uniffi.spectra_core.DappProposalReview
import uniffi.spectra_core.DappVoteChoice
import uniffi.spectra_core.DappVoteReview

// What the requests of marketplaces, Babylon and Cardano's governance sites
// do, as core decoded each, for the dapp browser's approval pages.

/**
 * Coins offered for sale: what each carries, what it nets, and that the
 * signature sells it to whoever holds it for as long as the coin is unspent.
 */
@Composable
internal fun DappListingSections(origin: String, review: DappListingReview, chain: Chain) {
    val coins = { amount: String -> AmountPresentation.exactAmount(amount, chain.coinSymbol) }
    SiteSection(origin)
    ToolSection(footer = AppLocalization.string("Beyond the bitcoin the coins themselves hold.")) {
        SpectraValueRow(label = AppLocalization.string("You Receive"), value = coins(review.price))
    }
    review.coins.forEach { ListedCoinSection(it, chain) }
    ToolSection {
        Warning(
            AppLocalization.string(
                "Anyone who holds this signature can complete the sale at this price at any later time, until the coin is spent. To end the listing, spend the coin.",
            ),
        )
        if (review.unsignedInputs > 0u) {
            val inputs = review.unsignedInputs.toLong()
            Text(
                AppLocalization.formatCount("Leaves %lld inputs for others to sign.", inputs, inputs),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ListedCoinSection(coin: DappListedCoin, chain: Chain) {
    val coins = { amount: String -> AmountPresentation.exactAmount(amount, chain.coinSymbol) }
    ToolSection(title = AppLocalization.string("For Sale")) {
        coin.inscriptions.forEach { inscription ->
            Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
                AmountText(AppLocalization.format("Inscription #%@", inscription.number.toString()))
                if (inscription.contentType.isNotEmpty()) {
                    Text(inscription.contentType, style = MaterialTheme.typography.bodySmall, color = secondaryText)
                }
                WholeIdentifier(inscription.id, color = secondaryText, style = MaterialTheme.typography.labelSmall)
            }
        }
        if (coin.unnamedInscriptions > 0uL) {
            val unnamed = coin.unnamedInscriptions.toLong()
            Text(
                AppLocalization.formatCount("%lld more inscriptions the indexer does not name", unnamed, unnamed),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        coin.runes.forEach { rune ->
            Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
                AmountText(AmountPresentation.exactAmount(rune.amount, rune.symbol))
                Text(rune.name, style = MaterialTheme.typography.bodySmall, color = secondaryText)
            }
        }
        SpectraValueRow(label = AppLocalization.string("Bitcoin It Holds"), value = coins(coin.value))
        SpectraValueRow(label = AppLocalization.string("Buyer Pays"), value = coins(coin.pays))
        LabelledBlock(AppLocalization.string("Paid To")) { AddressText(coin.paysAddress, chain) }
        LabelledBlock(AppLocalization.string("Coin")) { WholeIdentifier(coin.outpoint) }
    }
}

/** One of a Babylon stake's Bitcoin transactions. */
@Composable
internal fun DappBabylonSections(origin: String, review: DappBabylonReview, chain: Chain) {
    val coins = { amount: String -> AmountPresentation.exactAmount(amount, chain.coinSymbol) }
    SiteSection(origin)
    ToolSection {
        Text(review.action.sentence, style = MaterialTheme.typography.titleMedium)
        SpectraValueRow(label = AppLocalization.string("Amount"), value = coins(review.amount))
        review.burned?.let {
            SpectraValueRow(
                label = AppLocalization.string("Burned If Slashed"),
                value = coins(it),
                valueColor = SpectraColors.semantic.warning,
            )
        }
        review.receives?.let { SpectraValueRow(label = AppLocalization.string("You Receive"), value = coins(it)) }
        SpectraValueRow(label = AppLocalization.string("Network Fee"), value = coins(review.fee))
    }
    review.paysAddress?.let { ToolSection(title = AppLocalization.string("Paid To")) { AddressText(it, chain) } }
    StakeTermsSections(review.finalityProviders, review.stakingBlocks, review.unbondingBlocks)
    TransactionIdSection(review.transactionId)
    ToolSectionFooter(AppLocalization.string("The page sends this transaction itself."))
}

/** Whom a Bitcoin stake is with and how long it is locked. */
@Composable
private fun StakeTermsSections(finalityProviders: List<String>, stakingBlocks: UInt?, unbondingBlocks: UInt) {
    val blocks = { count: UInt -> AppLocalization.formatCount("%lld blocks", count.toLong(), count.toLong()) }
    ToolSection {
        stakingBlocks?.let { SpectraValueRow(label = AppLocalization.string("Locked For"), value = blocks(it)) }
        SpectraValueRow(label = AppLocalization.string("Unbonding Takes"), value = blocks(unbondingBlocks))
    }
    ToolSection(title = AppLocalization.string("Finality Provider")) { finalityProviders.forEach { WholeIdentifier(it) } }
}

/**
 * A transaction a Babylon Genesis wallet signs, by what each message does;
 * [genesis] is that wallet's network.
 */
@Composable
internal fun DappGenesisSections(origin: String, review: DappGenesisReview, genesis: Chain) {
    SiteSection(origin)
    ToolSection(title = AppLocalization.string("Signs With")) {
        Text(review.walletName, style = MaterialTheme.typography.bodyMedium)
        AddressText(review.address, genesis)
    }
    review.messages.forEach { message ->
        ToolSection { Text(message.sentence, style = MaterialTheme.typography.titleMedium) }
        if (message is DappGenesisMessage.RegisterStake) {
            StakeTermsSections(message.finalityProviders, message.stakingBlocks, message.unbondingBlocks)
            TransactionIdSection(message.transactionId)
        }
    }
    ToolSection(footer = AppLocalization.string("The page sends this transaction itself.")) {
        SpectraValueRow(
            label = AppLocalization.string("Most it can cost"),
            value = AmountPresentation.exactAmount(review.fee, genesis.coinSymbol),
        )
        review.memo?.let { SpectraValueRow(label = AppLocalization.string("Memo"), value = it) }
    }
}

/** What a transaction does in Cardano's governance, one section each. */
@Composable
internal fun DappGovernanceSections(items: List<DappGovernanceItem>, chain: Chain) {
    items.forEach { item ->
        when (item) {
            is DappGovernanceItem.Vote -> VoteSection(item.vote)
            is DappGovernanceItem.Proposal -> ProposalSections(item.proposal, chain)
            is DappGovernanceItem.Drep -> DrepSection(item.change)
            is DappGovernanceItem.Donation ->
                TreasurySection(AppLocalization.format("Gives %@ ADA to the treasury.", item.amount))
            is DappGovernanceItem.TreasuryValue ->
                TreasurySection(AppLocalization.format("States that the treasury holds %@ ADA.", item.amount))
        }
    }
}

@Composable
private fun TreasurySection(sentence: String) {
    ToolSection(title = AppLocalization.string("Treasury")) { Text(sentence, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun VoteSection(vote: DappVoteReview) {
    ToolSection(title = AppLocalization.string("Vote")) {
        SpectraValueRow(label = AppLocalization.string("Vote"), value = vote.choice.title)
        NamedIdentifier(AppLocalization.string("Governance Action"), vote.action)
        DrepIdentifier(vote.drep, vote.own)
        vote.anchor?.let { AnchorBlock(AppLocalization.string("Reason"), it) }
    }
}

@Composable
private fun DrepSection(change: DappDrepChange) {
    ToolSection(title = AppLocalization.string("DRep")) {
        val (sentence, anchor) = when (val action = change.action) {
            is DappDrepAction.Register ->
                AppLocalization.format("Registers as a DRep, paying a %@ ADA deposit.", action.deposit) to action.anchor
            is DappDrepAction.Deregister ->
                AppLocalization.format("Retires as a DRep, refunding %@ ADA.", action.refund) to null
            is DappDrepAction.Update -> AppLocalization.string(
                if (action.anchor != null) "Replaces the DRep's details." else "Removes the DRep's details.",
            ) to action.anchor
        }
        Text(sentence, style = MaterialTheme.typography.bodyMedium)
        anchor?.let { AnchorBlock(AppLocalization.string("Details"), it) }
        DrepIdentifier(change.drep, change.own)
    }
}

@Composable
private fun DrepIdentifier(id: String, own: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
        NamedIdentifier(AppLocalization.string("DRep"), id)
        if (own) {
            Text(
                AppLocalization.string("This wallet's DRep key"),
                style = MaterialTheme.typography.bodySmall,
                color = secondaryText,
            )
        } else {
            Warning(
                AppLocalization.string("Not this wallet's: it counts only with that DRep's own signature."),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun ProposalSections(proposal: DappProposalReview, chain: Chain) {
    ToolSection(title = AppLocalization.string("Proposal")) {
        Text(proposal.action.sentence, style = MaterialTheme.typography.titleMedium)
        ProposedAction(proposal.action, chain)
        AnchorBlock(AppLocalization.string("Reason"), proposal.anchor)
    }
    ToolSection(
        footer = AppLocalization.string("The deposit stays locked until the proposal is enacted, dropped or expires."),
    ) {
        SpectraValueRow(
            label = AppLocalization.string("Deposit"),
            value = AmountPresentation.exactAmount(proposal.deposit, chain.coinSymbol),
        )
        LabelledBlock(AppLocalization.string("Returns To")) { AddressText(proposal.returnAddress, chain) }
        if (!proposal.returnsHere) {
            Warning(AppLocalization.string("The deposit returns to an address that is not this wallet's."))
        }
    }
}

/** What a proposal asks for, beyond the sentence that names it. */
@Composable
private fun ProposedAction(action: DappProposalKind, chain: Chain) {
    when (action) {
        is DappProposalKind.ParameterChange -> {
            action.parameters.forEach { NamedIdentifier(it.name, it.value) }
            Text(
                AppLocalization.string("Amounts are in lovelace, a millionth of an ADA."),
                style = MaterialTheme.typography.bodySmall,
                color = secondaryText,
            )
            Origin(action.previous, action.guardrails)
        }
        is DappProposalKind.HardFork -> Origin(action.previous, guardrails = null)
        is DappProposalKind.NoConfidence -> Origin(action.previous, guardrails = null)
        is DappProposalKind.TreasuryWithdrawals -> {
            action.withdrawals.forEach { withdrawal ->
                Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
                    AmountText(AmountPresentation.exactAmount(withdrawal.amount, chain.coinSymbol))
                    AddressText(withdrawal.address, chain)
                }
            }
            Origin(previous = null, action.guardrails)
        }
        is DappProposalKind.UpdateCommittee -> {
            action.removed.forEach { NamedIdentifier(AppLocalization.string("Removes"), it) }
            action.added.forEach { member ->
                NamedIdentifier(AppLocalization.format("Adds, until epoch %@", member.untilEpoch.toString()), member.id)
            }
            SpectraValueRow(label = AppLocalization.string("Members Who Must Agree"), value = action.threshold)
            Origin(action.previous, guardrails = null)
        }
        is DappProposalKind.NewConstitution -> {
            AnchorBlock(AppLocalization.string("Constitution"), action.constitution)
            Origin(action.previous, action.guardrails)
        }
        DappProposalKind.Info -> Unit
    }
}

@Composable
private fun Origin(previous: String?, guardrails: String?) {
    previous?.let { NamedIdentifier(AppLocalization.string("Follows"), it) }
    guardrails?.let { NamedIdentifier(AppLocalization.string("Guardrails Script"), it) }
}

/** Where the page says more, as it wrote it: read, never opened from here. */
@Composable
private fun AnchorBlock(title: String, anchor: DappAnchor) {
    LabelledBlock(title) {
        Text(breakableAnywhere(anchor.url), style = MaterialTheme.typography.bodyMedium)
        WholeIdentifier(anchor.hash, color = secondaryText, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun NamedIdentifier(title: String, id: String) {
    LabelledBlock(title) { WholeIdentifier(id) }
}

/** A key, an id or a value the user checks before signing: whole, wrapping where it must. */
@Composable
private fun WholeIdentifier(
    value: String,
    color: Color = Color.Unspecified,
    style: TextStyle = MaterialTheme.typography.bodySmall,
) {
    Text(breakableAnywhere(value), style = style.copy(fontFamily = FontFamily.Monospace), color = color)
}

@Composable
private fun Warning(text: String, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    SpectraLabel(text = text, icon = Icons.Outlined.WarningAmber, color = SpectraColors.semantic.warning, style = style)
}

/** The site a request comes from, over a review that begins with something else. */
@Composable
private fun SiteSection(origin: String) {
    ToolSection { SpectraValueRow(label = AppLocalization.string("Site"), value = origin) }
}

private val DappBabylonAction.sentence: String
    get() = AppLocalization.string(
        when (this) {
            DappBabylonAction.STAKE -> "Stake bitcoin through Babylon"
            DappBabylonAction.ALLOW_SLASHING ->
                "Let part of the stake be burned if its finality provider signs two blocks at one height"
            DappBabylonAction.ALLOW_UNBONDING_SLASHING -> "Let the same be burned while the stake is unbonding"
            DappBabylonAction.UNBOND -> "Unbond this stake"
            DappBabylonAction.WITHDRAW -> "Withdraw unlocked bitcoin"
        },
    )

private val DappGenesisMessage.sentence: String
    get() = when (this) {
        is DappGenesisMessage.RegisterStake -> AppLocalization.format("Register a Bitcoin stake of %@ BTC", amount)
        DappGenesisMessage.ClaimStakeRewards -> AppLocalization.string("Claim what your Bitcoin stakes earned")
        is DappGenesisMessage.Delegate -> AppLocalization.format("Stake %@ BABY with %@", amount, validator)
        is DappGenesisMessage.Undelegate -> AppLocalization.format("Take %@ BABY back from %@", amount, validator)
        is DappGenesisMessage.ClaimDelegationRewards ->
            AppLocalization.format("Claim what BABY staked with %@ earned", validator)
    }

private val DappVoteChoice.title: String
    get() = AppLocalization.string(
        when (this) {
            DappVoteChoice.YES -> "Yes"
            DappVoteChoice.NO -> "No"
            DappVoteChoice.ABSTAIN -> "Abstain"
        },
    )

private val DappProposalKind.sentence: String
    get() = when (this) {
        is DappProposalKind.ParameterChange -> AppLocalization.string("Changes the protocol's parameters")
        is DappProposalKind.HardFork -> AppLocalization.format("Hard fork to protocol version %@", "$major.$minor")
        is DappProposalKind.TreasuryWithdrawals -> AppLocalization.string("Pays ADA out of the treasury")
        is DappProposalKind.NoConfidence -> AppLocalization.string("Declares no confidence in the constitutional committee")
        is DappProposalKind.UpdateCommittee -> AppLocalization.string("Changes the constitutional committee")
        is DappProposalKind.NewConstitution -> AppLocalization.string("Replaces the constitution")
        DappProposalKind.Info -> AppLocalization.string("Asks for opinions and changes nothing")
    }
