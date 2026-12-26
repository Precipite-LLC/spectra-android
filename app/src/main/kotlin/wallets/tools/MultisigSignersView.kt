package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.LocalNavigator
import com.precipite.spectra.app.Route
import com.precipite.spectra.app.readOrNull
import com.precipite.spectra.app.runToCompletion
import com.precipite.spectra.components.AddressEntryRow
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraLabel
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraStepper
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.readableAddress
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.localizedText
import com.precipite.spectra.models.userErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import uniffi.spectra_core.Chain
import uniffi.spectra_core.MultisigAccount
import uniffi.spectra_core.MultisigPermissionChange
import uniffi.spectra_core.MultisigPolicyChange
import uniffi.spectra_core.MultisigSignerChange
import uniffi.spectra_core.MultisigSignerRules
import uniffi.spectra_core.MultisigSignerWeight
import uniffi.spectra_core.MultisigSignerWeightChange
import uniffi.spectra_core.OwnWalletRecipient
import uniffi.spectra_core.WalletState

/** One of [account]'s signer sets, opened to be edited; [set] is the change that leaves it as it is. */
internal data class ChangeSignersRoute(
    val walletId: String,
    val account: MultisigAccount,
    val set: MultisigSignerChange,
) : Route

/** The most a threshold is typed or shown as, a signed 64-bit count. */
private val MAX_THRESHOLD = Long.MAX_VALUE.toULong()

/**
 * A signer set and its thresholds being edited: an account's, or a new
 * one's. A page holds it across its activity's recreation through [Saver].
 */
internal class SignerSetEdit(signers: List<MultisigSignerWeight>, threshold: ULong, highThreshold: ULong) {
    val signers = signers.toMutableStateList()
    var threshold by mutableStateOf(threshold)
    var highThreshold by mutableStateOf(highThreshold)

    /** What every signer's signature together counts for, at most [MAX_THRESHOLD]. */
    val totalWeight: ULong
        get() = signers.fold(0uL) { sum, signer -> if (MAX_THRESHOLD - sum < signer.weight) MAX_THRESHOLD else sum + signer.weight }

    /** A set to ask core for: a field left empty holds 0, which no signer and no threshold is. */
    val isFilledIn: Boolean
        get() = signers.isNotEmpty() && signers.all { it.weight > 0uL } && threshold > 0uL && highThreshold > 0uL

    /** Whether [address] can join a set held to [rules]. */
    fun canAdd(address: String, rules: MultisigSignerRules): Boolean =
        address.isNotEmpty() && signers.size < rules.maxSigners.toInt() && signers.none { it.signer == address }

    fun add(address: String) {
        signers.add(MultisigSignerWeight(signer = address, weight = 1uL))
    }

    fun remove(signer: String) {
        signers.removeAll { it.signer == signer }
    }

    fun setWeight(signer: String, weight: ULong) {
        val index = signers.indexOfFirst { it.signer == signer }
        if (index >= 0) signers[index] = signers[index].copy(weight = weight)
    }

    /** The change this edit asks of [permission]. */
    fun change(permission: String?, rules: MultisigSignerRules) = MultisigSignerChange(
        permission = permission,
        signers = signers.toList(),
        threshold = threshold,
        highThreshold = if (rules.hasHighThreshold) highThreshold else null,
        expiresInSecs = null,
    )

    companion object {
        /** [set] as it is, with a threshold the network keeps at 0 shown as the one signature it takes. */
        fun of(set: MultisigSignerChange): SignerSetEdit {
            val threshold = maxOf(set.threshold, 1uL)
            return SignerSetEdit(set.signers, threshold, maxOf(set.highThreshold ?: threshold, 1uL))
        }

        val Saver: Saver<SignerSetEdit, Any> = listSaver<SignerSetEdit, String>(
            save = { edit ->
                listOf(edit.threshold.toString(), edit.highThreshold.toString()) +
                    edit.signers.flatMap { listOf(it.signer, it.weight.toString()) }
            },
            restore = { saved ->
                SignerSetEdit(
                    saved.drop(2).chunked(2) { (signer, weight) -> MultisigSignerWeight(signer, weight.toULong()) },
                    saved[0].toULong(),
                    saved[1].toULong(),
                )
            },
        )
    }
}

/**
 * The signers and thresholds an account is to have, edited from those it
 * has. Core holds the set to the network's rules and builds the transaction;
 * the account's present signers review and sign it like any other, and until
 * enough of them have, nothing changes. The page gives way to the session
 * core built.
 */
