package com.precipite.spectra.wallets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.precipite.spectra.app.AppState
import com.precipite.spectra.app.DeviceBiometry
import com.precipite.spectra.app.StoreStatus
import com.precipite.spectra.app.discardUnreadableStore
import com.precipite.spectra.components.SecureWindow
import com.precipite.spectra.components.SpectraDetailCard
import com.precipite.spectra.components.SpectraErrorText
import com.precipite.spectra.components.SpectraHintText
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.SpectraNoticeCard
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.components.SpectraValueRow
import com.precipite.spectra.components.WalletPasswordField
import com.precipite.spectra.components.groupedAddress
import com.precipite.spectra.components.readableAddress
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.displayName
import com.precipite.spectra.models.hasSeedPhrase
import com.precipite.spectra.models.isWatchOnly
import com.precipite.spectra.models.requiresPassword
import com.precipite.spectra.wallets.tools.ToolRead
import com.precipite.spectra.wallets.tools.WalletToolEmptySection
import com.precipite.spectra.wallets.tools.WalletToolErrorSection
import com.precipite.spectra.wallets.tools.WalletToolLoadingSection
import kotlinx.coroutines.launch
import uniffi.spectra_core.UnreadableStore
import uniffi.spectra_core.UnreadableWallet
import uniffi.spectra_core.WalletAction
import uniffi.spectra_core.WalletKeyExport

/** One revealed secret and the wallet it is of, held together so a sheet never names another. */
private sealed interface UnreadableSecret {
    val wallet: UnreadableWallet

    class Recovery(override val wallet: UnreadableWallet, val revealed: RevealedRecovery) : UnreadableSecret
    class Key(override val wallet: UnreadableWallet, val export: WalletKeyExport) : UnreadableSecret
}

/**
 * The questions between Reset and core's discard: whether to delete what is
 * stored, and, where core could not list every wallet, whether to lose the
 * ones that are missing too.
 */
internal class UnreadableStoreReset {
    enum class Question { DELETE, UNLISTED }

    var question by mutableStateOf<Question?>(null)
        private set

    fun ask() {
        question = Question.DELETE
    }

    fun dismiss() {
        question = null
    }

    /**
     * Yes to [answered], about a list that is [complete] or not. What to pass
     * core as `acceptUnlisted`, or `null` where nothing is to be discarded:
     * the other question is left, or [answered] is no longer the one asked,
     * so a second tap on the first question never answers the second.
     */
    fun confirm(answered: Question, complete: Boolean): Boolean? {
        if (question != answered) return null
        if (answered == Question.DELETE && !complete) {
            question = Question.UNLISTED
            return null
        }
        question = null
        return answered == Question.UNLISTED
    }
}

/**
 * The store holds data this build cannot read. Nothing else can run, so this
 * is the whole app until the data is discarded: the wallets core still finds
 * named in it, each with its phrase or key to write down first, then the
 * reset, which deletes them. Where they cannot be listed there is no reset.
 */
