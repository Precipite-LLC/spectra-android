package com.precipite.spectra.history

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The history screen's paging says of the wallets in view what core said of each. */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryPagingStateTest {
    /** Nothing starts another fetch while one is in flight, and the flag clears when that fetch ends. */
    @Test
    fun onePageFetchRunsAtATime() = runTest {
        val paging = HistoryPagingState()
        paging.adopt(walletsWithMoreHistory = setOf("a"), walletsWithFailedHistory = setOf("b"), historyKeptSince = emptyMap())
        assertTrue(paging.canLoadMore(setOf("a", "b")))
        assertFalse("Core named no page left for this wallet", paging.canLoadMore(setOf("b")))
        assertTrue(paging.hasFailedHistory(setOf("b")))
        assertFalse("Core named no failed read for this wallet", paging.hasFailedHistory(setOf("a")))

        val page = CompletableDeferred<Unit>()
        val fetched = mutableListOf<Set<String>>()
        val first = async {
            paging.loadMore(setOf("a")) {
                fetched.add(it)
                page.await()
            }
        }
        runCurrent()
        assertTrue(paging.isLoadingMore)
        assertFalse(paging.canLoadMore(setOf("a")))
        paging.loadMore(setOf("a")) { fetched.add(it) }

        page.complete(Unit)
        first.await()
        assertEquals("No second fetch started beside the first", listOf(setOf("a")), fetched)
        assertFalse(paging.isLoadingMore)
        assertTrue(paging.canLoadMore(setOf("a")))
    }

    /** The note names the latest date among the wallets in view whose nodes cut their history, and none when theirs keep all. */
    @Test
    fun historyStartsAtTheLatestCutInView() {
        val paging = HistoryPagingState()
        val earlier = 1_790_000_000.0
        val later = 1_795_000_000.0
        paging.adopt(emptySet(), emptySet(), historyKeptSince = mapOf("a" to earlier, "b" to later))
        assertEquals(later, paging.historyKeptSince(setOf("a", "b", "c")))
        assertEquals(earlier, paging.historyKeptSince(setOf("a")))
        assertNull(paging.historyKeptSince(setOf("c")))
    }
}
