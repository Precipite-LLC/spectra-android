package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.precipite.spectra.app.LocalAppState
import com.precipite.spectra.app.LocalNavigator
import com.precipite.spectra.app.Route
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.components.spectraRowPadding
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.formatUnixDate
import com.precipite.spectra.models.isWatchOnly
import com.precipite.spectra.wallets.title
import uniffi.spectra_core.ApprovalKind
import uniffi.spectra_core.TokenApproval
import uniffi.spectra_core.TokenApprovals
import uniffi.spectra_core.WalletAction
import uniffi.spectra_core.WalletState

/** Revoking one approval the wallet granted. */
internal data class RevokeApprovalRoute(val walletId: String, val approval: TokenApproval) : Route

/**
 * The approvals an EVM wallet has granted — ERC-20 allowances, those kept in
 * Permit2, approvals of a single NFT, and operators of its NFT collections —
 * as core reads them from its indexer and confirms live, and revoking one:
 * core builds the call that ends it as a send, and its page signs and
 * broadcasts it through the same stages.
 */
@Composable
internal fun WalletApprovalsView(wallet: WalletState) {
    val app = LocalAppState.current
    val navigator = LocalNavigator.current
    val approvals = remember(wallet.id) { ToolRead<TokenApprovals>() }
    suspend fun load() = approvals.load { app.bridge.ready().walletTokenApprovals(wallet.id) }
    LaunchedEffect(wallet.id) { load() }

    SpectraPage(title = WalletAction.TOKEN_APPROVALS.title, onRefresh = { load() }) {
        ToolReadSections(approvals) { read ->
            if (read.approvals.isEmpty()) {
                WalletToolEmptySection(AppLocalization.string("This wallet has no standing token approvals."))
            } else {
                ToolListSection(
                    items = read.approvals,
                    footer = if (read.complete) null else AppLocalization.string("Not every approval could be read; more may stand."),
                ) { approval ->
                    ApprovalRow(wallet, approval) { navigator.push(RevokeApprovalRoute(wallet.id, approval)) }
                }
            }
            if (read.approvals.isEmpty() && !read.complete) {
                ToolSectionFooter(AppLocalization.string("Not every approval could be read; more may stand."))
            }
        }
    }
}

@Composable
private fun ApprovalRow(wallet: WalletState, approval: TokenApproval, revoke: () -> Unit) {
    Column(modifier = Modifier.spectraRowPadding(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xs)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                approval.symbol.ifEmpty { AppLocalization.string("Token") },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                when (val kind = approval.kind) {
                    is ApprovalKind.Operator -> AppLocalization.string("Every NFT of the collection")
                    is ApprovalKind.Nft -> AppLocalization.format("NFT %@", kind.tokenId)
                    is ApprovalKind.Allowance, is ApprovalKind.Permit2 ->
                        if (approval.unlimited) AppLocalization.string("Unlimited") else approval.allowance ?: "—"
                },
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = if (approval.unlimited) SpectraColors.semantic.warning else MaterialTheme.colorScheme.onSurface,
            )
        }
        IdentifierText(approval.token)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SpectraLayout.Space.s)) {
            Text(AppLocalization.string("Spender"), style = MaterialTheme.typography.bodySmall, color = secondaryText)
            IdentifierText(approval.spender, modifier = Modifier.weight(1f))
        }
        if (approval.kind is ApprovalKind.Permit2) {
            Text(AppLocalization.string("Kept in Permit2"), style = MaterialTheme.typography.bodySmall, color = secondaryText)
        }
        approval.expiresAt?.let {
            Text(
                AppLocalization.format("Expires %@", formatUnixDate(it.toDouble())),
                style = MaterialTheme.typography.bodySmall,
                color = secondaryText,
            )
        }
        if (!wallet.signing.isWatchOnly) {
            ToolRowButton(text = AppLocalization.string("Revoke"), onClick = revoke, destructive = true)
        }
    }
}

/** Building, signing and broadcasting one revocation. */
@Composable
internal fun RevokeApprovalView(wallet: WalletState, approval: TokenApproval) {
    val app = LocalAppState.current
    WalletOperationPage(
        wallet = wallet,
        title = AppLocalization.string("Revoke Approval"),
        authenticationReason = AppLocalization.format("Authenticate to revoke an approval from %@", wallet.name),
        submittedText = AppLocalization.string(
            if (approval.kind is ApprovalKind.Allowance) {
                "Submitted. The allowance is zero once it confirms."
            } else {
                "Submitted. The approval ends once it confirms."
            },
        ),
        build = {
            app.bridge.ready().buildApprovalRevocation(wallet.id, approval.token, approval.spender, approval.kind)
        },
    ) { _ ->
        ToolSection(
            footer = AppLocalization.string(
                when (approval.kind) {
                    is ApprovalKind.Allowance ->
                        "This sets the allowance to zero. The spender can no longer move this token from the wallet."
                    is ApprovalKind.Permit2 ->
                        "This ends the approval. The spender can no longer move this token through Permit2."
                    is ApprovalKind.Nft ->
                        "This ends the approval. The spender can no longer move this NFT from the wallet."
                    is ApprovalKind.Operator ->
                        "This ends the approval. The operator can no longer move this collection's NFTs from the wallet."
                },
            ),
        ) {
            SpectraValueRow(label = AppLocalization.string("Token"), value = approval.symbol.ifEmpty { approval.token })
            IdentifierValueRow(AppLocalization.string("Spender"), approval.spender)
        }
    }
}
