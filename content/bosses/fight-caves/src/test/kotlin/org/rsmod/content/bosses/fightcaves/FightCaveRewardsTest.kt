package org.rsmod.content.bosses.fightcaves

import dev.openrune.ServerCacheManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.annotations.InternalApi
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.inv.storage.PlayerItemStorage
import org.rsmod.api.invtx.InvTransactionsScript
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.registry.npc.NpcRegistry
import org.rsmod.api.registry.obj.ObjRegistry
import org.rsmod.api.registry.zone.ZoneUpdateMap
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.events.EventBus
import org.rsmod.game.MapClock
import org.rsmod.game.cheat.CheatCommandMap
import org.rsmod.game.client.Client
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.NpcList
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.inv.InvObj
import org.rsmod.game.queue.EngineQueueCache
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext
import org.rsmod.routefinder.collision.CollisionFlagMap

@ResourceLock("ServerCacheManager")
class FightCaveRewardsTest {
    @OptIn(InternalApi::class)
    @Test
    fun `a second Jad victory does not reaward Veteran points or counters`() {
        val clock = MapClock(100)
        val npcs = NpcList()
        val players = PlayerList()
        val npcRepo = NpcRepository(clock, NpcRegistry(npcs, CollisionFlagMap(), EventBus()), npcs)
        val objRepo = ObjRepository(clock, ObjRegistry(ZoneUpdateMap()))
        val npcDeath = NpcDeath(npcRepo, players, objRepo, emptySet(), emptySet())
        val rewards = FightCaveRewards(npcDeath, objRepo)
        val player = Player().apply {
            client = SilentClient
            uuid = 42L
            observerUUID = 42L
            currentMapClock = 100
            lootDropDuration = 100
            slotId = 1
            assignUid()
            players[slotId] = this
        }
        VarPlayerIntMapSetter.set(player, "varbit.ca_points", 7)
        VarPlayerIntMapSetter.set(player, "varbit.ca_total_tasks_completed_elite", 1)

        repeat(2) {
            val jad = Npc("npc.tzhaar_fightcave_swarm_boss", CoordGrid(2402, 5080, 0))
            jad.recordDamage(player, jad.hitpoints)
            rewards.creditJad(jad)
        }

        assertEquals(1, player.vars["varbit.ca_task_jad_killcount_1_completed"])
        assertEquals(11, player.vars["varbit.ca_points"])
        assertEquals(2, player.vars["varbit.ca_total_tasks_completed_elite"])
        assertEquals(1, player.vars["varbit.ca_total_tasks_completed_jad"])
    }

    @Test
    fun `a full backpack and Tokkul stack drop both prizes outside for their owner`() {
        val objRepo = ObjRepository(MapClock(100), ObjRegistry(ZoneUpdateMap()))
        val rewards = FightCaveRewards(mockk(), objRepo)
        val player = Player().apply {
            client = SilentClient
            observerUUID = 42L
            lootDropDuration = 100
            inv = invMap.getOrPut("inv.inv")
        }
        val tokkul = "obj.tzhaar_token"
        val cape = "obj.tzhaar_cape_fire"
        for (slot in player.inv.indices) player.inv[slot] = InvObj("obj.dragon_scimitar", 1)
        player.inv[0] = InvObj(tokkul, Int.MAX_VALUE)

        rewards.grant(player, FightCaveWaves.FINAL_WAVE)

        assertEquals(Int.MAX_VALUE, player.inv.count(tokkul))
        assertEquals(0, player.inv.count(cape))
        val prizeCounts =
            objRepo.findAll(FightCaveArena.OUTSIDE).filter { it.ownerId == 42L }
                .associate { it.type to it.count }
        assertEquals(mapOf(InvObj(tokkul, 1).id to 8032, InvObj(cape, 1).id to 1), prizeCounts)
    }

    private object SilentClient : Client<Any, Any> {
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
        @OptIn(InternalApi::class)
        fun cache() {
            ServerCacheManager.init(243).close()
            with(InvTransactionsScript(PlayerItemStorage(emptySet()))) {
                ScriptContext(EventBus(), CheatCommandMap(), EngineQueueCache()).startup()
            }
        }
    }
}
