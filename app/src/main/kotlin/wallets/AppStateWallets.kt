package com.precipite.spectra.wallets

import com.precipite.spectra.app.AppState
import com.precipite.spectra.app.DeviceAuthenticationAction
import com.precipite.spectra.app.authenticate
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.DateStyle
import com.precipite.spectra.models.DisplayedError
import com.precipite.spectra.models.TimeStyle
import com.precipite.spectra.models.formatUnixDate
import com.precipite.spectra.models.isPrivateKey
import com.precipite.spectra.models.isWatchOnly
import com.precipite.spectra.models.title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uniffi.spectra_core.PassphraseReveal
import uniffi.spectra_core.RevealRefusal
import uniffi.spectra_core.SeedPhraseReveal
import uniffi.spectra_core.UnreadableWallet
import uniffi.spectra_core.WalletKeyExport
import uniffi.spectra_core.WalletKeyKind
import uniffi.spectra_core.WalletState

/** Reveal [secret] of a wallet after device authentication. */
suspend fun AppState.reveal(secret: RecoverySecret, wallet: WalletState, password: String?): RevealedRecovery =
    reveal(secret, wallet.id, wallet.name, password)

/** The same for a wallet of a store core cannot read: its secrets are sealed apart from it. */
suspend fun AppState.reveal(secret: RecoverySecret, wallet: UnreadableWallet, password: String?): RevealedRecovery =
    reveal(secret, wallet.id, wallet.displayName, password)

/**
 * The password goes to core as typed; core applies its password rule and
 * says why nothing was revealed.
 */
private suspend fun AppState.reveal(
    secret: RecoverySecret,
    walletId: String,
    walletName: String,
    password: String?,
): RevealedRecovery {
    val reason = when (secret) {
        RecoverySecret.PHRASE -> AppLocalization.format("Authenticate to view seed phrase for %@", walletName)
        RecoverySecret.PASSPHRASE -> AppLocalization.format("Authenticate to view the passphrase of %@", walletName)
    }
    authenticate(DeviceAuthenticationAction.SECRET_MATERIAL, reason)?.let { throw DisplayedError(it) }
    val supplied = password?.ifEmpty { null }
    val service = bridge.service()
    // A blocking call through the Keystore and the password check: off the
    // main thread, so the UI does not stall on it.
    return withContext(Dispatchers.IO) {
        when (secret) {
            RecoverySecret.PHRASE -> when (val reveal = service.revealSeedPhrase(walletId, supplied)) {
                is SeedPhraseReveal.Phrase -> RevealedRecovery.Phrase(reveal.phrase, reveal.hasPassphrase)
                is SeedPhraseReveal.Refused -> throw DisplayedError(refusalText(reveal.reason, secret))
            }
            RecoverySecret.PASSPHRASE -> when (val reveal = service.revealPassphrase(walletId, supplied)) {
                is PassphraseReveal.Passphrase -> RevealedRecovery.Passphrase(reveal.passphrase, reveal.hmacKey)
                is PassphraseReveal.Refused -> throw DisplayedError(refusalText(reveal.reason, secret))
            }
        }
    }
}

private fun refusalText(reason: RevealRefusal, secret: RecoverySecret): String = AppLocalization.string(
    when (reason) {
        RevealRefusal.NOT_STORED -> when (secret) {
            RecoverySecret.PHRASE -> "No seed phrase is stored for this wallet."
            RecoverySecret.PASSPHRASE -> "No passphrase is stored for this wallet."
        }
        RevealRefusal.PASSWORD_REQUIRED -> "Enter the wallet password first."
        RevealRefusal.INCORRECT_PASSWORD -> "The wallet password is incorrect."
        RevealRefusal.PASSWORD_NOT_REQUIRED -> "This wallet has no password."
    },
)

/** One of [wallet]'s keys, written as other wallets import it, after device authentication. */
suspend fun AppState.exportWalletKey(wallet: WalletState, kind: WalletKeyKind, password: String?): WalletKeyExport {
    authenticate(
        DeviceAuthenticationAction.SECRET_MATERIAL,
        AppLocalization.format("Authenticate to export a key of %@", wallet.name),
    )?.let { throw DisplayedError(it) }
    return bridge.ready().exportWalletKey(wallet.id, kind, password)
}

/** The key a wallet of a store core cannot read was imported from, after device authentication. */
suspend fun AppState.exportWalletKey(wallet: UnreadableWallet, password: String?): WalletKeyExport {
    authenticate(
        DeviceAuthenticationAction.SECRET_MATERIAL,
        AppLocalization.format("Authenticate to export a key of %@", wallet.displayName),
    )?.let { throw DisplayedError(it) }
    return bridge.exportUnreadableWalletKey(wallet.id, password)
}

/** The wallet's name, or that the store no longer says it. */
internal val UnreadableWallet.displayName: String get() = name ?: AppLocalization.string("Unknown")

/**
 * The wallet's derivation path, named by its profile and account when core
 * reads it as one. A watched or private-key wallet derives nothing.
 */
internal val WalletState.derivationPathsText: String?
    get() {
        if (signing.isWatchOnly || signing.isPrivateKey) return null
        val path = derivationPath?.takeIf { it.isNotEmpty() } ?: return null
        val choice = derivationProfile ?: return path
        return AppLocalization.format(
            "wallet.detail.chainPath",
            AppLocalization.format("derivation.profile_account_format", choice.profile.title, choice.account.toLong()),
            path,
        )
    }

/** When the wallet's earliest stored transaction happened, or that it has none yet. */
internal fun AppState.firstActivityDateText(walletId: String): String =
    firstActivityByWalletId[walletId]?.let { formatUnixDate(it, DateStyle.ABBREVIATED, TimeStyle.SHORTENED) }
        ?: AppLocalization.string("No activity yet")
