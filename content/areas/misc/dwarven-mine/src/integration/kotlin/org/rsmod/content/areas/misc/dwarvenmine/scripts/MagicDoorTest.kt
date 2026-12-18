package org.rsmod.content.areas.misc.dwarvenmine.scripts

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.api.player.interact.LocUInteractions
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.content.quest.area.varrock.dragonslayer.DragonSlayerQuest
import org.rsmod.content.quest.area.varrock.dragonslayer.DragonSlayerQuest.Companion.MIND_BOMB
import org.rsmod.content.quest.area.varrock.dragonslayer.DragonSlayerQuest.Companion.STAGE_TASK
import org.rsmod.content.quest.area.varrock.dragonslayer.DragonSlayerQuest.Companion.usedMindBomb
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.loc.LocAngle
import org.rsmod.map.CoordGrid

class MagicDoorTest {
    @Test
    fun GameTestState.`uninterrupted crossings restore the door in stages from either side`() =
        runGameTest(DwarvenMineLocScript::class) {
            val door = placeDoor()
            player.placeAt(WEST)
            unlockDoor(player)

            crossDoor(player, door, EAST)
            assertRestoration(door)
            crossDoor(player, door, WEST)
            assertRestoration(door)
        }

    @Test
    fun GameTestState.`after the opener loses their action another player can cross`() =
        runGameTest(DwarvenMineLocScript::class) {
            val door = placeDoor()
            player.placeAt(WEST)
            unlockDoor(player)
            val other = registerPlayer(coords = EAST)
            unlockDoor(other)

            crossDoor(player, door, EAST)
            player.cancelActiveCoroutine()
            assertRestoration(door)
            crossDoor(other, door, WEST)
            assertRestoration(door)
        }

    @Test
    fun GameTestState.`only the selected bomb becomes a glass in a full inventory and a repeat takes nothing`() =
        runInjectedGameTest(LocUInteractions::class, null, DwarvenMineLocScript::class) { interactions ->
            val door = placeDoor()
            player.placeAt(WEST)
            player.setVarBit("varbit.dragon_slayer_progress", STAGE_TASK)
            player.fillInv(InvObj("obj.black_bead"))
            val bomb = InvObj(MIND_BOMB)
            val glass = InvObj("obj.beer_glass")
            val itemType = checkNotNull(ServerCacheManager.getItem(bomb.id))
            val doorType = checkNotNull(ServerCacheManager.getObject(door.id))
            player.inv[0] = bomb
            player.inv[12] = bomb
            val expected = List(player.inv.size) { if (it == 12) glass else player.inv[it] }

            player.withProtectedAccess {
                interactions.interactOp(this, door, door, doorType, itemType, inv, 12)
            }
            assertEquals(expected, List(player.inv.size) { player.inv[it] })
            assertEquals(1, player.usedMindBomb)

            player.withProtectedAccess {
                interactions.interactOp(this, door, door, doorType, itemType, inv, 0)
            }
            assertEquals(expected, List(player.inv.size) { player.inv[it] })
        }

    @Test
    fun GameTestState.`a stale bomb slot does not consume another bomb or unlock the door`() =
        runInjectedGameTest(DragonSlayerQuest::class) { quest ->
            player.setVarBit("varbit.dragon_slayer_progress", STAGE_TASK)
            unlockDoor(player)
            player.usedMindBomb = 0
            val bomb = InvObj(MIND_BOMB)
            val filler = InvObj("obj.black_bead")
            player.inv[0] = bomb
            player.inv[12] = filler
            val before = List(player.inv.size) { player.inv[it] }

            player.withProtectedAccess {
                assertFalse(with(quest) { putInMagicDoor(MIND_BOMB, 12) })
            }
            assertEquals(before, List(player.inv.size) { player.inv[it] })
            assertEquals(0, player.usedMindBomb)
        }

    private fun GameTestScope.placeDoor(): BoundLocInfo =
        placeMapLoc(DOOR, "loc.dragon_slayer_qip_magic_door", angle = LocAngle.North)

    private fun GameTestScope.unlockDoor(actor: Player) {
        actor.setVarBit("varbit.dragonslayer_used_silk", 1)
        actor.setVarBit("varbit.dragonslayer_used_bowl_unfired", 1)
        actor.setVarBit("varbit.dragonslayer_used_lobster_pot", 1)
        actor.setVarBit("varbit.dragonslayer_used_wizards_mind_bomb", 1)
    }

    private fun GameTestScope.crossDoor(actor: Player, door: BoundLocInfo, exit: CoordGrid) {
        actor.opLoc1(door)
        advanceUntil({ actor.coords == exit }, timeoutTicks = 15)
        assertDoesNotExist(door)
        assertTrue(hasLoc(DOOR, RIGHT_PANEL))
        assertTrue(hasLoc(LEFT, LEFT_PANEL))
        assertTrue(hasLoc(CENTRE, MIDDLE_PANEL))
        assertTrue(hasLoc(EAST, WALL))
        assertTrue(hasLoc(WEST, WALL))
    }

    private fun GameTestScope.assertRestoration(door: BoundLocInfo) {
        advance(2)
        assertTrue(hasLoc(DOOR, RIGHT_PANEL))
        assertTrue(hasLoc(LEFT, LEFT_PANEL))
        assertTrue(hasLoc(CENTRE, MIDDLE_PANEL))

        advance()
        assertTrue(hasLoc(DOOR, OPEN_DOOR))
        assertFalse(hasLoc(LEFT, LEFT_PANEL))
        assertFalse(hasLoc(CENTRE, MIDDLE_PANEL))
        assertTrue(hasLoc(EAST, WALL))
        assertTrue(hasLoc(WEST, WALL))

        advance()
        assertTrue(hasLoc(DOOR, OPEN_DOOR))
        assertFalse(hasLoc(EAST, WALL))
        assertFalse(hasLoc(WEST, WALL))

        advance()
        assertExists(door)
        assertFalse(hasLoc(DOOR, OPEN_DOOR))
    }

    private fun GameTestScope.hasLoc(coords: CoordGrid, symbol: String): Boolean {
        val id = symbol.asRSCM(RSCMType.LOC)
        return findLocs(coords).any { it.coords == coords && it.id == id }
    }

    private companion object {
        val DOOR = CoordGrid(3050, 9839, 0)
        val CENTRE = DOOR.translateZ(1)
        val LEFT = DOOR.translateZ(2)
        val WEST = CENTRE.translateX(-1)
        val EAST = CENTRE.translateX(1)
        const val RIGHT_PANEL = "loc.dragon_slayer_qip_magic_door_right"
        const val LEFT_PANEL = "loc.dragon_slayer_qip_magic_door_left"
        const val MIDDLE_PANEL = "loc.dragon_slayer_qip_magic_door2"
        const val OPEN_DOOR = "loc.dragon_slayer_qip_magic_door_open"
        const val WALL = "loc.inviswall"
    }
}
