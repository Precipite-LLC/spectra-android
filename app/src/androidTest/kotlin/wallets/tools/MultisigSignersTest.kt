package com.precipite.spectra.wallets.tools

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.importPhraseWallet
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.models.walletState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.LocalizableMessage
import uniffi.spectra_core.MultisigAccount
import uniffi.spectra_core.MultisigPermissionChange
import uniffi.spectra_core.MultisigPolicyChange
import uniffi.spectra_core.MultisigScheme
import uniffi.spectra_core.MultisigSession
import uniffi.spectra_core.MultisigSignerChange
import uniffi.spectra_core.MultisigSignerRules
import uniffi.spectra_core.MultisigSignerWeight
import uniffi.spectra_core.MultisigSignerWeightChange
import uniffi.spectra_core.MultisigSubmission

/**
 * Changing who signs for an account, where a mistake locks it for good: the
 * editor asks for nothing until the set differs, and a change is signed only
 * once the user confirms the signers it lists.
 */
@RunWith(AndroidJUnit4::class)
class MultisigSignersTest {
    @get:Rule
    val compose = createComposeRule()

    private val owners = listOf(
        "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266",
        "0x3C44CdDdB6a900fa2b585dd299e03d12FA4293BC",
        "0x90F79bf6EB2c4f870365E785982E1f101E93b906",
    )
    private val joining = "0x15d34AAf54267DB7D7c367839AAf71A00a2C6A65"
    private val safe = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8"
    private val confirmation =
        "I checked every signer's address above, and understand that a mistake can lock this account for good."

    private fun account(chain: Chain, scheme: MultisigScheme, address: String, signerWalletIds: List<String> = emptyList()) =
        MultisigAccount(
            walletId = "account", chain = chain, scheme = scheme, address = address, permissions = emptyList(),
            warnings = emptyList(), submission = MultisigSubmission.AS_IS, paysTokens = true, signerRules = null,
            signerSets = emptyList(), signerWalletIds = signerWalletIds,
        )

    @Test
    fun aSetIsReviewedOnlyOnceItDiffers() = withIsolatedAppState {
        val wallet = walletState("Safe", Chain.ETHEREUM, safe)
        val set = MultisigSignerChange(null, owners.map { MultisigSignerWeight(it, 1uL) }, 2uL, null, null)
        val rules = MultisigSignerRules(maxSigners = 50u, maxWeight = 1uL, hasHighThreshold = false, removable = false)
        render(compose, {
            ChangeSignersView(wallet, ChangeSignersRoute(wallet.id, account(Chain.ETHEREUM, MultisigScheme.SAFE, safe), set), rules)
        }) {
            record("change-signers-of-a-safe")
            onNodeWithText("Review Change").assertIsNotEnabled()
            onAllNodesWithContentDescription("Remove").onFirst().performClick()
            onAllNodesWithContentDescription("Remove").assertCountEquals(2)
            onNodeWithText("Review Change").assertIsEnabled()
        }
    }

    @Test
    fun aWeightedSetTakesNoEmptyThreshold() = withIsolatedAppState {
        val address = "GBRPYHIL2CI3FNQ4BXLFMNDLFJUNPU2HY3ZMFSHONUCEOASW7QC7OX2H"
        val wallet = walletState("Treasury", Chain.STELLAR, address)
        val set = MultisigSignerChange(
            null,
            listOf(
                MultisigSignerWeight(address, 1uL),
                MultisigSignerWeight("GDW6AUTBXTOC7FIKUO5BOO3OGLK4SF7ZPOBLMQHMZDI45J2Z6VXRB5NR", 2uL),
            ),
            2uL, 3uL, null,
        )
        val rules = MultisigSignerRules(maxSigners = 21u, maxWeight = 255uL, hasHighThreshold = true, removable = false)
        render(compose, {
            val account = account(Chain.STELLAR, MultisigScheme.STELLAR_SIGNERS, address)
            ChangeSignersView(wallet, ChangeSignersRoute(wallet.id, account, set), rules)
        }) {
            record("change-signers-by-weight")
            val threshold = onNode(hasSetTextAction() and hasText("Weight to change signers"))
            threshold.performScrollTo().performTextReplacement("1")
            onNodeWithText("Review Change").assertIsEnabled()
            threshold.performTextReplacement("")
            onNodeWithText("Review Change").assertIsNotEnabled()
        }
    }

    @Test
    fun aChangeIsSignedOnlyOnceItsSignersAreConfirmed() = withIsolatedAppState {
        val owner = importPhraseWallet("Owner", Chain.ETHEREUM)
        val change = MultisigPolicyChange(
            permissions = listOf(
                MultisigPermissionChange(
                    name = "Safe 1.4.1", thresholdBefore = 2uL, threshold = 3uL,
                    signers = listOf(
                        MultisigSignerWeightChange(owners[0], 1uL, 1uL, owner.id),
                        MultisigSignerWeightChange(owners[1], 1uL, 1uL, null),
                        MultisigSignerWeightChange(owners[2], 1uL, 0uL, null),
                        MultisigSignerWeightChange(joining, 0uL, 1uL, null),
                    ),
                ),
            ),
            warnings = listOf(
                LocalizableMessage(
                    "%@: every signer's key is needed. Losing any one of them locks this permission for good.",
                    listOf("Safe 1.4.1"),
                ),
            ),
        )
        val session = MultisigSession(
            id = "session", walletId = "account", chain = Chain.ETHEREUM, scheme = MultisigScheme.SAFE, createdAt = null,
            problem = null, notice = null, takesSignatures = true, transactionId = "0x01", reviewDigest = "digest",
            threshold = 2uL, signers = emptyList(), signedWeight = 0uL, inputs = emptyList(), outputs = emptyList(),
            change = change, fee = "0", warnings = emptyList(), deposit = null, attached = null, sequence = "7",
            expiresAt = null, expiresAtHeight = null, complete = false, data = "{}", submittedTxid = null,
            cancellerWalletId = null,
        )
        render(compose, {
            MultisigSessionView(account(Chain.ETHEREUM, MultisigScheme.SAFE, safe, listOf(owner.id)), session)
        }) {
            // Discard is off only while the page reads the session again.
            waitUntilEnabled("Discard")
            record("a-change-of-signers")
            listOf("Added", "Removed", "2 → 3", "On this device: Owner").forEach { onNodeWithText(it).assertExists() }
            onNodeWithText("Sign").assertIsNotEnabled()
            onNodeWithText(confirmation).performScrollTo().performClick()
            onNodeWithText("Sign").assertIsEnabled()
            record("a-change-confirmed")
        }
    }
}
