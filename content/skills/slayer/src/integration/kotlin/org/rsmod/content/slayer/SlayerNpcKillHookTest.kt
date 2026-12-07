package org.rsmod.content.slayer

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.config.SlayerTaskCredit
import org.rsmod.api.death.NpcDeathKillContext
import org.rsmod.api.npc.owner.assignSpawnOwner
import org.rsmod.api.npc.owner.hasSpawnOwner
import org.rsmod.api.npc.owner.isSpawnOwnedBy
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.slayer.core.SlayerTaskManager
import org.rsmod.content.slayer.superior.SlayerSuperiorManager
import org.rsmod.game.entity.Npc
import org.rsmod.game.stat.PlayerStatMap
import org.rsmod.map.CoordGrid

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class SlayerNpcKillHookTest {
    @Test
    fun GameTestState.`the final task kill still spawns a superior`() =
        runInjectedGameTest(SlayerNpcKillHook::class) { hook ->
            prepare()
            val normal = npc("npc.slayer_crawling_hand_1")
            assignTask(normal, 1)

            hook.onKill(NpcDeathKillContext(player, normal, 0))

            assertEquals(0, player.vars["varp.slayer_target"])
            assertEquals(0, player.vars["varp.slayer_count"])
            val superior = npcRepo.findAll(START).single { it.isSpawnOwnedBy(player) }
            assertEquals(npc("npc.superior_crawling_hand").visType.id, superior.visType.id)
            assertEquals(1, player.vars["varbit.slayer_superior_active"])
            assertMessageSent(SlayerSuperiorManager.SPAWN_MESSAGE)

            val before = player.statMap.getFineXP("stat.slayer")
            hook.onKill(NpcDeathKillContext(player, superior, 0))

            assertEquals(expectedXp(superior), player.statMap.getFineXP("stat.slayer") - before)
            assertEquals(0, player.vars["varbit.slayer_superior_active"])
        }

    @Test
    fun GameTestState.`an owned superior gives XP after the task has completed`() =
        runInjectedGameTest(SlayerNpcKillHook::class) { hook ->
            prepare()
            val superior = npc("npc.superior_crawling_hand")
            superior.assignSpawnOwner(player, 0)
            val before = player.statMap.getFineXP("stat.slayer")

            hook.onKill(NpcDeathKillContext(player, superior, 0))

            assertEquals(expectedXp(superior), player.statMap.getFineXP("stat.slayer") - before)
            assertFalse(superior.hasSpawnOwner)
            assertEquals(0, player.vars["varp.slayer_target"])
            assertEquals(0, player.vars["varp.slayer_count"])

            hook.onKill(NpcDeathKillContext(player, superior, 0))

            assertEquals(expectedXp(superior), player.statMap.getFineXP("stat.slayer") - before)
        }

    @Test
    fun GameTestState.`a superior on task gives XP only once and decrements the task`() =
        runInjectedGameTest(SlayerNpcKillHook::class) { hook ->
            prepare()
            val superior = npc("npc.superior_crawling_hand")
            superior.assignSpawnOwner(player, 0)
            assignTask(npc("npc.slayer_crawling_hand_1"), 2)
            val before = player.statMap.getFineXP("stat.slayer")

            hook.onKill(NpcDeathKillContext(player, superior, 0))

            assertEquals(expectedXp(superior), player.statMap.getFineXP("stat.slayer") - before)
            assertEquals(1, player.vars["varp.slayer_count"])
        }

    @Test
    fun GameTestState.`unowned and foreign superiors give no off-task XP`() =
        runInjectedGameTest(SlayerNpcKillHook::class) { hook ->
            prepare()
            val unowned = npc("npc.superior_crawling_hand")
            val foreign = npc("npc.superior_crawling_hand")
            foreign.assignSpawnOwner(registerPlayer(START), 0)
            val before = player.statMap.getFineXP("stat.slayer")

            hook.onKill(NpcDeathKillContext(player, unowned, 0))
            hook.onKill(NpcDeathKillContext(player, foreign, 0))

            assertEquals(before, player.statMap.getFineXP("stat.slayer"))
        }

    private fun GameTestScope.prepare() {
        player.placeAt(START)
        player.xpRate = 1.0
        player.globalXpRate = 1.0
        VarPlayerIntMapSetter.set(player, "varp.slayer_rewards_unlocks1", 1 shl 3)
        VarPlayerIntMapSetter.set(player, "varp.slayer_superior_rate_multiplier", 20_000)
    }

    private fun GameTestScope.assignTask(normal: Npc, count: Int) {
        val master = SlayerTaskManager.tasks.keys.first {
            it.pointsPerTask > 0 && !SlayerTaskManager.isWildernessMaster(it) &&
                !SlayerTaskManager.isMortimerMaster(it)
        }
        VarPlayerIntMapSetter.set(player, "varbit.slayer_master", master.masterId)
        VarPlayerIntMapSetter.set(player, "varp.slayer_target", SlayerTaskCredit.keys(normal.visType).first())
        VarPlayerIntMapSetter.set(player, "varp.slayer_count", count)
        VarPlayerIntMapSetter.set(player, "varp.slayer_count_original", count)
        assertTrue(SlayerTaskManager.isTaskKill(player, normal))
    }

    private fun npc(symbol: String): Npc =
        Npc(checkNotNull(ServerCacheManager.getNpc(symbol.asRSCM(RSCMType.NPC))), START)

    private fun expectedXp(npc: Npc): Int =
        (SlayerTaskManager.slayerXpForKill(npc) * PlayerStatMap.XP_FINE_PRECISION).toInt()

    private companion object {
        val START = CoordGrid(0, 50, 50, 20, 20)
    }
}
