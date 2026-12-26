package com.precipite.spectra.app

import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.dashboard.appNoticeItems
import com.precipite.spectra.wallets.beginEditingWallet
import com.precipite.spectra.wallets.beginWalletSetup
import com.precipite.spectra.wallets.importWallet
import kotlinx.coroutines.job
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.AppSettingUpdate
import uniffi.spectra_core.Chain
import uniffi.spectra_core.FiatCurrency
import uniffi.spectra_core.StateCommand
import uniffi.spectra_core.WalletService
import uniffi.spectra_core.WalletSetupMethod

/**
 * The state on [AppState] is a projection of core's: what core committed last
 * is what it shows, in whatever order the answers land, and what core refused
 * is said where it was asked for.
 */
@RunWith(AndroidJUnit4::class)
class AppStateTest {
    /** An edit renames the wallet and leaves the rest of what core holds. */
    @Test
    fun editingAWalletsNameKeepsItsOtherSettings() = withIsolatedAppState {
        val imported = importPhraseWallet("Primary ETH", Chain.ETHEREUM)
        app.stateCommands.apply(StateCommand.SetWalletPortfolioInclusion(imported.id, false))
        app.beginEditingWallet(app.wallets.single())
        app.walletImport.draft.walletName = "Renamed ETH"
        app.importWallet()
        val renamed = app.wallets.single()
        assertEquals("Renamed ETH", renamed.name)
        assertEquals(imported.id, renamed.id)
        assertFalse(renamed.includeInPortfolioTotal)
        assertNull(app.walletImport.editingWalletId)
        assertFalse(app.walletImport.isPresented)
        assertNull(app.walletImport.error)
    }

    @Test
    fun anEarlierReadCannotBringRemovedContactsBack() = withIsolatedAppState {
        app.loadCoreOwnedState()
        for (digit in 1..3) {
            assertNull(app.addressBook.add("Contact $digit", "0x" + "$digit".repeat(40), Chain.ETHEREUM))
        }
        assertEquals(3, app.addressBook.entries.size)
        val stale = bridge.ready().committedState()
        app.addressBook.entries.forEach { app.addressBook.remove(it.id) }
        app.stateCommands.awaitPending()
        assertFalse(app.applyCoreState(stale))
        assertTrue(app.addressBook.entries.isEmpty())
        assertTrue(bridge.ready().committedState().addressBook.isEmpty())
    }

    /** Which addresses core refuses is its own rule, tested there; the form that asked hears why. */
    @Test
    fun aContactRefusalReachesTheForm() = withIsolatedAppState {
        app.loadCoreOwnedState()
        val refusal = app.addressBook.add("Typo", "definitely-not-an-address", Chain.BITCOIN)
        assertNotNull(refusal)
        assertEquals(refusal, app.addressBook.error)
        assertTrue(app.addressBook.entries.isEmpty())
    }

    /** A page shows an edit at once; what acts on the settings waits for core to commit it. */
    @Test
    fun runtimeSettingsStayCommittedWhileEditsAreQueued() = withIsolatedAppState {
        app.applyCoreState(bridge.ready().committedState())
        val initial = app.committedAppSettings.largeMovementAlertPercentThreshold
        val next = if (initial == 30.0) 40.0 else 30.0
        app.updateSetting(AppSettingUpdate.LargeMovementAlertPercentThreshold(next))
        assertEquals(next, app.appSettings.largeMovementAlertPercentThreshold, 0.0)
        assertEquals(initial, app.committedAppSettings.largeMovementAlertPercentThreshold, 0.0)
        app.updateSetting(AppSettingUpdate.LargeMovementAlertPercentThreshold(initial))
        app.stateCommands.awaitPending()
        assertEquals(initial, app.appSettings.largeMovementAlertPercentThreshold, 0.0)
        assertEquals(initial, app.committedAppSettings.largeMovementAlertPercentThreshold, 0.0)
        assertNull(app.commandError)
    }

    /**
     * An import that kept only some addresses closes its form and says which
     * it refused on Home. The form's pages leave the stack after that, and
     * their leaving, which closes a form still open, must not take the
     * notice with it.
     */
    @Test
    fun aPartialImportsNoticeOutlivesItsForm() = withIsolatedAppState {
        val notice = "Some addresses were refused"
        app.beginWalletSetup(Chain.ETHEREUM, WalletSetupMethod.WATCH_ADDRESSES)
        yield()
        assertTrue(app.walletImport.submit { notice })
        assertFalse(app.walletImport.isPresented)
        app.navigator.popToRoot()
        // No composition runs here to announce the stack's change to who watches it.
        Snapshot.sendApplyNotifications()
        app.scope.coroutineContext.job.children.toList().forEach { it.join() }
        assertEquals(notice, app.walletImport.error)
        assertFalse(app.walletImport.isPresented)
        assertTrue(app.appNoticeItems.any { it.message == notice })
    }

    @Test
    fun aPortfolioSnapshotOlderThanTheOneShownIsRefused() = withIsolatedAppState {
        val service = WalletService(endpoints = emptyList())
        val old = service.portfolioSnapshot()
        service.applyStateCommand(StateCommand.SetAppSetting(AppSettingUpdate.FiatCurrency(FiatCurrency.EUR)))
        val new = service.portfolioSnapshot()
        app.applyPortfolioSnapshot(new)
        app.applyPortfolioSnapshot(old)
        assertEquals(new.revision, app.portfolioSnapshotRevision)
        assertEquals(FiatCurrency.EUR, app.portfolioValuation?.currency)
        assertNull("No rate is known, so there is no total to show", app.portfolioValuation?.portfolio?.fiatTotal)
        assertEquals(FiatCurrency.EUR, app.selectedFiatCurrency)
    }

    /** A snapshot carries the settings it was valued in: one older than the settings shown is refused whole. */
    @Test
    fun aSnapshotCannotPartlyOverwriteANewerCommand() = withIsolatedAppState {
        val service = WalletService(endpoints = emptyList())
        val stale = service.portfolioSnapshot()
        val transition = service.applyStateCommand(StateCommand.SetAppSetting(AppSettingUpdate.FiatCurrency(FiatCurrency.EUR)))
        app.applyCoreState(transition.state)
        app.applyPortfolioSnapshot(stale)
        assertEquals(FiatCurrency.EUR, app.selectedFiatCurrency)
        assertNull(app.portfolioValuation)
        assertEquals(0uL, app.portfolioSnapshotRevision)
    }

    @Test
    fun coresRevisionDecidesWhicheverAnswerLandsFirst() = withIsolatedAppState {
        val old = bridge.ready().committedState()
        val changed = bridge.ready().applyStateCommand(StateCommand.SetAppSetting(AppSettingUpdate.FiatCurrency(FiatCurrency.EUR)))
        assertTrue(
            "An operation that fails after the write does not take its result back",
            runCatching { bridge.ready().recheckTransactionStatus("missing") }.isFailure,
        )
        assertTrue(app.applyCoreState(changed.state))
        assertFalse(app.applyCoreState(old))
        assertEquals(FiatCurrency.EUR, app.selectedFiatCurrency)
        assertEquals(changed.state.revision, app.appliedCoreStateRevision)
    }
}
