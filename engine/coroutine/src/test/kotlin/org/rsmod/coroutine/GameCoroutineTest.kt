package org.rsmod.coroutine

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.startCoroutine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameCoroutineTest {
    @Test
    fun `cancelling from cleanup does not resume the same suspension again`() {
        val coroutine = GameCoroutine()
        val cancellation = CancellationException()
        val completions = mutableListOf<Throwable?>()
        var cleanups = 0
        val block: suspend GameCoroutine.() -> Unit = {
            try {
                pause(Unit::class)
            } finally {
                if (++cleanups == 1) cancel()
            }
        }
        val completion = Continuation<Unit>(EmptyCoroutineContext) {
            completions.add(it.exceptionOrNull())
        }
        block.startCoroutine(coroutine, completion)

        coroutine.cancel(cancellation)

        assertEquals(1, cleanups)
        assertEquals(listOf(cancellation), completions)
        assertTrue(coroutine.isIdle)
    }

    @Test
    fun `cancellation discards a pause during cleanup`() {
        val coroutine = GameCoroutine()
        val block: suspend GameCoroutine.() -> Unit = {
            try {
                pause(Unit::class)
            } finally {
                pause { false }
            }
        }
        block.startCoroutine(coroutine, Continuation(EmptyCoroutineContext) {})

        coroutine.cancel()

        assertTrue(coroutine.isIdle)
    }
}
