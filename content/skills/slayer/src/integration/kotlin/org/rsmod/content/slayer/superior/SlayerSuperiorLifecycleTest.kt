package org.rsmod.content.slayer.superior

import dev.openrune.ServerCacheManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.config.SlayerTaskCredit
import org.rsmod.api.npc.owner.hasSpawnOwner
import org.rsmod.api.npc.owner.isSpawnOwnedBy
import org.rsmod.api.testing.GameTestState
import org.rsmod.game.entity.Npc

class SlayerSuperiorLifecycleTest {
    @Test
    fun GameTestState.`a superior can spawn after the previous one expires nearby`() =
        runInjectedGameTest(SlayerSuperiorManager::class, null, SlayerSuperiorEvents::class) { superiors ->
            val baseType = checkNotNull(ServerCacheManager.getNpc("npc.slayer_crawling_hand_1"))
            val tile = player.coords.translate(1, 0)
            allocZoneCollision(tile)
            val killed = Npc(baseType, tile)
            player.setVarp("varp.slayer_target", SlayerTaskCredit.keys(baseType).first())
            player.setVarp("varp.slayer_rewards_unlocks1", 1 shl 3)
            player.setVarp("varp.slayer_superior_rate_multiplier", 20_000)

            superiors.trySpawnSuperior(player, killed, npcRepo)
            val expired = npcRepo.findAll(tile).single()
            assertTrue(expired.isSpawnOwnedBy(player))

            advance(199)
            assertTrue(expired.isSlotAssigned)
            assertTrue(player.vars[ACTIVE] != 0)
            advanceUntil({ !expired.isSlotAssigned }, timeoutTicks = 3)
            assertFalse(expired.hasSpawnOwner)
            assertEquals(0, player.vars[ACTIVE])

            superiors.trySpawnSuperior(player, killed, npcRepo)
            val replacement = npcRepo.findAll(tile).single()
            assertTrue(replacement.isSpawnOwnedBy(player))
            assertTrue(player.vars[ACTIVE] != 0)

            player.withProtectedAccess { logOut() }
            advanceUntil({ player.loggingOut }, timeoutTicks = 5)
            assertFalse(replacement.isSlotAssigned)
            assertFalse(replacement.hasSpawnOwner)
            assertEquals(0, player.vars[ACTIVE])
        }

    private companion object {
        const val ACTIVE = "varbit.slayer_superior_active"
    }
}
