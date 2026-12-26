package com.precipite.spectra.diagnostics

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.id
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.DiagnosticLogInput
import uniffi.spectra_core.DiagnosticLogLevel

/**
 * A failure this side logs is stored by core with every field, and the
 * exported text has them. Trimming and the cap on lines are core's rules.
 */
@RunWith(AndroidJUnit4::class)
class WalletDiagnosticsStateTest {
    @Test
    fun anAppendedLineKeepsEveryField() = withIsolatedAppState {
        val state = app.diagnostics
        state.appendOperationalLog("Network", "Request failed", Chain.BITCOIN, source = "rpc")
        // Reading the log waits for the line queued.
        state.loadFromSQLite()
        assertEquals(
            listOf(
                DiagnosticLogInput(
                    level = DiagnosticLogLevel.ERROR, category = "Network", message = "Request failed",
                    chainId = Chain.BITCOIN, transactionHash = null, source = "rpc",
                ),
            ),
            state.operationalLogs.map { it.input },
        )
    }

    @Test
    fun theExportedTextHasItsHeaderAndEveryField() = withIsolatedAppState {
        val state = app.diagnostics
        state.appendOperationalLog("Chain Sync", "Ethereum refresh timed out.", Chain.ETHEREUM, source = "network")
        state.loadFromSQLite()
        val text = state.exportOperationalLogsText(networkSyncStatusText = "Network Status: Healthy")
        val expected = listOf(
            AppLocalization.string("Spectra Operational Logs"),
            AppLocalization.format("Entries: %d", 1),
            "Network Status: Healthy",
            "[ERROR]",
            "[Chain Sync]",
            "Ethereum refresh timed out.",
            "source=network",
            "chain=${Chain.ETHEREUM.id}",
        )
        for (part in expected) assertTrue("“$part” is missing from: $text", part in text)
    }
}
