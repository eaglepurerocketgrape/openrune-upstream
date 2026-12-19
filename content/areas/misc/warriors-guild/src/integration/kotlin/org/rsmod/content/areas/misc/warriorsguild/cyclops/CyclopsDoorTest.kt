package org.rsmod.content.areas.misc.warriorsguild.cyclops

import net.rsprot.protocol.game.outgoing.misc.player.MessageGame
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.api.player.output.ChatType
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.loc.LocAngle
import org.rsmod.game.loc.LocShape
import org.rsmod.map.CoordGrid

class CyclopsDoorTest {
    @Test
    fun GameTestState.`stopping the basement approach keeps tokens and room state`() =
        runGameTest(CyclopsRoomScript::class) {
            val outside = DOOR.translateZ(1)
            val door = prepareBasementDoor(outside)
            player.opLoc1(door)
            advanceUntil({ player.isDelayed }, timeoutTicks = 5) { describeEntry() }
            player.abortRoute()
            repeat(3) {
                advance()
                assertUnpaidEntry(outside)
            }

            player.opLoc1(door)
            advanceUntil({ player.coords == DOOR }, timeoutTicks = 5) { describeEntry() }
            assertUnpaidEntry(DOOR)
            advance()
            assertPaidEntry()
        }

    @Test
    fun GameTestState.`a disconnect from the approach tile does not charge tokens`() =
        runGameTest(CyclopsRoomScript::class) {
            val door = prepareBasementDoor(DOOR)
            player.opLoc1(door)
            advanceUntil({ player.isDelayed }, timeoutTicks = 5) { describeEntry() }
            player.clientDisconnected.set(true)
            advance()

            assertUnpaidEntry(DOOR)
        }

    @Test
    fun GameTestState.`a walk click cannot replace a paid step from the approach tile`() =
        runGameTest(CyclopsRoomScript::class) {
            val door = prepareBasementDoor(DOOR)
            player.opLoc1(door)
            advance()
            assertUnpaidEntry(DOOR)
            player.moveGameClick(DOOR.translateZ(1))

            advance()
            assertPaidEntry()
        }

    private fun GameTestScope.prepareBasementDoor(from: CoordGrid): BoundLocInfo {
        player.placeAt(from)
        player.setVarBit("varbit.warguild_basement_unlocked", 1)
        player.inv[0] = InvObj(TOKENS, 100)
        return placeMapLoc(DOOR, "loc.warguild_basement_door", LocShape.WallStraight, LocAngle.East)
    }

    private fun GameTestScope.assertUnpaidEntry(outside: CoordGrid) {
        assertEquals(outside, player.coords)
        assertEquals(100, player.inv.count(TOKENS))
        assertEquals(0, player.vars[ROOM])
        assertEquals(0, player.vars["varbit.warguild_cyclops_tier"])
        assertEquals(emptyList<Int>(), entryMessageTypes())
    }

    private fun GameTestScope.assertPaidEntry() {
        assertEquals(DOOR.translateX(1), player.coords)
        assertEquals(90, player.inv.count(TOKENS))
        assertEquals(2, player.vars[ROOM])
        assertEquals(listOf(ChatType.Spam.id), entryMessageTypes())
        repeat(3) {
            advance()
            assertEquals(DOOR.translateX(1), player.coords)
            assertEquals(90, player.inv.count(TOKENS))
            assertEquals(emptyList<Int>(), entryMessageTypes())
        }
    }

    private fun GameTestScope.entryMessageTypes(): List<Int> =
        client.filterIsInstance<MessageGame>()
            .filter { it.message == "10 of your tokens crumble away." }
            .map { it.type }

    private fun GameTestScope.describeEntry(): String =
        "At ${player.coords} with ${player.inv.count(TOKENS)} tokens, room ${player.vars[ROOM]}, " +
            "and messages ${client.mapOf(MessageGame::message)}"

    private companion object {
        const val TOKENS = "obj.warguild_tokens"
        const val ROOM = "varbit.warguild_cyclops_room"
        val DOOR = CoordGrid(2911, 9968)
    }
}
