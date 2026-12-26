package com.precipite.spectra.send

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.IsolatedAppState
import com.precipite.spectra.app.applyPortfolioSnapshot
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.AmountPresentation
import com.precipite.spectra.models.nativeHolding
import com.precipite.spectra.models.walletState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.EvmFeeTerms
import uniffi.spectra_core.OwnedSendPreview
import uniffi.spectra_core.RecipientCheck
import uniffi.spectra_core.SendFeeTerms
import uniffi.spectra_core.SendPreview
import uniffi.spectra_core.StateCommand
import uniffi.spectra_core.WalletSigning

/**
 * What the composer's pages read of a funded wallet that signs: the holding
 * chosen, an amount at the precision it was typed, and the quote made for
 * that amount alone. Filling the form in builds nothing and chooses no node.
 */
@RunWith(AndroidJUnit4::class)
class SendComposerStateTest {
    private val recipient = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"

    /**
     * The composer on 1.5 ETH: core's own snapshot, with what core would
     * derive of a funded wallet that signs. No secret is stored behind it.
     */
    private suspend fun IsolatedAppState.composeFromAFundedWallet() {
        val ether = nativeHolding(Chain.ETHEREUM, "Ethereum", "1.5")
        val wallet = walletState(
            name = "Main Wallet", chain = Chain.ETHEREUM, address = "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
            signing = WalletSigning.PrivateKey(passwordProtected = false), holdings = listOf(ether),
        )
        val service = bridge.ready()
        service.applyStateCommand(StateCommand.AddAddressBookEntry("Alex", Chain.ETHEREUM, recipient, ""))
        val snapshot = service.portfolioSnapshot()
        app.applyPortfolioSnapshot(
            snapshot.copy(
                wallets = listOf(wallet),
                derived = snapshot.derived.copy(
                    sendEnabledWalletIds = listOf(wallet.id),
                    sendCoinsByWalletId = mapOf(wallet.id to listOf(ether)),
                ),
            ),
        )
        assertEquals(listOf(wallet), app.sendEnabledWallets)
        app.sendFlow.walletId = wallet.id
        app.sendFlow.holdingKey = ether.id
        app.sendFlow.address = recipient
    }

    private fun quote(flow: SendFlowState) = OwnedSendPreview(
        walletId = flow.walletId, holdingKey = flow.holdingKey, chainId = Chain.ETHEREUM, amount = flow.amountInput,
        preview = SendPreview(
            estimatedNetworkFee = "0.00042", spendableBalance = "1.5", maxSendable = "1.49958",
            feeBasis = null, estimatedTransactionBytes = null,
            terms = SendFeeTerms.Evm(
                EvmFeeTerms(nonce = 12, gasLimit = 21_000, maxFeePerGasGwei = "20", maxPriorityFeePerGasGwei = "1"),
            ),
        ),
        networkFeeValue = 1.26, amountValue = 750.0, shortcuts = mapOf(25u to "0.374895", 100u to "1.49958"),
        recipient = RecipientCheck(activity = null, isOwnAddress = false),
    )

    @Test
    fun anAmountIsReadAtTheCoinsFullPrecision() = withIsolatedAppState {
        composeFromAFundedWallet()
        val flow = app.sendFlow
        assertEquals("1.5", app.selectedSendCoin?.amount)
        assertEquals(listOf("Alex"), app.sendAddressBookEntries.map { it.name })
        for (amount in listOf("0.25", "0.250000000000000001")) {
            flow.amount = AmountPresentation.decimalFieldText(amount)
            assertEquals(amount, flow.amountInput)
            assertTrue(amount, app.sendAmountIsValid)
        }
        flow.amount = AmountPresentation.decimalFieldText("0.2500000000000000001")
        assertFalse("One decimal more than the coin has", app.sendAmountIsValid)
        flow.amount = ""
        assertFalse(app.sendAmountIsValid)
    }

    @Test
    fun aQuoteAnswersOnlyTheAmountItWasMadeForAndBuildsNothing() = withIsolatedAppState {
        composeFromAFundedWallet()
        val flow = app.sendFlow
        flow.amount = AmountPresentation.decimalFieldText("0.25")
        val quote = quote(flow)
        flow.previewStore.apply(quote)
        flow.quotedInput = flow.previewInput
        assertEquals(quote, app.sendQuoteForEnteredAmount)
        assertTrue(flow.quoteIsCurrent)
        assertEquals("1.49958", app.sendShortcutAmount(100u))
        flow.amount = AmountPresentation.decimalFieldText("0.5")
        assertNull(app.sendQuoteForEnteredAmount)
        assertFalse(flow.quoteIsCurrent)
        assertEquals("The holding's own terms still stand", quote, app.sendQuote)
        assertEquals(recipient, flow.address)
        assertNull(flow.session.artifact)
        assertTrue(flow.session.selectedEndpoints.isEmpty())
    }
}
