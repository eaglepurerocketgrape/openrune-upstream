package org.rsmod.content.quest.area.ardougne.fightarena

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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.BOUNCER_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.COMPLETE
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.HAS_KEYS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.IN_CUSTODY
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHAZARD_FIGHT
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OGRE_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SAMMY_FREED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SCORPION_DEFEATED
import org.rsmod.game.loc.LocAngle
import org.rsmod.map.CoordGrid
import org.rsmod.map.square.MapSquareKey
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

@Execution(ExecutionMode.SAME_THREAD)
@ResourceLock("ServerCacheManager")
class FightArenaCacheTest {

    @Test
    fun `the stage numbers match when the cache shows each npc`() {
        val expected =
            mapOf(
                "npc.sammy_servil" to (0..HAS_KEYS),
                "npc.sammy_servil_arena" to (SAMMY_FREED..BOUNCER_DEFEATED),
                "npc.justin_servil" to (0 until IN_CUSTODY),
                "npc.justin_servil_khazard" to (IN_CUSTODY..BOUNCER_DEFEATED),
                "npc.arena_guard_family" to (IN_CUSTODY..BOUNCER_DEFEATED),
                "npc.general_khazard_arena" to (IN_CUSTODY..KHAZARD_FIGHT),
                "npc.arena_ogre_cage" to (0 until OGRE_DEFEATED),
                "npc.arena_scorpion_cage" to (0 until SCORPION_DEFEATED),
                "npc.arena_bouncer_cage" to (0 until BOUNCER_DEFEATED),
            )
        val varp = "varp.arenaquest".asRSCM(RSCMType.VARP)
        for ((name, shown) in expected) {
            val type = checkNotNull(ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC)))
            assertEquals(varp, type.multiVarp, name)
            for (stage in 0..COMPLETE) {
                val resolved = type.multiNpc.getOrNull(stage)?.let { it and 0xFFFF }
                val visible = resolved != null && resolved != 0xFFFF
                assertEquals(stage in shown, visible, "$name at stage $stage")
            }
        }
    }

    @Test
    fun `every place the quest sends the player to is open ground`() {
        val places =
            mapOf(
                "arena entry" to FightArenaPlaces.ARENA_ENTRY,
                "arena exit" to FightArenaPlaces.ARENA_EXIT,
                "Hengrad's cell" to FightArenaPlaces.HENGRAD_CELL,
                "Sammy" to FightArenaPlaces.SAMMY_ARENA,
                "Justin" to FightArenaPlaces.JUSTIN_ARENA,
                "Justin by Khazard" to FightArenaPlaces.JUSTIN_KHAZARD,
                "family guard" to FightArenaPlaces.FAMILY_GUARD,
            )
        for ((name, at) in places) {
            assertTrue(isOpen(at), "$name at $at is blocked")
        }
    }

    @Test
    fun `each opponent has room to stand where it appears`() {
        val footprints =
            mapOf(
                "ogre" to (FightArenaPlaces.OGRE_FIGHT to 2),
                "scorpion" to (FightArenaPlaces.SCORPION_FIGHT to 3),
                "bouncer" to (FightArenaPlaces.BOUNCER_FIGHT to 2),
                "general" to (FightArenaPlaces.GENERAL_FIGHT to 2),
            )
        for ((name, spot) in footprints) {
            val (at, size) = spot
            for (dx in 0 until size) for (dz in 0 until size) {
                val tile = at.translate(dx, dz)
                assertTrue(isOpen(tile), "$name footprint tile $tile is blocked")
            }
        }
    }

    @Test
    fun `both sides of every door the script walks through are open`() {
        val wall =
            listOf(
                WEST_ENTRANCE to LocAngle.West,
                EAST_ENTRANCE to LocAngle.North,
                CoordGrid(2617, 3167, 0) to LocAngle.West,
                CoordGrid(2617, 3163, 0) to LocAngle.West,
                CoordGrid(2617, 3159, 0) to LocAngle.West,
                CoordGrid(2600, 3142, 0) to LocAngle.South,
                CoordGrid(2595, 3142, 0) to LocAngle.South,
                CoordGrid(2589, 3142, 0) to LocAngle.South,
            )
        for ((coords, angle) in wall) {
            val (near, far) = FightArenaDoors.sides(coords, angle)
            assertTrue(isOpen(near), "$near beside the door at $coords is blocked")
            assertTrue(isOpen(far), "$far beside the door at $coords is blocked")
        }
    }

    private fun isOpen(at: CoordGrid): Boolean {
        val flags = collision[at.x, at.z, at.level]
        val blocked = CollisionFlag.LOC or CollisionFlag.BLOCK_WALK or CollisionFlag.GROUND_DECOR
        return flags and blocked == 0
    }

    private companion object {
        val WEST_ENTRANCE = CoordGrid(2585, 3141, 0)
        val EAST_ENTRANCE = CoordGrid(2617, 3171, 0)
        val collision = CollisionFlagMap()
        lateinit var cache: dev.openrune.filesystem.Cache

        @JvmStatic
        @BeforeAll
        fun load() {
            cache = ServerCacheManager.init(243)
            val square = MapSquareKey(40, 49)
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
        }

        @JvmStatic
        @AfterAll
        fun close() {
            cache.close()
        }
    }
}
