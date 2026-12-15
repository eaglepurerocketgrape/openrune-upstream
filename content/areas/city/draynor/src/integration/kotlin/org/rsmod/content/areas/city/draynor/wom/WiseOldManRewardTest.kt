package org.rsmod.content.areas.city.draynor.wom

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.player.events.interact.NpcEvents
import org.rsmod.api.player.input.ResumePauseButtonInput
import org.rsmod.api.player.ui.ifClose
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.entity.Npc
import org.rsmod.game.inv.InvObj

@Execution(ExecutionMode.SAME_THREAD)
class WiseOldManRewardTest {
    @Test
    fun GameTestState.`full pack refuses a partial paste stack and retry pays before the gem offer`() =
        runGameTest(WiseOldMan::class) {
            prepare(paste = 6)
            forceSapphire()
            val before = player.inv.objs.toList()
            offerPaste()
            confirmPaste()
            assertEquals(before, player.inv.objs.toList())
            assertTaskPending()

            interrupt()
            player.inv[player.inv.size - 1] = null
            forceSapphire()
            offerPaste()
            confirmPaste()
            assertEquals(1, player.inv.count(PASTE))
            assertEquals(1, player.inv.count(SAPPHIRE))
            assertEquals(26, player.inv.count(FILLER))
            assertTaskComplete()

            interrupt()
            val paid = player.inv.objs.toList()
            offerPaste()
            assertModalOpen("interface.chatmenu")
            assertEquals(paid, player.inv.objs.toList())
            assertTaskComplete()
        }

    @Test
    fun GameTestState.`handing in the entire paste stack frees a slot for the gem`() =
        runGameTest(WiseOldMan::class) {
            prepare(paste = 5)
            forceSapphire()
            offerPaste()
            confirmPaste()
            assertEquals(0, player.inv.count(PASTE))
            assertEquals(1, player.inv.count(SAPPHIRE))
            assertEquals(27, player.inv.count(FILLER))
            assertTaskComplete()
        }

    @Test
    fun GameTestState.`coin reward overflow rolls back the paste payment`() =
        runGameTest(WiseOldMan::class) {
            prepare(paste = 5)
            player.inv[1] = InvObj("obj.coins", Int.MAX_VALUE)
            random.next = 8
            random.then = 990
            val before = player.inv.objs.toList()
            offerPaste()
            confirmPaste()
            assertEquals(before, player.inv.objs.toList())
            assertTaskPending()
        }

    @Test
    fun GameTestState.`paste lost during either hand-in line does not change the task`() {
        for (paste in listOf(4, 5)) {
            runGameTest(WiseOldMan::class) {
                prepare(paste)
                forceSapphire()
                offerPaste()
                player.inv[0] = null
                val before = player.inv.objs.toList()
                confirmPaste()
                assertEquals(before, player.inv.objs.toList())
                assertTaskPending()
            }
        }
    }

    @Test
    fun GameTestState.`Prayer reward requires space and grants XP before the blessing dialogue`() =
        runGameTest(WiseOldMan::class) {
            prepare(paste = 6)
            player.setBaseLevel(PRAYER, 3)
            player.xpRate = 1.0
            val xp = player.statMap.getXP(PRAYER)
            random.next = 0
            random.then = 370
            val before = player.inv.objs.toList()
            offerPaste()
            confirmPaste()
            assertEquals(before, player.inv.objs.toList())
            assertEquals(xp, player.statMap.getXP(PRAYER))
            assertTaskPending()

            interrupt()
            player.inv[player.inv.size - 1] = null
            random.next = 0
            random.then = 370
            offerPaste()
            confirmPaste()
            assertEquals(1, player.inv.count(PASTE))
            assertEquals(xp + 370, player.statMap.getXP(PRAYER))
            assertTaskComplete()

            interrupt()
            offerPaste()
            assertModalOpen("interface.chatmenu")
            assertEquals(1, player.inv.count(PASTE))
            assertEquals(xp + 370, player.statMap.getXP(PRAYER))
            assertTaskComplete()
        }

    private fun GameTestScope.prepare(paste: Int) {
        player.clearInv()
        player.fillInv(InvObj(FILLER, 1))
        player.inv[0] = InvObj(PASTE, paste)
        player.setVarBit("varbit.wom_task", SWAMP_PASTE_TASK)
        player.setVarBit("varbit.wom_number", 5)
    }

    private fun GameTestScope.forceSapphire() {
        random.next = 15
        random.then = 0
    }

    private fun GameTestScope.offerPaste() {
        val npc = Npc("npc.wom_multi", player.coords.translateZ(1))
        player.withProtectedAccess { check(eventBus.publish(this, NpcEvents.Op1(npc))) }
        assertModalOpen("interface.chat_left")
        player.resumeActiveCoroutine(ResumePauseButtonInput("component.chat_left:continue", -1))
    }

    private fun GameTestScope.confirmPaste() {
        assertModalOpen("interface.chat_right")
        player.resumeActiveCoroutine(ResumePauseButtonInput("component.chat_right:continue", -1))
    }

    private fun GameTestScope.interrupt() {
        player.ifClose(eventBus)
    }

    private fun GameTestScope.assertTaskPending() {
        assertEquals(SWAMP_PASTE_TASK, player.vars["varbit.wom_task"])
        assertEquals(5, player.vars["varbit.wom_number"])
    }

    private fun GameTestScope.assertTaskComplete() {
        assertEquals(NO_TASK, player.vars["varbit.wom_task"])
        assertEquals(0, player.vars["varbit.wom_number"])
    }

    private companion object {
        const val NO_TASK = 1
        const val SWAMP_PASTE_TASK = 37
        const val PASTE = "obj.swamppaste"
        const val FILLER = "obj.kebab"
        const val SAPPHIRE = "obj.uncut_sapphire"
        const val PRAYER = "stat.prayer"
    }
}
