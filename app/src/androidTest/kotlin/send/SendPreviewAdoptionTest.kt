package com.precipite.spectra.send

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.AmountPresentation
import com.precipite.spectra.models.DisplayedError
import com.precipite.spectra.models.nativeHolding
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.EvmFeeTerms
import uniffi.spectra_core.OwnedSendPreview
import uniffi.spectra_core.PaymentMemoKind
import uniffi.spectra_core.SendFeeTerms
import uniffi.spectra_core.SendPreview
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The composer adopts only the answer to the form as it reads now: a quote or
 * a failure that belongs to an earlier edit changes nothing, and nothing is
 * built from a quote for another form.
 */
@RunWith(AndroidJUnit4::class)
class SendPreviewAdoptionTest {
    private val recipient = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"
    private val ether by lazy { nativeHolding(Chain.ETHEREUM, "Ethereum", "1") }

    /** One change of the form, and what a failure calls it. */
    private class Edit(val name: String, val make: (SendFlowState) -> Unit)

    /** An override turned on is an edit of what the network asks, not an empty field that is an error at once. */
    @Test
    fun overridesStartFromTheQuoteAndKeepWhatWasTyped() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.useCustomEvmFees = true
        assertEquals("With no quote there is nothing to start from", "", flow.customEvmMaxFeeGwei)
        flow.useCustomEvmFees = false
        flow.previewStore.apply(
            OwnedSendPreview(
                walletId = "wallet", holdingKey = ether.id, chainId = Chain.ETHEREUM, amount = "1",
                preview = SendPreview(
                    estimatedNetworkFee = "0.00042", spendableBalance = "1", maxSendable = "0.99958",
                    feeBasis = null, estimatedTransactionBytes = null,
                    terms = SendFeeTerms.Evm(
                        EvmFeeTerms(nonce = 7, gasLimit = 21_000, maxFeePerGasGwei = "20", maxPriorityFeePerGasGwei = "1.5"),
                    ),
                ),
                networkFeeValue = null, amountValue = null, shortcuts = emptyMap(), recipient = null,
            ),
        )
        flow.useCustomEvmFees = true
        flow.evmManualNonceEnabled = true
        assertEquals(AmountPresentation.decimalFieldText("20"), flow.customEvmMaxFeeGwei)
        assertEquals(AmountPresentation.decimalFieldText("1.5"), flow.customEvmPriorityFeeGwei)
        assertEquals("7", flow.evmManualNonce)
        assertNull(flow.customEvmFeeValidationError)
        assertNull(flow.evmNonceValidationError)
        flow.evmManualNonce = "9"
        flow.evmManualNonceEnabled = false
        flow.evmManualNonceEnabled = true
        assertEquals("A typed value is not replaced", "9", flow.evmManualNonce)
    }

    /** The field says what is wrong with it; a quote core would refuse says nothing more. */
    @Test
    fun anOverrideThatDoesNotParseAsksForNoQuote() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.selectedHolding = { ether }
        flow.address = recipient
        flow.amount = "1"
        flow.evmManualNonceEnabled = true
        flow.evmManualNonce = "not a number"
        flow.refreshPreview()
        assertNull(flow.previewError)
        assertFalse(flow.isPreparingPreview)
    }

    @Test
    fun anAnswerToAnEarlierFormIsDiscardedAfterEveryEdit() = withIsolatedAppState {
        val flow = app.sendFlow
        val edits = listOf(
            Edit("wallet") { it.walletId = "other" },
            Edit("holding") { it.holdingKey = "other" },
            Edit("amount") { it.amount = "2" },
            Edit("address") { it.address = "other" },
            Edit("nonce switch") { it.evmManualNonceEnabled = !it.evmManualNonceEnabled },
            Edit("nonce") { it.evmManualNonce = "invalid" },
            Edit("fee switch") { it.useCustomEvmFees = !it.useCustomEvmFees },
            Edit("maximum fee") { it.customEvmMaxFeeGwei = "invalid" },
            Edit("priority fee") { it.customEvmPriorityFeeGwei = "invalid" },
            Edit("memo") {
                it.memoKind = PaymentMemoKind.MEMO_TEXT
                it.memoText = "other"
            },
            Edit("a newer request") { it.previewRequestId = UUID.randomUUID() },
        )
        for (edit in edits) {
            val input = flow.previewInput
            val request = flow.previewRequestId
            edit.make(flow)
            flow.previewError = "current quote failure"
            flow.adoptPreviewResult(Result.failure(DisplayedError("earlier failure")), request, input)
            assertEquals(edit.name, "current quote failure", flow.previewError)
            flow.adoptPreviewResult(Result.success(null), request, input)
            assertEquals(edit.name, "current quote failure", flow.previewError)
            assertFalse(edit.name, flow.quoteIsCurrent)
        }
    }

    /** A quote's failure is the quote's, not the build's or the broadcast's; and closing the composer supersedes the quote in flight. */
    @Test
    fun aQuotesFailureLeavesTheSendsOwnErrorAlone() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.session.error = "current build failure"
        flow.adoptPreviewResult(Result.failure(DisplayedError("quote failure")), flow.previewRequestId, flow.previewInput)
        assertEquals("quote failure", flow.previewError)
        assertEquals("current build failure", flow.session.error)
        val request = flow.previewRequestId
        app.cancelSend()
        assertNotEquals(request, flow.previewRequestId)
    }

    @Test
    fun aQuoteIsCurrentOnlyForTheFormItAnswered() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.walletId = "wallet"
        flow.holdingKey = ether.id
        flow.address = recipient
        flow.amount = "1"
        assertFalse(flow.quoteIsCurrent)
        flow.adoptPreviewResult(Result.success(null), flow.previewRequestId, flow.previewInput)
        assertTrue(flow.quoteIsCurrent)
        flow.amount = "2"
        assertFalse(flow.quoteIsCurrent)
    }

    /** With a holding chosen, typing asks core nothing while the composer is not on screen, even past the pause it waits for. */
    @Test
    fun aComposerOffScreenSchedulesNoRequests() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.selectedHolding = { ether }
        val request = flow.previewRequestId
        flow.address = recipient
        flow.amount = "1"
        delay(700.milliseconds)
        assertFalse(flow.isResolvingRecipient)
        assertNull(flow.currentRecipient)
        assertNull(flow.recipientProblem)
        assertFalse(flow.isPreparingPreview)
        assertNull(flow.previewError)
        assertEquals("No quote was asked for", request, flow.previewRequestId)
    }

    /**
     * The composer's Next button reads the recipient before core answered and
     * nothing else that changes: it is told when the answer lands, or it
     * stays disabled beside a valid address.
     */
    @Test
    fun aResolvedRecipientReachesWhatReadItUnresolved() = withIsolatedAppState {
        val flow = app.sendFlow
        flow.selectedHolding = { ether }
        flow.isPresented = true
        flow.address = recipient
        assertNull(flow.currentRecipient)
        val told = withTimeout(10.seconds) {
            coroutineScope {
                val reader = async(start = CoroutineStart.UNDISPATCHED) {
                    snapshotFlow { flow.currentRecipient }.filterNotNull().first()
                }
                while (!reader.isCompleted) {
                    // No composition runs here to announce each write to what read the state.
                    Snapshot.sendApplyNotifications()
                    delay(20.milliseconds)
                }
                reader.await()
            }
        }
        assertEquals(flow.currentRecipient, told)
        flow.close()
    }
}
