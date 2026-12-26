package com.precipite.spectra.wallets.tools

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import uniffi.spectra_core.Chain
import uniffi.spectra_core.MultisigAccount
import uniffi.spectra_core.MultisigScheme
import uniffi.spectra_core.MultisigSession
import uniffi.spectra_core.MultisigSubmission
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.SendArtifactReview
import uniffi.spectra_core.SendStage

/** A Safe's session is executed by the owner chosen: its page is that wallet's, and so is the transaction. */
class SafeExecutionRouteTest {
    private val account = MultisigAccount(
        walletId = "safe", chain = Chain.ETHEREUM, scheme = MultisigScheme.SAFE, address = "0xsafe",
        permissions = emptyList(), warnings = emptyList(), submission = MultisigSubmission.BY_EXECUTOR,
        paysTokens = true, signerRules = null, signerSets = emptyList(),
        signerWalletIds = listOf("first owner", "second owner"),
    )
    private val session = MultisigSession(
        id = "session", walletId = "safe", chain = Chain.ETHEREUM, scheme = MultisigScheme.SAFE, createdAt = null,
        problem = null, notice = null, takesSignatures = true, transactionId = "0xhash", reviewDigest = "digest",
        threshold = 1uL, signers = emptyList(), signedWeight = 1uL, inputs = emptyList(), outputs = emptyList(),
        change = null, fee = "0", warnings = emptyList(), deposit = null, attached = null, sequence = "7", expiresAt = null, expiresAtHeight = null,
        complete = true, data = "", submittedTxid = null, cancellerWalletId = null,
    )
    private val built = SendArtifact(
        id = "execution", revision = 0uL, stage = SendStage.PREPARED, walletId = "second owner",
        chainId = Chain.ETHEREUM, sender = "0xowner", recipient = "0xsafe", memo = null, amount = "0",
        additionalPayments = emptyList(), asset = "ETH", symbol = "ETH", staking = null, operation = null,
        createdAt = 0.0, reviewDigest = "digest",
        review = SendArtifactReview(warnings = emptyList(), staking = null, transferTerms = null),
        preparedFields = emptyList(), signingPayloadHex = "", signedPayload = null, transactionHash = null,
        attempts = emptyList(), selectedEndpoints = emptyList(),
    )

    @Test
    fun theExecutionIsBuiltFromTheExecutorsWallet() = runTest {
        val route = SafeExecutionRoute(walletId = "second owner", account = account, session = session)
        val asked = mutableListOf<Pair<String, String>>()
        val artifact = route.build { sessionId, executorWalletId ->
            asked += sessionId to executorWalletId
            built
        }
        assertSame(built, artifact)
        assertEquals(listOf("session" to "second owner"), asked)
        assertEquals("The page is of the wallet that signs", artifact.walletId, route.walletId)
    }
}
