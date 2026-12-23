package org.rsmod.content.bosses.hydra

import dev.openrune.ServerCacheManager
import dev.openrune.cache.MAPS
import dev.openrune.map.GameMapBuilder
import dev.openrune.map.GameMapDecoder
import dev.openrune.map.loc.MapLocListDecoder
import dev.openrune.map.tile.MapTileDecoder
import dev.openrune.map.util.InlineByteBuf
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.SlayerTaskKey
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.game.entity.Player
import org.rsmod.game.loc.LocEntity
import org.rsmod.game.loc.LocZoneKey
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareKey
import org.rsmod.map.zone.ZoneKey
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HydraLairMapTest {
    private val collision = CollisionFlagMap()
    private val locs = mutableMapOf<Int, MutableList<CoordGrid>>()
    private lateinit var cache: AutoCloseable

    private val landings =
        listOf(HydraLair.INSIDE, HydraLair.CLIMB_NORTH, HydraLair.CLIMB_SOUTH) + HydraLair.CORNERS

    @BeforeAll
    fun loadMaps() {
        val manager = ServerCacheManager.init(243)
        cache = AutoCloseable { manager.close() }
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
                    val key = LocZoneKey(entry.byteKey)
                    locs.getOrPut(LocEntity(entry.intValue).id) { mutableListOf() } += base.translate(key.x, key.z)
                }
            }
        }
    }

    @AfterAll
    fun closeCache() {
        cache.close()
    }

    @Test
    fun `door, climb and corner tiles are walkable`() {
        for (tile in landings) assertTrue(walkable(tile), "$tile is not walkable")
        assertNear("loc.karuulm_hydra_room_door", HydraLair.INSIDE.translateX(-2))
        assertNear("loc.karuulm_hydra_room_door", HydraLair.INSIDE)
        assertNear("loc.karuulm_hydra_room_entrance_climb", HydraLair.CLIMB_NORTH)
        assertNear("loc.karuulm_hydra_room_entrance_climb", HydraLair.CLIMB_SOUTH)
    }

    @Test
    fun `the hydra fits on its spawn`() {
        for (dx in 0 until HYDRA_SIZE) for (dz in 0 until HYDRA_SIZE) {
            val tile = HydraLair.SPAWN.translate(dx, dz)
            assertTrue(walkable(tile), "Spawn blocked at $tile")
        }
    }

    @Test
    fun `each vent matches its coloured vent loc`() {
        for (vent in HydraVent.entries) {
            assertTrue(vent.tile in locs[vent.loc.asRSCM(RSCMType.LOC)].orEmpty(), "No ${vent.loc} at ${vent.tile}")
        }
    }

    @Test
    fun `the lair accepts either Hydra assignment but requires kills remaining`() {
        val hydra = checkNotNull(ServerCacheManager.getNpc(HydraPhase.Serpentine.npc))
        val player = Player()
        VarPlayerIntMapSetter.set(player, "varp.slayer_count", 1)
        VarPlayerIntMapSetter.set(player, "varp.slayer_target", 113)
        assertTrue(hasHydraTask(player, hydra))

        VarPlayerIntMapSetter.set(player, "varp.slayer_target", SlayerTaskKey.BOSS_TASK_ID)
        VarPlayerIntMapSetter.set(player, "varbit.slayer_target_bossid", 23)
        assertFalse(hasHydraTask(player, hydra))
        VarPlayerIntMapSetter.set(player, "varbit.slayer_target_bossid", 24)
        assertTrue(hasHydraTask(player, hydra))

        VarPlayerIntMapSetter.set(player, "varp.slayer_count", 0)
        assertFalse(hasHydraTask(player, hydra))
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
        const val HYDRA_SIZE = 6
    }
}
