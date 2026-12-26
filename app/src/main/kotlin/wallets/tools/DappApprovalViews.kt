package com.precipite.spectra.wallets.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.precipite.spectra.components.SpectraBottomActionBar
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraErrorText
import com.precipite.spectra.components.SpectraLabel
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.SpectraValueStyle
import com.precipite.spectra.components.WalletPasswordField
import com.precipite.spectra.components.breakableAnywhere
import com.precipite.spectra.components.readableAddress
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.components.spectraRowPadding
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.coinSymbol
import uniffi.spectra_core.Chain
import uniffi.spectra_core.DappApprovalRequest
import uniffi.spectra_core.DappAssetAmount
import uniffi.spectra_core.DappDataReview
import uniffi.spectra_core.DappDataSigner
import uniffi.spectra_core.DappGenesisWallet
import uniffi.spectra_core.DappMessageReview
import uniffi.spectra_core.DappOutputReview
import uniffi.spectra_core.DappPsbtReview
import uniffi.spectra_core.DappStakeAction
import uniffi.spectra_core.DappTransactionReview
import uniffi.spectra_core.WalletState

// What the dapp browser asks the user before core answers the page: a
// connection, or a transaction, a PSBT, a listing, a Babylon stake, data or a
// message to sign, each from core's own review. A connection is a short
// choice in a bottom sheet; what signs, connecting a Babylon Genesis wallet
// included, is a page over the browser, which takes the password of the
// wallet that signs on the page rather than in a sheet. Declining, or leaving
// either, answers the page with core's refusal.

/** The approval [request] asks for, over the browser of [wallet]. */
@Composable
internal fun DappApprovalView(wallet: WalletState, browser: DappBrowserState, request: PendingDappRequest) {
    when (val asked = request.approval.request) {
        DappApprovalRequest.Connect -> DappConnectSheet(browser, request, governance = false)
        DappApprovalRequest.ConnectGovernance -> DappConnectSheet(browser, request, governance = true)
        is DappApprovalRequest.ConnectGenesis ->
            DappSignPage(AppLocalization.string("Babylon Genesis Wallet"), browser, request, action = "Connect") {
                DappGenesisWalletSections(request, asked.wallets)
            }
        is DappApprovalRequest.SignTransaction ->
            DappSignPage(AppLocalization.string("Sign Transaction"), browser, request) {
                DappTransactionReviewSections(request.origin, asked.review, wallet.chainId)
            }
        is DappApprovalRequest.SignData ->
            DappSignPage(AppLocalization.string("Sign Data"), browser, request) {
                DappDataReviewSection(request.origin, asked.review, wallet.chainId)
            }
        is DappApprovalRequest.SignPsbt ->
            DappSignPage(AppLocalization.string("Sign Transaction"), browser, request) {
                DappPsbtReviewSections(request.origin, asked.review, wallet.chainId)
            }
        is DappApprovalRequest.SignListing ->
            DappSignPage(AppLocalization.string("List for Sale"), browser, request) {
                DappListingSections(request.origin, asked.review, wallet.chainId)
            }
        is DappApprovalRequest.SignBabylon ->
            DappSignPage(AppLocalization.string("Sign Transaction"), browser, request) {
                DappBabylonSections(request.origin, asked.review, wallet.chainId)
            }
        is DappApprovalRequest.SignGenesis ->
            DappSignPage(AppLocalization.string("Sign Transaction"), browser, request) {
                DappGenesisSections(request.origin, asked.review, browser.signer(request).chainId)
            }
        is DappApprovalRequest.SignMessage ->
            DappSignPage(AppLocalization.string("Sign Message"), browser, request) {
                DappMessageReviewSection(request.origin, asked.review, wallet.chainId)
            }
    }
}

