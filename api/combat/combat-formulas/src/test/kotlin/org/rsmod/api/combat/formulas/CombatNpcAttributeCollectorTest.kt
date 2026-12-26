package org.rsmod.api.combat.formulas

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.rsmod.annotations.InternalApi
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.combat.formulas.attributes.CombatNpcAttributes
import org.rsmod.api.combat.formulas.attributes.collector.CombatNpcAttributeCollector
import org.rsmod.game.area.AreaIndex
import org.rsmod.game.entity.Npc
import org.rsmod.map.CoordGrid

@ResourceLock("ServerCacheManager")
class CombatNpcAttributeCollectorTest {
    @ParameterizedTest
    @CsvSource("25, 101, true", "25, 100, false", "26, 101, false", "536870912, 2147483647, false")
    fun `quarter health uses a strict threshold without rounding or overflow`(
        currentHp: Int,
        maxHp: Int,
        expected: Boolean,
    ) {
        val type = checkNotNull(ServerCacheManager.getNpc("npc.bob"))
        val attributes = collector.collect(type, null, currentHp, maxHp, false)
        assertEquals(expected, CombatNpcAttributes.QuarterHealth in attributes)
    }

    @Test
    fun `Wilderness attribute follows the live NPC coordinates`() {
        val type = checkNotNull(ServerCacheManager.getNpc("npc.bob"))
        val lumbridge = CoordGrid(3222, 3218, 0)
        val npc = Npc(type, lumbridge)
        fun isWilderness(target: Npc?) =
            CombatNpcAttributes.Wilderness in collector.collect(type, target, 10, 10, false)

        assertFalse(isWilderness(null))
        assertFalse(isWilderness(npc))

        npc.coords = WILDERNESS
        assertTrue(isWilderness(npc))

        npc.coords = lumbridge
        assertFalse(isWilderness(npc))
    }

    private companion object {
        private val WILDERNESS = CoordGrid(3150, 3670, 0)
        private lateinit var collector: CombatNpcAttributeCollector

        @OptIn(InternalApi::class)
        @JvmStatic
        @BeforeAll
        fun cache() {
            val revision =
                Files.readAllLines(Path.of("game.yml"))
                    .first { it.startsWith("revision:") }
                    .substringAfter(':')
                    .trim()
                    .substringBefore('.')
                    .toInt()
            ServerCacheManager.init(revision).close()

            val wildernessId = "area.wilderness".asRSCM(RSCMType.AREA).toShort()
            val areas = AreaIndex().apply { registerAll(WILDERNESS, listOf(wildernessId).iterator()) }
            collector = CombatNpcAttributeCollector(AreaChecker(mockk(), areas))
        }
    }
}
