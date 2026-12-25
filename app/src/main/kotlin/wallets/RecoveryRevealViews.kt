package com.precipite.spectra.wallets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.precipite.spectra.app.DeviceBiometry
import com.precipite.spectra.components.SpectraColors
import com.precipite.spectra.components.SpectraDetailCard
import com.precipite.spectra.components.SpectraHintText
import com.precipite.spectra.components.SpectraLabel
import com.precipite.spectra.components.SpectraLayout
import com.precipite.spectra.components.breakableAnywhere
import com.precipite.spectra.components.secondaryText
import com.precipite.spectra.components.sensitiveData
import com.precipite.spectra.components.spectraInsetFill
import com.precipite.spectra.components.spectraRowPadding
import com.precipite.spectra.models.AppLocalization

/** What restores a phrase wallet, each shown on a request of its own. */
enum class RecoverySecret {
    /** The recovery phrase. */
    PHRASE,

    /** The passphrase or custom HMAC key the phrase needs beside it. */
    PASSPHRASE,
}

/** A [RecoverySecret] as core revealed it. */
sealed interface RevealedRecovery {
    class Phrase(val phrase: String, val hasPassphrase: Boolean) : RevealedRecovery
    class Passphrase(val passphrase: String?, val hmacKey: String?) : RevealedRecovery

    companion object {
        /** Said wherever a phrase that needs more beside it is shown or offered. */
        val passphraseNote: String
            get() = AppLocalization.string(
                "This wallet also has a passphrase or a custom HMAC key, shown separately. The recovery phrase alone restores a different wallet, so write down both.",
            )
    }
}

/** The row that asks for a [RecoverySecret]; [isRevealing] while this row's own request is under way. */
@Composable
internal fun SecretRevealRow(
    title: String,
    isRevealing: Boolean,
    needsPassword: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val biometry = DeviceBiometry.current(LocalContext.current)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .spectraRowPadding(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SpectraLayout.Space.m),
    ) {
        val tint = if (enabled) MaterialTheme.colorScheme.primary else secondaryText
        Icon(
            if (needsPassword) Icons.Outlined.Shield else biometry.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
        Text(
            if (isRevealing) AppLocalization.format("Checking %@…", biometry.displayName) else title,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
        )
    }
}

/** A revealed phrase or passphrase, over [details] of the wallet it is of where the page has not said them. */
@Composable
internal fun RecoveryRevealSheet(
    revealed: RevealedRecovery,
    onDismiss: () -> Unit,
    details: @Composable ColumnScope.() -> Unit = {},
) {
    val title = when (revealed) {
        is RevealedRecovery.Phrase -> "Seed Phrase"
        is RevealedRecovery.Passphrase -> "Passphrase"
    }
    SecretSheet(title = AppLocalization.string(title), onDismiss = onDismiss) {
        SpectraDetailCard {
            when (revealed) {
                is RevealedRecovery.Phrase -> {
                    Introduction(
                        AppLocalization.string("Write this down and keep it offline. Anyone with this phrase can control your funds."),
                    )
                    // Numbered as it was shown when created, so it is copied down
                    // in order. No Copy: Add to Another Network takes a phrase to
                    // another network without the clipboard.
                    SeedPhraseWordGrid(revealed.phrase.whitespaceSeparatedWords())
                    if (revealed.hasPassphrase) RecoveryWarning(RevealedRecovery.passphraseNote)
                }
                is RevealedRecovery.Passphrase -> {
                    Introduction(
                        AppLocalization.string(
                            "Restoring this wallet takes its seed phrase and everything here, exactly as shown. Write it down apart from the phrase.",
                        ),
                    )
                    revealed.passphrase?.let { RevealedValue(AppLocalization.string("Passphrase"), it) }
                    revealed.hmacKey?.let { RevealedValue(AppLocalization.string("HMAC Master Key"), it) }
                    if (listOfNotNull(revealed.passphrase, revealed.hmacKey).any { ' ' in it }) {
                        SpectraHintText(AppLocalization.string("␣ stands for a space."))
                    }
                }
            }
        }
        details()
    }
}

@Composable
private fun Introduction(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = secondaryText)
}

/**
 * Each space drawn as a mark: one at an end, or two together, would not be
 * seen, and derives another wallet when it is left out.
 */
@Composable
private fun RevealedValue(label: String, value: String) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = secondaryText)
    Text(
        breakableAnywhere(value.replace(' ', '␣')),
        modifier = Modifier
            .sensitiveData()
            .fillMaxWidth()
            .spectraInsetFill()
            .padding(SpectraLayout.Space.m),
        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
    )
}

/** What a phrase does not restore by itself. */
@Composable
internal fun RecoveryWarning(text: String) {
    SpectraLabel(
        text = text,
        icon = Icons.Outlined.WarningAmber,
        color = MaterialTheme.colorScheme.onSurface,
        iconColor = SpectraColors.semantic.warning,
        style = MaterialTheme.typography.bodyMedium,
    )
}
