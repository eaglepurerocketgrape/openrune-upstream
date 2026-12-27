package org.rsmod.content.drops.tables.monsters

import dtx.core.ArgMap
import dtx.rs.RSWeightedTable
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.api.droptable.DropRollItem
import org.rsmod.api.droptable.toDropList
import org.rsmod.game.entity.Player

class AmoxliatlDropTableTest {
    @Test
    fun `one kill rolls the main table twice and frozen tears once`() {
        val drops = amoxliatlDropTable.roll(Player()).toDropList()
        val (tears, other) = drops.partition { it.obj == FROZEN_TEAR }

        assertEquals(1, tears.size)
        assertEquals(2, other.count { it.obj !in TERTIARIES && it.clue == null })
    }

    @Test
    fun `the frozen tear roll covers the three quantity bands`() {
        val table = amoxliatlDropTable.tableEntries
            .filterIsInstance<RSWeightedTable<Player, DropRollItem>>()
            .single { it.tableIdentifier == "Amoxliatl Frozen Tears" }
        val player = Player()
        val args = ArgMap.Empty
        val bands = table.selectEntries(player, args).map { entry ->
            val drop = entry.roll(player, args).toDropList().single()
            assertEquals(FROZEN_TEAR, drop.obj)
            (entry.rangeStart until entry.rangeEnd) to drop.count
        }

        assertEquals(listOf(0..5 to 2..4, 6..8 to 5..10, 9..9 to 10..20), bands)
    }

    private companion object {
        const val FROZEN_TEAR = "obj.frozen_tear"
        val TERTIARIES = setOf(
            "obj.pendant_of_ates_empty",
            "obj.glacial_temotli",
            "obj.varlamore_key_half_1",
            "obj.konar_key",
            "obj.amoxliatlpet",
        )
    }
}
