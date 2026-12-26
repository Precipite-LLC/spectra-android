package com.precipite.spectra.models

import uniffi.spectra_core.Chain
import uniffi.spectra_core.TransactionActions
import uniffi.spectra_core.TransactionDirection
import uniffi.spectra_core.TransactionKind
import uniffi.spectra_core.TransactionRecord
import uniffi.spectra_core.TransactionStatus

/** A record with every field a test does not name left empty. The app never builds one; core returns them. */
internal fun transactionRecord(
    kind: TransactionKind,
    assetDisplayName: String,
    symbol: String,
    chain: Chain,
    amount: String,
    deploymentId: String? = null,
) = TransactionRecord(
    actions = TransactionActions(recheckUnavailableReason = null, rebroadcastUnavailableReason = null),
    direction = TransactionDirection.NEUTRAL, submitted = false, deploymentId = deploymentId, id = "transaction",
    walletId = null, kind = kind, status = TransactionStatus.CONFIRMED, walletName = "Main Wallet",
    assetDisplayName = assetDisplayName, symbol = symbol, chainId = chain, amount = amount, address = "address",
    transactionHash = null, nonce = null, receiptBlockNumber = null, receiptGasUsed = null,
    receiptEffectiveGasPriceGwei = null, receiptNetworkFee = null, confirmationCount = null,
    confirmedNetworkFee = null, usedChangeOutput = null, sourceDerivationPath = null, changeDerivationPath = null,
    sourceAddress = null, changeAddress = null, failureReason = null, historySource = null, createdAtUnix = 0.0,
)
