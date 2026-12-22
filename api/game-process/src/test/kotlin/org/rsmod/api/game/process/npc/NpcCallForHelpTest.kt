package org.rsmod.api.game.process.npc

import dev.openrune.ServerCacheManager
import dev.openrune.types.NpcMode
import dev.openrune.types.NpcServerType
import dev.openrune.types.util.ParamMapBuilder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.combat.commons.npc.queueCombatRetaliateWithAssist
import org.rsmod.api.config.refs.params
import org.rsmod.api.registry.npc.NpcRegistry
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.events.EventBus
import org.rsmod.game.MapClock
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.NpcList
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid
import org.rsmod.routefinder.collision.CollisionFlagMap

@ResourceLock("ServerCacheManager")
class NpcCallForHelpTest {
    @Test
    fun `only idle same-type allies inside range join and get one queue entry`() {
        val coords = CoordGrid(3207, 3207, 0)
        val clock = MapClock(cycle = 100)
        val list = NpcList()
        val collision = CollisionFlagMap()
        val repo = NpcRepository(clock, NpcRegistry(list, collision, EventBus()), list)
        fun spawn(type: NpcServerType, at: CoordGrid): Npc {
            collision.allocateIfAbsent(at.x, at.z, at.level)
            return Npc(type, at).apply {
                currentMapClock = clock.cycle
                repo.add(this, Int.MAX_VALUE)
            }
        }

        val warrior = helpType(1)
        val attacked = spawn(warrior, coords)
        val ally = spawn(warrior, coords.translateX(9))
        val distant = spawn(warrior, coords.translateX(10))
        val bystander = spawn(helpType(2), coords.translateZ(2))
        val busy = spawn(warrior, coords.translateZ(3)).apply { mode = NpcMode.OpPlayer2 }
        val player = Player().apply {
            this.coords = coords.translateZ(1)
            slotId = 1
            uuid = 1
            assignUid()
        }

        repeat(2) { attacked.queueCombatRetaliateWithAssist(player, repo) }

        assertTrue("queue.com_retaliate_player" in attacked.queueList)
        assertTrue("queue.com_retaliate_player" in ally.queueList)
        assertEquals(1, ally.queueList.size)
        assertFalse("queue.com_retaliate_player" in distant.queueList)
        assertFalse("queue.com_retaliate_player" in bystander.queueList)
        assertFalse("queue.com_retaliate_player" in busy.queueList)
    }

    private fun helpType(id: Int) =
        NpcServerType(id = id, name = "Warrior", hitpoints = 7, maxRange = 12, defaultMode = NpcMode.None)
            .apply {
                paramMap = ParamMapBuilder().apply { this[params.aggro_call_help] = 9 }.toParamMap()
            }

    companion object {
        @JvmStatic
        @BeforeAll
        fun initCache() {
            ServerCacheManager.init(243).close()
        }
    }
}
