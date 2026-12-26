package com.precipite.spectra.wallets.tools

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.spectra_core.MultisigSignerChange
import uniffi.spectra_core.MultisigSignerRules
import uniffi.spectra_core.MultisigSignerWeight

/** A signer set being edited asks core for exactly what its fields show, and for nothing it cannot mean. */
class SignerSetEditTest {
    private val counted = MultisigSignerRules(maxSigners = 3u, maxWeight = 1uL, hasHighThreshold = false, removable = false)
    private val weighted = MultisigSignerRules(maxSigners = 20u, maxWeight = 255uL, hasHighThreshold = true, removable = true)

    private fun set(vararg signers: Pair<String, ULong>, threshold: ULong, high: ULong? = null) = MultisigSignerChange(
        permission = "active",
        signers = signers.map { (signer, weight) -> MultisigSignerWeight(signer, weight) },
        threshold = threshold,
        highThreshold = high,
        expiresInSecs = null,
    )

    @Test
    fun anUntouchedSetIsAskedForAsItIs() {
        val current = set("a" to 1uL, "b" to 2uL, threshold = 2uL, high = 3uL)
        assertEquals(current, SignerSetEdit.of(current).change("active", weighted))
    }

    @Test
    fun aThresholdOfNoneIsTheOneSignatureItTakes() {
        val change = SignerSetEdit.of(set("a" to 1uL, threshold = 0uL, high = 0uL)).change("active", weighted)
        assertEquals(1uL, change.threshold)
        assertEquals(1uL, change.highThreshold)
    }

    @Test
    fun theHigherThresholdIsAskedForOnlyWhereTheNetworkKeepsOne() {
        val edit = SignerSetEdit.of(set("a" to 1uL, threshold = 1uL))
        assertNull(edit.change("active", counted).highThreshold)
    }

    @Test
    fun aSignerJoinsOnceAndOnlyWhileThereIsRoom() {
        val edit = SignerSetEdit.of(set("a" to 1uL, "b" to 1uL, threshold = 1uL))
        assertFalse(edit.canAdd("", counted))
        assertFalse("A signer already there", edit.canAdd("b", counted))
        assertTrue(edit.canAdd("c", counted))
        edit.add("c")
        assertFalse("The network takes three", edit.canAdd("d", counted))
        edit.remove("a")
        assertEquals(listOf("b", "c"), edit.signers.map { it.signer })
        assertTrue(edit.canAdd("d", counted))
    }

    /** A cleared field reads as 0, which would drop a signer or leave the account open to anyone. */
    @Test
    fun aClearedFieldIsNotAskedFor() {
        val edit = SignerSetEdit.of(set("a" to 1uL, "b" to 2uL, threshold = 2uL, high = 3uL))
        assertTrue(edit.isFilledIn)
        edit.setWeight("b", 0uL)
        assertFalse(edit.isFilledIn)
        edit.setWeight("b", 2uL)
        edit.threshold = 0uL
        assertFalse(edit.isFilledIn)
        edit.threshold = 2uL
        edit.highThreshold = 0uL
        assertFalse(edit.isFilledIn)
    }

    @Test
    fun weightsPastACountDoNotWrapAround() {
        val most = Long.MAX_VALUE.toULong()
        assertEquals(most, SignerSetEdit.of(set("a" to most, "b" to most, threshold = 1uL)).totalWeight)
    }

    /** The page is composed again after a rotation from what it saved. */
    @Test
    fun anEditIsKeptWhole() {
        val edit = SignerSetEdit.of(set("a" to 1uL, threshold = 1uL, high = 1uL))
        edit.add("b")
        edit.setWeight("b", 7uL)
        edit.threshold = 5uL
        edit.highThreshold = 8uL
        val saved = checkNotNull(with(SignerSetEdit.Saver) { SaverScope { true }.save(edit) })
        val restored = checkNotNull(SignerSetEdit.Saver.restore(saved))
        assertEquals(edit.change("active", weighted), restored.change("active", weighted))
    }
}
