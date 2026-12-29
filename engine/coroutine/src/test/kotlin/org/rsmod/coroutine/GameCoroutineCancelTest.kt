package org.rsmod.coroutine

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GameCoroutineCancelTest {
    @Test
    fun `cleanup that cancels the coroutine again runs once`() {
        val coroutine = GameCoroutine()
        var cleanups = 0
        var result: Result<Unit>? = null
        val body: suspend () -> Unit = {
            try {
                coroutine.pause { false }
            } finally {
                cleanups++
                coroutine.cancel()
            }
        }
        body.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })

        coroutine.cancel()

        assertEquals(1, cleanups)
        assertTrue(result?.isFailure == true)
        assertTrue(coroutine.isIdle)
    }
}
