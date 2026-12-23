package org.rsmod.content.bosses.smokedevil

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.testing.GameTestState
import org.rsmod.content.travel.maptransports.MapTransportScript
import org.rsmod.game.area.AreaIndex
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid

class SmokeDevilDungeonTest {
    @Test
    fun GameTestState.`a player without an assignment can use the crevice in both directions`() =
        runGameTest(SmokeDevilDungeon::class, MapTransportScript::class) {
            val entrance = placeMapLoc(
                CoordGrid(2378, 9452, 0), "loc.slayer_cave_smokedevil_boss_entrance",
                LocShape.WallStraight, LocAngle.East,
            )
            val exit = placeMapLoc(
                CoordGrid(2377, 9452, 0), "loc.slayer_cave_smokedevil_boss_exit",
                LocShape.WallStraight, LocAngle.West,
            )
            player.placeAt(OUTSIDE)

            player.opLoc1(entrance)
            advanceUntil({ player.coords == INSIDE }, timeoutTicks = 8) { "Crevice entry ended at ${player.coords}" }
            player.opLoc1(exit)
            advanceUntil({ player.coords == OUTSIDE }, timeoutTicks = 8) { "Crevice exit ended at ${player.coords}" }
        }

    @Test
    fun GameTestState.`ambient smoke leaves one hitpoint and stops outside the dungeon`() =
        runInjectedGameTest(AreaIndex::class, null, SmokeDevilSmoke::class) { areas ->
            val area = "area.yanille_underground".asRSCM(RSCMType.AREA).toShort()
            areas.registerAll(OUTSIDE, listOf(area).iterator())
            player.placeAt(OUTSIDE)
            val hitpoints = requireNotNull(ServerCacheManager.getStats("stat.hitpoints"))
            player.stats[hitpoints] = 3
            advance(3)

            player.withProtectedAccess { mesbox("Read the notice.") }
            advance(3)
            assertTrue(player.isAccessProtected)
            player.ifClose()

            advanceUntil({ player.hitpoints == 1 }, timeoutTicks = 24) { "Smoke left ${player.hitpoints} hitpoints" }
            advance(20)
            assertEquals(1, player.hitpoints)

            player.placeAt(CoordGrid(2412, 3060, 0))
            player.stats[hitpoints] = 8
            advance(21)
            assertEquals(8, player.hitpoints)
        }

    @Test
    fun GameTestState.`unrelated queued actions do not speed up smoke damage`() =
        runInjectedGameTest(AreaIndex::class, null, SmokeDevilSmoke::class) { areas ->
            val area = "area.yanille_underground".asRSCM(RSCMType.AREA).toShort()
            areas.registerAll(OUTSIDE, listOf(area).iterator())
            player.placeAt(OUTSIDE)
            val hitpoints = requireNotNull(ServerCacheManager.getStats("stat.hitpoints"))
            player.stats[hitpoints] = 30
            player.queue("queue.death", 200)

            advanceUntil({ player.hitpoints == 20 }, timeoutTicks = 24)
            advance(19)
            assertEquals(20, player.hitpoints)
            advance(1)
            assertEquals(10, player.hitpoints)
        }

    private companion object {
        val OUTSIDE = CoordGrid(2379, 9452, 0)
        val INSIDE = CoordGrid(2376, 9452, 0)
    }
}
