package org.rsmod.content.drops

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dtx.core.ArgMap
import dtx.core.with
import dtx.rs.REPLACED_MAIN_ROLLS
import dtx.rs.RSDropTable
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.droptable.DropRollItem
import org.rsmod.api.droptable.rsPlayerWeightedTable
import org.rsmod.api.droptable.toDropList
import org.rsmod.api.random.GameRandom
import org.rsmod.content.slayer.requirements.SlayerLevelGate
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

@ResourceLock("ServerCacheManager")
class SuperiorSlayerUniquesTest {
    @Test
    fun `every superior resolves the Slayer level its unique rate comes from`() {
        val resolved =
            LEVELS.keys.associateWith { symbol ->
                val type = checkNotNull(ServerCacheManager.getNpc(symbol.asRSCM(RSCMType.NPC)))
                SlayerLevelGate.required(type)
            }
        assertEquals(LEVELS, resolved)
    }

    @Test
    fun `one roll picks at most one of the two unique tables`() {
        val random = mockk<GameRandom>()
        val uniques = SuperiorSlayerUniques(random)
        val superior = npc("npc.superior_abberant_spectre")

        every { random.of(95) } returns 0
        val staff = uniques.roll(Player(), superior)
        assertEquals(1, staff?.size)

        // An empty gem-table result is still a hit, so it must not come back as null.
        every { random.of(95) } returns 1
        assertNotNull(uniques.roll(Player(), superior))

        every { random.of(95) } returns 2
        assertNull(uniques.roll(Player(), superior))

        assertNull(uniques.roll(Player(), npc("npc.slayer_abberant_spectre_1")))
    }

    @Test
    fun `a replaced roll leaves the other main rolls`() {
        val table =
            RSDropTable<Player, DropRollItem>(
                tableIdentifier = "test",
                mainTable =
                    rsPlayerWeightedTable(total = 1) {
                        name("test")
                        1 weight "obj.bones" count 1
                    },
                mainRolls = 3,
            )

        assertEquals(3, table.roll(Player(), ArgMap()).toDropList().size)
        val replaced = ArgMap(REPLACED_MAIN_ROLLS with 1)
        assertEquals(2, table.roll(Player(), replaced).toDropList().size)
    }

    private fun npc(symbol: String): Npc {
        val type = checkNotNull(ServerCacheManager.getNpc(symbol.asRSCM(RSCMType.NPC)))
        return mockk { every { this@mockk.type } returns type }
    }

    private companion object {
        val LEVELS =
            mapOf(
                "npc.superior_crawling_hand" to 5,
                "npc.superior_cave_crawler" to 10,
                "npc.superior_banshee" to 15,
                "npc.superior_kourend_banshee" to 15,
                "npc.superior_rockslug" to 20,
                "npc.superior_cockatrice" to 25,
                "npc.superior_pyrefiend" to 30,
                "npc.superior_pyrelord" to 30,
                "npc.superior_basilisk" to 40,
                "npc.superior_infernal_mage" to 45,
                "npc.superior_bloodveld" to 50,
                "npc.superior_kourend_bloodveld" to 50,
                "npc.superior_gryphon" to 51,
                "npc.superior_jelly" to 52,
                "npc.superior_kourend_jelly" to 52,
                "npc.superior_chilled_jelly" to 52,
                "npc.superior_turoth" to 55,
                "npc.superior_warped_terrorbird" to 56,
                "npc.superior_warped_tortoise" to 56,
                "npc.superior_cave_horror" to 58,
                "npc.superior_abberant_spectre" to 60,
                "npc.superior_kourend_spectre" to 60,
                "npc.superior_basilisk_knight" to 60,
                "npc.superior_wyrm_dark" to 62,
                "npc.superior_lava_strykewyrm" to 62,
                "npc.superior_dustdevil" to 65,
                "npc.superior_kurask" to 70,
                "npc.superior_gargoyle" to 75,
                "npc.superior_custodian" to 76,
                "npc.superior_aquanite" to 78,
                "npc.superior_nechryael" to 80,
                "npc.superior_drake" to 84,
                "npc.superior_abyssal_demon" to 85,
                "npc.superior_dark_beast" to 90,
                "npc.superior_araxyte" to 92,
                "npc.superior_smoke_devil" to 93,
                "npc.superior_hydra" to 95,
            )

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
        }
    }
}
