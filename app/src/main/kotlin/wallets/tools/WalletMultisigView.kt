package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.precipite.spectra.app.DeviceAuthenticationAction
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.LocalNavigator
import com.precipite.spectra.app.Route
import com.precipite.spectra.app.authenticate
import com.precipite.spectra.app.runToCompletion
import com.precipite.spectra.components.AddressEntryRow
import com.precipite.spectra.components.SpectraCard
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraGap
import com.precipite.spectra.components.SpectraLabel
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraSwitchRow
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.WalletPasswordField
import com.precipite.spectra.components.readableAddress
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.components.shareText
import com.precipite.spectra.components.spectraRowPadding
import com.precipite.spectra.models.AmountPresentation
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.DateStyle
import com.precipite.spectra.models.TimeStyle
import com.precipite.spectra.models.formatUnixDate
import com.precipite.spectra.models.coinSymbol
import com.precipite.spectra.models.localizedText
import com.precipite.spectra.models.requiresPassword
import com.precipite.spectra.models.userErrorMessage
import com.precipite.spectra.models.warningMessages
import com.precipite.spectra.send.DiscardButton
import com.precipite.spectra.send.DiscardDialog
import com.precipite.spectra.send.SendPaymentMemoField
import com.precipite.spectra.wallets.title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import uniffi.spectra_core.Chain
import uniffi.spectra_core.MultisigAccount
import uniffi.spectra_core.MultisigOutput
import uniffi.spectra_core.MultisigSession
import uniffi.spectra_core.MultisigSigner
import uniffi.spectra_core.MultisigSpend
import uniffi.spectra_core.MultisigSubmission
import uniffi.spectra_core.PaymentMemo
import uniffi.spectra_core.PaymentMemoKind
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.WalletAction
import uniffi.spectra_core.WalletOperation
import uniffi.spectra_core.WalletState
import uniffi.spectra_core.displayAddress
import uniffi.spectra_core.formatNativeAmount
import uniffi.spectra_core.paymentMemoKinds

/** One multisig session of the account, opened to sign, hand on or submit. */
internal data class MultisigSessionRoute(
    val walletId: String,
    val account: MultisigAccount,
    val session: MultisigSession,
) : Route

/**
 * One of a Safe's owners executing a session its owners signed: a page of
 * the wallet [walletId], the owner's and not the Safe's, whose key signs the
 * executing transaction and whose coin pays its fee.
 */
internal data class SafeExecutionRoute(
    val walletId: String,
    val account: MultisigAccount,
    val session: MultisigSession,
) : Route {
    /** Core's build of the execution, sent by the wallet the page is of. */
    suspend fun build(execute: suspend (sessionId: String, executorWalletId: String) -> SendArtifact): SendArtifact =
        execute(session.id, walletId)
}

/**
 * The signatory whose approval came first cancelling a Substrate multisig's
 * transfer: a page of the wallet [walletId], which signs the cancellation,
 * pays its fee and gets the deposit back.
 */
internal data class MultisigCancellationRoute(val walletId: String, val session: MultisigSession) : Route

/**
 * A multisig account as core reads its policy, and its sessions: build a
 * spend, read one another signer sent, and open one to sign it, hand it on,
 * or submit it once enough signers have signed. Core decides who may sign
 * and how a session reaches the network; this page only asks. A session
 * opens on its own page; this one reads the sessions again on return.
 */
