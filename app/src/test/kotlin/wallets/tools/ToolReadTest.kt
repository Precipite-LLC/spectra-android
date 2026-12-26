package com.precipite.spectra.wallets.tools

import com.precipite.spectra.models.DisplayedError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A read that fails says so even where an earlier one landed: the page for
 * unreadable data offers its reset only while its list has no error, so a
 * list that can no longer be read discards nothing.
 */
class ToolReadTest {
    @Test
    fun aLaterFailureIsSaidUntilAReadLandsAgain() = runTest {
        val read = ToolRead<String>()
        read.load { throw DisplayedError("locked") }
        assertNull(read.value)
        assertEquals("locked", read.error)
        read.load { "listed" }
        assertEquals("listed", read.value)
        assertNull(read.error)
        read.load { throw DisplayedError("locked again") }
        assertEquals("locked again", read.error)
        read.load { "listed again" }
        assertEquals("listed again", read.value)
        assertNull(read.error)
    }
}
