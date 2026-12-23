package com.precipite.spectra.send

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.precipite.spectra.models.AppLocalization
import uniffi.spectra_core.SendProgress
import uniffi.spectra_core.SendStatus

// Deleting a staged transaction instead of submitting it: the action a send
// and a staking action share, and the button and question a multisig session
// uses too.

/** Discards the staged transaction on screen once the user confirms; nothing where core would refuse to. */
@Composable
internal fun DiscardSendButton(progress: SendProgress, isBusy: Boolean, onDiscard: () -> Unit) {
    if (!progress.canDiscard) return
    var isConfirming by rememberSaveable(progress.artifact.id) { mutableStateOf(false) }
    DiscardButton(enabled = !isBusy) { isConfirming = true }
    if (isConfirming) {
        DiscardDialog(
            // Only a signed transaction reserves anything, and only it can be
            // sent from elsewhere.
            message = AppLocalization.string(
                if (progress.status == SendStatus.SIGNED) {
                    "This deletes the transaction and frees the coins or nonce it reserves. A copy of the signed transaction kept elsewhere stays valid and can still be sent."
                } else {
                    "This deletes the transaction. It has not been signed, and nothing has been sent."
                },
            ),
            onDismiss = { isConfirming = false },
            onDiscard = onDiscard,
        )
    }
}

@Composable
internal fun DiscardButton(enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(AppLocalization.string("Discard")) }
}

/** Asks before a staged transaction is deleted from this device. */
@Composable
internal fun DiscardDialog(message: String, onDismiss: () -> Unit, onDiscard: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(AppLocalization.string("Discard Transaction")) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onDiscard()
            }) { Text(AppLocalization.string("Discard"), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(AppLocalization.string("Cancel")) }
        },
    )
}