@Composable
internal fun WalletMultisigView(wallet: WalletState) {
    val app = LocalAppState.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf<MultisigAccount?>(null) }
    var sessions by remember { mutableStateOf<List<MultisigSession>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var recipient by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    // The contract or id of the token to pay; `null` for the coin.
    var asset by rememberSaveable { mutableStateOf<String?>(null) }
    var memoKind by rememberSaveable { mutableStateOf<PaymentMemoKind?>(null) }
    var memo by rememberSaveable { mutableStateOf("") }
    var pasted by rememberSaveable { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }

    suspend fun load() {
        try {
            val service = app.bridge.ready()
            account = service.multisigAccount(wallet.id)
            sessions = service.multisigSessions(wallet.id)
            error = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = userErrorMessage(failure)
        }
    }

    fun work(body: suspend () -> Unit) {
        scope.launch {
            isWorking = true
            try {
                body()
                error = null
                load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = userErrorMessage(failure)
            } finally {
                isWorking = false
            }
        }
    }

    fun open(session: MultisigSession) {
        val current = account ?: return
        navigator.push(MultisigSessionRoute(wallet.id, current, session))
    }

    LaunchedEffect(wallet.id) { load() }

    SpectraPage(title = WalletAction.MULTISIG.title, onRefresh = { load() }) {
        val currentAccount = account
        val currentSessions = sessions
        if (currentAccount != null && currentSessions != null) {
            // The tokens the wallet holds, where its sessions can pay them.
            val tokens = if (currentAccount.paysTokens) wallet.holdings.filter { it.contractAddress != null } else emptyList()
            val paid = tokens.firstOrNull { it.contractAddress == asset }
            MultisigPolicySections(currentAccount)
            if (currentAccount.signerSets.isNotEmpty()) {
                ToolSection {
                    currentAccount.signerSets.forEach { set ->
                        FilledTonalButton(
                            onClick = { navigator.push(ChangeSignersRoute(wallet.id, currentAccount, set)) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                set.permission?.let { AppLocalization.format("Change Signers: %@", it) }
                                    ?: AppLocalization.string("Change Signers"),
                            )
                        }
                    }
                }
            }
            ToolSection(title = AppLocalization.string("Spend")) {
                AddressEntryRow(
                    title = AppLocalization.string("Recipient"),
                    text = recipient,
                    onTextChange = { recipient = it },
                    chain = wallet.chainId,
                    contacts = app.addressBook.entries.filter { it.chainId == wallet.chainId },
                )
                if (tokens.isNotEmpty()) {
                    ChoiceRow(
                        label = AppLocalization.string("Asset"),
                        choices = listOf(null) + tokens,
                        selected = paid,
                        title = { it?.symbol ?: wallet.chainId.coinSymbol },
                        onSelect = { asset = it?.contractAddress },
                    )
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(AppLocalization.format("Amount (%@)", paid?.symbol ?: wallet.chainId.coinSymbol)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                val kinds = paymentMemoKinds(wallet.chainId)
                if (kinds.isNotEmpty()) {
                    SendPaymentMemoField(
                        kinds = kinds,
                        kind = memoKind,
                        onKindChange = { memoKind = it },
                        text = memo,
                        onTextChange = { memo = it },
                    )
                }
                Button(
                    onClick = {
                        work {
                            val note = memo.trim()
                            val created = runToCompletion {
                                app.bridge.ready().createMultisig(
                                    wallet.id,
                                    MultisigSpend(
                                        toAddress = recipient,
                                        amount = AmountPresentation.canonicalDecimalInput(amount),
                                        asset = paid?.contractAddress,
                                        feeRate = null,
                                        expiresInSecs = null,
                                        memo = if (note.isEmpty()) null else memoKind?.let { PaymentMemo(it, note) },
                                    ),
                                )
                            }
                            recipient = ""
                            amount = ""
                            memo = ""
                            open(created)
                        }
                    },
                    enabled = !isWorking && recipient.isNotEmpty() && amount.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(AppLocalization.string("Build Transaction")) }
            }
            ToolSection(
                title = AppLocalization.string("From a Signer"),
                footer = AppLocalization.string("A transaction already here joins it, its signatures with the others."),
            ) {
                OutlinedTextField(
                    value = pasted,
                    onValueChange = { pasted = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(AppLocalization.string("Transaction from a signer")) },
                    minLines = 3,
                    maxLines = 6,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
                FilledTonalButton(
                    onClick = {
                        work {
                            val read = runToCompletion { app.bridge.ready().importMultisig(wallet.id, pasted) }
                            pasted = ""
                            open(read)
                        }
                    },
                    enabled = !isWorking && pasted.isNotEmpty(),
                ) { Text(AppLocalization.string("Read Transaction")) }
            }
            if (currentSessions.isNotEmpty()) {
                ToolListSection(items = currentSessions, title = AppLocalization.string("Transactions")) { session ->
                    if (session.problem != null) {
                        MultisigProblemRow(
                            session = session,
                            isWorking = isWorking,
                            onDiscard = { work { runToCompletion { app.bridge.ready().discardMultisig(session.id) } } },
                            modifier = Modifier.spectraRowPadding(),
                        )
                        return@ToolListSection
                    }
                    Column(
                        modifier = Modifier.clickable { open(session) }.spectraRowPadding(),
                        verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xs),
                    ) {
                        IdentifierText(session.transactionId, color = MaterialTheme.colorScheme.onSurface)
                        if (session.change != null) {
                            Text(AppLocalization.string("Change Signers"), style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            if (session.submittedTxid != null) {
                                AppLocalization.string("Submitted")
                            } else {
                                AppLocalization.format("%lld of %lld signed", session.signedWeight.toLong(), session.threshold.toLong())
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryText,
                        )
                    }
                }
            }
            error?.let { WalletToolErrorSection(it) }
        } else {
            val failure = error
            if (failure != null) WalletToolErrorSection(failure) else WalletToolLoadingSection()
        }
    }
}

/**
 * The account's address, its signers and thresholds, and what else can
 * move or block its funds.
 */
@Composable
private fun MultisigPolicySections(account: MultisigAccount) {
    ToolSection(title = AppLocalization.string("Account")) {
        SelectionContainer {
            Text(readableAddress(account.address, account.chain), style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
        }
    }
    account.permissions.forEach { permission ->
        ToolSection(title = AppLocalization.format("%@: %lld to sign", permission.name, permission.threshold.toLong())) {
            permission.signers.forEach { MultisigSignerRow(it) }
            if (permission.covers.isNotEmpty()) {
                Text(permission.covers.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = secondaryText)
            }
        }
    }
    if (account.warnings.isNotEmpty()) {
        ToolSection {
            account.warnings.forEach { warning ->
                SpectraLabel(
                    text = warning.localizedText,
                    icon = Icons.Outlined.WarningAmber,
                    color = MaterialTheme.colorScheme.onSurface,
                    iconColor = SpectraColors.semantic.warning,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * One signer: its key or address, its weight where weights differ, and the
 * wallet on this device that holds it.
 */
@Composable
private fun MultisigSignerRow(signer: MultisigSigner) {
    val app = LocalAppState.current
    Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SpectraLayout.Space.s)) {
            if (signer.signed) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = SpectraColors.semantic.success,
                    modifier = Modifier.size(18.dp),
                )
            }
            IdentifierText(signer.signer, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
            if (signer.weight != 1uL) {
                Text(
                    AppLocalization.format("Weight %lld", signer.weight.toLong()),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryText,
                )
            }
        }
        signer.walletId?.let { id -> app.wallets.firstOrNull { it.id == id }?.name }?.let { name ->
            Text(AppLocalization.format("On this device: %@", name), style = MaterialTheme.typography.bodySmall, color = secondaryText)
        }
    }
}

/**
 * A session core cannot review: why, when it was built or read here, and
 * its one action, to discard it.
 */
@Composable
private fun MultisigProblemRow(
    session: MultisigSession,
    isWorking: Boolean,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isConfirmingDiscard by rememberSaveable(session.id) { mutableStateOf(false) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.s)) {
        session.problem?.let { MultisigNotice(it.localizedText) }
        session.createdAt?.let {
            Text(formatUnixDate(it.toDouble()), style = MaterialTheme.typography.bodySmall, color = secondaryText)
        }
        DiscardButton(enabled = !isWorking) { isConfirmingDiscard = true }
    }
    if (isConfirmingDiscard) {
        MultisigDiscardDialog(onDismiss = { isConfirmingDiscard = false }, onDiscard = onDiscard)
    }
}

/** What core says of a session: why it cannot be reviewed, or what came of an approval. */
@Composable
private fun MultisigNotice(text: String) {
    SpectraLabel(
        text = text,
        icon = Icons.Outlined.WarningAmber,
        color = MaterialTheme.colorScheme.onSurface,
        iconColor = SpectraColors.semantic.warning,
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Asks before a session is discarded. */
@Composable
private fun MultisigDiscardDialog(onDismiss: () -> Unit, onDiscard: () -> Unit) {
    DiscardDialog(
        message = AppLocalization.string("This transaction and the signatures it has collected will be deleted from this device."),
        onDismiss = onDismiss,
        onDiscard = onDiscard,
    )
}

// An amount as core states it in its coin or token; the raw count where the
// wallet's token list does not name the token.
private fun unitAmount(amount: String?, symbol: String?, raw: String): String =
    if (amount == null || symbol == null) raw else "${AmountPresentation.localizedDecimal(amount)} $symbol"

private val MultisigOutput.amountText: String
    get() = if (unlimited) {
        listOfNotNull(AppLocalization.string("Unlimited"), symbol).joinToString(" ")
    } else {
        unitAmount(amount, symbol, value)
    }

/** One thing a session pays: how much, to whom, and what core warns of in it. */
@Composable
private fun MultisigOutputRow(output: MultisigOutput, chain: Chain) {
    Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
        LabeledLine(
            label = output.amountText,
            value = when {
                output.isChange -> AppLocalization.string("Change")
                output.isAllowance -> AppLocalization.string("Allowance")
                else -> null
            },
        )
        IdentifierText(displayAddress(chain, output.address))
        output.asset?.let { Text(it, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = secondaryText) }
        output.memo?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)) }
        // A token call's data is what the row already says.
        if (output.asset == null) {
            output.data?.let {
                IdentifierText(it, style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
        }
        output.expiresAt?.let {
            Text(
                AppLocalization.format("Allowed until %@", formatUnixDate(it.toDouble())),
                style = MaterialTheme.typography.bodySmall,
                color = secondaryText,
            )
        }
        output.warnings.forEach { MultisigNotice(it.localizedText) }
    }
}

/**
 * One session: what it spends and pays, who has signed, and what can be
 * done with it now, as last read; pulling the page, an action on it, or
 * returning to it reads it again.
 */
@Composable
internal fun MultisigSessionView(account: MultisigAccount, initial: MultisigSession) {
    val app = LocalAppState.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf(initial) }
    var signerId by remember { mutableStateOf<String?>(null) }
    // Typed for one signature; never saved with the page.
    val password = remember { TextFieldState() }
    var error by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    var isConfirmingDiscard by rememberSaveable { mutableStateOf(false) }
    // The user has confirmed the new signers, which a change of them asks for
    // before anything is signed or submitted; asked again of a page composed again.
    var understood by remember { mutableStateOf(false) }
    val isConfirmed = session.change == null || understood

    val signers = account.signerWalletIds.mapNotNull { id -> app.wallets.firstOrNull { it.id == id } }
    val signer = signers.firstOrNull { it.id == signerId } ?: signers.firstOrNull()

    val canceller = session.cancellerWalletId?.let { id -> app.wallets.firstOrNull { it.id == id } }

    fun amount(smallestUnit: String): String =
        "${formatNativeAmount(session.chain, smallestUnit)?.let { AmountPresentation.localizedDecimal(it) } ?: smallestUnit} " +
            session.chain.coinSymbol

    // The session as core reads it now; as it was, where it cannot be read.
    suspend fun refresh() {
        try {
            app.bridge.ready().multisigSessions(session.walletId).firstOrNull { it.id == session.id }?.let { session = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (error == null) error = userErrorMessage(failure)
        }
    }

    fun work(body: suspend () -> Unit) {
        scope.launch {
            isWorking = true
            try {
                try {
                    body()
                    error = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = userErrorMessage(failure)
                }
                // A refused action can have changed the session too: what came
                // of an approval in flight is read first.
                refresh()
                if (error != null && error == session.notice?.localizedText) error = null
            } finally {
                isWorking = false
            }
        }
    }

    fun discard() = work {
        val current = session
        runToCompletion { app.bridge.ready().discardMultisig(current.id) }
        navigator.pop()
    }

    fun sign() {
        val chosen = signer ?: return
        scope.launch {
            val failure = app.authenticate(
                DeviceAuthenticationAction.SEND,
                AppLocalization.format("Authenticate to sign from %@", chosen.name),
            )
            if (failure != null) {
                error = failure
                return@launch
            }
            work {
                val typed = password.text.toString().ifEmpty { null }
                val current = session
                session = runToCompletion {
                    app.bridge.ready().signMultisig(current.id, current.reviewDigest, chosen.id, typed)
                }
                password.clearText()
            }
        }
    }

    fun submit() = work {
        val current = session
        session = runToCompletion { app.bridge.ready().submitMultisig(current.id) }
    }

    // The page is composed again on return from the one that executes or
    // cancels the session, on the session its route holds: read what became
    // of it before it can be acted on.
    LaunchedEffect(Unit) { work {} }

    SpectraPage(
        title = AppLocalization.string("Multisig Transaction"),
        onRefresh = {
            error = null
            refresh()
        },
    ) {
        if (session.problem != null) {
            ToolSection {
                MultisigProblemRow(session = session, isWorking = isWorking, onDiscard = { discard() })
            }
            error?.let { WalletToolErrorSection(it) }
            return@SpectraPage
        }
        ToolSection(title = AppLocalization.string("Transaction")) {
            SelectionContainer {
                Text(session.transactionId, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            }
            session.sequence?.let { SpectraValueRow(label = AppLocalization.string("Sequence"), value = it) }
            session.expiresAt?.let {
                SpectraValueRow(
                    label = AppLocalization.string("Expires"),
                    value = formatUnixDate(it.toDouble(), DateStyle.LONG, TimeStyle.OMITTED),
                )
            }
            session.expiresAtHeight?.let { SpectraValueRow(label = AppLocalization.string("Expires After"), value = it.toString()) }
        }
        if (session.inputs.isNotEmpty()) {
            ToolSection(title = AppLocalization.string("Spends")) {
                session.inputs.forEach { input ->
                    Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
                        LabeledLine(
                            label = unitAmount(input.amount, input.symbol, input.value),
                            value = AppLocalization.format(
                                "%lld of %lld signed",
                                input.signatures.toLong(),
                                session.threshold.toLong(),
                            ),
                        )
                        IdentifierText(displayAddress(session.chain, input.address))
                        input.asset?.let { Text(it, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = secondaryText) }
                    }
                }
            }
        }
        session.change?.let { MultisigChangeSections(it, session.chain) }
        if (session.paysOrCosts) {
            ToolSection(
                title = AppLocalization.string(if (session.change != null && session.outputs.isEmpty()) "Costs" else "Pays"),
            ) {
                session.outputs.forEach { MultisigOutputRow(it, session.chain) }
                if (session.fee != "0") {
                    SpectraValueRow(label = AppLocalization.string("Network Fee"), value = amount(session.fee))
                }
                session.attached?.let {
                    Text(
                        AppLocalization.format("Attached by the signer: %@, with the network fee on top", amount(it)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryText,
                    )
                }
                session.warningMessages.forEach { MultisigNotice(it) }
                session.deposit?.let {
                    SpectraValueRow(label = AppLocalization.string("Reserved Deposit"), value = amount(it))
                }
            }
        }
        ToolSection(
            title = AppLocalization.format("%lld of %lld signed", session.signedWeight.toLong(), session.threshold.toLong()),
        ) {
            session.signers.forEach { MultisigSignerRow(it) }
        }
        session.notice?.let { notice -> ToolSection { MultisigNotice(notice.localizedText) } }
        if (session.change != null && session.submittedTxid == null) {
            SpectraCard {
                SpectraSwitchRow(
                    title = AppLocalization.string(
                        "I checked every signer's address above, and understand that a mistake can lock this account for good.",
                    ),
                    checked = understood,
                    onCheckedChange = { understood = it },
                )
            }
        }
        ToolSection(footer = multisigFooter(account, signers.isEmpty() && session.submittedTxid == null)) {
            val submitted = session.submittedTxid
            if (submitted != null) {
                IdentifierValueRow(AppLocalization.string("Submitted"), submitted)
            } else {
                if (session.takesSignatures) {
                    if (signers.size > 1 && signer != null) {
                        ChoiceRow(
                            label = AppLocalization.string("Signer"),
                            choices = signers,
                            selected = signer,
                            title = { it.name },
                            onSelect = { signerId = it.id },
                        )
                    }
                    if (signer?.signing?.requiresPassword == true) {
                        WalletPasswordField(password)
                    }
                    if (signer != null) {
                        Button(onClick = { sign() }, enabled = !isWorking && isConfirmed, modifier = Modifier.fillMaxWidth()) {
                            Text(AppLocalization.string(if (account.submission == MultisigSubmission.BY_APPROVAL) "Approve" else "Sign"))
                        }
                    }
                }
                if (session.complete) {
                    when (account.submission) {
                        MultisigSubmission.AS_IS -> Button(
                            onClick = { submit() },
                            enabled = !isWorking && isConfirmed,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(AppLocalization.string("Submit")) }
                        MultisigSubmission.BY_EXECUTOR -> if (signer != null) {
                            Button(
                                onClick = { navigator.push(SafeExecutionRoute(signer.id, account, session)) },
                                enabled = !isWorking && isConfirmed,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(AppLocalization.format("Execute as %@", signer.name))
                            }
                        }
                        MultisigSubmission.BY_APPROVAL -> Unit
                    }
                }
            }
            FilledTonalButton(
                onClick = { shareText(context, session.data) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                SpectraGap()
                Text(AppLocalization.string("Share Transaction"))
            }
            if (canceller != null) {
                FilledTonalButton(
                    onClick = { navigator.push(MultisigCancellationRoute(canceller.id, session)) },
                    enabled = !isWorking,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(AppLocalization.format("Cancel Transfer as %@", canceller.name))
                }
            }
            // One whose transaction failed says so in its notice; core
            // refuses to discard one that may still be on the network.
            if (session.submittedTxid == null || session.notice != null) {
                DiscardButton(enabled = !isWorking) { isConfirmingDiscard = true }
            }
        }
        error?.let { WalletToolErrorSection(it) }
    }
    if (isConfirmingDiscard) {
        MultisigDiscardDialog(onDismiss = { isConfirmingDiscard = false }, onDiscard = { discard() })
    }
}

/** Whether the session pays, costs or warns of anything: a Safe's change of signers may do none. */
private val MultisigSession.paysOrCosts: Boolean
    get() = outputs.isNotEmpty() || fee != "0" || attached != null || warningMessages.isNotEmpty() || deposit != null

/**
 * Executing a Safe's session from [executor], one of its owners: core builds
 * the transaction that carries the owners' signatures to the Safe, and the
 * page reviews its fee, signs it with the executor's key and broadcasts it
 * through the stages every transaction goes through.
 */
@Composable
internal fun SafeExecutionView(executor: WalletState, route: SafeExecutionRoute) {
    val app = LocalAppState.current
    val session = route.session
    WalletOperationPage(
        wallet = executor,
        title = AppLocalization.string("Execute Transaction"),
        authenticationReason = AppLocalization.format("Authenticate to sign from %@", executor.name),
        submittedText = AppLocalization.string("Submitted. The Safe's transaction is done once this confirms."),
        build = {
            route.build { sessionId, executorWalletId -> app.bridge.ready().buildSafeExecution(sessionId, executorWalletId) }
        },
    ) { _ ->
        ToolSection(
            title = AppLocalization.string("Safe"),
            footer = AppLocalization.format(
                "This executes the Safe's transaction shown here. %@ signs it and pays its network fee.",
                executor.name,
            ),
        ) {
            SelectionContainer {
                Text(
                    readableAddress(route.account.address, route.account.chain),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
            session.sequence?.let { SpectraValueRow(label = AppLocalization.string("Sequence"), value = it) }
        }
        session.change?.let { MultisigChangeSections(it, session.chain) }
        if (session.outputs.isNotEmpty()) {
            ToolSection(title = AppLocalization.string("Pays")) {
                session.outputs.forEach { MultisigOutputRow(it, session.chain) }
            }
        }
    }
}

/**
 * Cancelling a Substrate multisig's transfer from [canceller], the signatory
 * whose approval came first: core builds the transaction that ends it, and
 * the page reviews its fee, signs it and broadcasts it through the stages
 * every transaction goes through.
 */
@Composable
internal fun MultisigCancellationView(canceller: WalletState, route: MultisigCancellationRoute) {
    val app = LocalAppState.current
    val session = route.session
    WalletOperationPage(
        wallet = canceller,
        title = AppLocalization.string("Cancel Transfer"),
        authenticationReason = AppLocalization.format("Authenticate to sign from %@", canceller.name),
        submittedText = AppLocalization.string("Submitted. The transfer is cancelled once this confirms."),
        build = { app.bridge.ready().buildMultisigCancellation(session.id) },
    ) { artifact ->
        ToolSection(
            footer = AppLocalization.format(
                "This ends the transfer shown here, whose approvals so far count for nothing. %@ gave the first of them, so it signs this, pays its network fee and gets the deposit back.",
                canceller.name,
            ),
        ) {
            val cancellation = artifact?.operation as? WalletOperation.CancelMultisig
            if (cancellation != null) {
                SpectraValueRow(
                    label = AppLocalization.string("Deposit Returned"),
                    value = app.amounts.formattedNativeAmount(cancellation.deposit, session.chain),
                )
            }
        }
        ToolSection(title = AppLocalization.string("Transfer to Cancel")) {
            session.outputs.forEach { MultisigOutputRow(it, session.chain) }
        }
    }
}

/** What happens to the session next, as the account's submission rule says. */
private fun multisigFooter(account: MultisigAccount, noSignerHere: Boolean): String =
    if (noSignerHere) {
        AppLocalization.string("No wallet on this device can sign for this account: hand the transaction to a signer.")
    } else {
        AppLocalization.string(
            when (account.submission) {
                MultisigSubmission.AS_IS ->
                    "Hand the transaction to the next signer; once enough have signed, any of them can submit it."
                MultisigSubmission.BY_EXECUTOR ->
                    "Hand the transaction to the next owner; once enough have signed, one of them executes it and pays its fee."
                MultisigSubmission.BY_APPROVAL ->
                    "Each signer's approval is a transaction of its own; the one that meets the threshold executes the transfer."
            },
        )
    }

/** A line with its primary label and an optional trailing note. */
@Composable
private fun LabeledLine(label: String, value: String?) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = secondaryText)
    }
}
