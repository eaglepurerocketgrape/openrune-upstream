package org.rsmod.content.skills.fishing

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.player.events.interact.NpcEvents
import org.rsmod.api.player.input.ResumePCountDialogInput
import org.rsmod.api.player.input.ResumePauseButtonInput
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.skills.fishing.scripts.KylieMinnow
import org.rsmod.game.entity.Npc
import org.rsmod.game.inv.InvObj

@Execution(ExecutionMode.SAME_THREAD)
class KylieMinnowTest {
    @Test
    fun GameTestState.`4000 minnows buy 100 noted sharks with one free slot`() =
        runGameTest(KylieMinnow::class) {
            prepareTrade()
            player.resumeCountDialog(100)
            player.resumeCountDialog(100)
            advance()

            assertEquals(0, player.inv.count("obj.minnow"))
            assertEquals(100, player.inv.count("obj.cert_raw_shark"))
            assertEquals(0, player.inv.count("obj.raw_shark"))
            assertEquals(26, player.inv.count("obj.kebab"))
        }

    @Test
    fun GameTestState.`note stack overflow leaves all minnows untouched`() =
        runGameTest(KylieMinnow::class) {
            prepareTrade(InvObj("obj.cert_raw_shark", Int.MAX_VALUE - 50))
            val before = player.inv.objs.toList()
            player.activeCoroutine!!.resumeWith(ResumePCountDialogInput(100))

            assertEquals(before, player.inv.objs.toList())
        }

    @Test
    fun GameTestState.`a reduction below the requested cost cannot complete a partial trade`() =
        runGameTest(KylieMinnow::class) {
            prepareTrade()
            player.inv[0] = InvObj("obj.minnow", 3960)
            val before = player.inv.objs.toList()
            player.activeCoroutine!!.resumeWith(ResumePCountDialogInput(100))

            assertEquals(before, player.inv.objs.toList())
        }

    private fun GameTestScope.prepareTrade(extra: InvObj = InvObj("obj.kebab", 1)) {
        player.clearInv()
        player.fillInv(InvObj("obj.kebab", 1))
        player.inv[0] = InvObj("obj.minnow", 4000)
        player.inv[1] = extra
        player.inv[player.inv.size - 1] = null

        val npc = Npc("npc.minnow_fisherman_unlocked", player.coords.translateZ(1))
        player.withProtectedAccess { check(eventBus.publish(this, NpcEvents.Op1(npc))) }
        val coroutine = player.activeCoroutine!!
        coroutine.resumeWith(ResumePauseButtonInput("component.chat_left:continue", -1))
        coroutine.resumeWith(ResumePauseButtonInput("component.chatmenu:options", 1))
        coroutine.resumeWith(ResumePauseButtonInput("component.chat_left:continue", -1))
        check(coroutine.isAwaiting(ResumePCountDialogInput::class))
    }
}
