package org.rsmod.content.slayer.core

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.rsmod.api.config.SlayerTaskCredit
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.events.EventBus
import org.rsmod.game.client.Client
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class SlayerExperienceTest {
    @ParameterizedTest
    @CsvSource(
        "npc.superior_crawling_hand, 550.0",
        "npc.superior_kurask, 2767.0",
        "npc.superior_araxyte, 4462.5",
        "npc.slayer_crawling_hand_1, 16.0",
    )
    fun `a task kill grants its base award once at normal rates`(symbol: String, expectedXp: Double) {
        val type = checkNotNull(ServerCacheManager.getNpc(symbol.asRSCM(RSCMType.NPC)))
        val npc = Npc(type, CoordGrid(0, 50, 50, 0, 0))
        val player = Player().apply {
            client = SilentClient()
            xpRate = 1.0
            globalXpRate = 1.0
            VarPlayerIntMapSetter.set(this, "varp.slayer_target", SlayerTaskCredit.keys(type).first())
            VarPlayerIntMapSetter.set(this, "varp.slayer_count", 1)
        }
        val before = player.statMap.getFineXP("stat.slayer")
        val events = EventBus()

        assertEquals(expectedXp, SlayerTaskManager.slayerXpForKill(npc))
        assertTrue(SlayerTaskManager.decreaseTask(player, npc, events))
        assertEquals(expectedXp * 10, (player.statMap.getFineXP("stat.slayer") - before).toDouble())
        assertFalse(SlayerTaskManager.decreaseTask(player, npc, events))
        assertEquals(expectedXp * 10, (player.statMap.getFineXP("stat.slayer") - before).toDouble())
    }

    @Test
    fun `superior type lookup retains fractional experience`() {
        val type = checkNotNull(ServerCacheManager.getNpc("npc.superior_araxyte".asRSCM(RSCMType.NPC)))
        assertEquals(4462.5, SlayerTaskManager.slayerXpForKill(type))
    }

    private class SilentClient : Client<Any, Any> {
        override fun write(message: Any) {}
        override fun close() {}
        override fun read(player: Player) {}
        override fun flush() {}
        override fun flushHighPriority() {}
        override fun unregister(service: Any, player: Player) {}
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun cache() {
            ServerCacheManager.init(242).close()
        }
    }
}