@Composable
internal fun ChangeSignersView(wallet: WalletState, route: ChangeSignersRoute, rules: MultisigSignerRules) {
    val app = LocalAppState.current
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val edit = rememberSaveable(saver = SignerSetEdit.Saver) { SignerSetEdit.of(route.set) }
    var error by remember { mutableStateOf<String?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    var isConfirmingRemoval by rememberSaveable { mutableStateOf(false) }
    val unchanged = remember(route.set) { SignerSetEdit.of(route.set).change(route.set.permission, rules) }
    val change = edit.change(route.set.permission, rules)

    fun build(change: MultisigSignerChange) {
        scope.launch {
            isWorking = true
            try {
                val session = runToCompletion { app.bridge.ready().createMultisigSignerChange(wallet.id, change) }
                navigator.pop()
                navigator.push(MultisigSessionRoute(wallet.id, route.account, session))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = userErrorMessage(failure)
            } finally {
                isWorking = false
            }
        }
    }

    SpectraPage(title = AppLocalization.string("Change Signers")) {
        SignerSetSections(wallet, rules, title = route.set.permission ?: AppLocalization.string("Signers"), edit = edit)
        ToolSection(
            footer = AppLocalization.string(
                "A wrong address or a threshold the signers cannot meet locks the account for good. The present signers sign the change first; until enough of them have, nothing changes.",
            ),
        ) {
            Button(
                onClick = { build(change) },
                enabled = !isWorking && edit.isFilledIn && change != unchanged,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(AppLocalization.string("Review Change")) }
            if (rules.removable && route.set.signers.isNotEmpty()) {
                OutlinedButton(
                    onClick = { isConfirmingRemoval = true },
                    enabled = !isWorking,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(AppLocalization.string("Remove All Signers")) }
            }
        }
        error?.let { WalletToolErrorSection(it) }
    }
    if (isConfirmingRemoval) {
        AlertDialog(
            onDismissRequest = { isConfirmingRemoval = false },
            title = { Text(AppLocalization.string("Remove All Signers")) },
            text = { Text(AppLocalization.string("The account goes back to its own key alone.")) },
            confirmButton = {
                TextButton(
                    onClick = {
                        isConfirmingRemoval = false
                        build(MultisigSignerChange(route.set.permission, emptyList(), 0uL, null, null))
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(AppLocalization.string("Review Change")) }
            },
            dismissButton = {
                TextButton(onClick = { isConfirmingRemoval = false }) { Text(AppLocalization.string("Cancel")) }
            },
        )
    }
}

/**
 * The signers of a set and its thresholds, being edited: an account's, or a
 * new one's. [wallet] is the account, or the wallet deploying one.
 */
@Composable
internal fun SignerSetSections(wallet: WalletState, rules: MultisigSignerRules, title: String, edit: SignerSetEdit) {
    val app = LocalAppState.current
    val isWeighted = rules.maxWeight > 1uL
    var added by rememberSaveable { mutableStateOf("") }
    var ownWallets by remember { mutableStateOf<List<OwnWalletRecipient>>(emptyList()) }
    LaunchedEffect(wallet.id) {
        ownWallets = readOrNull { app.bridge.ready().ownWalletRecipients(wallet.id, wallet.chainId) }.orEmpty()
    }

    ToolSection(title = title, footer = AppLocalization.format("Up to %lld signers", rules.maxSigners.toLong())) {
        edit.signers.forEach { signer ->
            Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.s)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
                        SignerAddressText(signer.signer, wallet.chainId)
                        OnThisDevice(app.wallets.firstOrNull { it.chainId == wallet.chainId && it.address == signer.signer })
                    }
                    IconButton(onClick = { edit.remove(signer.signer) }) {
                        Icon(
                            Icons.Outlined.RemoveCircleOutline,
                            contentDescription = AppLocalization.string("Remove"),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (isWeighted) {
                    WeightField(
                        label = AppLocalization.string("Weight"),
                        value = signer.weight,
                        max = rules.maxWeight,
                        onValueChange = { edit.setWeight(signer.signer, it) },
                    )
                }
            }
        }
    }
    ToolSection(title = AppLocalization.string("Add a Signer")) {
        AddressEntryRow(
            title = AppLocalization.string("Signer's address"),
            text = added,
            onTextChange = { added = it },
            chain = wallet.chainId,
            contacts = app.addressBook.entries.filter { it.chainId == wallet.chainId },
            ownWallets = ownWallets,
        )
        FilledTonalButton(
            onClick = {
                edit.add(added.trim())
                added = ""
            },
            enabled = edit.canAdd(added.trim(), rules),
        ) { Text(AppLocalization.string("Add")) }
    }
    ToolSection {
        ThresholdField(
            label = AppLocalization.string(if (isWeighted) "Weight to pay" else "Signatures to pay"),
            value = edit.threshold,
            total = edit.totalWeight,
            isWeighted = isWeighted,
            onValueChange = { edit.threshold = it },
        )
        if (rules.hasHighThreshold) {
            ThresholdField(
                label = AppLocalization.string(if (isWeighted) "Weight to change signers" else "Signatures to change signers"),
                value = edit.highThreshold,
                total = edit.totalWeight,
                isWeighted = isWeighted,
                onValueChange = { edit.highThreshold = it },
            )
        }
    }
}

/** A threshold: counted up where every signer is one signature, typed where signers weigh differently. */
@Composable
private fun ThresholdField(label: String, value: ULong, total: ULong, isWeighted: Boolean, onValueChange: (ULong) -> Unit) {
    if (isWeighted) {
        WeightField(label = label, value = value, max = MAX_THRESHOLD, onValueChange = onValueChange, of = total)
    } else {
        SpectraStepper(
            text = "$label  ${AppLocalization.format("%lld of %lld", value.toLong(), total.toLong())}",
            value = value.toDouble(),
            range = 1.0..maxOf(total, value).toDouble(),
            onValueChange = { onValueChange(it.toULong()) },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** A weight to type, up to [max]: an empty field holds 0, which the page does not send on. */
@Composable
private fun WeightField(label: String, value: ULong, max: ULong, onValueChange: (ULong) -> Unit, of: ULong? = null) {
    OutlinedTextField(
        value = if (value == 0uL) "" else value.toString(),
        onValueChange = { typed ->
            val weight = if (typed.isEmpty()) 0uL else typed.toULongOrNull()
            if (weight != null && weight <= max) onValueChange(weight)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = of?.let {
            {
                Text(
                    AppLocalization.format("of %lld", it.toLong()),
                    modifier = Modifier.padding(start = SpectraLayout.Space.xxs),
                    color = secondaryText,
                )
            }
        },
        isError = value == 0uL,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum", textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

/**
 * What a session makes of the account's signers, as core decoded it from the
 * transaction: every signer's whole address, whether it stays, comes or goes,
 * the thresholds before and after, and what the account can no longer do.
 */
@Composable
internal fun MultisigChangeSections(change: MultisigPolicyChange, chain: Chain) {
    change.permissions.forEach { permission ->
        ToolSection(title = permission.name) {
            SpectraValueRow(
                label = AppLocalization.string(if (permission.isWeighted) "Weight Needed" else "Signatures Needed"),
                value = transition(permission.thresholdBefore, permission.threshold),
            )
            permission.signers.forEach { SignerChangeRow(it, permission.isWeighted, chain) }
        }
    }
    if (change.warnings.isNotEmpty()) {
        ToolSection {
            change.warnings.forEach { warning ->
                SpectraLabel(
                    text = warning.localizedText,
                    icon = Icons.Outlined.WarningAmber,
                    color = SpectraColors.semantic.warning,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private val MultisigPermissionChange.isWeighted: Boolean
    get() = signers.any { it.weight > 1uL || it.weightBefore > 1uL }

/** A count before and after, once where it stays. */
private fun transition(before: ULong?, after: ULong?): String {
    fun text(count: ULong?) = count?.toString() ?: AppLocalization.string("None")
    return if (before == after) text(after) else "${text(before)} → ${text(after)}"
}

@Composable
private fun SignerChangeRow(signer: MultisigSignerWeightChange, isWeighted: Boolean, chain: Chain) {
    val app = LocalAppState.current
    val (title, icon, color) = when {
        signer.weightBefore == 0uL -> Triple("Added", Icons.Filled.AddCircle, SpectraColors.semantic.success)
        signer.weight == 0uL -> Triple("Removed", Icons.Filled.RemoveCircle, SpectraColors.semantic.failure)
        else -> Triple("Stays", Icons.Filled.Circle, secondaryText)
    }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SpectraLabel(text = AppLocalization.string(title), icon = icon, color = color, modifier = Modifier.weight(1f))
            if (isWeighted) {
                Text(
                    AppLocalization.format("Weight: %@", transition(signer.weightBefore, signer.weight)),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = secondaryText,
                )
            }
        }
        SelectionContainer { SignerAddressText(signer.signer, chain) }
        OnThisDevice(signer.walletId?.let { id -> app.wallets.firstOrNull { it.id == id } })
    }
}

/** A signer's address, whole: one wrong character locks the account. */
@Composable
internal fun SignerAddressText(address: String, chain: Chain, modifier: Modifier = Modifier) {
    Text(
        readableAddress(address, chain),
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
    )
}

/** The wallet on this device that holds a signer's key, if any. */
@Composable
internal fun OnThisDevice(wallet: WalletState?) {
    if (wallet != null) {
        Text(
            AppLocalization.format("On this device: %@", wallet.name),
            style = MaterialTheme.typography.bodySmall,
            color = secondaryText,
        )
    }
}
