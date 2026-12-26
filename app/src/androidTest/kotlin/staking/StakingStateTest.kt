package com.precipite.spectra.staking

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.SuspensionGate
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.AmountPresentation
import com.precipite.spectra.models.DisplayedError
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.SendStage
import uniffi.spectra_core.StakingAction
import uniffi.spectra_core.StakingPosition

/**
 * The staking page adopts an answer only for the wallet and the request it
 * belongs to; building, signing and submitting are each asked for on their
 * own, and closing the page before a key is used means it never is.
 */
@RunWith(AndroidJUnit4::class)
class StakingStateTest {
    // ── Positions ───────────────────────────────────────────────────────

    @Test
    fun changingWalletDropsTheOldWalletsPositions() = withIsolatedAppState {
        val oldRead = SuspensionGate<List<StakingPosition>>()
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(
                positions = { wallet, _, _, _ ->
                    if (wallet == "old") oldRead.hold() else listOf(stakingPosition("new-position"))
                },
            ),
        )
        staking.selectWallet("old")
        coroutineScope {
            val old = async { staking.loadWalletData() }
            oldRead.reached()
            staking.selectWallet("new")
            staking.loadWalletData()
            oldRead.resume(listOf(stakingPosition("old-position")))
            old.await()
        }
        assertEquals("new", staking.walletId)
        assertEquals(listOf("new-position"), staking.positions.map { it.id })
        assertTrue(staking.hasLoadedPositions)
    }

    @Test
    fun aLateReadCannotReplaceNewerPositions() = withIsolatedAppState {
        val oldRead = SuspensionGate<List<StakingPosition>>()
        var reads = 0
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(
                positions = { _, _, _, _ ->
                    reads += 1
                    if (reads == 1) oldRead.hold() else listOf(stakingPosition("current-position"))
                },
            ),
        )
        staking.selectWallet("wallet")
        coroutineScope {
            val old = async { staking.loadWalletData() }
            oldRead.reached()
            staking.loadWalletData()
            oldRead.resume(listOf(stakingPosition("obsolete-position")))
            old.await()
        }
        assertEquals(listOf("current-position"), staking.positions.map { it.id })
    }

    /** An unstake starts from the most core says can leave now, and from the whole stake where it names no limit. */
    @Test
    fun anUnstakeStartsFromWhatCanLeaveNow() = withIsolatedAppState {
        val staking = StakingState(Chain.SOLANA, bridge, stakingOperations())
        staking.selectWallet("wallet")
        staking.selectPosition(stakingPosition(), StakingAction.UNSTAKE)
        assertEquals(AmountPresentation.decimalFieldText("1.234567891"), staking.amount)
        staking.selectPosition(stakingPosition(unstakable = "1000000000"), StakingAction.UNSTAKE)
        assertEquals(AmountPresentation.decimalFieldText("1"), staking.amount)
    }

    // ── Closing the page ────────────────────────────────────────────────

    @Test
    fun closingWhileABuildIsAuthorizedNeverUsesTheKey() = withIsolatedAppState {
        var built = false
        val authentication = SuspensionGate<String?>()
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(
                build = { _, _ ->
                    built = true
                    stakingArtifact()
                },
            ),
            authentication = { authentication.hold() },
        )
        staking.selectWallet("wallet")
        staking.validatorId = "validator"
        staking.amount = "1"
        staking.password.setTextAndPlaceCursorAtEnd("secret")
        coroutineScope {
            val work = async { staking.run(StakingState.Operation.Build, app) }
            authentication.reached()
            staking.cancel()
            authentication.resume(null)
            work.await()
        }
        assertFalse(built)
        assertNull(staking.session.artifact)
        assertEquals("", staking.password.text.toString())
        assertFalse(staking.isBusy)
    }

    @Test
    fun changingWalletWhileASignatureIsAuthorizedNeverSigns() = withIsolatedAppState {
        var signed = false
        val authentication = SuspensionGate<String?>()
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(
                sign = { _, _, _, _ ->
                    signed = true
                    stakingArtifact(stage = SendStage.SIGNED)
                },
            ),
            authentication = { authentication.hold() },
        )
        staking.selectWallet("wallet")
        staking.show(stakingArtifact())
        staking.password.setTextAndPlaceCursorAtEnd("secret")
        coroutineScope {
            val work = async { staking.run(StakingState.Operation.Sign, app) }
            authentication.reached()
            staking.selectWallet("other-wallet")
            authentication.resume(null)
            work.await()
        }
        assertFalse(signed)
        assertEquals("other-wallet", staking.walletId)
        assertNull(staking.session.artifact)
        assertEquals("", staking.password.text.toString())
    }

    /** What was submitted belongs to the application: its completion runs, and the closed page stays closed. */
    @Test
    fun aBroadcastsCompletionSurvivesClosingThePage() = withIsolatedAppState {
        val submission = SuspensionGate<SendArtifact>()
        var completed: String? = null
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(broadcast = { _, _ -> submission.hold() }),
            broadcastCompletion = { completed = it.id },
        )
        staking.selectWallet("wallet")
        staking.show(stakingArtifact(stage = SendStage.SIGNED))
        staking.session.select("node-b", selected = true)
        coroutineScope {
            val work = async { staking.run(StakingState.Operation.Broadcast, app) }
            submission.reached()
            staking.cancel()
            submission.resume(stakingArtifact(stage = SendStage.SIGNED, submitted = true))
            work.await()
        }
        assertEquals("staking-review", completed)
        assertNull(staking.session.artifact)
    }

    // ── Build, sign, submit ─────────────────────────────────────────────

    /** Each step runs only when asked for, on the reviewed digest and the nodes chosen; the password typed once serves both. */
    @Test
    fun buildingSigningAndSubmittingAreSeparateSteps() = withIsolatedAppState {
        val calls = mutableListOf<String>()
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(
                build = { request, password ->
                    calls.add("build ${request.walletId} ${request.validatorId} ${request.amount} $password")
                    stakingArtifact()
                },
                sign = { id, digest, password, _ ->
                    calls.add("sign $id $digest $password")
                    stakingArtifact(stage = SendStage.SIGNED)
                },
                broadcast = { id, endpoints ->
                    calls.add("broadcast $id $endpoints")
                    stakingArtifact(stage = SendStage.SIGNED, submitted = true)
                },
            ),
            authentication = { null },
            broadcastCompletion = { calls.add("completed ${it.id}") },
        )
        staking.selectWallet("wallet")
        staking.validatorId = "validator"
        staking.amount = AmountPresentation.decimalFieldText("1.234567891")
        staking.password.setTextAndPlaceCursorAtEnd("typed-once")

        staking.run(StakingState.Operation.Build, app)
        assertEquals(listOf("build wallet validator 1.234567891 typed-once"), calls)
        assertTrue("No node is chosen for the user", staking.session.selectedEndpoints.isEmpty())

        calls.clear()
        staking.run(StakingState.Operation.Sign, app)
        assertEquals(listOf("sign staking-review immutable-review typed-once"), calls)

        calls.clear()
        staking.session.select("node-b", selected = true)
        staking.run(StakingState.Operation.Broadcast, app)
        assertEquals(listOf("broadcast staking-review [node-b]", "completed staking-review"), calls)
        assertNull(staking.stepError)
    }

    /** A Bitcoin stake is registered by a Babylon wallet, which signs with its own password; both are forgotten with the page. */
    @Test
    fun aBitcoinStakeSignsWithItsRegisteringWalletsPassword() = withIsolatedAppState {
        var registeredBy: String? = null
        var passwords: Pair<String?, String?>? = null
        val staking = StakingState(
            Chain.BITCOIN, bridge,
            stakingOperations(
                build = { request, _ ->
                    registeredBy = request.registrationWalletId
                    stakingArtifact(chain = Chain.BITCOIN, registrationWalletId = "babylon-wallet")
                },
                sign = { _, _, password, registrationPassword ->
                    passwords = password to registrationPassword
                    stakingArtifact(
                        stage = SendStage.SIGNED, chain = Chain.BITCOIN, registrationWalletId = "babylon-wallet",
                    )
                },
            ),
            authentication = { null },
        )
        staking.selectWallet("wallet")
        assertEquals(Chain.BABYLON, staking.rules.registrationWalletChain)
        staking.validatorId = "validator"
        staking.amount = AmountPresentation.decimalFieldText("0.005")
        staking.registrationWalletId = "babylon-wallet"
        staking.password.setTextAndPlaceCursorAtEnd("bitcoin-password")
        staking.registrationPassword.setTextAndPlaceCursorAtEnd("babylon-password")
        staking.run(StakingState.Operation.Build, app)
        assertNull(staking.stepError)
        assertEquals("babylon-wallet", registeredBy)
        assertEquals("babylon-wallet", staking.registeringWalletId)
        staking.run(StakingState.Operation.Sign, app)
        assertEquals("bitcoin-password" to "babylon-password", passwords)
        staking.cancel()
        assertEquals("", staking.password.text.toString())
        assertEquals("", staking.registrationPassword.text.toString())
    }

    @Test
    fun aFailedBuildKeepsThePasswordAndShowsItsErrorAtTheForm() = withIsolatedAppState {
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(build = { _, _ -> throw DisplayedError("Wrong password") }),
            authentication = { null },
        )
        staking.selectWallet("wallet")
        staking.validatorId = "validator"
        staking.amount = "1"
        staking.password.setTextAndPlaceCursorAtEnd("typo")
        staking.run(StakingState.Operation.Build, app)
        assertEquals("typo", staking.password.text.toString())
        assertEquals("Wrong password", staking.stepError)
        assertNull(staking.positionsError)
    }

    // ── A saved stake ───────────────────────────────────────────────────

    /** Resuming shows the saved review as it is: `stakingOperations` fails a build or a signature. */
    @Test
    fun resumingNeitherBuildsNorSigns() = withIsolatedAppState {
        val saved = stakingArtifact("saved-review", stage = SendStage.SIGNED)
        val staking = StakingState(
            Chain.SOLANA, bridge,
            stakingOperations(inspect = { if (it == saved.id) saved else error("Another send") }),
        )
        staking.selectWallet("wallet")
        staking.run(StakingState.Operation.Resume(saved.id), app)
        assertNull(staking.stepError)
        assertEquals(saved, staking.session.artifact)
        assertEquals(listOf("node-a", "node-b"), staking.session.endpoints)
        assertTrue(staking.session.selectedEndpoints.isEmpty())
    }

    /** On a network whose status is private, checking authorizes that one read and repeats no staking step. */
    @Test
    fun aPrivateRecheckAuthorizesOnlyTheRead() = withIsolatedAppState {
        var authorizations = 0
        val reads = mutableListOf<String>()
        val submitted = stakingArtifact(stage = SendStage.SIGNED, submitted = true, chain = Chain.ICP)
        val staking = StakingState(
            Chain.ICP, bridge,
            stakingOperations(
                recheck = { id, password ->
                    reads.add("$id $password")
                    submitted
                },
            ),
            authentication = {
                authorizations += 1
                null
            },
        )
        staking.selectWallet("wallet")
        staking.show(submitted)
        staking.password.setTextAndPlaceCursorAtEnd("read-password")
        staking.run(StakingState.Operation.Recheck, app)
        assertEquals(1, authorizations)
        assertEquals(listOf("staking-review read-password"), reads)
        assertNull(staking.stepError)
        assertEquals("staking-review", staking.session.artifact?.id)
        assertEquals("Kept for the page's next step", "read-password", staking.password.text.toString())
    }

    /** Repairing an interrupted neuron gives a new review, which is signed and submitted as any other. */
    @Test
    fun aRepairIsReviewedBeforeItIsSigned() = withIsolatedAppState {
        val recovered = stakingArtifact(chain = Chain.ICP, fundingAlreadyCompleted = true)
            .copy(revision = 2uL, reviewDigest = "reviewed-recovery")
        val calls = mutableListOf<String>()
        val staking = StakingState(
            Chain.ICP, bridge,
            stakingOperations(
                progress = { stakingProgress(it, canRepair = it.attempts.isNotEmpty()) },
                repair = { id, password ->
                    calls.add("repair $id $password")
                    recovered
                },
                sign = { id, digest, password, _ ->
                    calls.add("sign $id $digest $password")
                    recovered.copy(stage = SendStage.SIGNED)
                },
            ),
            authentication = { null },
        )
        staking.selectWallet("wallet")
        staking.show(stakingArtifact(stage = SendStage.SIGNED, submitted = true, chain = Chain.ICP))
        staking.password.setTextAndPlaceCursorAtEnd("repair-password")
        staking.run(StakingState.Operation.Repair, app)
        assertEquals(listOf("repair staking-review repair-password"), calls)
        assertEquals(recovered, staking.session.artifact)
        assertTrue(staking.session.selectedEndpoints.isEmpty())
        staking.run(StakingState.Operation.Sign, app)
        assertEquals("sign staking-review reviewed-recovery repair-password", calls.last())
        assertEquals(SendStage.SIGNED, staking.session.artifact?.stage)
    }

    /** Repairing is core's to allow: a stake core does not offer it on is not rebuilt, whatever its stage. */
    @Test
    fun aRepairWaitsForCoreToAllowIt() = withIsolatedAppState {
        val submitted = stakingArtifact(stage = SendStage.SIGNED, submitted = true, chain = Chain.ICP)
        val staking = StakingState(Chain.ICP, bridge, stakingOperations(), authentication = { null })
        staking.selectWallet("wallet")
        staking.show(submitted)
        staking.run(StakingState.Operation.Repair, app)
        assertNull(staking.stepError)
        assertEquals(submitted, staking.session.artifact)
        assertFalse(staking.isBusy)
    }

    /** The page reads its saved stakes again for the new session a discard leaves it with. */
    @Test
    fun discardingASavedStakeReturnsToTheForm() = withIsolatedAppState {
        val deleted = mutableListOf<String>()
        val staking = StakingState(Chain.SOLANA, bridge, stakingOperations(discard = { deleted.add(it) }))
        staking.selectWallet("wallet")
        staking.show(stakingArtifact(stage = SendStage.SIGNED))
        val session = staking.session.id
        staking.run(StakingState.Operation.Discard, app)
        assertEquals(listOf("staking-review"), deleted)
        assertNull(staking.session.artifact)
        assertNotEquals(session, staking.session.id)
        assertFalse(staking.isBusy)
    }

    /** A rebuilt neuron has no submission of its own, but its funding is on chain: it is not deleted. */
    @Test
    fun aRebuiltNeuronIsNotDiscarded() = withIsolatedAppState {
        val recovered = stakingArtifact(chain = Chain.ICP, fundingAlreadyCompleted = true)
        val staking = StakingState(Chain.ICP, bridge, stakingOperations())
        staking.selectWallet("wallet")
        staking.show(recovered)
        staking.run(StakingState.Operation.Discard, app)
        assertNull(staking.stepError)
        assertEquals(recovered, staking.session.artifact)
    }
}
