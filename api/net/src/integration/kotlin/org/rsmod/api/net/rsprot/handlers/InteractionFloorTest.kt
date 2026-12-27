package org.rsmod.api.net.rsprot.handlers

import org.junit.jupiter.api.Test
import org.rsmod.api.player.ui.ifClose
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.factory.npcTypeFactory
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.entity.PathingEntity
import org.rsmod.game.interact.InteractionNpcOp
import org.rsmod.game.interact.InteractionOp
import org.rsmod.game.interact.InteractionPlayerOp
import org.rsmod.map.CoordGrid

class InteractionFloorTest {
    @Test
    fun GameTestState.`drop pending player interaction after a floor change and modal close`() =
        runGameTest {
            player.coords = START
            val target = registerPlayer(coords = START.translateX(4), uuid = 2)
            player.interaction = InteractionPlayerOp(InteractionOp.Op4, target, true, false)

            assertCrossFloorInteractionClearsAfterModal(target)
        }

    @Test
    fun GameTestState.`drop pending npc interaction after a floor change and modal close`() =
        runGameTest {
            player.coords = START
            val target = spawnNpc(START.translateX(4), DUMMY)
            player.interaction = InteractionNpcOp(InteractionOp.Op1, target, true, false)

            assertCrossFloorInteractionClearsAfterModal(target)
        }

    private fun GameTestScope.assertCrossFloorInteractionClearsAfterModal(target: PathingEntity) {
        allocZoneCollision(START)
        val waypoint = START.translateX(2)
        player.walk(waypoint)
        player.ifOpenMain("interface.hpbar_hud")
        target.coords = target.coords.translateLevel(1)

        advanceUntil(player.routeDestination::isEmpty, timeoutTicks = 5)
        advance()
        assertFalse(player.forceDisconnect)
        assertEquals(waypoint, player.coords)
        assertTrue(player.isAccessProtected)
        checkNotNull(player.interaction)

        player.ifClose(eventBus)
        advance()
        assertFalse(player.forceDisconnect)
        assertNull(player.interaction)
    }

    private companion object {
        private val START = CoordGrid(0, 1, 1, 1, 1)
        private val DUMMY = npcTypeFactory.create { wanderRange = 0 }
    }
}
