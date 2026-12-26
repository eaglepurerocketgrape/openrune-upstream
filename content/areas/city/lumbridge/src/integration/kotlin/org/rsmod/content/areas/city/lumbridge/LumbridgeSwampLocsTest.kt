package org.rsmod.content.areas.city.lumbridge

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.util.UncheckedType
import net.rsprot.protocol.game.incoming.resumed.ResumePauseButton
import net.rsprot.protocol.util.CombinedId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.net.rsprot.handlers.ResumePauseButtonHandler
import org.rsmod.api.player.interact.LocUInteractions
import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.map.CoordGrid

private val Player.entranceRoped by boolVarBit("varbit.swamp_caves_roped_entrance")

@OptIn(UncheckedType::class)
class LumbridgeSwampLocsTest {
    @Test
    fun GameTestState.`attach one selected rope from a full pack then climb without rope`() =
        runInjectedGameTest(LocUInteractions::class, null, LumbridgeSwampLocs::class) { uses ->
            val hole = placeMapLoc(HOLE, "loc.goblin_cave_entrance")
            player.placeAt(ABOVE)
            player.fillInv()
            player.inv[0] = item("obj.tinderbox")
            player.inv[1] = item("obj.lit_candle")
            player.opLoc1(hole)
            advance(4)
            assertEquals(ABOVE, player.coords)
            assertFalse(player.entranceRoped)
            assertFalse(player.ui.containsModal("interface.chatmenu"))

            player.inv[2] = item(ROPE)
            player.inv[3] = item(ROPE)
            openRopePrompt(hole)
            chooseRopeOption(2)
            advance()
            assertFalse(player.ui.containsModal("interface.chatmenu"))
            assertEquals(ABOVE, player.coords)
            assertFalse(player.entranceRoped)
            assertEquals(2, player.inv.count(ROPE))

            useRope(uses, hole, slot = 3)
            advance(4)
            assertTrue(player.entranceRoped)
            assertEquals(ABOVE, player.coords)
            assertEquals(item(ROPE), player.inv[2])
            assertNull(player.inv[3])
            assertEquals(24, player.inv.count("obj.beer"))

            player.ifClose()
            useRope(uses, hole, slot = 2)
            advance(4)
            assertEquals(1, player.inv.count(ROPE))
            player.inv[2] = null

            repeat(2) {
                player.placeAt(ABOVE)
                player.opLoc1(hole)
                advanceUntil({ player.coords == BELOW }, timeoutTicks = 8)
                assertTrue(player.entranceRoped)
                assertEquals(0, player.inv.count(ROPE))
            }
        }

    @Test
    fun GameTestState.`a rope removed during the arrival delay cannot tie the entrance`() =
        runInjectedGameTest(LocUInteractions::class, null, LumbridgeSwampLocs::class) { uses ->
            val hole = placeMapLoc(HOLE, "loc.goblin_cave_entrance")
            player.placeAt(ABOVE)
            player.inv[2] = item(ROPE)
            player.inv[3] = item(ROPE)
            player.lastMovement = player.processedMapClock - 1

            useRope(uses, hole, slot = 3)
            assertEquals(2, player.inv.count(ROPE))
            player.inv[3] = null
            advance(4)

            assertFalse(player.entranceRoped)
            assertEquals(1, player.inv.count(ROPE))
            assertEquals(ABOVE, player.coords)
        }

    @Test
    fun GameTestState.`confirming a full pack consumes one rope and needs a second climb`() =
        runGameTest(LumbridgeSwampLocs::class) {
            val hole = placeMapLoc(HOLE, "loc.goblin_cave_entrance")
            player.placeAt(ABOVE)
            player.fillInv()
            player.inv[0] = item("obj.tinderbox")
            player.inv[1] = item(ROPE)
            player.inv[2] = item(ROPE)

            openRopePrompt(hole)
            chooseRopeOption(1)
            chooseRopeOption(1)
            advance(4)
            assertTrue(player.entranceRoped)
            assertTrue(player.ui.containsModal("interface.objectbox"))
            assertEquals(1, player.inv.count(ROPE))
            assertEquals(25, player.inv.count("obj.beer"))
            assertEquals(ABOVE, player.coords)

            player.opLoc1(hole)
            advanceUntil({ player.coords == BELOW }, timeoutTicks = 8)
            assertEquals(1, player.inv.count(ROPE))
        }

    @Test
    fun GameTestState.`confirming after losing the last rope does not attach it`() =
        runGameTest(LumbridgeSwampLocs::class) {
            val hole = placeMapLoc(HOLE, "loc.goblin_cave_entrance")
            player.placeAt(ABOVE)
            player.inv[0] = item(ROPE)
            openRopePrompt(hole)

            player.inv[0] = item("obj.beer")
            chooseRopeOption(1)
            advance(4)
            assertFalse(player.entranceRoped)
            assertFalse(player.ui.containsModal("interface.objectbox"))
            assertEquals(item("obj.beer"), player.inv[0])
            assertEquals(ABOVE, player.coords)
        }

    @Test
    fun GameTestState.`walking away cancels attachment even if Yes arrives later`() =
        runGameTest(LumbridgeSwampLocs::class) {
            val hole = placeMapLoc(HOLE, "loc.goblin_cave_entrance")
            player.placeAt(ABOVE)
            player.inv[0] = item(ROPE)
            openRopePrompt(hole)

            val away = ABOVE.translateZ(2)
            player.moveGameClick(away)
            advanceUntil({ player.coords == away }, timeoutTicks = 8)
            chooseRopeOption(1)
            advance(4)
            assertFalse(player.entranceRoped)
            assertFalse(player.ui.containsModal("interface.chatmenu"))
            assertEquals(1, player.inv.count(ROPE))
            assertEquals(away, player.coords)
        }

    private fun GameTestScope.openRopePrompt(hole: BoundLocInfo) {
        player.opLoc1(hole)
        advanceUntil({ player.ui.containsModal("interface.chatmenu") }, timeoutTicks = 8)
    }

    private fun GameTestScope.chooseRopeOption(option: Int) {
        val packed = "component.chatmenu:options".asRSCM(RSCMType.COMPONENT)
        ResumePauseButtonHandler().handle(
            player,
            ResumePauseButton(CombinedId(packed ushr 16, packed and 0xffff), option),
        )
    }

    private fun GameTestScope.useRope(uses: LocUInteractions, hole: BoundLocInfo, slot: Int) {
        val locType = checkNotNull(ServerCacheManager.getObject(hole.id))
        val ropeType = checkNotNull(ServerCacheManager.getItem(ROPE.asRSCM(RSCMType.OBJ)))
        player.withProtectedAccess { uses.interactOp(this, hole, hole, locType, ropeType, inv, slot) }
    }

    private fun item(type: String): InvObj = InvObj(type.asRSCM(RSCMType.OBJ), 1)

    private companion object {
        const val ROPE = "obj.rope"
        val HOLE = CoordGrid(3169, 3172, 0)
        val ABOVE = CoordGrid(3169, 3173, 0)
        val BELOW = CoordGrid(3167, 9573, 0)
    }
}
