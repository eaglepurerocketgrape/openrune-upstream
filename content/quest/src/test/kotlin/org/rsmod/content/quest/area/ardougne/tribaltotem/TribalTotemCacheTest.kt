package org.rsmod.content.quest.area.ardougne.tribaltotem

import dev.openrune.ServerCacheManager
import dev.openrune.cache.MAPS
import dev.openrune.map.GameMapBuilder
import dev.openrune.map.GameMapDecoder
import dev.openrune.map.loc.MapLocListDecoder
import dev.openrune.map.tile.MapTileDecoder
import dev.openrune.map.util.InlineByteBuf
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.useLines
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.DEPOT_LANDING
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.MANSION_LANDING
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.SEWER_LANDING
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.STAIRS_TOP
import org.rsmod.game.loc.LocEntity
import org.rsmod.game.loc.LocZoneKey
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareKey
import org.rsmod.map.zone.ZoneKey
import org.rsmod.routefinder.RouteFinding
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class TribalTotemCacheTest {

    @Test
    fun `the teleport and stair landings leave the player on open ground`() {
        val landings =
            mapOf(
                "depot" to DEPOT_LANDING,
                "mansion" to MANSION_LANDING,
                "stairs top" to STAIRS_TOP,
                "sewer" to SEWER_LANDING,
                "sewer ladder bottom" to CoordGrid(2633, 9694, 0),
            )
        for ((name, at) in landings) {
            assertTrue(isOpen(at), "$name at $at is blocked")
        }
    }

    @Test
    fun `the stairs down from the landing come out in the stairs room`() {
        assertPlaced("loc.stairstop", CoordGrid(2631, 3322, 1))
        val down = checkNotNull(ServerCacheManager.getObject("loc.stairstop".asRSCM(RSCMType.LOC)))
        val landing = CoordGrid(2631 + (down.width - 2), 3322 + (down.length + 1), 0)
        assertTrue(isOpen(landing), "the generic stairs down land on $landing")
    }

    @Test
    fun `the sewer drop has a route to the exit ladder`() {
        val ladder = CoordGrid(2632, 9694, 0)
        assertPlaced("loc.ladder_from_cellar", ladder)
        val route = RouteFinding(collision).findRoute(
            level = 0,
            srcX = SEWER_LANDING.x,
            srcZ = SEWER_LANDING.z,
            destX = ladder.x,
            destZ = ladder.z + 1,
            moveNear = false,
        )
        assertTrue(route.success, "No route from the trap landing to the cellar ladder")
    }

    private fun isOpen(at: CoordGrid): Boolean {
        val flags = collision[at.x, at.z, at.level]
        val blocked = CollisionFlag.LOC or CollisionFlag.BLOCK_WALK or CollisionFlag.GROUND_DECOR
        return flags and blocked == 0
    }

    private fun assertPlaced(name: String, at: CoordGrid) {
        val id = name.asRSCM(RSCMType.LOC)
        assertTrue(placed.any { it.id == id && it.coords == at }, "$name is not at $at")
    }

    private data class Placed(val id: Int, val coords: CoordGrid)

    private companion object {
        val SQUARES = listOf(MapSquareKey(41, 51), MapSquareKey(41, 151))

        val placed = mutableListOf<Placed>()
        val collision = CollisionFlagMap()
        lateinit var cache: dev.openrune.filesystem.Cache

        @JvmStatic
        @BeforeAll
        fun load() {
            cache = ServerCacheManager.init(tribalTotemCacheRevision())
            for (square in SQUARES) {
                val group = (square.x shl 8) or square.z
                val tileData = InlineByteBuf(checkNotNull(cache.data(MAPS, group, 0)))
                val locData = InlineByteBuf(checkNotNull(cache.data(MAPS, group, 1)))
                val tiles = MapTileDecoder.decode(tileData)
                val spawns = MapLocListDecoder.decode(locData)
                for (level in 0..3) for (x in square.x * 64 until square.x * 64 + 64 step 8) {
                    for (z in square.z * 64 until square.z * 64 + 64 step 8) {
                        collision.allocateIfAbsent(x, z, level)
                    }
                }
                val builder = GameMapBuilder()
                GameMapDecoder.putMaps(collision, square, tiles)
                GameMapDecoder.putLocs(builder, collision, square, tiles, spawns)
                for ((packed, zone) in builder.zoneBuilders) {
                    val base = ZoneKey(packed).toCoords()
                    for (entry in zone.build().byte2IntEntrySet()) {
                        val key = LocZoneKey(entry.byteKey)
                        val loc = LocEntity(entry.intValue)
                        placed += Placed(loc.id, base.translate(key.x, key.z))
                    }
                }
            }
        }

        @JvmStatic
        @AfterAll
        fun close() {
            cache.close()
        }
    }
}

internal fun tribalTotemCacheRevision(): Int =
    sequenceOf(Path("game.yml"), Path("game.example.yml")).first { it.exists() }.useLines { lines ->
        lines.first { it.startsWith("revision:") }.substringAfter(':').trim().toInt()
    }
