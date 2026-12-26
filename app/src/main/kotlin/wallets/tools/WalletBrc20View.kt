package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.LocalNavigator
import com.precipite.spectra.app.Route
import com.precipite.spectra.components.AddressEntryRow
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraLabel
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.breakableAnywhere
import com.precipite.spectra.components.readableAddress
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.components.spectraRowPadding
import com.precipite.spectra.history.rebroadcastSignedTransaction
import com.precipite.spectra.models.AmountPresentation
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.coinSymbol
import com.precipite.spectra.models.isWatchOnly
import com.precipite.spectra.wallets.title
import kotlinx.coroutines.launch
import uniffi.spectra_core.AssetHolding
import uniffi.spectra_core.Brc20TransferInscription
import uniffi.spectra_core.Brc20TransferState
import uniffi.spectra_core.Brc20Transfers
import uniffi.spectra_core.Chain
import uniffi.spectra_core.TokenStandard
import uniffi.spectra_core.WalletAction
import uniffi.spectra_core.WalletOperation
import uniffi.spectra_core.WalletState

/** Inscribing a BRC-20 transfer at one of the wallet's own addresses. */
internal data class InscribeBrc20Route(val walletId: String) : Route

/** Taking back what an inscription's first transaction paid, whose second is lost. */
internal data class TakeBackBrc20Route(val walletId: String) : Route

/** An inscribed transfer to send, or with [cancels] to use up without sending. */
internal data class MoveBrc20Route(
    val walletId: String,
    val transfer: Brc20TransferInscription,
    val cancels: Boolean,
) : Route

/**
 * Sending BRC-20 tokens, which takes two transactions of the user's: one
 * inscribes the amount to the wallet's own address, and once that confirms
 * the inscription is sent to whom it pays. The page lists what is inscribed
 * and where each stands, as core reads it from the Ordinals indexer and from
 * what this device signed.
 */
