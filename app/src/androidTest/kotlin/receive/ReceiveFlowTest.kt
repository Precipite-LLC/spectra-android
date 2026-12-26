package com.precipite.spectra.receive

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.AppState
import com.precipite.spectra.app.Routes
import com.precipite.spectra.app.WalletDerivedCache
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.walletState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.WalletState

/**
 * A page that names its wallet — the wallet's own — opens Receive on that
 * wallet's address, not on a list asking which wallet; with nothing named,
 * the list opens unless one wallet is all there is.
 */
@RunWith(AndroidJUnit4::class)
class ReceiveFlowTest {
    private val first = walletState("First", Chain.ETHEREUM)
    private val second = walletState("Second", Chain.BITCOIN)

    private fun AppState.receiveWith(vararg wallets: WalletState) {
        walletDerivedCache = WalletDerivedCache.EMPTY.copy(
            walletById = wallets.associateBy { it.id },
            receiveEnabledWallets = wallets.toList(),
        )
    }

    private fun AppState.assertOpensOnTheList() {
        assertTrue(receiveFlow.isPresented)
        assertFalse(receiveFlow.opensOnAddress)
        assertEquals("", receiveFlow.walletId)
    }

    private fun AppState.assertOpensOnTheAddressOf(wallet: WalletState) {
        assertTrue(receiveFlow.isPresented)
        assertTrue(receiveFlow.opensOnAddress)
        assertEquals(wallet.id, receiveFlow.walletId)
        assertTrue(Routes.Receive in navigator.currentStack)
    }

    @Test
    fun aNamedOrOnlyWalletOpensOnItsAddress() = withIsolatedAppState {
        app.beginReceive()
        assertFalse("With no wallet there is nothing to open", app.receiveFlow.isPresented)

        app.receiveWith(first, second)
        app.beginReceive(second.id)
        app.assertOpensOnTheAddressOf(second)
        app.receiveFlow.reset()
        assertFalse(app.receiveFlow.isPresented)
        assertFalse(app.receiveFlow.opensOnAddress)

        app.beginReceive()
        app.assertOpensOnTheList()
        app.receiveFlow.reset()

        app.beginReceive("not a receiving wallet")
        app.assertOpensOnTheList()
        app.receiveFlow.reset()

        app.receiveWith(first)
        app.beginReceive()
        app.assertOpensOnTheAddressOf(first)
        app.receiveFlow.reset()
        assertFalse(app.receiveFlow.opensOnAddress)
    }
}