@Composable
internal fun UnreadableStorePage(app: AppState) {
    val scope = rememberCoroutineScope()
    val listing = remember { ToolRead<UnreadableStore>() }
    val reveal = remember { SecretRevealState<UnreadableSecret>() }
    val reset = remember { UnreadableStoreReset() }
    // The wallet the last reveal was asked for, whose card shows why there was none.
    var askedWalletId by remember { mutableStateOf<String?>(null) }
    var isDiscarding by remember { mutableStateOf(false) }
    var discardError by remember { mutableStateOf<String?>(null) }
    val resumed = isLifecycleResumed()

    DisposableEffect(reveal) {
        reveal.activate(sceneIsActive = resumed)
        onDispose { reveal.deactivate() }
    }
    // As the ordinary reveal: the device prompt may pause the activity, and
    // leaving the app invalidates the request as well as what it shows.
    SecretLifecycleEffect(
        onPause = { reveal.setSceneIsActive(false) },
        onResume = { reveal.setSceneIsActive(true) },
        onStop = { reveal.invalidate() },
    )
    suspend fun load() = listing.load { app.bridge.unreadableStore() }
    LaunchedEffect(Unit) { load() }

    fun show(secret: RecoverySecret, wallet: UnreadableWallet, password: TextFieldState) {
        val typed = if (wallet.signing.requiresPassword) password.text.toString() else null
        askedWalletId = wallet.id
        scope.launch {
            val revealed = reveal.reveal(
                canPresent = { app.storeStatus == StoreStatus.UNREADABLE },
                operation = {
                    if (wallet.signing.hasSeedPhrase) {
                        UnreadableSecret.Recovery(wallet, app.reveal(secret, wallet, typed))
                    } else {
                        UnreadableSecret.Key(wallet, app.exportWalletKey(wallet, typed))
                    }
                },
            )
            if (revealed == true) password.clearText()
        }
    }

    fun discard(acceptUnlisted: Boolean) {
        // The app's scope, not the screen's: a recreated activity would
        // cancel the discard and the reopening after it.
        app.scope.launch {
            isDiscarding = true
            discardError = app.discardUnreadableStore(acceptUnlisted)
            // Core reads the store again to discard it, so what it refused
            // over may not be what is listed here.
            if (discardError != null) load()
            isDiscarding = false
        }
    }

    val store = listing.value
    val listingError = listing.error
    SpectraPage(title = AppLocalization.string("content.unreadable.title"), onBack = null) {
        SpectraNoticeCard(text = AppLocalization.string("content.unreadable.detail"), icon = Icons.Outlined.WarningAmber)
        when {
            listingError != null -> {
                WalletToolErrorSection(listingError)
                SpectraDetailCard {
                    Text(
                        AppLocalization.string("The wallets in the saved data could not be listed, so it cannot be reset yet."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FilledTonalButton(onClick = { scope.launch { load() } }) { Text(AppLocalization.string("Retry")) }
                }
            }
            store == null -> WalletToolLoadingSection()
            else -> {
                store.wallets.forEach { wallet ->
                    key(wallet.id) {
                        UnreadableWalletCard(
                            wallet = wallet,
                            isEnabled = !reveal.isRevealing && !isDiscarding,
                            error = reveal.errorMessage?.takeIf { askedWalletId == wallet.id },
                            onReveal = { secret, password -> show(secret, wallet, password) },
                        )
                    }
                }
                if (!store.complete) {
                    SpectraNoticeCard(text = AppLocalization.string("content.unreadable.unlisted"), icon = Icons.Outlined.WarningAmber)
                } else if (store.wallets.isEmpty()) {
                    WalletToolEmptySection(AppLocalization.string("content.unreadable.empty"))
                }
                Button(
                    onClick = { reset.ask() },
                    enabled = !reveal.isRevealing && !isDiscarding,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Outlined.DeleteForever, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(AppLocalization.string("content.unreadable.reset"), modifier = Modifier.padding(start = SpectraLayout.Space.s))
                }
            }
        }
        discardError?.let { WalletToolErrorSection(it) }
    }

    if (store != null && listingError == null) {
        reset.question?.let { question ->
            // A dialog of its own for each question, not one whose words change.
            key(question) {
                ResetDialog(
                    question = question,
                    onDismiss = { reset.dismiss() },
                    onConfirm = { reset.confirm(question, store.complete)?.let { discard(acceptUnlisted = it) } },
                )
            }
        }
    }

    val shown = reveal.revealed
    if (reveal.isShowingSecret && shown != null) {
        SecureWindow()
        val dismiss = {
            reveal.isShowingSecret = false
            reveal.clearSecret()
        }
        when (shown) {
            is UnreadableSecret.Recovery -> RecoveryRevealSheet(shown.revealed, onDismiss = dismiss) {
                SpectraDetailCard { UnreadableWalletFacts(shown.wallet) }
            }
            is UnreadableSecret.Key -> KeyExportSheet(shown.export, onDismiss = dismiss) {
                SpectraDetailCard { UnreadableWalletFacts(shown.wallet) }
            }
        }
    }
}

@Composable
private fun ResetDialog(question: UnreadableStoreReset.Question, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                AppLocalization.string(
                    when (question) {
                        UnreadableStoreReset.Question.DELETE -> "content.unreadable.confirm"
                        UnreadableStoreReset.Question.UNLISTED -> "content.unreadable.confirmUnlisted"
                    },
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(AppLocalization.string("content.unreadable.reset"), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(AppLocalization.string("Cancel")) } },
    )
}

/** One listed wallet, and the button that shows its phrase or key where the device holds one. */
@Composable
private fun UnreadableWalletCard(
    wallet: UnreadableWallet,
    isEnabled: Boolean,
    error: String?,
    onReveal: (RecoverySecret, TextFieldState) -> Unit,
) {
    // Typed for this wallet alone; never saved with the page.
    val password = remember(wallet.id) { TextFieldState() }
    DisposableEffect(password) { onDispose { password.clearText() } }
    SecretLifecycleEffect(onStop = { password.clearText() })
    val needsPassword = wallet.signing.requiresPassword
    SpectraDetailCard {
        UnreadableWalletFacts(wallet)
        if (wallet.signing.isWatchOnly) {
            SpectraHintText(AppLocalization.string("This device holds no phrase or key for this wallet."))
            if (wallet.address != null) {
                SpectraHintText(AppLocalization.string("You can't recover this wallet after deletion unless you still have this address."))
            }
        } else {
            if (needsPassword) {
                WalletPasswordField(password, enabled = isEnabled)
                if (wallet.signing.hasSeedPhrase) {
                    SpectraHintText(
                        AppLocalization.format(
                            "seedReveal.password_hint_format",
                            DeviceBiometry.current(LocalContext.current).displayName,
                        ),
                    )
                }
            }
            val canReveal = isEnabled && !(needsPassword && password.text.isBlank())
            FilledTonalButton(
                onClick = { onReveal(RecoverySecret.PHRASE, password) },
                enabled = canReveal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(AppLocalization.string(if (wallet.signing.hasSeedPhrase) "Show Seed Phrase" else "Show Private Key"))
            }
            if (wallet.hasPassphrase) {
                FilledTonalButton(
                    onClick = { onReveal(RecoverySecret.PASSPHRASE, password) },
                    enabled = canReveal,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(WalletAction.REVEAL_PASSPHRASE.title)
                }
                RecoveryWarning(RevealedRecovery.passphraseNote)
            }
        }
        error?.let { SpectraErrorText(it) }
    }
}

/**
 * What the store still says of [wallet], its path or that the path is lost:
 * beside the buttons that show its secrets, and beside what they show, so
 * both are written down together.
 */
@Composable
private fun UnreadableWalletFacts(wallet: UnreadableWallet) {
    val unknown = AppLocalization.string("Unknown")
    val chain = wallet.chainId
    SpectraValueRow(label = AppLocalization.string("Name"), value = wallet.displayName)
    SpectraValueRow(label = AppLocalization.string("Network"), value = chain?.displayName ?: unknown)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpectraLayout.Space.xxs)) {
        Text(AppLocalization.string("Address"), style = MaterialTheme.typography.bodyMedium, color = secondaryText)
        val address = wallet.address
        if (address == null) {
            Text(unknown, style = MaterialTheme.typography.bodyMedium)
        } else {
            SelectionContainer {
                Text(
                    if (chain == null) groupedAddress(address) else readableAddress(address, chain),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
    val path = wallet.derivationPath
    if (path != null || wallet.hasLostPath) {
        SpectraValueRow(label = AppLocalization.string("Derivation Path"), value = path ?: unknown)
    }
    if (wallet.hasLostPath) RecoveryWarning(AppLocalization.string("content.unreadable.pathLost"))
}

/**
 * Whether the store lost the path this wallet's phrase derives it on. A
 * wallet that derives without one has none either, but still says its
 * network, which goes with the path.
 */
internal val UnreadableWallet.hasLostPath: Boolean
    get() = signing.hasSeedPhrase && derivationPath == null && chainId == null
