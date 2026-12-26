package com.precipite.spectra.staking

import com.precipite.spectra.app.AppState
import com.precipite.spectra.send.SendSession
import uniffi.spectra_core.BroadcastAttempt
import uniffi.spectra_core.Chain
import uniffi.spectra_core.FeeBound
import uniffi.spectra_core.NetworkFee
import uniffi.spectra_core.PreparedField
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.SendArtifactReview
import uniffi.spectra_core.SendNextStep
import uniffi.spectra_core.SendProgress
import uniffi.spectra_core.SendStage
import uniffi.spectra_core.SendStatus
import uniffi.spectra_core.StakingAction
import uniffi.spectra_core.StakingPosition
import uniffi.spectra_core.StakingPositionStatus
import uniffi.spectra_core.StakingRequest
import uniffi.spectra_core.StakingReview
import uniffi.spectra_core.SubmissionOutcome
import uniffi.spectra_core.TransactionKind

/** A staged stake, submitted to `node-b` when [submitted]. */
internal fun stakingArtifact(
    id: String = "staking-review",
    stage: SendStage = SendStage.PREPARED,
    submitted: Boolean = false,
    chain: Chain = Chain.SOLANA,
    registrationWalletId: String? = null,
    fundingAlreadyCompleted: Boolean = false,
) = SendArtifact(
    id = id, revision = 1uL, stage = stage, walletId = "wallet", chainId = chain,
    sender = "owner", recipient = "validator", memo = null, amount = "1.234567891", additionalPayments = emptyList(),
    asset = "native", symbol = "native",
    staking = StakingRequest(
        walletId = "wallet", chainId = chain, action = StakingAction.STAKE, validatorId = "validator",
        positionId = null, amount = "1.234567891", lockupSeconds = null, registrationWalletId = registrationWalletId,
    ),
    operation = null, createdAt = 0.0, reviewDigest = "immutable-review",
    review = SendArtifactReview(
        warnings = emptyList(),
        staking = StakingReview(
            feeIsDeductedFromAmount = false, fundingAlreadyCompleted = fundingAlreadyCompleted,
            refundableDeposit = "0.00228288", lockupSeconds = null, rewardPayoutIsDelayed = false,
        ),
        transferTerms = null,
        networkFee = NetworkFee(amount = "0.000005", bound = FeeBound.EXACT, value = null),
    ),
    preparedFields = listOf(PreparedField(name = "nonce", value = "7")), signingPayloadHex = "0102",
    signedPayload = if (stage == SendStage.SIGNED) "signed-content" else null,
    transactionHash = if (submitted) "exact-hash" else null,
    attempts = if (submitted) {
        listOf(
            BroadcastAttempt(
                endpoint = "node-b", attemptedAt = 0.0, outcome = SubmissionOutcome.ACCEPTED,
                transactionHash = "exact-hash", detail = "Accepted",
            ),
        )
    } else {
        emptyList()
    },
    selectedEndpoints = if (submitted) listOf("node-b") else emptyList(),
)

/**
 * Core's answer for a staged staking action: a submitted one is done and can
 * be checked again, one with nothing on chain can be discarded, and a
 * registering wallet is under a password.
 */
internal fun stakingProgress(artifact: SendArtifact, canRepair: Boolean = false): SendProgress {
    val submitted = artifact.attempts.isNotEmpty()
    return SendProgress(
        artifact = artifact, kind = TransactionKind.STAKE, transaction = null,
        status = when {
            submitted -> SendStatus.AWAITING_CONFIRMATION
            artifact.stage == SendStage.SIGNED -> SendStatus.SIGNED
            else -> SendStatus.AWAITING_SIGNATURE
        },
        next = when {
            submitted -> SendNextStep.DONE
            artifact.stage == SendStage.SIGNED -> SendNextStep.BROADCAST
            else -> SendNextStep.SIGN
        },
        canRebroadcast = false, canRepair = canRepair, canRecheck = submitted,
        canDiscard = !submitted && artifact.review.staking?.fundingAlreadyCompleted != true,
        needsRegistrationPassword = artifact.stage == SendStage.PREPARED && artifact.staking?.registrationWalletId != null,
    )
}

internal fun stakingPosition(id: String = "position", unstakable: String? = null) = StakingPosition(
    id = id, owner = "owner", validatorIdentifier = "validator", status = StakingPositionStatus.ACTIVE,
    stakedAmountSmallestUnit = "1234567891", unstakableAmountSmallestUnit = unstakable,
    unbondingAmountSmallestUnit = "0", withdrawableAmountSmallestUnit = "0", claimableRewardsSmallestUnit = null,
    pendingRewardsSmallestUnit = null, rewardsUnlockTimeUnix = null, unlockEpoch = null, unlockTimeUnix = null,
    availableActions = listOf(StakingAction.UNSTAKE),
)

/** Core's part of the staking page: an operation a test does not expect fails the step that calls it. */
internal fun stakingOperations(
    positions: suspend (String, Chain, List<String>, String?) -> List<StakingPosition> = { _, _, _, _ -> emptyList() },
    build: suspend (StakingRequest, String?) -> SendArtifact = { _, _ -> error("Nothing is built") },
    sign: suspend (String, String, String?, String?) -> SendArtifact = { _, _, _, _ -> error("Nothing is signed") },
    broadcast: suspend (String, List<String>) -> SendArtifact = { _, _ -> error("Nothing is submitted") },
    inspect: suspend (String) -> SendArtifact = { error("Nothing is resumed") },
    progress: suspend (SendArtifact) -> SendProgress = { stakingProgress(it) },
    recheck: suspend (String, String?) -> SendArtifact = { _, _ -> error("Nothing is checked") },
    repair: suspend (String, String?) -> SendArtifact = { _, _ -> error("Nothing is repaired") },
    discard: suspend (String) -> Unit = { error("Nothing is discarded") },
) = StakingOperations(
    validators = { _, _ -> emptyList() },
    positions = positions,
    saved = { emptyList() },
    build = build,
    endpoints = { listOf("node-a", "node-b") },
    sign = sign,
    broadcast = broadcast,
    inspect = inspect,
    progress = progress,
    recheck = recheck,
    repair = repair,
    discard = discard,
)

/** Put [artifact] on the page, as resuming it does. */
internal suspend fun StakingState.show(artifact: SendArtifact) {
    check(session.load(SendSession.Operation.RESUME, prepare = { artifact }, loadEndpoints = { listOf("node-a", "node-b") }))
}

/** Ask for [operation] and run it to its end, as its button does. */
internal suspend fun StakingState.run(operation: StakingState.Operation, app: AppState) {
    begin(operation)
    perform(checkNotNull(request).id, app)
}
