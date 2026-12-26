package com.precipite.spectra.history

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import uniffi.spectra_core.Chain
import uniffi.spectra_core.EndpointHolder
import uniffi.spectra_core.TransactionActions
import uniffi.spectra_core.TransactionDirection
import uniffi.spectra_core.TransactionEndpoint
import uniffi.spectra_core.TransactionEndpoints
import uniffi.spectra_core.TransactionKind
import uniffi.spectra_core.TransactionRecord
import uniffi.spectra_core.TransactionStatus

/**
 * A transaction's page shows its record and its addresses' holders from one
 * read: one cancelled for a newer revision returns neither, however late its
 * answers land.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TransactionDetailProjectionTest {
    private fun record(status: TransactionStatus) = TransactionRecord(
        actions = TransactionActions(recheckUnavailableReason = null, rebroadcastUnavailableReason = null),
        direction = TransactionDirection.OUTGOING, submitted = true, deploymentId = null, id = "send",
        walletId = "wallet", kind = TransactionKind.SEND, status = status, walletName = "Wallet",
        assetDisplayName = "Ether", symbol = "ETH", chainId = Chain.ETHEREUM, amount = "1", address = "recipient",
        transactionHash = null, nonce = null, receiptBlockNumber = null, receiptGasUsed = null,
        receiptEffectiveGasPriceGwei = null, receiptNetworkFee = null, confirmationCount = null,
        confirmedNetworkFee = null, usedChangeOutput = null, sourceDerivationPath = null, changeDerivationPath = null,
        sourceAddress = null, changeAddress = null, failureReason = null, historySource = null, createdAtUnix = 0.0,
    )

    private fun endpoints(holder: String) = TransactionEndpoints(
        from = null,
        to = TransactionEndpoint(address = "recipient", isMine = false, holder = EndpointHolder.Contact(holder)),
    )

    /** A core read that ends after its page let it go: it answers whether or not it was cancelled. */
    private suspend fun CompletableDeferred<Unit>.outlast() = withContext(NonCancellable) { await() }

    @Test
    fun aCancelledReadReturnsNothing() = runTest {
        for (waitsForEndpoints in listOf(false, true)) {
            val answer = CompletableDeferred<Unit>()
            var endpointsRead = false
            var returned = false
            val read = launch {
                loadTransactionDetailProjection(
                    fallback = record(TransactionStatus.PENDING),
                    transaction = {
                        if (!waitsForEndpoints) answer.outlast()
                        record(TransactionStatus.CONFIRMED)
                    },
                    endpoints = {
                        endpointsRead = true
                        if (waitsForEndpoints) answer.outlast()
                        endpoints("obsolete")
                    },
                )
                returned = true
            }
            runCurrent()
            read.cancel()
            answer.complete(Unit)
            read.join()
            assertFalse(returned)
            assertEquals("A cancelled record read starts no read of the holders", waitsForEndpoints, endpointsRead)
        }
    }

    /** A record core cannot read keeps the one already shown, and its holders are still read. */
    @Test
    fun aRecordThatCannotBeReadKeepsTheOneShown() = runTest {
        val shown = record(TransactionStatus.PENDING)
        val (transaction, parties) = loadTransactionDetailProjection(
            fallback = shown,
            transaction = { throw IllegalStateException("unreadable") },
            endpoints = { endpoints("current") },
        )
        assertSame(shown, transaction)
        assertEquals(EndpointHolder.Contact("current"), parties?.to?.holder)
    }
}