/** Whether core's review covers the browser as a page: what signs does, a connection that does not is a sheet. */
internal val PendingDappRequest.coversBrowser: Boolean
    get() = when (approval.request) {
        DappApprovalRequest.Connect, DappApprovalRequest.ConnectGovernance -> false
        else -> true
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DappConnectSheet(browser: DappBrowserState, request: PendingDappRequest, governance: Boolean) {
    ModalBottomSheet(onDismissRequest = { browser.decline(request) }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SpectraLayout.screenHorizontal)
                .padding(bottom = SpectraLayout.screenBottom)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.m),
        ) {
            Text(AppLocalization.string("Connect to This Site?"), style = MaterialTheme.typography.titleLarge)
            Text(
                AppLocalization.format(
                    "%@ wants to read this wallet's addresses and balance, and to ask it to sign.",
                    request.origin,
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (governance) {
                Text(
                    AppLocalization.string(
                        "It also wants to read your DRep key and stake key, and to ask you to sign votes, proposals and DRep certificates.",
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            request.error?.let { SpectraErrorText(it) }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SpectraLayout.Space.m)) {
                OutlinedButton(
                    onClick = { browser.decline(request) },
                    enabled = !request.isWorking,
                    modifier = Modifier.weight(1f),
                ) { Text(AppLocalization.string("Decline")) }
                Button(
                    onClick = { browser.approve(request, password = null) },
                    enabled = !request.isWorking && !request.isRefused,
                    modifier = Modifier.weight(1f),
                ) { WorkingLabel(AppLocalization.string("Connect"), request.isWorking) }
            }
        }
    }
}

/** The Babylon Genesis wallets the page can be connected to, one picked. */
@Composable
private fun DappGenesisWalletSections(request: PendingDappRequest, wallets: List<DappGenesisWallet>) {
    ToolSection {
        Text(AppLocalization.string("Connect a Babylon Genesis Wallet?"), style = MaterialTheme.typography.titleMedium)
        Text(
            AppLocalization.format(
                "%@ wants to read the address and public key of the wallet you pick, and to ask it to sign. Its rewards for your Bitcoin stakes go there.",
                request.origin,
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    ToolListSection(items = wallets, title = AppLocalization.string("Babylon Genesis Wallet")) { choice ->
        val isPicked = choice.walletId == request.genesisWallet?.walletId
        Row(
            modifier = Modifier
                .selectable(selected = isPicked, enabled = !request.isWorking, role = Role.RadioButton) {
                    request.genesisWallet = choice
                }
                .spectraRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SpectraLayout.Space.m),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
                Text(choice.name, style = MaterialTheme.typography.bodyLarge)
                IdentifierText(choice.address)
            }
            if (isPicked) {
                Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/**
 * The page over the browser for what signs: core's review, the password of
 * the wallet that signs where its signing takes one, and [action] or
 * Decline. Back declines.
 */
@Composable
private fun DappSignPage(
    title: String,
    browser: DappBrowserState,
    request: PendingDappRequest,
    action: String = "Sign",
    review: @Composable ColumnScope.() -> Unit,
) {
    val signer = browser.signer(request)
    // Typed for this request and its signer only; never saved with the page.
    val password = remember(signer.id) { TextFieldState() }
    val needsPassword = browser.needsPassword(request)
    val decline = { if (!request.isWorking) browser.decline(request) }
    BackHandler(onBack = decline)
    SpectraPage(
        title = title,
        onBack = decline,
        bottomBar = {
            SpectraBottomActionBar {
                OutlinedButton(onClick = decline, enabled = !request.isWorking, modifier = Modifier.weight(1f)) {
                    Text(AppLocalization.string("Decline"))
                }
                Button(
                    onClick = { browser.approve(request, password) },
                    enabled = !request.isWorking && !request.isRefused && !(needsPassword && password.text.isEmpty()),
                    modifier = Modifier.weight(1f),
                ) { WorkingLabel(AppLocalization.string(action), request.isWorking) }
            }
        },
    ) {
        review()
        if (needsPassword) {
            ToolSection(
                footer = if (request.signingWalletId != null) {
                    AppLocalization.format("The password of %@.", signer.name)
                } else {
                    null
                },
            ) { WalletPasswordField(password, enabled = !request.isWorking && !request.isRefused) }
        }
        request.error?.let { WalletToolErrorSection(it) }
    }
}

@Composable
private fun WorkingLabel(text: String, isWorking: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SpectraLayout.Space.s)) {
        Text(text)
        if (isWorking) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
    }
}

/** A transaction as it touches the wallet, in core's words and order. */
@Composable
private fun DappTransactionReviewSections(origin: String, review: DappTransactionReview, chain: Chain) {
    val coin = { amount: String -> AppLocalization.format("%@ %@", amount, chain.coinSymbol) }
    ToolSection {
        SpectraValueRow(label = AppLocalization.string("Site"), value = origin)
        AmountsRow(
            label = AppLocalization.string("Wallet Change"),
            amounts = listOf(coin(review.adaChange)) + review.assetChanges.map { it.text },
        )
        SpectraValueRow(label = AppLocalization.string("Network Fee"), value = coin(review.fee))
    }
    DappGovernanceSections(review.governance, chain)
    if (review.outputs.isNotEmpty()) {
        ToolListSection(items = review.outputs, title = AppLocalization.string("Sent To")) { DappOutputRow(it, chain) }
    }
    if (review.scriptSpends.isNotEmpty()) {
        ToolListSection(
            items = review.scriptSpends,
            title = AppLocalization.string("Taken from Scripts"),
            footer = AppLocalization.string(
                "Your signature may be what unlocks these funds. Spectra cannot tell whose they are.",
            ),
        ) { DappOutputRow(it, chain) }
    }
    review.collateral?.let { collateral ->
        ToolSection { SpectraValueRow(label = AppLocalization.string("Collateral at Risk"), value = coin(collateral)) }
    }
    if (review.mint.isNotEmpty()) {
        ToolSection(title = AppLocalization.string("Mints and Burns")) { review.mint.forEach { AmountText(it.text) } }
    }
    if (review.stakeActions.isNotEmpty()) {
        ToolSection(title = AppLocalization.string("Stake Key")) {
            review.stakeActions.forEach { Text(it.sentence, style = MaterialTheme.typography.bodyMedium) }
        }
    }
    review.message?.let { message ->
        ToolSection(title = AppLocalization.string("Message")) {
            SelectionContainer { Text(message, style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (review.runsScripts || review.othersSign) {
        ToolSection {
            if (review.runsScripts) {
                SpectraLabel(
                    text = AppLocalization.string("Runs smart contracts."),
                    icon = Icons.Outlined.Code,
                    color = SpectraColors.semantic.warning,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (review.othersSign) {
                SpectraLabel(
                    text = AppLocalization.string("Other keys sign this transaction too."),
                    icon = Icons.Outlined.Group,
                    color = SpectraColors.semantic.warning,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (review.signsWith.isNotEmpty()) {
        ToolSection(title = AppLocalization.string("Signs With")) { review.signsWith.forEach { AddressText(it, chain) } }
    }
    TransactionIdSection(review.transactionId)
}

/** What one address receives, or what a script held: the address whole, then each amount. */
@Composable
private fun DappOutputRow(output: DappOutputReview, chain: Chain) {
    Column(modifier = Modifier.spectraRowPadding(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xs)) {
        AddressText(output.address, chain)
        AmountText(AppLocalization.format("%@ %@", output.ada, chain.coinSymbol))
        output.assets.forEach { AmountText(it.text) }
        if (output.isScript) {
            SpectraLabel(text = AppLocalization.string("Smart Contract"), icon = Icons.Outlined.Code, color = secondaryText)
        }
    }
}

/** Data a page asks the wallet to sign, and the address that signs it. */
@Composable
private fun DappDataReviewSection(origin: String, review: DappDataReview, chain: Chain) {
    ToolSection {
        SpectraValueRow(label = AppLocalization.string("Site"), value = origin)
        LabelledBlock(AppLocalization.string(if (review.key == DappDataSigner.DREP) "DRep" else "Address")) {
            AddressText(review.address, chain)
        }
        LabelledBlock(AppLocalization.string("Data")) {
            SelectionContainer {
                val text = review.text
                if (text != null) {
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(
                        breakableAnywhere(review.hex),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }
        val signedBy = when (review.key) {
            DappDataSigner.PAYMENT -> null
            DappDataSigner.STAKE -> "The stake key signs it."
            DappDataSigner.DREP -> "Your DRep key signs it."
        }
        if (signedBy != null) {
            SpectraLabel(
                text = AppLocalization.string(signedBy),
                icon = Icons.Outlined.Key,
                color = secondaryText,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/**
 * A dapp's PSBT as it touches the wallet, in core's words and order: what
 * the wallet's coin changes by and the fee, each output paying another
 * script, and how far the signature goes.
 */
@Composable
private fun DappPsbtReviewSections(origin: String, review: DappPsbtReview, chain: Chain) {
    val coin = { amount: String -> AppLocalization.format("%@ %@", amount, chain.coinSymbol) }
    ToolSection {
        SpectraValueRow(label = AppLocalization.string("Site"), value = origin)
        SpectraValueRow(label = AppLocalization.string("Wallet Change"), value = coin(review.coinChange))
        SpectraValueRow(label = AppLocalization.string("Network Fee"), value = coin(review.fee))
    }
    if (review.outputs.isNotEmpty()) {
        ToolListSection(items = review.outputs, title = AppLocalization.string("Sent To")) { output ->
            Column(modifier = Modifier.spectraRowPadding(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xs)) {
                val address = output.address
                val data = output.data
                when {
                    address != null -> AddressText(address, chain)
                    output.runestone -> Text(AppLocalization.string("Runestone"), style = MaterialTheme.typography.bodyMedium)
                    data != null -> {
                        Text(AppLocalization.string("Data"), style = MaterialTheme.typography.bodyMedium)
                        SelectionContainer {
                            Text(
                                breakableAnywhere(data),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                    else -> Text(AppLocalization.string("Script Without an Address"), style = MaterialTheme.typography.bodyMedium)
                }
                AmountText(coin(output.amount))
            }
        }
    }
    ToolSection {
        Text(
            AppLocalization.format(
                "Signs %1\$lld of %2\$lld inputs.",
                review.signedInputs.toLong(),
                review.signedInputs.toLong() + review.unsignedInputs.toLong(),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (review.anyoneCanPay) {
            SpectraLabel(
                text = AppLocalization.string("Others may add inputs to this transaction."),
                icon = Icons.Outlined.Group,
                color = SpectraColors.semantic.warning,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        when {
            review.broadcasts -> Text(
                AppLocalization.string("Broadcasts the transaction once signed."),
                style = MaterialTheme.typography.bodyMedium,
            )
            review.finalizes -> Text(
                AppLocalization.string("Finalizes the inputs it signs."),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    TransactionIdSection(review.transactionId)
}

/** A message a page asks the wallet to sign, and the address that signs it. */
@Composable
private fun DappMessageReviewSection(origin: String, review: DappMessageReview, chain: Chain) {
    ToolSection {
        SpectraValueRow(label = AppLocalization.string("Site"), value = origin)
        LabelledBlock(AppLocalization.string("Address")) { AddressText(review.address, chain) }
    }
    ToolSection(
        title = AppLocalization.string("Message"),
        footer = review.genesisAddress?.let {
            AppLocalization.format("This message proves your Bitcoin key stakes for %@.", it)
        },
    ) {
        SelectionContainer { Text(review.message, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** The id of the transaction a review is of. */
@Composable
internal fun TransactionIdSection(transactionId: String) {
    ToolSection {
        SpectraValueRow(
            label = AppLocalization.string("Transaction ID"),
            value = transactionId,
            style = SpectraValueStyle.Identifier,
        )
    }
}

/** A label over what it names, for a value too long to sit beside it. */
@Composable
internal fun LabelledBlock(label: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = secondaryText)
        content()
    }
}

/** A labelled amount, and the amounts under it that the label covers too. */
@Composable
private fun AmountsRow(label: String, amounts: List<String>) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
        SpectraValueRow(label = label, value = amounts.first())
        amounts.drop(1).forEach { amount ->
            AmountText(amount, modifier = Modifier.align(Alignment.End), textAlign = TextAlign.End)
        }
    }
}

@Composable
internal fun AmountText(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        textAlign = textAlign,
    )
}

/** An address the user checks before signing: whole, in groups of four. */
@Composable
internal fun AddressText(address: String, chain: Chain) {
    SelectionContainer {
        Text(
            readableAddress(address, chain),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
    }
}

/** An amount of a native asset: core's decimal, then the asset's name, else its policy id and hex name. */
private val DappAssetAmount.text: String
    get() = AppLocalization.format("%@ %@", amount, name ?: "$policyId.$assetName")

/** What a transaction does to the wallet's stake key, as one sentence. */
private val DappStakeAction.sentence: String
    get() = when (this) {
        is DappStakeAction.Register -> deposit?.let {
            AppLocalization.format("Registers the stake key, paying a %@ ADA deposit.", it)
        } ?: AppLocalization.string("Registers the stake key, paying the protocol's deposit.")
        is DappStakeAction.Deregister -> refund?.let {
            AppLocalization.format("Deregisters the stake key, refunding %@ ADA.", it)
        } ?: AppLocalization.string("Deregisters the stake key, refunding its deposit.")
        is DappStakeAction.DelegateStake -> AppLocalization.format("Delegates the stake to %@.", pool)
        is DappStakeAction.DelegateVote -> AppLocalization.format("Delegates the vote to %@.", drep)
        is DappStakeAction.Withdraw -> AppLocalization.format("Withdraws %@ ADA of rewards.", amount)
    }
