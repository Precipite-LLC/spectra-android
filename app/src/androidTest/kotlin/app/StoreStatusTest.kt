package com.precipite.spectra.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.WalletService
import java.io.File
import java.util.UUID

/**
 * The app draws nothing of the wallet until core has said what is stored, and
 * what it says decides between the tabs and the page for unreadable data.
 */
@RunWith(AndroidJUnit4::class)
class StoreStatusTest {
    /** A device with a wallet never shows the no-wallet welcome on its way in: the tabs open with the wallets already read. */
    @Test
    fun aReadableStoreOpensWithItsWallets() = withIsolatedAppState {
        importPhraseWallet("Stored", Chain.ARBITRUM)
        val relaunched = AppState(app.context, bridge, servicesEnabled = false)
        try {
            assertEquals(StoreStatus.OPENING, relaunched.storeStatus)
            assertTrue(relaunched.wallets.isEmpty())
            relaunched.reloadCoreProjections()
            assertEquals(StoreStatus.OPEN, relaunched.storeStatus)
            assertEquals(listOf("Stored"), relaunched.wallets.map { it.name })
        } finally {
            relaunched.close()
        }
    }

    /**
     * A file that is not a database is unreadable, not merely failing, so the
     * app offers the one way out instead of an empty wallet list; and the
     * file stays as it was, the log line about it included.
     */
    @Test
    fun aFileCoreCannotReadIsUnreadableAndKept() = withIsolatedAppState {
        val directory = File(app.context.cacheDir, "unreadable-${UUID.randomUUID()}")
        check(directory.mkdirs())
        val garbage = "this is not a database".toByteArray()
        val file = File(directory, "state.db").apply { writeBytes(garbage) }
        val service = WalletService(endpoints = emptyList())
        service.setSecretStore(InMemorySecretStore())
        val state = AppState(
            app.context,
            WalletServiceBridge(app.context, file.absolutePath, service),
            servicesEnabled = false,
        )
        try {
            state.reloadCoreProjections()
            assertEquals(StoreStatus.UNREADABLE, state.storeStatus)
            assertTrue(state.wallets.isEmpty())
            // Reading the log waits for the line queued about the store, whose write opens it again.
            state.diagnostics.loadFromSQLite()
            assertArrayEquals(garbage, file.readBytes())
        } finally {
            state.close()
            directory.deleteRecursively()
        }
    }
}
