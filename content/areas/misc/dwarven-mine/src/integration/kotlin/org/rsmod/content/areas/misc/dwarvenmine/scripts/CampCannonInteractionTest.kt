package org.rsmod.content.areas.misc.dwarvenmine.scripts

import org.junit.jupiter.api.Test
import org.rsmod.api.testing.GameTestState
import org.rsmod.content.other.multicannon.DwarfMulticannon
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.CannonRepair
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest
import org.rsmod.map.CoordGrid

class CampCannonInteractionTest {
    @Test
    fun GameTestState.`picking up the repaired camp cannon opens Lawgof's dialogue`() =
        runGameTest(CannonRepair::class, DwarfMulticannon::class) {
            val tile = CoordGrid(0, 50, 50, 34, 31)
            val cannon = placeMapLoc(tile, "loc.mcannon_cannon_multiloc")
            player.placeAt(tile.translateZ(-1))
            player.setVarBit("varbit.dwarf_cannon_progress", DwarfCannonQuest.STAGE_CANNON_FIXED)

            player.opLoc2(cannon)
            advance(8)

            assertModalOpen("interface.chat_left")
            assertExists(cannon)
        }
}
