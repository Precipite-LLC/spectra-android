package com.precipite.spectra.wallets

import com.precipite.spectra.models.DisplayedError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A secret is shown only by the page that asked for it, while that page is on
 * screen and the app in front: an answer that lands on a paused page waits,
 * and one that lands after the page or the app left is dropped.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SecretRevealStateTest {
    private val state = SecretRevealState<String>()

    /** A reveal that has reached core and waits for [answer]. */
    private fun TestScope.revealing(
        answer: CompletableDeferred<String>,
        canPresent: () -> Boolean = { true },
    ): Deferred<Boolean?> {
        val reveal = async { state.reveal(canPresent) { answer.await() } }
        runCurrent()
        assertTrue(state.isRevealing)
        return reveal
    }

    private fun assertNothingIsShown() {
        assertNull(state.revealed)
        assertFalse(state.isShowingSecret)
    }

    @Test
    fun aHiddenPagesAnswerNeitherShowsNorFinishesTheNextReveal() = runTest {
        state.activate()
        val oldAnswer = CompletableDeferred<String>()
        val old = revealing(oldAnswer)
        state.deactivate()
        assertNothingIsShown()
        state.activate()
        val currentAnswer = CompletableDeferred<String>()
        val current = revealing(currentAnswer)
        oldAnswer.complete("obsolete secret")
        assertNull(old.await())
        assertNothingIsShown()
        assertTrue("The old request's end does not finish the new one", state.isRevealing)
        currentAnswer.complete("current secret")
        assertEquals(true, current.await())
        assertEquals("current secret", state.revealed)
        assertTrue(state.isShowingSecret)
        assertFalse(state.isRevealing)
        state.invalidate()
        assertNothingIsShown()
    }

    @Test
    fun aRemovedWalletsSecretIsNotShown() = runTest {
        state.activate()
        var walletExists = true
        val answer = CompletableDeferred<String>()
        val reveal = revealing(answer, canPresent = { walletExists })
        walletExists = false
        answer.complete("secret of a removed wallet")
        assertNull(reveal.await())
        assertNothingIsShown()
        assertNull(state.errorMessage)
    }

    /** The biometric prompt pauses the activity and can answer before it resumes. */
    @Test
    fun anAnswerWhilePausedIsShownOnReturn() = runTest {
        state.activate()
        val answer = CompletableDeferred<String>()
        val reveal = revealing(answer)
        state.setSceneIsActive(false)
        answer.complete("secret")
        assertEquals(true, reveal.await())
        assertFalse("Nothing is shown while the activity is paused", state.isShowingSecret)
        state.setSceneIsActive(false)
        assertEquals("A second pause keeps the waiting answer", "secret", state.revealed)
        state.setSceneIsActive(true)
        assertTrue(state.isShowingSecret)
        assertEquals("secret", state.revealed)
    }

    @Test
    fun aRefusalWhilePausedIsSaidOnReturn() = runTest {
        state.activate()
        val refusal = CompletableDeferred<Unit>()
        val reveal = async {
            state.reveal({ true }) {
                refusal.await()
                throw DisplayedError("refused")
            }
        }
        runCurrent()
        state.setSceneIsActive(false)
        refusal.complete(Unit)
        assertEquals(false, reveal.await())
        assertNull(state.errorMessage)
        state.setSceneIsActive(true)
        assertEquals("refused", state.errorMessage)
        assertNothingIsShown()
    }

    @Test
    fun goingToTheBackgroundDropsAWaitingAnswer() = runTest {
        state.activate()
        val answer = CompletableDeferred<String>()
        val reveal = revealing(answer)
        state.setSceneIsActive(false)
        answer.complete("secret")
        assertEquals(true, reveal.await())
        state.invalidate()
        state.setSceneIsActive(true)
        assertNothingIsShown()
    }

    @Test
    fun aRequestLeftInTheBackgroundStaysInvalidOnReturn() = runTest {
        state.activate()
        val answer = CompletableDeferred<String>()
        val reveal = revealing(answer)
        state.setSceneIsActive(false)
        state.invalidate()
        state.setSceneIsActive(true)
        answer.complete("secret asked for before the background")
        assertNull(reveal.await())
        assertNothingIsShown()
        assertFalse(state.isRevealing)
    }

    @Test
    fun aPageThatLeftStartsNothingAndSaysNoLateError() = runTest {
        var asked = false
        assertNull(
            state.reveal({ true }) {
                asked = true
                "secret"
            },
        )
        assertFalse("A page not on screen never asks core", asked)
        state.activate()
        val refusal = CompletableDeferred<Unit>()
        val reveal = async {
            state.reveal({ true }) {
                refusal.await()
                throw DisplayedError("obsolete refusal")
            }
        }
        runCurrent()
        state.invalidate()
        state.errorMessage = "current message"
        refusal.complete(Unit)
        assertNull(reveal.await())
        assertEquals("current message", state.errorMessage)
        assertNull(state.revealed)
    }
}
