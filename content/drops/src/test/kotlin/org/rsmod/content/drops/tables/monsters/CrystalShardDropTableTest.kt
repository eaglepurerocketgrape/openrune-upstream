package org.rsmod.content.drops.tables.monsters

import dev.openrune.ServerCacheManager
import dev.openrune.cache.MAPS
import dev.openrune.map.area.MapAreaDecoder
import dev.openrune.map.area.MapAreaDefinitions
import dev.openrune.map.util.InlineByteBuf
import dev.openrune.types.InventoryServerType
import dtx.core.ArgMap
import dtx.core.with
import dtx.rs.RSPreRollTable
import io.mockk.every
import io.mockk.mockk
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.area.checker.AreaChecker
import org.rsmod.api.droptable.DropRollItem
import org.rsmod.api.droptable.KillRollContext
import org.rsmod.api.droptable.toDropList
import org.rsmod.api.registry.region.RegionRegistry
import org.rsmod.game.area.AreaIndex
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.Inventory
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareKey

@ResourceLock("ServerCacheManager")
class CrystalShardDropTableTest {
    @Test
    fun `King kurask drops shards only when killed in Iorwerth Dungeon`() {
        val player = player(FREMENNIK_KURASK)
        val inside = kingKuraskDropTable.roll(player, killArgs(IORWERTH_KURASK)).toDropList()
        assertEquals(listOf(6..10), inside.filter { it.obj == SHARD }.map { it.count })

        player.coords = IORWERTH_KURASK
        val outside = kingKuraskDropTable.roll(player, killArgs(FREMENNIK_KURASK)).toDropList()
        assertTrue(outside.none { it.obj == SHARD })
    }

    @Test
    fun `dark beast shard roll can pay in the dungeon or city but not in Mourner Tunnels`() {
        val player = player(PRIFDDINAS)
        val chanceEntries = darkBeastDropTable.tableEntries
            .filterIsInstance<RSPreRollTable<Player, DropRollItem>>()
            .flatMap { it.tableEntries }
        fun shards(coords: CoordGrid): List<IntRange> {
            val args = killArgs(coords)
            return chanceEntries
                .flatMap { if (it.includeInRoll(player, args)) it.roll(player, args).toDropList() else emptyList() }
                .filter { it.obj == SHARD }
                .map { it.count }
        }

        assertEquals(listOf(3..5), shards(IORWERTH_KURASK))
        assertEquals(listOf(3..5), shards(PRIFDDINAS))
        assertTrue(shards(MOURNER_TUNNELS).isEmpty())
    }

    private fun player(coords: CoordGrid): Player = Player().also {
        it.coords = coords
        it.worn = Inventory(InventoryServerType(size = 14), arrayOfNulls(14))
    }

    private fun killArgs(coords: CoordGrid): ArgMap {
        val npc = mockk<Npc>()
        every { npc.coords } returns coords
        return ArgMap(KillRollContext.npc with npc, KillRollContext.areaChecker with AREA_CHECKER)
    }

    private companion object {
        const val SHARD = "obj.prif_crystal_shard"
        val IORWERTH_KURASK = CoordGrid(3214, 12370)
        val FREMENNIK_KURASK = CoordGrid(2698, 9962)
        val PRIFDDINAS = CoordGrid(3264, 6080)
        val MOURNER_TUNNELS = CoordGrid(1994, 4647)
        lateinit var AREA_CHECKER: AreaChecker

        @JvmStatic
        @BeforeAll
        fun cache() {
            val revision = Files.readAllLines(Path.of("game.yml"))
                .first { it.startsWith("revision:") }
                .substringAfter(':').trim().substringBefore('.').toInt()
            val index = AreaIndex()
            val cache = ServerCacheManager.init(revision)
            try {
                for (coords in listOf(IORWERTH_KURASK, FREMENNIK_KURASK, PRIFDDINAS, MOURNER_TUNNELS)) {
                    val square = MapSquareKey(coords.mx, coords.mz)
                    val bytes = cache.data(MAPS, square.id, 7)
                    if (coords == IORWERTH_KURASK || coords == PRIFDDINAS) {
                        requireNotNull(bytes) { "Missing area data for $square. Run buildCache." }
                    }
                    if (bytes != null) {
                        MapAreaDefinitions.putAreas(index, square, MapAreaDecoder.decode(InlineByteBuf(bytes)))
                    }
                }
            } finally {
                cache.close()
            }
            AREA_CHECKER = AreaChecker(mockk<RegionRegistry>(), index)
        }
    }
}
