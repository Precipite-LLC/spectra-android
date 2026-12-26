package com.precipite.spectra.wallets.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.precipite.spectra.app.importPhraseWallet
import com.precipite.spectra.app.withIsolatedAppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.Chain
import uniffi.spectra_core.DappAnchor
import uniffi.spectra_core.DappApproval
import uniffi.spectra_core.DappApprovalRequest
import uniffi.spectra_core.DappAssetAmount
import uniffi.spectra_core.DappBabylonAction
import uniffi.spectra_core.DappBabylonReview
import uniffi.spectra_core.DappCommitteeMember
import uniffi.spectra_core.DappDataReview
import uniffi.spectra_core.DappDataSigner
import uniffi.spectra_core.DappDrepAction
import uniffi.spectra_core.DappDrepChange
import uniffi.spectra_core.DappGenesisMessage
import uniffi.spectra_core.DappGenesisReview
import uniffi.spectra_core.DappGenesisWallet
import uniffi.spectra_core.DappGovernanceItem
import uniffi.spectra_core.DappListedCoin
import uniffi.spectra_core.DappListedInscription
import uniffi.spectra_core.DappListedRune
import uniffi.spectra_core.DappListingReview
import uniffi.spectra_core.DappMessageReview
import uniffi.spectra_core.DappOutputReview
import uniffi.spectra_core.DappParameterChange
import uniffi.spectra_core.DappProposalKind
import uniffi.spectra_core.DappProposalReview
import uniffi.spectra_core.DappTransactionReview
import uniffi.spectra_core.DappTreasuryWithdrawal
import uniffi.spectra_core.DappVoteChoice
import uniffi.spectra_core.DappVoteReview
import uniffi.spectra_core.MessageScheme
import uniffi.spectra_core.WalletState

/**
 * Each approval's page says what core decoded, the parts a user must not
 * miss included, and drawing one answers nothing.
 */
