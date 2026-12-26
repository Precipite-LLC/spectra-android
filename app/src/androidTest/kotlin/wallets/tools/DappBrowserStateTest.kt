package com.precipite.spectra.wallets.tools

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.IsolatedAppState
import com.precipite.spectra.app.importPhraseWallet
import com.precipite.spectra.app.withIsolatedAppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.DappApprovalRequest
import uniffi.spectra_core.WalletState

/**
 * The dapp browser forwards a page's calls to core and answers each one
 * exactly once: at once for a read, after the user for an approval, and with
 * a decline for whatever is still waiting when the browser closes.
 */
@RunWith(AndroidJUnit4::class)
class DappBrowserStateTest {
    private val site = "https://app.example"

    /** What CIP-30 answers a page the user, or core, turned down. */
    private val refused = -3

    /** A page open on [wallet], and what its calls were answered with, in order. */
    private class Page(state: IsolatedAppState, val wallet: WalletState, site: String) {
        private val work = SupervisorJob()
        val browser = DappBrowserState(state.app, wallet, CoroutineScope(Dispatchers.Main + work), site)
        val answers = mutableListOf<JSONObject>()

        suspend fun call(id: Int, method: String, origin: String) {
            browser.receive(origin, """{"id":$id,"method":"$method","params":[]}""") { answers += JSONObject(it) }
            settle()
        }

        /** Wait for every call and approval started so far. */
        suspend fun settle() = work.children.toList().forEach { it.join() }

        fun lastErrorCode(): Int = answers.last().getJSONObject("error").getInt("code")
    }

    private suspend fun IsolatedAppState.openPage() = Page(this, importPhraseWallet("Cardano", Chain.CARDANO), site)

    @Test
    fun aReadIsAnsweredAtOnce() = withIsolatedAppState {
        val page = openPage()
        page.call(1, "isEnabled", site)
        assertEquals(1, page.answers.single().getInt("id"))
        assertFalse(page.answers.single().getBoolean("result"))
        assertNull(page.browser.current)
        assertNull(page.browser.failure)
    }

    @Test
    fun connectingWaitsForTheUserAndIsAnsweredOnce() = withIsolatedAppState {
        val page = openPage()
        page.call(1, "enable", site)
        page.call(2, "enable", site)
        assertTrue("Nothing is answered before the user is asked", page.answers.isEmpty())
        val connect = checkNotNull(page.browser.current)
        assertEquals(DappApprovalRequest.Connect, connect.approval.request)
        assertFalse(connect.approval.signs)
        assertFalse(page.browser.needsPassword(connect))

        page.browser.approve(connect, password = null)
        page.settle()
        assertNull(connect.error)
        assertEquals(1, page.answers.single().getInt("id"))
        assertEquals("No extension was asked for", 0, page.answers.single().getJSONArray("result").length())
        assertEquals(listOf(site), bridge.ready().dappConnections(page.wallet.id).map { it.origin })

        val waiting = checkNotNull(page.browser.current)
        page.browser.decline(waiting)
        assertEquals(refused, page.lastErrorCode())
        page.browser.decline(waiting)
        assertEquals("A request is answered once", 2, page.answers.size)
        assertNull(page.browser.current)
    }

    @Test
    fun closingDeclinesWhatWaits() = withIsolatedAppState {
        val page = openPage()
        page.call(1, "enable", site)
        page.call(2, "enable", "https://other.example")
        assertNotNull(page.browser.current)
        page.browser.close()
        assertNull(page.browser.current)
        assertEquals(listOf(1, 2), page.answers.map { it.getInt("id") })
        assertEquals(listOf(refused, refused), page.answers.map { it.getJSONObject("error").getInt("code") })
        assertTrue(bridge.ready().dappConnections(page.wallet.id).isEmpty())
    }

    /** A call may be with core when the browser closes, as when Tor is turned on: its approval has no page left to ask for. */
    @Test
    fun anApprovalThatLandsAfterClosingIsNotShown() = withIsolatedAppState {
        val page = openPage()
        page.browser.close()
        page.call(1, "enable", site)
        assertNull(page.browser.current)
    }

    @Test
    fun anHttpPageReachesNothing() = withIsolatedAppState {
        val page = openPage()
        page.call(1, "enable", "http://app.example")
        assertEquals("Core refuses an http page in CIP-30's terms", refused, page.lastErrorCode())
        assertNull(page.browser.current)
    }
}
