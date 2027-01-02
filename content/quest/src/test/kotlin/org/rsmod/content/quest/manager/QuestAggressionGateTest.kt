package org.rsmod.content.quest.manager

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
@ResourceLock("QuestRequirements")
class QuestAggressionGateTest {
    private val previous = QuestRequirements.activePolicy()

    @AfterEach
    fun restorePolicy() {
        QuestRequirements.install(previous)
    }

    @Test
    fun `ordinary vyrewatch turn passive after The Blood Moon Rises unless garlic is carried`() {
        val gate = QuestAggressionGate()
        val vyrewatch =
            listOf("npc.slepe_vyrewatch_male_1", "npc.darkm_vyrewatch_female_3").map {
                Npc(it, CoordGrid(3200, 3200, 0))
            }
        val player = Player()

        QuestRequirements.install(QuestRequirementPolicy(QuestRequirementMode.RespectProgress))
        for (npc in vyrewatch) {
            assertTrue(gate.appliesTo(npc.type))
            assertTrue(gate.permitsAggression(npc, player))
        }

        QuestRequirements.install(QuestRequirementPolicy(QuestRequirementMode.AssumeCompleted))
        for (npc in vyrewatch) {
            assertFalse(gate.permitsAggression(npc, player))
        }

        val inv = Inventory.create("inv.inv")
        inv[0] = InvObj("obj.garlic_cocktail", 1)
        player.invMap.backing["inv.inv".asRSCM()] = inv
        for (npc in vyrewatch) {
            assertTrue(gate.permitsAggression(npc, player))
        }
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun initCache() {
            ServerCacheManager.init(243).close()
        }
    }
}
