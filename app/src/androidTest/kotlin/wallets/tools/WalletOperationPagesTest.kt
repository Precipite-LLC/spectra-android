package com.precipite.spectra.wallets.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.withIsolatedAppState
import com.precipite.spectra.components.SpectraPage
import com.precipite.spectra.models.walletState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Brc20TransferInscription
import uniffi.spectra_core.Brc20TransferState
import uniffi.spectra_core.Brc20Transfers
import uniffi.spectra_core.Chain
import uniffi.spectra_core.WalletOperation
import uniffi.spectra_core.WalletSigning

/**
 * The pages that send BRC-20 tokens in two steps and deploy a Safe draw from
 * what core gives them, and offer only what can be done.
 */
@RunWith(AndroidJUnit4::class)
class WalletOperationPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val taproot = "bc1p5d7rjq7g6rdk2yhzks9smlaqtedr4dekq08ge8ztwac72sfr9rusxg3297"
    private val reveal = "8d0f4e3c1a2b3c4d5e6f708192a3b4c5d6e7f8091a2b3c4d5e6f708192a3b4c5"
    private val phrase = WalletSigning.SeedPhrase(passwordProtected = false)

    @Test
    fun onlyAnIndexedTransferIsSentOrCancelled() = withIsolatedAppState {
        val wallet = walletState("Main", Chain.BITCOIN, taproot, phrase)
        val transfers = listOf(
            Brc20TransferState.READY, Brc20TransferState.WAITING_FOR_CONFIRMATION, Brc20TransferState.REVEAL_MISSING,
            Brc20TransferState.NOT_COUNTED,
        ).mapIndexed { index, state ->
            Brc20TransferInscription(
                inscription = "${reveal}i$index", ticker = "ordi", amount = "12.5", address = taproot, state = state,
                revealTxid = reveal, commitTxid = reveal, transactionId = "stored",
            )
        }
        val moved = mutableListOf<Pair<String, Boolean>>()
        val submitted = mutableListOf<String>()
        render(compose, {
            SpectraPage(title = "BRC-20 Transfers") {
                Brc20TransferSection(
                    wallet = wallet,
                    transfers = Brc20Transfers(Chain.BITCOIN, transfers, complete = false),
                    onMove = { transfer, cancels -> moved += transfer.inscription to cancels },
                    onSubmitAgain = { submitted += it },
                )
            }
        }) {
            record("brc20-transfers")
            onAllNodesWithText("Send").assertCountEquals(1)
            onNodeWithText("Send").performClick()
            onNodeWithText("Cancel Transfer").performClick()
            onNodeWithText("Submit It Again").performClick()
            onNodeWithText("The indexer's list stopped short; the wallet may hold more transfers.").assertExists()
        }
        assertEquals(listOf("${reveal}i0" to false, "${reveal}i0" to true), moved)
        assertEquals(listOf("stored"), submitted)
    }

    @Test
    fun aWatchedWalletMovesNoTransfer() = withIsolatedAppState {
        val transfer = Brc20TransferInscription(
            inscription = "${reveal}i0", ticker = "ordi", amount = "12.5", address = taproot,
            state = Brc20TransferState.READY, revealTxid = reveal, commitTxid = null, transactionId = null,
        )
        render(compose, {
            Column {
                Brc20TransferSection(
                    wallet = walletState("Watched", Chain.BITCOIN, taproot),
                    transfers = Brc20Transfers(Chain.BITCOIN, listOf(transfer), complete = true),
                    onMove = { _, _ -> },
                    onSubmitAgain = {},
                )
                Text("end")
            }
        }) {
            onNodeWithText("12.5 ordi").assertExists()
            onAllNodesWithText("Send").assertCountEquals(0)
            onAllNodesWithText("Cancel Transfer").assertCountEquals(0)
        }
    }

    @Test
    fun inscribingShowsTheTextAndBothFees() = withIsolatedAppState {
        val inscription = WalletOperation.InscribeBrc20Transfer(
            ticker = "ordi", amount = "12.5", content = """{"p":"brc-20","op":"transfer","tick":"ordi","amt":"12.5"}""",
            inscription = "${reveal}i0", commitTxid = reveal, postage = "0.00000546", commitFee = "0.0000154",
            revealFee = "0.0000146",
        )
        render(compose, {
            SpectraPage(title = "Inscribe a Transfer") { Brc20InscriptionSections(inscription, Chain.BITCOIN) }
        }) {
            record("brc20-inscription")
            listOf("0.0000154 BTC", "0.0000146 BTC", "0.00000546 BTC").forEach { onNodeWithText(it).assertExists() }
        }
    }

    @Test
    fun takingAPaymentBackAsksForWhatWasInscribed() = withIsolatedAppState {
        val wallet = walletState("Main", Chain.BITCOIN, taproot, phrase)
        render(compose, { TakeBackBrc20View(wallet) }) {
            record("take-back-first-payment")
            onNodeWithText("Ticker").performTextInput("ordi")
            onNodeWithText("Review").assertIsNotEnabled()
            onNodeWithText("Amount").performTextInput("12.5")
            onNodeWithText("Review").assertIsEnabled()
        }
    }

    @Test
    fun aPaymentTakenBackSaysWhatReturnsAndWhatItWasFor() = withIsolatedAppState {
        val commit = WalletOperation.ReturnBrc20Commit(ticker = "ordi", amount = "12.5", address = taproot)
        render(compose, {
            SpectraPage(title = "Take Back a First Payment") {
                Brc20CommitReturnSection(commit, returned = "0.00000628", chain = Chain.BITCOIN)
            }
        }) {
            record("brc20-payment-taken-back")
            listOf("0.00000628 BTC", "12.5 ordi").forEach { onNodeWithText(it).assertExists() }
        }
    }

    @Test
    fun aSafeBeginsWithTheWalletAsItsOwner() = withIsolatedAppState {
        val wallet = walletState("Main", Chain.ETHEREUM, "0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266", phrase)
        render(compose, { WalletDeploySafeView(wallet) }) {
            record("new-safe")
            onAllNodesWithContentDescription("Remove").assertCountEquals(1)
            onNodeWithText("Review").assertIsEnabled()
            onNodeWithContentDescription("Remove").performClick()
            onNodeWithText("Review").assertIsNotEnabled()
        }
    }

    @Test
    fun aDeploymentShowsTheSafeAndItsOwners() = withIsolatedAppState {
        val deployment = WalletOperation.DeploySafe(
            safe = "0x70997970C51812dc3A010C7d01b50e0d17dc79C8",
            owners = listOf("0xf39Fd6e51aad88F6F4ce6aB8827279cffFb92266", "0x3C44CdDdB6a900fa2b585dd299e03d12FA4293BC"),
            threshold = 2uL,
            version = "1.4.1",
        )
        render(compose, { SpectraPage(title = "Deploy Safe") { SafeDeploymentSections(deployment, Chain.ETHEREUM) } }) {
            record("safe-deployment")
            onNodeWithText("0x7099 7970 C518 12dc 3A01 0C7d 01b5 0e0d 17dc 79C8").assertExists()
            onNodeWithText("2 of 2").assertExists()
        }
    }
}
