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

/**
 * An answer is adopted only by the session that asked for it and only while
 * nothing newer was; only the step core names next runs; and a staged
 * transaction is discarded only while nothing was submitted of it, and never
 * while it is being submitted.
 */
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
    fun lateEndpointsCannotMixTwoResumedSends() = runTest {
        val session = SendSession { progress(it) }
        val oldNodes = CompletableDeferred<List<String>>()
        val old = async {
            session.load(SendSession.Operation.RESUME, prepare = { artifact("old") }, loadEndpoints = { oldNodes.await() })
        }
        runCurrent()
        assertNull("A send is not shown before its nodes arrive", session.artifact)
        session.reset()
        val newNodes = CompletableDeferred<List<String>>()
        val current = async {
            session.load(SendSession.Operation.RESUME, prepare = { artifact("new") }, loadEndpoints = { newNodes.await() })
        }
        runCurrent()
        oldNodes.complete(listOf("old-node"))
        assertFalse(old.await())
        assertEquals("The old request's end does not free the new one", SendSession.Operation.RESUME, session.operation)
        newNodes.complete(listOf("new-node"))
        assertTrue(current.await())
        assertEquals("new", session.artifact?.id)
        assertEquals(listOf("new-node"), session.endpoints)
        assertNull(session.operation)
    }

    @Test
    fun closingWhileAuthenticatingNeverSigns() = runTest {
        val session = sessionOn(artifact("old", SendStage.PREPARED))
        val authentication = CompletableDeferred<String?>()
        var signed = false
        val work = async {
            session.sign(
                password = null,
                authenticate = { authentication.await() },
                sign = { _, _, _ ->
                    signed = true
                    artifact("old")
                },
            )
        }
        runCurrent()
        session.reset()
        assertTrue(session.show(artifact("new", SendStage.PREPARED)))
        authentication.complete(null)
        work.await()
        assertFalse(signed)
        assertEquals("new", session.artifact?.id)
        assertNull(session.error)
    }

    @Test
    fun aClosedBuildsFailureCannotOverwriteTheNewSessionsError() = runTest {
        val session = SendSession { progress(it) }
        val build = CompletableDeferred<SendArtifact>()
        val work = async {
            session.load(SendSession.Operation.BUILD, prepare = { build.await() }, loadEndpoints = { listOf("node") })
        }
        runCurrent()
        session.reset()
        session.error = "current error"
        build.completeExceptionally(DisplayedError("obsolete"))
        assertFalse(work.await())
        assertEquals("current error", session.error)
        assertNull(session.artifact)
    }

    /** What was submitted belongs to the application even after the composer closes, and never reopens it. */
    @Test
    fun aBroadcastThatEndsAfterCloseReturnsItsResultAndLeavesTheNewSendAlone() = runTest {
        val session = SendSession { progress(it) }
        assertTrue(
            session.load(
                SendSession.Operation.RESUME,
                prepare = { artifact("old") },
                loadEndpoints = { listOf("node", "unselected") },
            ),
        )
        val submission = CompletableDeferred<SendArtifact>()
        var submitted: Pair<String, List<String>>? = null
        val work = async {
            session.broadcast { id, endpoints ->
                submitted = id to endpoints
                submission.await()
            }
        }
        runCurrent()
        assertEquals("old" to listOf("node"), submitted)
        session.reset()
        assertTrue(session.show(artifact("new")))
        session.error = "New session error"
        submission.complete(artifact("old"))
        assertEquals("old", work.await()?.id)
        assertEquals("new", session.artifact?.id)
        assertEquals("New session error", session.error)
    }

    /** A step core does not allow is not taken, whatever the artifact's stage. */
    @Test
    fun onlyCoresNextStepRuns() = runTest {
        var asked = false
        val done = SendSession { progress(it).copy(next = SendNextStep.DONE) }
        assertTrue(done.show(artifact("done")))
        val submitted = done.broadcast { _, _ ->
            asked = true
            artifact("done")
        }
        assertNull(submitted)
        val signed = sessionOn(artifact("signed"))
        signed.sign(
            password = null,
            authenticate = {
                asked = true
                null
            },
            sign = { _, _, _ -> artifact("signed") },
        )
        assertFalse("A finished send is not submitted again, nor a signed one signed", asked)
        assertEquals("signed", signed.artifact?.id)
    }

    /** A read that started before signing lands after it: the signed artifact's later revision stays. */
    @Test
    fun aReadStartedBeforeSigningCannotUndoIt() = runTest {
        val held = CompletableDeferred<Unit>()
        var reads = 0
        val session = SendSession { artifact ->
            reads += 1
            if (reads == 2) held.await()
            progress(artifact)
        }
        assertTrue(session.show(artifact("send", SendStage.PREPARED)))
        val stale = async { session.refresh() }
        runCurrent()
        assertEquals(2, reads)
        session.sign(
            password = null,
            authenticate = { null },
            sign = { _, _, _ -> artifact("send").copy(revision = 1uL) },
        )
        held.complete(Unit)
        stale.await()
        assertEquals(1uL, session.artifact?.revision)
        assertEquals(SendNextStep.BROADCAST, session.progress?.next)
    }

    /** Two reads of one revision: the one that started first and lands last does not replace the newer record. */
    @Test
    fun anOlderReadCannotReplaceANewerOne() = runTest {
        val held = CompletableDeferred<Unit>()
        var reads = 0
        val session = SendSession { artifact ->
            reads += 1
            when (reads) {
                1 -> progress(artifact)
                2 -> {
                    held.await()
                    progress(artifact).copy(status = SendStatus.AWAITING_CONFIRMATION)
                }
                else -> progress(artifact).copy(status = SendStatus.CONFIRMED)
            }
        }
        assertTrue(session.show(artifact("send")))
        val older = async { session.refresh() }
        runCurrent()
        session.refresh()
        assertEquals(SendStatus.CONFIRMED, session.progress?.status)
        held.complete(Unit)
        older.await()
        assertEquals(SendStatus.CONFIRMED, session.progress?.status)
    }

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
