package org.rsmod.content.drops.tables.monsters

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.InventoryServerType
import dtx.core.ArgMap
import dtx.core.with
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.config.SlayerTaskCredit
import org.rsmod.api.droptable.KillRollContext
import org.rsmod.api.droptable.toDropList
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.content.slayer.dialogue.SlayerMasters
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.Inventory
import org.rsmod.map.CoordGrid

@ResourceLock("ServerCacheManager")
class NechryarchDropTableTest {
    @Test
    fun `a Nechryarch on a Konar task drops exactly one brimstone key`() {
        val tile = CoordGrid(1645, 10076)
        val area = "area.catacombs_of_kourend"
        val task = checkNotNull(ServerCacheManager.getNpc("npc.kourend_nechryael"))
        val player = Player().apply {
            coords = tile
            worn = Inventory(InventoryServerType(size = 14), arrayOfNulls(14))
            VarPlayerIntMapSetter.set(this, "varbit.slayer_master", SlayerMasters.TASK_KONAR)
            VarPlayerIntMapSetter.set(this, "varp.slayer_target", SlayerTaskCredit.keys(task).single())
            VarPlayerIntMapSetter.set(this, "varp.slayer_count", 2)
            VarPlayerIntMapSetter.set(this, "varp.slayer_area", area.asRSCM(RSCMType.AREA))
        }
        val npc = Npc("npc.superior_nechryael", tile)
        val areaChecker = mockk<AreaChecker>(relaxed = true)
        every { areaChecker.inArea(area, tile) } returns true
        val args = ArgMap(KillRollContext.npc with npc, KillRollContext.areaChecker with areaChecker)

        val keys = nechryarchDropTable.roll(player, args).toDropList().filter { it.obj == "obj.konar_key" }

        assertEquals(listOf(1..1), keys.map { it.count })
    }

    private companion object {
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
