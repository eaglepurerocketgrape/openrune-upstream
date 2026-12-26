package org.rsmod.content.skills.runecrafting.essencepouch

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import net.rsprot.protocol.game.incoming.resumed.ResumePauseButton
import net.rsprot.protocol.util.CombinedId
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.net.rsprot.handlers.ResumePauseButtonHandler
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.entity.Npc
import org.rsmod.game.inv.InvObj

@Execution(ExecutionMode.SAME_THREAD)
class CordeliaPaymentTest {
    @Test
    fun GameTestState.`interrupted unlock preserves pearls and retry unlocks once`() =
        runGameTest(PouchRepairEvents::class) {
            val cordelia = spawnCordelia("npc.gotr_cordelia_1op")
            player.inv[0] = InvObj(PEARL, 30)

            acceptOffer(cordelia)
            walkAway()
            assertEquals(30, player.inv.count(PEARL))
            assertEquals(0, player.vars[UNLOCKED])

            acceptOffer(cordelia)
            repeat(3) { continueDialogue() }
            assertEquals(5, player.inv.count(PEARL))
            assertEquals(1, player.vars[UNLOCKED])
            repeat(2) { continueDialogue() }
            continueDialogue(option = 2)

            startOffer(cordelia)
            continueDialogue(option = 2)
            assertEquals(5, player.inv.count(PEARL))
            assertEquals(1, player.vars[UNLOCKED])
        }

    @Test
    fun GameTestState.`unlock does not take a partial payment when pearls go missing`() =
        runGameTest(PouchRepairEvents::class) {
            val cordelia = spawnCordelia("npc.gotr_cordelia_1op")
            player.inv[0] = InvObj(PEARL, 25)
            acceptOffer(cordelia)
            repeat(2) { continueDialogue() }
            player.inv[0] = InvObj(PEARL, 24)
            continueDialogue()

            assertModalOpen("interface.chat_right")
            assertEquals(24, player.inv.count(PEARL))
            assertEquals(0, player.vars[UNLOCKED])
        }

    @Test
    fun GameTestState.`interrupted repair preserves pearls and retry repairs carried and banked pouches once`() =
        runGameTest(PouchRepairEvents::class) {
            val cordelia = spawnCordelia("npc.gotr_cordelia_2ops")
            player.setVarBit(UNLOCKED, 1)
            for (slot in player.inv.indices) {
                player.inv[slot] = InvObj("obj.kebab", 1)
            }
            player.inv[0] = InvObj(PEARL, 2)
            player.inv[1] = InvObj("obj.rcu_pouch_medium_degrade", 1)
            val bank = player.invMap.getOrPut("inv.bank")
            bank[0] = InvObj("obj.rcu_pouch_large_degrade", 1)
            player.setVarp("varp.rcu_pouch_degradation_med", 400)

            acceptOffer(cordelia)
            repeat(7) { continueDialogue() }
            walkAway()
            assertEquals(2, player.inv.count(PEARL))
            assertEquals(1, player.inv.count("obj.rcu_pouch_medium_degrade"))
            assertEquals(1, bank.count("obj.rcu_pouch_large_degrade"))
            assertEquals(400, player.vars["varp.rcu_pouch_degradation_med"])

            acceptOffer(cordelia)
            repeat(8) { continueDialogue() }
            assertEquals(1, player.inv.count(PEARL))
            assertEquals(1, player.inv.count("obj.rcu_pouch_medium"))
            assertEquals(1, bank.count("obj.rcu_pouch_large"))
            assertEquals(0, player.inv.count("obj.rcu_pouch_medium_degrade"))
            assertEquals(0, bank.count("obj.rcu_pouch_large_degrade"))
            assertEquals(0, player.vars["varp.rcu_pouch_degradation_med"])
            repeat(2) { continueDialogue() }

            acceptOffer(cordelia)
            continueDialogue()
            assertEquals(1, player.inv.count(PEARL))
        }

    private fun GameTestScope.spawnCordelia(type: String): Npc =
        spawnNpc(player.coords.translateZ(1), checkNotNull(ServerCacheManager.getNpc(type)))

    private fun GameTestScope.startOffer(cordelia: Npc) {
        player.opNpc1(cordelia)
        advanceUntil({ player.ui.containsModal("interface.chat_right") }, timeoutTicks = 10)
        repeat(2) { continueDialogue() }
        assertModalOpen("interface.chatmenu")
    }

    private fun GameTestScope.acceptOffer(cordelia: Npc) {
        startOffer(cordelia)
        continueDialogue(option = 1)
        continueDialogue()
        assertModalOpen("interface.chat_left")
    }

    private fun GameTestScope.walkAway() {
        player.moveGameClick(player.coords.translateX(1))
        advance()
        assertModalNotOpen("interface.chat_left")
    }

    private fun GameTestScope.continueDialogue(option: Int = -1) {
        val component = when {
            player.ui.containsModal("interface.chat_left") -> "component.chat_left:continue"
            player.ui.containsModal("interface.chat_right") -> "component.chat_right:continue"
            player.ui.containsModal("interface.chatmenu") -> "component.chatmenu:options"
            else -> error("No open dialogue")
        }
        val packed = component.asRSCM(RSCMType.COMPONENT)
        ResumePauseButtonHandler().handle(
            player,
            ResumePauseButton(CombinedId(packed ushr 16, packed and 0xffff), option),
        )
    }

    private companion object {
        const val PEARL = "obj.abyssal_pearl"
        const val UNLOCKED = "varbit.gotr_cordelia_repair_pouch"
    }
}
