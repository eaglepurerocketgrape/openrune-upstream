package org.rsmod.content.quest.area.lumbridge.lostcity

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import net.rsprot.protocol.game.incoming.resumed.ResumePauseButton
import net.rsprot.protocol.util.CombinedId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.net.rsprot.handlers.ResumePauseButtonHandler
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.PROGRESS
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_MET_SHAMUS
import org.rsmod.content.quest.area.lumbridge.lostcity.LostCityQuest.Companion.STAGE_STARTED
import org.rsmod.content.quest.area.lumbridge.lostcity.npcs.Shamus
import org.rsmod.game.entity.Npc

@Execution(ExecutionMode.SAME_THREAD)
class ShamusTest {
    @Test
    fun GameTestState.`finishing a slow conversation advances the quest and releases Shamus`() =
        runInjectedGameTest(NpcRepository::class, null, Shamus::class) { repo ->
            val npc = startConversation(repo)
            advance(105)

            resume(NPC)
            resume(PLAYER)
            resume(NPC)
            resume(PLAYER)
            resume(NPC)
            resume("component.chatmenu:options", 2)
            resume(PLAYER)
            resume(NPC)
            resume(PLAYER)
            repeat(3) { resume(NPC) }

            assertEquals(STAGE_MET_SHAMUS, player.vars[PROGRESS])
            assertFalse(npc.isSlotAssigned)
        }

    @Test
    fun GameTestState.`abandoning a slow conversation despawns Shamus without advancing the quest`() =
        runInjectedGameTest(NpcRepository::class, null, Shamus::class) { repo ->
            val npc = startConversation(repo)
            advance(105)
            player.cancelActiveCoroutine()
            advance(2)

            assertEquals(STAGE_STARTED, player.vars[PROGRESS])
            assertFalse(npc.isSlotAssigned)
        }

    private fun GameTestScope.startConversation(repo: NpcRepository): Npc {
        player.setVarBit(PROGRESS, STAGE_STARTED)
        val npc = Npc("npc.zanarisleprechaun", player.coords.translate(1, 0))
        repo.add(npc, 100)
        player.opNpc1(npc)
        advanceUntil(
            { player.ui.getModalOrNull("component.chatbox:chatmodal") != null },
            timeoutTicks = 5,
        )
        return npc
    }

    private fun GameTestScope.resume(component: String, sub: Int = -1) {
        val packed = component.asRSCM(RSCMType.COMPONENT)
        ResumePauseButtonHandler().handle(
            player,
            ResumePauseButton(CombinedId(packed ushr 16, packed and 0xffff), sub),
        )
    }

    private companion object {
        const val NPC = "component.chat_left:continue"
        const val PLAYER = "component.chat_right:continue"
    }
}
