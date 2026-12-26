package com.precipite.spectra.send

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.nativeHolding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.PaymentMemo
import uniffi.spectra_core.PaymentMemoKind
import uniffi.spectra_core.paymentMemoKinds

/**
 * A memo belongs to the network and the recipient it was typed or scanned
 * for: one carried on to another send pays someone else's account.
 */
@RunWith(AndroidJUnit4::class)
class SendPaymentMemoTest {
    private val recipient = "GD64YIY3TWGDMCNPP553DZPPR6LDUSFQOIJVFDPPXWEG3FVOJCCDBBHU5A"

    /** An Algorand code whose note, `order 42`, the payer may not change. */
    private val code = "algorand://$recipient?xnote=order%2042#arc26"

    @Test
    fun eachNetworkOffersTheMemosItsPaymentsCarry() {
        assertEquals(listOf(PaymentMemoKind.DESTINATION_TAG), paymentMemoKinds(Chain.XRP))
        assertEquals(listOf(PaymentMemoKind.MEMO_TEXT, PaymentMemoKind.MEMO_ID), paymentMemoKinds(Chain.STELLAR))
        assertEquals(listOf(PaymentMemoKind.COMMENT), paymentMemoKinds(Chain.TON))
        assertTrue(paymentMemoKinds(Chain.ETHEREUM).isEmpty())
    }

    /** A memo is sent only once something is typed, a zero tag included, and forgotten on another holding and on close. */
    @Test
    fun aMemoStaysWithTheHoldingItWasTypedFor() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.holdingKey = "xrp:native"
        flow.memoKind = PaymentMemoKind.DESTINATION_TAG
        assertNull(flow.paymentMemo)
        flow.memoText = "0"
        assertEquals(PaymentMemo(PaymentMemoKind.DESTINATION_TAG, "0"), flow.paymentMemo)

        flow.holdingKey = "stellar:native"
        assertNull(flow.memoKind)
        assertEquals("", flow.memoText)
        assertNull(flow.paymentMemo)

        flow.memoKind = PaymentMemoKind.MEMO_ID
        flow.memoText = "1029384756"
        flow.close()
        assertNull(flow.paymentMemo)
    }

    /** The code's memo is locked whichever wallet pays, and let go of with the address the code named. */
    @Test
    fun aScannedCodeHoldsOnlyForItsRecipient() = withIsolatedAppState {
        val flow = app.sendFlow
        val algorand = nativeHolding(Chain.ALGORAND, "Algorand", "1")
        flow.selectedHolding = { algorand }
        flow.isPresented = true
        flow.applyScannedPayment(code)
        assertEquals(recipient, flow.address)
        assertEquals("order 42", flow.paymentMemo?.value)
        assertTrue(flow.memoIsLocked)

        flow.walletId = "another wallet"
        assertTrue(flow.memoIsLocked)

        flow.address = ""
        assertNull(flow.scannedPayment)
        assertFalse(flow.memoIsLocked)
        flow.close()
    }

    @Test
    fun aCodeReadForAHoldingSinceLeftFillsInNothing() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.isPresented = true
        // The holding the code is read for, then the one chosen by the time core answered.
        val choices = ArrayDeque(
            listOf(nativeHolding(Chain.ALGORAND, "Algorand", "1"), nativeHolding(Chain.ETHEREUM, "Ethereum", "1")),
        )
        flow.selectedHolding = { if (choices.size > 1) choices.removeFirst() else choices.first() }
        flow.applyScannedPayment(code)
        assertEquals("", flow.address)
        assertNull(flow.paymentMemo)
        assertNull(flow.scannedPayment)
        flow.close()
    }
}