@Composable
internal fun WalletBrc20View(wallet: WalletState) {
    val app = LocalAppState.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val transfers = remember(wallet.id) { ToolRead<Brc20Transfers>() }
    // What submitting a missing transaction again came to.
    var notice by remember { mutableStateOf<String?>(null) }
    suspend fun load() = transfers.load { app.bridge.ready().brc20Transfers(wallet.id) }
    LaunchedEffect(wallet.id) { load() }

    SpectraPage(title = WalletAction.BRC20_TRANSFERS.title, onRefresh = { load() }) {
        if (!wallet.signing.isWatchOnly) {
            ToolSection(
                footer = AppLocalization.string(
                    "First inscribe the amount to this wallet; once that confirms, send the inscription to whom it pays.",
                ),
            ) {
                Button(onClick = { navigator.push(InscribeBrc20Route(wallet.id)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(AppLocalization.string("Inscribe a Transfer"))
                }
            }
        }
        notice?.let { ToolSection { Text(it, style = MaterialTheme.typography.bodyMedium) } }
        ToolReadSections(transfers) { read ->
            Brc20TransferSection(
                wallet = wallet,
                transfers = read,
                onMove = { transfer, cancels -> navigator.push(MoveBrc20Route(wallet.id, transfer, cancels)) },
                onSubmitAgain = { transactionId ->
                    scope.launch {
                        notice = app.rebroadcastSignedTransaction(transactionId)
                        load()
                    }
                },
            )
        }
        if (!wallet.signing.isWatchOnly) {
            ToolSection(
                footer = AppLocalization.string(
                    "For an inscription whose first transaction was paid and whose second is lost, as when this wallet was restored on another device in between.",
                ),
            ) {
                OutlinedButton(onClick = { navigator.push(TakeBackBrc20Route(wallet.id)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(AppLocalization.string("Take Back a First Payment"))
                }
            }
        }
    }
}

/**
 * The transfers a wallet has inscribed, each with where it stands and what
 * can be done with it.
 */
@Composable
internal fun Brc20TransferSection(
    wallet: WalletState,
    transfers: Brc20Transfers,
    onMove: (transfer: Brc20TransferInscription, cancels: Boolean) -> Unit,
    /** Submits the stored transaction with this id again. */
    onSubmitAgain: (transactionId: String) -> Unit,
) {
    ToolListSection(
        items = transfers.transfers,
        title = AppLocalization.string("Inscribed Transfers"),
        footer = if (transfers.complete) {
            null
        } else {
            AppLocalization.string("The indexer's list stopped short; the wallet may hold more transfers.")
        },
        emptyText = AppLocalization.string("No transfer is inscribed."),
    ) { transfer ->
        Column(modifier = Modifier.spectraRowPadding(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xs)) {
            Text(
                AmountPresentation.exactAmount(transfer.amount, transfer.ticker),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            )
            Text(
                readableAddress(transfer.address, wallet.chainId),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            when (transfer.state) {
                Brc20TransferState.WAITING_FOR_CONFIRMATION -> SpectraLabel(
                    text = AppLocalization.string("Waiting for it to confirm and be indexed."),
                    icon = Icons.Outlined.Schedule,
                    color = secondaryText,
                )
                Brc20TransferState.READY -> if (!wallet.signing.isWatchOnly) {
                    Row(horizontalArrangement = Arrangement.spacedBy(SpectraLayout.Space.m)) {
                        ToolRowButton(text = AppLocalization.string("Send"), onClick = { onMove(transfer, false) })
                        ToolRowButton(
                            text = AppLocalization.string("Cancel Transfer"),
                            onClick = { onMove(transfer, true) },
                            destructive = true,
                        )
                    }
                }
                Brc20TransferState.REVEAL_MISSING -> {
                    SpectraLabel(
                        text = AppLocalization.string(
                            "Its second transaction is not on the network. Until it is, nothing is inscribed.",
                        ),
                        icon = Icons.Outlined.WarningAmber,
                        color = SpectraColors.semantic.warning,
                    )
                    transfer.transactionId?.let { id ->
                        ToolRowButton(text = AppLocalization.string("Submit It Again"), onClick = { onSubmitAgain(id) })
                    }
                }
                Brc20TransferState.NOT_COUNTED -> SpectraLabel(
                    text = AppLocalization.string("The indexer does not count it as a transfer, so it moves no tokens."),
                    icon = Icons.Outlined.Cancel,
                    color = SpectraColors.semantic.warning,
                )
            }
        }
    }
}

/**
 * The first step: which token and how much, then the two transactions that
 * inscribe it.
 */
@Composable
internal fun InscribeBrc20View(wallet: WalletState) {
    val app = LocalAppState.current
    // The BRC-20 tokens the wallet's list holds; one's ticker is its contract.
    val held = wallet.holdings.filter { it.tokenStandard == TokenStandard.BRC20 }
    var typed by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    val picked = held.firstOrNull { it.brc20Ticker == typed } ?: held.firstOrNull()
    val ticker = picked?.brc20Ticker ?: typed

    WalletOperationPage(
        wallet = wallet,
        title = AppLocalization.string("Inscribe a Transfer"),
        authenticationReason = AppLocalization.format("Authenticate to sign from %@", wallet.name),
        submittedText = AppLocalization.string("Submitted. Once the inscription confirms, send it from this page."),
        formIsComplete = ticker.isNotBlank() && amount.isNotBlank(),
        build = {
            app.bridge.ready().buildBrc20Inscription(
                wallet.id,
                ticker.trim(),
                AmountPresentation.canonicalDecimalInput(amount),
                null,
            )
        },
        fields = {
            ToolSection {
                if (picked == null) {
                    TickerField(typed, onValueChange = { typed = it })
                } else {
                    ChoiceRow(
                        label = AppLocalization.string("Token"),
                        choices = held,
                        selected = picked,
                        title = { it.symbol },
                        onSelect = { typed = it.brc20Ticker },
                    )
                }
                TokenAmountField(amount, onValueChange = { amount = it })
            }
        },
    ) { artifact ->
        (artifact?.operation as? WalletOperation.InscribeBrc20Transfer)?.let { Brc20InscriptionSections(it, wallet.chainId) }
    }
}

private val AssetHolding.brc20Ticker: String get() = contractAddress ?: symbol

/**
 * What inscribing does: the text, where it stays and what each of the two
 * transactions costs.
 */
@Composable
internal fun Brc20InscriptionSections(inscription: WalletOperation.InscribeBrc20Transfer, chain: Chain) {
    val coins = { amount: String -> AmountPresentation.exactAmount(amount, chain.coinSymbol) }
    ToolSection(
        footer = AppLocalization.string(
            "This pays nobody yet: the inscription stays in this wallet, and the tokens move only when you send it.",
        ),
    ) {
        SpectraValueRow(
            label = AppLocalization.string("Inscribes"),
            value = AmountPresentation.exactAmount(inscription.amount, inscription.ticker),
        )
        SpectraValueRow(label = AppLocalization.string("Stays With It"), value = coins(inscription.postage))
        SpectraValueRow(label = AppLocalization.string("Commit Fee"), value = coins(inscription.commitFee))
        SpectraValueRow(label = AppLocalization.string("Reveal Fee"), value = coins(inscription.revealFee))
    }
    ToolSection(title = AppLocalization.string("Inscribed Text")) {
        Text(
            breakableAnywhere(inscription.content),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
    }
}

/**
 * Taking back what an inscription's first transaction paid, where the second
 * was lost with the data that held it: core finds the payment from the ticker
 * and the amount.
 */
@Composable
internal fun TakeBackBrc20View(wallet: WalletState) {
    val app = LocalAppState.current
    var ticker by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }

    WalletOperationPage(
        wallet = wallet,
        title = AppLocalization.string("Take Back a First Payment"),
        authenticationReason = AppLocalization.format("Authenticate to sign from %@", wallet.name),
        submittedText = AppLocalization.string("Submitted. The payment is back in this wallet once it confirms."),
        formIsComplete = ticker.isNotBlank() && amount.isNotBlank(),
        build = {
            app.bridge.ready().buildBrc20CommitReturn(
                wallet.id,
                ticker.trim(),
                AmountPresentation.canonicalDecimalInput(amount),
                null,
            )
        },
        fields = {
            ToolSection(footer = AppLocalization.string("Enter the ticker and amount you inscribed.")) {
                TickerField(ticker, onValueChange = { ticker = it })
                TokenAmountField(amount, onValueChange = { amount = it })
            }
        },
    ) { artifact ->
        (artifact?.operation as? WalletOperation.ReturnBrc20Commit)?.let {
            Brc20CommitReturnSection(it, returned = artifact.amount, chain = wallet.chainId)
        }
    }
}

/**
 * What taking a first payment back returns, [returned] in the network's coin,
 * and which inscription it was paid for.
 */
@Composable
internal fun Brc20CommitReturnSection(commit: WalletOperation.ReturnBrc20Commit, returned: String, chain: Chain) {
    ToolSection(footer = AppLocalization.string("Nothing is inscribed and no tokens move.")) {
        SpectraValueRow(
            label = AppLocalization.string("Returns"),
            value = AmountPresentation.exactAmount(returned, chain.coinSymbol),
        )
        SpectraValueRow(
            label = AppLocalization.string("Was to Inscribe"),
            value = AmountPresentation.exactAmount(commit.amount, commit.ticker),
        )
        Text(AppLocalization.string("From"), style = MaterialTheme.typography.bodyMedium, color = secondaryText)
        SelectionContainer {
            Text(
                readableAddress(commit.address, chain),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            )
        }
    }
}

@Composable
private fun TickerField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(AppLocalization.string("Ticker")) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
    )
}

@Composable
private fun TokenAmountField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(AppLocalization.string("Amount")) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/**
 * The second step: sending the inscription to whom it pays, or using it up by
 * paying it back to the wallet.
 */
@Composable
internal fun MoveBrc20View(wallet: WalletState, route: MoveBrc20Route) {
    val app = LocalAppState.current
    val transfer = route.transfer
    var recipient by rememberSaveable { mutableStateOf("") }

    WalletOperationPage(
        wallet = wallet,
        title = AppLocalization.string(if (route.cancels) "Cancel Transfer" else "Send BRC-20 Tokens"),
        authenticationReason = AppLocalization.format("Authenticate to sign from %@", wallet.name),
        submittedText = AppLocalization.string(
            if (route.cancels) {
                "Submitted. The tokens can be inscribed again once it confirms."
            } else {
                "Submitted. The tokens move once it confirms."
            },
        ),
        formIsComplete = if (route.cancels) null else recipient.isNotBlank(),
        build = {
            val service = app.bridge.ready()
            if (route.cancels) {
                service.buildBrc20TransferCancel(wallet.id, transfer.inscription)
            } else {
                service.buildBrc20Transfer(wallet.id, transfer.inscription, recipient.trim())
            }
        },
        fields = {
            Brc20TokenSection(transfer, number = null)
            ToolSection {
                AddressEntryRow(
                    title = AppLocalization.string("Destination Address"),
                    text = recipient,
                    onTextChange = { recipient = it },
                    chain = wallet.chainId,
                    contacts = app.addressBook.entries.filter { it.chainId == wallet.chainId },
                )
            }
        },
    ) { artifact ->
        Brc20TokenSection(transfer, number = (artifact?.operation as? WalletOperation.TransferBrc20)?.number)
        if (artifact != null) {
            ToolSection(
                footer = if (route.cancels) {
                    AppLocalization.string(
                        "The inscription goes back to this wallet's own address, which uses it up without sending the tokens.",
                    )
                } else {
                    null
                },
            ) {
                Text(AppLocalization.string("To"), style = MaterialTheme.typography.bodyMedium, color = secondaryText)
                SelectionContainer {
                    Text(
                        readableAddress(artifact.recipient, artifact.chainId),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
                artifact.review.transferTerms?.carriedNative?.let { carried ->
                    SpectraValueRow(
                        label = AppLocalization.string("Sent With It"),
                        value = AmountPresentation.exactAmount(carried, artifact.chainId.coinSymbol),
                    )
                }
            }
        }
    }
}

/** What an inscribed transfer moves, and the inscription by its number once core has read it. */
@Composable
private fun Brc20TokenSection(transfer: Brc20TransferInscription, number: String?) {
    ToolSection {
        SpectraValueRow(
            label = AppLocalization.string("Amount"),
            value = AmountPresentation.exactAmount(transfer.amount, transfer.ticker),
        )
        IdentifierValueRow(AppLocalization.string("Inscription"), number?.let { "#$it" } ?: transfer.inscription)
    }
}