@RunWith(AndroidJUnit4::class)
class DappApprovalPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private val address =
        "addr1qx2fxv2umyhttkxyxp8x0dlpdt3k6cwng5pxj3jhsydzer3n0d3vllmyqwsx5wktcd8cc3sq835lu7drv2xwl2wywfgse35a3x"
    private val bitcoinAddress = "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4"
    private val genesisAddress = "bbn1w508d6qejxtdg4y5r3zarvary0c5xw7kjx0yfa"
    private val validator = "bbnvaloper1w508d6qejxtdg4y5r3zarvary0c5xw7kw5qm3v"
    private val hash = "8d0f4e3c1a2b3c4d5e6f708192a3b4c5d6e7f8091a2b3c4d5e6f708192a3b4c5"
    private val finalityProvider = "d23c2c25e1fcf8fd1c21b9a402c19e2e309e531e45e92fb1e9805b6056b0cc76"
    private val drep = "drep1ygqq9r4lw3x5s7q8t0v2n6m4k3j9h8g7f5d2s0a9w8e7r6s5t4d3c2"
    private val action = "gov_action1zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3zyg3zygsq6dmejn"
    private val anchor = DappAnchor("https://app.example/reason.jsonld", finalityProvider)

    /** An approval, and what its page has to say, in the page's order. */
    private class Asked(val name: String, val wallet: WalletState, val request: DappApprovalRequest, vararg val says: String)

    private fun transaction(vararg governance: DappGovernanceItem) = DappApprovalRequest.SignTransaction(
        DappTransactionReview(
            transactionId = hash, adaChange = "-12.345678", assetChanges = emptyList<DappAssetAmount>(), fee = "0.181253",
            outputs = listOf(DappOutputReview(address, "10", emptyList(), isScript = false)), scriptSpends = emptyList(),
            collateral = null, mint = emptyList(), stakeActions = emptyList(), governance = governance.toList(),
            message = null, runsScripts = false, othersSign = false, signsWith = listOf(address),
        ),
    )

    private fun proposal(kind: DappProposalKind, returnsHere: Boolean = true) =
        transaction(DappGovernanceItem.Proposal(DappProposalReview(kind, "100000", address, returnsHere, anchor)))

    private val listing = DappApprovalRequest.SignListing(
        DappListingReview(
            coins = listOf(
                DappListedCoin(
                    outpoint = "$hash:0", value = "0.00000546",
                    inscriptions = listOf(DappListedInscription("${hash}i0", 98_765_432, "image/webp")),
                    unnamedInscriptions = 1uL, runes = listOf(DappListedRune("840000:3", "UNCOMMON•GOODS", "⧉", "12")),
                    paysAddress = bitcoinAddress, pays = "0.01500546", price = "0.015",
                ),
            ),
            price = "0.015", unsignedInputs = 2u, finalizes = false,
        ),
    )

    private val slashing = DappApprovalRequest.SignBabylon(
        DappBabylonReview(
            action = DappBabylonAction.ALLOW_SLASHING, transactionId = hash, amount = "0.05", fee = "0.00002",
            burned = "0.00005", paysAddress = bitcoinAddress, receives = "0.04993",
            finalityProviders = listOf(finalityProvider), stakingBlocks = 64_000u, unbondingBlocks = 301u,
        ),
    )

    private fun genesis(wallet: WalletState) = DappApprovalRequest.SignGenesis(
        DappGenesisReview(
            walletId = wallet.id, walletName = wallet.name, address = genesisAddress, fee = "0.004", memo = "hello",
            messages = listOf(
                DappGenesisMessage.RegisterStake(hash, "0.05", listOf(finalityProvider), 64_000u, 301u),
                DappGenesisMessage.ClaimStakeRewards,
                DappGenesisMessage.Delegate(validator, "10"),
                DappGenesisMessage.Undelegate(validator, "2.5"),
                DappGenesisMessage.ClaimDelegationRewards(validator),
            ),
        ),
    )

    @Test
    fun everyApprovalSaysWhatItSigns() = withIsolatedAppState {
        val cardano = importPhraseWallet("Cardano", Chain.CARDANO)
        val bitcoin = importPhraseWallet("Bitcoin", Chain.BITCOIN)
        val rewards = importPhraseWallet("Rewards", Chain.BABYLON, password = "a long password")
        val asked = listOf(
            Asked(
                "connect-governance", cardano, DappApprovalRequest.ConnectGovernance,
                "It also wants to read your DRep key and stake key, and to ask you to sign votes, proposals and DRep certificates.",
            ),
            Asked(
                "governance", cardano,
                transaction(
                    DappGovernanceItem.Vote(DappVoteReview(drep, own = true, action, DappVoteChoice.YES, anchor)),
                    DappGovernanceItem.Drep(DappDrepChange(drep, own = false, DappDrepAction.Register("500", anchor))),
                    DappGovernanceItem.Donation("5"),
                    DappGovernanceItem.TreasuryValue("1500000000"),
                ),
                "This wallet's DRep key",
                "Registers as a DRep, paying a 500 ADA deposit.",
                "Not this wallet's: it counts only with that DRep's own signature.",
                "Gives 5 ADA to the treasury.",
            ),
            Asked(
                "treasury-withdrawal", cardano,
                proposal(
                    DappProposalKind.TreasuryWithdrawals(listOf(DappTreasuryWithdrawal(address, "250000")), finalityProvider),
                    returnsHere = false,
                ),
                "Pays ADA out of the treasury",
                "The deposit returns to an address that is not this wallet's.",
            ),
            Asked(
                "committee", cardano,
                proposal(
                    DappProposalKind.UpdateCommittee(action, listOf(drep), listOf(DappCommitteeMember(drep, 600uL)), "2/3"),
                ),
                "Changes the constitutional committee", "Removes", "Adds, until epoch 600", "2/3",
            ),
            Asked(
                "parameters", cardano,
                proposal(DappProposalKind.ParameterChange(null, listOf(DappParameterChange("minFeeA", "44")), finalityProvider)),
                "Changes the protocol's parameters", "minFeeA", "Guardrails Script",
            ),
            Asked("hard-fork", cardano, proposal(DappProposalKind.HardFork(action, 11uL, 0uL)), "Hard fork to protocol version 11.0"),
            Asked("info", cardano, proposal(DappProposalKind.Info), "Asks for opinions and changes nothing"),
            Asked(
                "sign-data", cardano,
                DappApprovalRequest.SignData(DappDataReview(drep, DappDataSigner.DREP, null, "48656c6c6f")),
                "DRep", "Your DRep key signs it.",
            ),
            Asked(
                "listing", bitcoin, listing,
                "0.015 BTC", "Inscription #98765432", "UNCOMMON•GOODS", "0.01500546 BTC", "Leaves 2 inputs for others to sign.",
            ),
            Asked(
                "slashing", bitcoin, slashing,
                "Let part of the stake be burned if its finality provider signs two blocks at one height",
                "0.00005 BTC", "The page sends this transaction itself.",
            ),
            Asked(
                "sign-genesis", bitcoin, genesis(rewards),
                "Register a Bitcoin stake of 0.05 BTC", "Stake 10 BABY with $validator", "0.004 BABY",
                "The password of Rewards.",
            ),
            Asked(
                "sign-message", bitcoin,
                DappApprovalRequest.SignMessage(
                    DappMessageReview(bitcoinAddress, "Sign in to app.example", MessageScheme.BIP322, genesisAddress),
                ),
                "This message proves your Bitcoin key stakes for $genesisAddress.",
            ),
        )
        val replies = mutableListOf<String>()
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        var shown by mutableStateOf(asked.first())
        render(compose, {
            key(shown.name) {
                val browser = DappBrowserState(app, shown.wallet, scope, "https://app.example")
                val signs = shown.request != DappApprovalRequest.ConnectGovernance
                DappApprovalView(shown.wallet, browser, pending(shown.request, signs) { replies += it })
            }
        }) {
            asked.forEach { one ->
                runOnUiThread { shown = one }
                waitForIdle()
                val isPage = one.request != DappApprovalRequest.ConnectGovernance
                if (isPage) record("dapp-${one.name}")
                one.says.forEach { said ->
                    val node = onAllNodes(hasText(said))
                    assertTrue("${one.name}: $said", node.fetchSemanticsNodes().isNotEmpty())
                    if (isPage) node[0].performScrollTo()
                }
                if (isPage) record("dapp-${one.name}-end")
            }
        }
        assertTrue("Drawing an approval must never answer the page", replies.isEmpty())
    }

    @Test
    fun theGenesisWalletPickedIsTheOneConnected() = withIsolatedAppState {
        val bitcoin = importPhraseWallet("Bitcoin", Chain.BITCOIN)
        val request = pending(
            DappApprovalRequest.ConnectGenesis(
                listOf(
                    DappGenesisWallet("1", "Rewards", genesisAddress, "rewards"),
                    DappGenesisWallet("2", "Savings", genesisAddress, "savings"),
                ),
            ),
            signs = true,
        ) {}
        val browser = DappBrowserState(app, bitcoin, CoroutineScope(Dispatchers.Main + SupervisorJob()), "https://app.example")
        render(compose, { DappApprovalView(bitcoin, browser, request) }) {
            onNode(hasText("Rewards") and isSelectable()).assertIsSelected()
            onNodeWithText("Savings").performClick()
            onNode(hasText("Savings") and isSelectable()).assertIsSelected()
            record("dapp-connect-genesis")
        }
        assertEquals("savings", request.digest)
    }

    private fun pending(request: DappApprovalRequest, signs: Boolean, reply: (String) -> Unit) = PendingDappRequest(
        order = 0, origin = "https://app.example", request = "{}", approval = DappApproval(request, "digest", signs),
        reply = reply,
    )
}
