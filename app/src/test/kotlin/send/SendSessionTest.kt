package com.precipite.spectra.send

import com.precipite.spectra.models.DisplayedError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import uniffi.spectra_core.Chain
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.SendArtifactReview
import uniffi.spectra_core.SendNextStep
import uniffi.spectra_core.SendProgress
import uniffi.spectra_core.SendStage
import uniffi.spectra_core.SendStatus
import uniffi.spectra_core.TransactionKind

/** A staged transaction is discarded only while nothing was submitted of it, and never while it is being submitted. */
@OptIn(ExperimentalCoroutinesApi::class)
class SendSessionTest {
    private fun artifact(id: String, stage: SendStage = SendStage.SIGNED) = SendArtifact(
        id = id, revision = 0uL, stage = stage, walletId = "wallet", chainId = Chain.ETHEREUM,
        sender = "sender", recipient = "recipient", memo = null, amount = "1", additionalPayments = emptyList(),
        asset = "ETH", symbol = "ETH", staking = null, operation = null, createdAt = 0.0, reviewDigest = "digest-$id",
        review = SendArtifactReview(warnings = emptyList(), staking = null, transferTerms = null),
        preparedFields = emptyList(), signingPayloadHex = "", signedPayload = null, transactionHash = null,
        attempts = emptyList(), selectedEndpoints = listOf("node"),
    )

    private fun progress(artifact: SendArtifact, canDiscard: Boolean = true) = SendProgress(
        artifact = artifact, transaction = null,
        status = if (artifact.stage == SendStage.SIGNED) SendStatus.SIGNED else SendStatus.AWAITING_SIGNATURE,
        next = if (artifact.stage == SendStage.SIGNED) SendNextStep.BROADCAST else SendNextStep.SIGN,
        canRebroadcast = false, canRepair = false, canRecheck = false, canDiscard = canDiscard,
        kind = TransactionKind.SEND, needsRegistrationPassword = false,
    )

    /** A session on [staged], as core reads it. */
    private suspend fun sessionOn(staged: SendArtifact): SendSession {
        val session = SendSession { progress(it) }
        assertTrue(session.show(staged))
        return session
    }

    private suspend fun SendSession.show(staged: SendArtifact): Boolean =
        load(SendSession.Operation.RESUME, prepare = { staged }, loadEndpoints = { listOf("node") })

    @Test
    fun discardingAnUnsubmittedSendLeavesItsPage() = runTest {
        for (stage in SendStage.entries) {
            val session = sessionOn(artifact("send", stage))
            val deleted = mutableListOf<String>()
            var left = 0
            val discarded = session.discard(
                delete = { deleted += it },
                leave = {
                    left += 1
                    assertNull(session.artifact)
                },
            )
            assertTrue(discarded)
            assertEquals(listOf("send"), deleted)
            assertEquals(1, left)
            assertFalse(session.isBusy)
        }
    }

    /** Core says which sends can be: one that may be on the network cannot. */
    @Test
    fun aSendCoreKeepsIsNotDiscarded() = runTest {
        val session = SendSession { progress(it, canDiscard = false) }
        assertTrue(session.show(artifact("send")))
        val discarded = session.discard(
            delete = { fail("A submitted send is not deleted") },
            leave = { fail("Its page is not left") },
        )
        assertFalse(discarded)
        assertEquals("send", session.artifact?.id)
    }

    @Test
    fun aSendIsNeverDiscardedAndBroadcastAtOnce() = runTest {
        val session = sessionOn(artifact("send"))
        val deletion = CompletableDeferred<Unit>()
        val discard = async { session.discard(delete = { deletion.await() }, leave = {}) }
        runCurrent()
        assertEquals(SendSession.Operation.DISCARD, session.operation)
        var submitted = false
        session.broadcast { _, _ ->
            submitted = true
            artifact("send")
        }
        deletion.complete(Unit)
        assertTrue(discard.await())
        assertFalse("A send being deleted is not submitted", submitted)

        assertTrue(session.show(artifact("next")))
        val submission = CompletableDeferred<SendArtifact>()
        val broadcast = async { session.broadcast { _, _ -> submission.await() } }
        runCurrent()
        var deleted = false
        session.discard(delete = { deleted = true }, leave = {})
        submission.complete(artifact("next"))
        assertEquals("next", broadcast.await()?.id)
        assertFalse("A send being submitted is not deleted", deleted)
    }

    @Test
    fun discardCompletionLeavesTheSendThatReplacedItAlone() = runTest {
        val session = sessionOn(artifact("old"))
        val deletion = CompletableDeferred<Unit>()
        val discard = async { session.discard(delete = { deletion.await() }, leave = { fail("Not this page's send") }) }
        runCurrent()
        session.reset()
        assertTrue(session.show(artifact("new")))
        deletion.complete(Unit)
        assertTrue("The saved list is still read again", discard.await())
        assertEquals("new", session.artifact?.id)
    }

    @Test
    fun aRefusedDiscardKeepsTheSendAndSaysWhy() = runTest {
        val session = sessionOn(artifact("send"))
        val discarded = session.discard(
            delete = { throw DisplayedError("It may be on the network.") },
            leave = { fail("Its page is not left") },
        )
        assertFalse(discarded)
        assertEquals("send", session.artifact?.id)
        assertEquals("It may be on the network.", session.error)
        assertFalse(session.isBusy)
    }
}
