package org.rsmod.coroutine

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.startCoroutine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameCoroutineTest {
    @Test
    fun `cancelling during cleanup does not resume the cancelled continuation again`() {
        val coroutine = GameCoroutine()
        val cancelled = CancellationException("Interrupted action")
        var cleanups = 0
        var failure: Throwable? = null
        val action: suspend () -> Unit = {
            try {
                coroutine.pause(Int::class)
            } finally {
                cleanups++
                coroutine.cancel()
            }
        }
        action.startCoroutine(object : Continuation<Unit> {
            override val context = EmptyCoroutineContext

            override fun resumeWith(result: Result<Unit>) {
                failure = result.exceptionOrNull()
            }
        })

        coroutine.cancel(cancelled)

        assertSame(cancelled, failure)
        assertEquals(1, cleanups)
        assertTrue(coroutine.isIdle)
    }
}
