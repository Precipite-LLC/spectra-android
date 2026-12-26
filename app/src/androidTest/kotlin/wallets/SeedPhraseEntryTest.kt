package com.precipite.spectra.wallets

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import uniffi.spectra_core.SeedPhraseProblem

/**
 * The entry grid follows core's verdict: it grows to hold what is pasted, and
 * a fixed length is refused by core rather than enforced by cutting.
 */
@RunWith(AndroidJUnit4::class)
class SeedPhraseEntryTest {
    private val zero24 = List(23) { "abandon" }.joinToString(" ") + " art"

    @Test
    fun pastingTwentyFourWordsGrowsTheGridToTwentyFour() {
        val entry = SeedPhraseEntry()
        assertEquals(12, entry.slots.size)
        entry.paste(zero24)
        assertEquals(24, entry.slots.size)
        assertEquals("en", entry.verdict.language?.code)
        assertTrue(entry.verdict.isValid)
        assertEquals(zero24, entry.phrase)
    }

    @Test
    fun aFixedLengthKeepsEveryPastedWordAndRefusesThePhrase() {
        val entry = SeedPhraseEntry()
        entry.wordCountOverride = 12
        entry.paste(zero24)
        assertEquals(24, entry.slots.size)
        assertEquals(SeedPhraseProblem.WrongWordCount(expected = 12u), entry.verdict.problem)
        assertFalse(entry.verdict.isValid)
    }

    @Test
    fun moreWordsStepsToTheNextStandardLength() {
        val entry = SeedPhraseEntry()
        entry.addSlots()
        assertEquals(15, entry.slots.size)
        entry.paste(zero24)
        assertNull(entry.nextSlotCount)
    }

    /**
     * Words typed faster than focus moves arrive in one slot together; each
     * takes its own slot from there on, and none is lost past the grid's end.
     */
    @Test
    fun severalWordsInOneSlotFillTheSlotsAfterIt() {
        val entry = SeedPhraseEntry()
        entry.update(10, "Abandon about zoo ")
        assertEquals(listOf("abandon", "about", "zoo"), entry.slots.subList(10, 13))
        entry.update(10, "")
        assertEquals("", entry.slot(10))
        assertEquals("about", entry.slot(11))
    }

    @Test
    fun clearingReturnsTheGridToItsStartingLength() {
        val entry = SeedPhraseEntry()
        entry.paste(zero24)
        entry.clear()
        assertEquals(List(12) { "" }, entry.slots)
    }
}
