package org.rsmod.api.player.protect

import dev.openrune.ServerCacheManager
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import net.rsprot.protocol.game.outgoing.interfaces.IfSetAnim
import net.rsprot.protocol.game.outgoing.interfaces.IfSetText
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.player.dialogue.align.TextAlignment
import org.rsmod.api.player.input.ResumePauseButtonInput
import org.rsmod.api.testing.capture.CaptureClient
import org.rsmod.coroutine.GameCoroutine
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Player

@ResourceLock("ServerCacheManager")
class ProtectedAccessChatPlayerTest {
    @OptIn(InternalApi::class)
    @Test
    fun `unanimated player dialogue displays and waits for Continue`() {
        val client = CaptureClient()
        val coroutine = GameCoroutine("chat-player-no-animation-test")
        val player = Player(client = client).apply {
            displayName = "Tester"
            activeCoroutine = coroutine
        }
        val context = ProtectedAccessContextFactory.empty()
            .copy(getEventBus = { EventBus() }, getAlignment = { TextAlignment() })
        val access = ProtectedAccess(player, coroutine, context)
        val line = "A player dialogue line."
        val body = ServerCacheManager.fromComponent("component.chat_right:text")
        val head = ServerCacheManager.fromComponent("component.chat_right:head")
        var completed = false
        val dialogue: suspend () -> Unit = { access.chatPlayerNoAnim(line) }

        dialogue.startCoroutine(Continuation(EmptyCoroutineContext) {
            it.getOrThrow()
            completed = true
        })

        assertTrue(player.ui.containsModal("interface.chat_right"))
        assertTrue(IfSetText(body.interfaceId, body.component, line) in client)
        assertTrue(IfSetAnim(head.interfaceId, head.component, -1) in client)
        assertFalse(completed)

        coroutine.resumeWith(ResumePauseButtonInput("component.chat_right:continue", -1))

        assertTrue(completed)
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun cache() {
            ServerCacheManager.init(243).close()
        }
    }
}
