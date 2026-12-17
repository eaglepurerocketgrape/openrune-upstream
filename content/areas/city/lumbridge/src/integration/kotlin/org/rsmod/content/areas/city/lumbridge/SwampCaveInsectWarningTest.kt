package org.rsmod.content.areas.city.lumbridge

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.util.UncheckedType
import net.rsprot.protocol.game.outgoing.sound.SynthSound
import org.junit.jupiter.api.Test
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid

@OptIn(UncheckedType::class)
class SwampCaveInsectWarningTest {
    @Test
    fun GameTestState.`dark descent warns once before the swarm`() =
        runGameTest(LumbridgeSwampLocs::class) {
            descendDark()
            player.teleport(CoordGrid(3224, 9600, 0))
            val swarmSound = SynthSound("synth.insect_swarm".asRSCM(RSCMType.SYNTH), 1, 0)
            advanceWithoutWarnings(15)
            advance()
            assertMessageSent(SKITTER)
            assertMessageNotSent(SWARM)
            assertEquals(10, player.hitpoints)
            assertEquals(swarmSound, client.single<SynthSound>())
            advanceWithoutWarnings(14)
            advance()
            assertMessageNotSent(SKITTER)
            assertMessageSent(SWARM)
            assertEquals(swarmSound, client.single<SynthSound>())
            advanceWithoutWarnings(31)
        }

    @Test
    fun GameTestState.`climbing before the swarm cancels it and resets the next descent`() =
        runGameTest(LumbridgeSwampLocs::class) {
            val rope = placeMapLoc(CoordGrid(3169, 9572, 0), "loc.swamp_cave_climbing_rope")
            val hole = descendDark()
            advance(16)
            assertMessageSent(SKITTER)
            player.placeAt(CoordGrid(3168, 9572, 0))
            player.opLoc1(rope)
            advanceUntil({ player.coords == SURFACE }, timeoutTicks = 8)
            advanceWithoutWarnings(31)
            player.opLoc1(hole)
            awaitDescent()
            advanceWithoutWarnings(15)
            advance()
            assertMessageSent(SKITTER)
            assertMessageNotSent(SWARM)
        }

    @Test
    fun GameTestState.`a light obtained between warnings prevents the swarm`() =
        runGameTest(LumbridgeSwampLocs::class) {
            descendDark()
            advance(16)
            assertMessageSent(SKITTER)
            player.inv[1] = item("obj.lit_candle")
            advanceWithoutWarnings(15)
            player.inv[1] = null
            advanceWithoutWarnings(16)
        }

    @Test
    fun GameTestState.`leaving by another route cancels the pending warning`() =
        runGameTest(LumbridgeSwampLocs::class) {
            descendDark()
            player.teleport(CoordGrid(3224, 9604, 0))
            advanceWithoutWarnings(16)
            player.teleport(CoordGrid(3224, 9600, 0))
            advanceWithoutWarnings(31)
        }

    @Test
    fun GameTestState.`leaving by the Tears tunnel cancels the pending warning`() =
        runGameTest(LumbridgeSwampLocs::class) {
            descendDark()
            player.teleport(CoordGrid(3219, 9532, 2))
            advanceWithoutWarnings(16)
            player.teleport(CoordGrid(3224, 9600, 0))
            advanceWithoutWarnings(31)
        }

    private fun GameTestScope.descendDark(): BoundLocInfo {
        val hole = placeMapLoc(HOLE, "loc.goblin_cave_entrance")
        player.placeAt(SURFACE)
        player.setCurrentLevel("stat.hitpoints", 10)
        player.clearInv()
        player.inv[0] = item("obj.tinderbox")
        player.setVarBit("varbit.swamp_caves_roped_entrance", 1)
        player.opLoc1(hole)
        awaitDescent()
        return hole
    }

    private fun GameTestScope.awaitDescent() {
        advanceUntil({ player.vars["varbit.darkness_level"] == 3 }, timeoutTicks = 8)
    }

    private fun GameTestScope.advanceWithoutWarnings(ticks: Int) {
        repeat(ticks) {
            advance()
            assertMessageNotSent(SKITTER)
            assertMessageNotSent(SWARM)
            assertTrue(client.hasNone<SynthSound>())
        }
    }

    private fun item(symbol: String): InvObj = InvObj(symbol.asRSCM(RSCMType.OBJ), 1)

    private companion object {
        const val SKITTER = "You hear tiny insects skittering over the ground..."
        const val SWARM = "Tiny biting insects swarm all over you!"
        val HOLE = CoordGrid(3169, 3172, 0)
        val SURFACE = CoordGrid(3168, 3172, 0)
    }
}
