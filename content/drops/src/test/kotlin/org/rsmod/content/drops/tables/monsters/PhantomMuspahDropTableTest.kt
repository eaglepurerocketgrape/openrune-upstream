package org.rsmod.content.drops.tables.monsters

import dtx.core.ArgMap
import dtx.core.with
import dtx.rs.RSWeightedTable
import io.mockk.mockk
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.api.droptable.toDropList
import org.rsmod.game.entity.Player

class PhantomMuspahDropTableTest {
    @Test
    fun `shard replaces both secondary rolls and the other unique outcomes`() {
        assertEquals(listOf("obj.venator_shard"), roll(0))
    }

    @Test
    fun `ordinary kill gets one unique outcome and two secondary drops`() {
        assertEquals(
            listOf("obj.ancient_essence", "obj.cert_rune_kiteshield", "obj.dragon_plateskirt").sorted(),
            roll(1, 0, 6, 14, 24).filterNot { it in SEPARATE_HERBS },
        )
    }

    @Test
    fun `both supplies outcomes replace one secondary roll with three picks`() {
        assertEquals(
            listOf("obj.ancient_icon", "obj.shark", "obj.3doserangerspotion", "obj.3dose2restore", "obj.dragon_plateskirt").sorted(),
            roll(1, 98, 7, 0, 1, 0, 24).filterNot { it in SEPARATE_HERBS },
        )
        assertEquals(
            listOf("obj.ancient_icon", "obj.summer_pie", "obj.3doseancientbrew", "obj.3doseprayerrestore", "obj.dragon_plateskirt").sorted(),
            roll(1, 98, 8, 1, 0, 1, 24).filterNot { it in SEPARATE_HERBS },
        )
    }

    private fun roll(vararg picks: Int): List<String> {
        val upcoming = picks.iterator()
        val random = object : Random() {
            override fun nextInt(from: Int, until: Int): Int =
                if (until == 8) 0 else upcoming.nextInt()

            override fun nextBits(bitCount: Int): Int = error("Expected a bounded weighted roll")
        }
        return phantomMuspahDropTable.roll(mockk<Player>(), ArgMap(RSWeightedTable.RANDOM with random))
            .toDropList()
            .filterNot { it.clue != null || it.obj == "obj.muspahpet" }
            .map { it.obj }
            .sorted()
    }

    private companion object {
        private val SEPARATE_HERBS = setOf(
            "obj.cert_unidentified_kwuarm",
            "obj.cert_unidentified_dwarf_weed",
            "obj.cert_unidentified_cadantine",
            "obj.cert_unidentified_lantadyme",
        )
    }
}
