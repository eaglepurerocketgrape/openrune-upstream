package org.rsmod.content.drops.tables.monsters

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dtx.core.ArgMap
import dtx.core.with
import dtx.rs.RSPreRollTable
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.droptable.DropRollItem
import org.rsmod.api.droptable.KillRollContext
import org.rsmod.api.droptable.toDropList
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

@ResourceLock("ServerCacheManager")
class BasiliskKnightDropTableTest {
    @Test
    fun `exactly one jaw row is eligible at the rate for the current task`() {
        val player = Player()
        val npc = Npc("npc.basilisk_knight", CoordGrid(3200, 3200))
        val areaChecker = mockk<AreaChecker>()
        val args = ArgMap(KillRollContext.npc with npc, KillRollContext.areaChecker with areaChecker)
        val rows = basiliskKnightDropTable.tableEntries.filterIsInstance<RSPreRollTable<Player, DropRollItem>>()
            .flatMap { it.tableEntries }

        fun assertJawRate(target: Int, remaining: Int, denominator: Int) {
            player.vars.backing.put("varp.slayer_target".asRSCM(RSCMType.VARP), target)
            player.vars.backing.put("varp.slayer_count".asRSCM(RSCMType.VARP), remaining)
            val jaws = rows.filter { it.includeInRoll(player, args) }.flatMap { row ->
                row.rollable.selectResult(player, ArgMap.Empty).toDropList()
                    .filter { it.obj == "obj.basilisk_jaw" }
                    .map { row.chanceFor(player, args) to it.count }
            }
            assertEquals(listOf(100.0 / denominator to 1..1), jaws, "Task $target, $remaining remaining")
        }

        assertJawRate(target = BASILISKS, remaining = 1, denominator = 1000)
        assertJawRate(target = 0, remaining = 0, denominator = 5000)
        assertJawRate(target = BASILISKS, remaining = 0, denominator = 5000)
        assertJawRate(target = ZOMBIES, remaining = 1, denominator = 5000)
    }

    private companion object {
        const val BASILISKS = 43
        const val ZOMBIES = 10

        @JvmStatic
        @BeforeAll
        fun cache() {
            val revision = Files.readAllLines(Path.of("game.yml"))
                .first { it.startsWith("revision:") }
                .substringAfter(':').trim().substringBefore('.').toInt()
            ServerCacheManager.init(revision).close()
        }
    }
}
