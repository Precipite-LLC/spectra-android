package com.precipite.spectra.send

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.models.AmountPresentation
import com.precipite.spectra.models.AppLocalization
import com.precipite.spectra.models.displayName
import com.precipite.spectra.models.feeSymbol
import com.precipite.spectra.models.reviewWarningMessages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.FeeBound
import uniffi.spectra_core.FiatCurrency
import uniffi.spectra_core.HighRiskSendWarning
import uniffi.spectra_core.NetworkFee
import uniffi.spectra_core.ReviewWarning
import uniffi.spectra_core.SendArtifact
import uniffi.spectra_core.SendArtifactReview
import uniffi.spectra_core.SendPayment
import uniffi.spectra_core.SendStage

/**
 * What the signing prompt says of the transaction core built: the exact
 * amount, everyone it pays, the reviewed fee and every warning. Which step
 * comes next is core's, tested there.
 */
@RunWith(AndroidJUnit4::class)
class SendSigningConfirmationTest {
    private val amounts = AmountPresentation(assetPrecision = null, valuation = null, selectedFiatCurrency = FiatCurrency.USD)

    private fun artifact(
        warnings: List<ReviewWarning> = emptyList(),
        networkFee: NetworkFee? = null,
        additionalPayments: List<SendPayment> = emptyList(),
    ) = SendArtifact(
        id = "send-action", revision = 1uL, stage = SendStage.PREPARED, walletId = "wallet", chainId = Chain.ETHEREUM,
        sender = "0x1111111111111111111111111111111111111111", recipient = "0x2222222222222222222222222222222222222222",
        memo = null, amount = "1.000000000000000001", additionalPayments = additionalPayments,
        asset = "token-contract", symbol = "USDC", staking = null, operation = null, createdAt = 0.0, reviewDigest = "digest",
        review = SendArtifactReview(warnings = warnings, staking = null, transferTerms = null, networkFee = networkFee),
        preparedFields = emptyList(), signingPayloadHex = "02", signedPayload = null, transactionHash = null,
        attempts = emptyList(), selectedEndpoints = emptyList(),
    )

    private fun promptFor(artifact: SendArtifact) = sendSigningConfirmationMessage(artifact, amounts)

    private fun assertSays(prompt: String, words: String) = assertTrue("“$words” is missing from: $prompt", words in prompt)

    @Test
    fun thePromptStatesTheExactAmountAndTheWholeRecipient() {
        val built = artifact()
        val prompt = promptFor(built)
        assertSays(prompt, AmountPresentation.exactAmount("1.000000000000000001", "USDC"))
        assertSays(prompt, built.recipient)
        assertSays(prompt, Chain.ETHEREUM.displayName)
        assertFalse("A contract id names no asset to a reader", built.asset in prompt)
        assertFalse("A fee core did not review is not stated", AppLocalization.format("Network Fee: %@", "") in prompt)
        assertSays(
            promptFor(artifact(warnings = listOf(ReviewWarning.OwnAddress))),
            AppLocalization.string("This destination belongs to your wallet. Confirm intentional self-send."),
        )
    }

    @Test
    fun thePromptCarriesEveryWarningOfTheReview() {
        val built = artifact(
            warnings = listOf(
                ReviewWarning.Risk(HighRiskSendWarning.NewAddress),
                ReviewWarning.TokenFee(fee = "0.01", received = "0.99"),
                ReviewWarning.TransferHook(program = "Hook111"),
            ),
        )
        val prompt = promptFor(built)
        assertEquals(3, built.reviewWarningMessages.size)
        built.reviewWarningMessages.forEach { assertSays(prompt, it) }
        assertSays(prompt, "Hook111")
    }

    /** Every recipient a Bitcoin send pays is in the prompt, with what it is paid, in core's order. */
    @Test
    fun thePromptListsEveryFurtherRecipient() {
        val title = AppLocalization.string("Further Recipients")
        assertFalse(title in promptFor(artifact()))
        val prompt = promptFor(
            artifact(
                additionalPayments = listOf(
                    SendPayment(address = "bc1qsecond", amount = "0.2"),
                    SendPayment(address = "bc1qthird", amount = "0.03"),
                ),
            ),
        )
        assertSays(prompt, title)
        assertSays(prompt, "${AmountPresentation.exactAmount("0.2", "USDC")} · bc1qsecond")
        assertSays(prompt, "${AmountPresentation.exactAmount("0.03", "USDC")} · bc1qthird")
        assertTrue(prompt.indexOf("bc1qsecond") < prompt.indexOf("bc1qthird"))
    }

    @Test
    fun thePromptStatesTheReviewedFeeAndHowSureItIs() {
        val label = AppLocalization.format("Network Fee: %@", "")
        val fee = "${AmountPresentation.localizedDecimal("0.00042")} ${Chain.ETHEREUM.feeSymbol}"
        for ((bound, stated) in listOf(FeeBound.ESTIMATE to "≈ $fee", FeeBound.AT_MOST to "≤ $fee", FeeBound.EXACT to fee)) {
            val reviewed = NetworkFee(amount = "0.00042", bound = bound, value = null)
            assertSays(promptFor(artifact(networkFee = reviewed)), label + stated)
        }
    }
}
