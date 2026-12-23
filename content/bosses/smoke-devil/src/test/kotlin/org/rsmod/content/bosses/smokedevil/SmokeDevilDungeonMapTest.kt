package org.rsmod.content.bosses.smokedevil

import dev.openrune.ServerCacheManager
import dev.openrune.cache.MAPS
import dev.openrune.map.GameMapBuilder
import dev.openrune.map.GameMapDecoder
import dev.openrune.map.loc.MapLocListDecoder
import dev.openrune.map.tile.MapTileDecoder
import dev.openrune.map.util.InlineByteBuf
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rsmod.game.loc.LocEntity
import org.rsmod.game.loc.LocZoneKey
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareKey
import org.rsmod.map.zone.ZoneKey
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SmokeDevilDungeonMapTest {
    private val collision = CollisionFlagMap()
    private val locs = mutableMapOf<Int, MutableList<CoordGrid>>()
    private lateinit var cache: AutoCloseable

    private val landings =
        listOf(
            SURFACE,
            DUNGEON,
            OUTSIDE_LAIR,
            INSIDE_LAIR,
            THERMY_SPAWN,
        )

    @BeforeAll
    fun loadMaps() {
        val manager = ServerCacheManager.init(243)
        cache = AutoCloseable { manager.close() }
        val openings = listOf(CAVE, CAVE_EXIT, LAIR, LAIR_EXIT).mapTo(HashSet()) { it.asRSCM(RSCMType.LOC) }
        for (square in landings.map { MapSquareKey(it.x shr 6, it.z shr 6) }.distinct()) {
            val group = (square.x shl 8) or square.z
            val tiles = MapTileDecoder.decode(InlineByteBuf(checkNotNull(manager.data(MAPS, group, 0))))
            val spawns = MapLocListDecoder.decode(InlineByteBuf(checkNotNull(manager.data(MAPS, group, 1))))
            for (level in 0..3) for (x in 0 until 64 step 8) for (z in 0 until 64 step 8) {
                collision.allocateIfAbsent(square.x * 64 + x, square.z * 64 + z, level)
            }
            val builder = GameMapBuilder()
            GameMapDecoder.putMaps(collision, square, tiles)
            GameMapDecoder.putLocs(builder, collision, square, tiles, spawns)
            for ((packed, zone) in builder.zoneBuilders) {
                val base = ZoneKey(packed).toCoords()
                for (entry in zone.build().byte2IntEntrySet()) {
                    val id = LocEntity(entry.intValue).id
                    if (id !in openings) continue
                    val key = LocZoneKey(entry.byteKey)
                    locs.getOrPut(id) { mutableListOf() } += base.translate(key.x, key.z)
                }
            }
        }
    }

    @AfterAll
    fun closeCache() {
        cache.close()
    }

    @Test
    fun `travel landings are walkable`() {
        for (tile in landings) assertTrue(walkable(tile), "$tile is not walkable")
    }

    @Test
    fun `landings sit beside their cave openings`() {
        assertNear(CAVE, SURFACE)
        assertNear(CAVE_EXIT, DUNGEON)
        assertNear(LAIR, OUTSIDE_LAIR)
        assertNear(LAIR_EXIT, INSIDE_LAIR)
    }

    private fun assertNear(loc: String, tile: CoordGrid) {
        val placed = locs[loc.asRSCM(RSCMType.LOC)].orEmpty()
        assertTrue(placed.any { it.level == tile.level && it.chebyshevDistance(tile) <= 2 }, "$loc is not next to $tile")
    }

    private fun walkable(tile: CoordGrid): Boolean {
        val flags = collision[tile.x, tile.z, tile.level]
        return flags and (CollisionFlag.BLOCK_WALK or CollisionFlag.LOC) == 0
    }

    private companion object {
        const val CAVE = "loc.smokedevil_cave_entrance"
        const val CAVE_EXIT = "loc.slayer_cave_passage_smokedevil_exit"
        const val LAIR = "loc.slayer_cave_smokedevil_boss_entrance"
        const val LAIR_EXIT = "loc.slayer_cave_smokedevil_boss_exit"
        val SURFACE = CoordGrid(2412, 3060, 0)
        val DUNGEON = CoordGrid(2404, 9415, 0)
        val OUTSIDE_LAIR = CoordGrid(2379, 9452, 0)
        val INSIDE_LAIR = CoordGrid(2376, 9452, 0)
        val THERMY_SPAWN = CoordGrid(2360, 9452, 0)
    }
}
