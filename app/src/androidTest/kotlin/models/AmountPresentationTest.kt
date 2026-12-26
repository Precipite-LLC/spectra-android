package com.precipite.spectra.models

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.AssetPrecisionCatalog
import uniffi.spectra_core.Chain
import uniffi.spectra_core.FiatCurrency
import uniffi.spectra_core.QuotedTotal
import uniffi.spectra_core.TransactionKind
import uniffi.spectra_core.isValidAmountInput
import java.util.Locale

/** An amount or a value is shown as core gave it, and one core did not give is not made up. */
@RunWith(AndroidJUnit4::class)
class AmountPresentationTest {
    private fun display(assetPrecision: AssetPrecisionCatalog? = null) =
        AmountPresentation(assetPrecision, valuation = null, selectedFiatCurrency = FiatCurrency.EUR)

    @Test
    fun whatCoreHasNotSaidIsNotInvented() {
        val display = display()
        assertEquals("—", display.formattedAssetAmountValue("1", "ethereum:native"))
        assertNull(display.formattedFiatIfAvailable(null))
        assertNull(display.formattedFiatIfAvailable(Double.POSITIVE_INFINITY))
        assertEquals("—", display.formattedFiat(null))
        assertEquals("—", display.formattedQuotedTotal(null))
    }

    @Test
    fun aPartialTotalShowsTheValuedFigureAlone() {
        val display = display()
        val partial = QuotedTotal(total = 6000.0, unpricedCount = 1uL, fiatTotal = 5400.0, unreadWalletCount = 0uL, isUnread = false)
        assertEquals(display.formattedFiat(5400.0), display.formattedQuotedTotal(partial))
    }

    @Test
    fun aCompactAmountIsCutAndADetailKeepsEveryDigit() {
        val display = display(
            AssetPrecisionCatalog(byDeploymentId = mapOf("bitcoin:native" to 8u, "ethereum:native" to 18u), unknownDecimals = 18u),
        )
        val transaction = transactionRecord(
            kind = TransactionKind.RECEIVE, assetDisplayName = "Bitcoin", symbol = "BTC", chain = Chain.BITCOIN,
            amount = "1234.12345678", deploymentId = "bitcoin:native",
        )
        assertNotEquals(display.formattedTransactionDetailAmount(transaction), display.formattedTransactionAmount(transaction))
        assertTrue("12345678" in display.formattedTransactionDetailAmount(transaction))
        assertTrue(display.formattedAssetAmountValue("0.000000000000000001", "ethereum:native").startsWith("<"))
    }

    /** A decimal keyboard types the region's separator; core reads only `.`. */
    @Test
    fun aTypedDecimalReachesCoreWithAPoint() {
        assertEquals("1.5", AmountPresentation.canonicalDecimalInput(" 1,5 ", Locale.GERMANY))
        assertTrue(isValidAmountInput(AmountPresentation.canonicalDecimalInput("0,25", Locale.GERMANY), 8u))
        assertEquals("1.5", AmountPresentation.canonicalDecimalInput("1.5", Locale.US))
    }
}
