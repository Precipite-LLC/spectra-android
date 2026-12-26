package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.LocalNavigator
import com.precipite.spectra.app.Route
import com.precipite.spectra.components.CopyRow
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.readableAddress
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.wallets.title
import uniffi.spectra_core.Chain
import uniffi.spectra_core.MultisigScheme
import uniffi.spectra_core.MultisigSignerWeight
import uniffi.spectra_core.WalletAction
import uniffi.spectra_core.WalletOperation
import uniffi.spectra_core.WalletState
import uniffi.spectra_core.multisigSignerRules

/** The owners and threshold a new Safe's review was asked for. */
internal data class SafeDeploymentRoute(val walletId: String, val owners: List<String>, val threshold: ULong) : Route

/**
 * Setting up a new Safe: its owners, this wallet's own among them to begin
 * with, and how many of them sign. Core derives the Safe's address from
 * those and builds the deployment, which this wallet pays for and sends like
 * any other transaction.
 */
@Composable
internal fun WalletDeploySafeView(wallet: WalletState) {
    val navigator = LocalNavigator.current
    val rules = remember { multisigSignerRules(MultisigScheme.SAFE) }
    val edit = rememberSaveable(saver = SignerSetEdit.Saver) {
        SignerSetEdit(listOfNotNull(wallet.address?.let { MultisigSignerWeight(it, 1uL) }), threshold = 1uL, highThreshold = 1uL)
    }

    SpectraPage(title = WalletAction.DEPLOY_SAFE.title) {
        if (rules != null) SignerSetSections(wallet, rules, title = AppLocalization.string("Owners"), edit = edit)
        ToolSection(
            footer = AppLocalization.string("Check every owner's address. A Safe whose owners cannot sign locks what it holds for good."),
        ) {
            Button(
                onClick = {
                    navigator.push(SafeDeploymentRoute(wallet.id, edit.signers.map { it.signer }, edit.threshold))
                },
                enabled = edit.signers.isNotEmpty() && edit.threshold <= edit.totalWeight,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(AppLocalization.string("Review")) }
        }
    }
}

/**
 * Building, signing and broadcasting one Safe's deployment. Core adds the Safe
 * to the wallets, watched, once a node takes the transaction.
 */
@Composable
internal fun SafeDeploymentView(wallet: WalletState, route: SafeDeploymentRoute) {
    val app = LocalAppState.current
    WalletOperationPage(
        wallet = wallet,
        title = AppLocalization.string("Deploy Safe"),
        authenticationReason = AppLocalization.format("Authenticate to sign from %@", wallet.name),
        submittedText = AppLocalization.string("Submitted. The Safe is now among your wallets as a watched one, and works once this confirms."),
        build = { app.bridge.ready().buildSafeDeployment(wallet.id, route.owners, route.threshold) },
    ) { artifact ->
        (artifact?.operation as? WalletOperation.DeploySafe)?.let { SafeDeploymentSections(it, wallet.chainId) }
    }
}

/**
 * The Safe a deployment makes: the address it is to have, its owners in their
 * order and how many of them sign.
 */
@Composable
internal fun SafeDeploymentSections(deployment: WalletOperation.DeploySafe, chain: Chain) {
    val app = LocalAppState.current
    ToolSection(
        title = AppLocalization.string("The Safe's Address"),
        footer = AppLocalization.string(
            "The owners, their order and the threshold give it this address. Send nothing to it before the deployment confirms.",
        ),
    ) {
        CopyRow(value = deployment.safe, padded = false) {
            Text(
                readableAddress(deployment.safe, chain),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
        }
    }
    ToolSection(title = AppLocalization.string("Owners")) {
        deployment.owners.forEach { owner ->
            Column(verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
                SignerAddressText(owner, chain)
                OnThisDevice(app.wallets.firstOrNull { it.chainId == chain && it.address.equals(owner, ignoreCase = true) })
            }
        }
        SpectraValueRow(
            label = AppLocalization.string("Signatures Needed"),
            value = AppLocalization.format("%lld of %lld", deployment.threshold.toLong(), deployment.owners.size.toLong()),
        )
        SpectraValueRow(label = AppLocalization.string("Safe Version"), value = deployment.version)
    }
}
