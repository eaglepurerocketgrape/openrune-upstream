package org.rsmod.tools.safespot

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rsmod.routefinder.collision.CollisionFlagMap
import org.rsmod.routefinder.flag.CollisionFlag

class SafespotFinderTest {
    private val npc = Tile(3205, 3215)
    private val player = Tile(3205, 3205)

    /** Open room 3200..3210 x 3200..3220, solid outside it. */
    private fun room(): CollisionFlagMap {
        val flags = CollisionFlagMap()
        for (x in 3190..3220) for (z in 3190..3230) flags[x, z, 0] = CollisionFlag.LOC
        for (x in 3200..3210) for (z in 3200..3220) flags[x, z, 0] = 0
        return flags
    }

    @Test
    fun `open floor is not a safespot`() {
        val c = SafespotFinder(room()).evaluate(0, player, mapOf(npc to setOf(npc)), 1, 10)
        assertTrue(c.npcs.single().los)
        assertTrue(c.npcs.single().reachesMelee)
        assertFalse(c.safe)
    }

    @Test
    fun `walk-blocked row that passes sight is a safespot`() {
        val flags = room()
        // Like a corpse or rock: blocks walking, not projectiles. Spans the room, so no way round.
        for (x in 3200..3210) flags[x, 3210, 0] = CollisionFlag.BLOCK_WALK
        val c = SafespotFinder(flags).evaluate(0, player, mapOf(npc to setOf(npc)), 1, 10)
        assertTrue(c.npcs.single().los)
        assertFalse(c.npcs.single().reachesMelee)
        assertEquals(listOf(npc), c.covered)
        assertEquals(Tile(3205, 3211), c.npcs.single().stuckAt) // stops against the row
        assertTrue(c.npcs.single().engageable)
        assertTrue(c.safe)
    }

    @Test
    fun `sight-blocking wall is not a safespot because nothing is in line of sight`() {
        val flags = room()
        for (x in 3200..3210) flags[x, 3210, 0] = CollisionFlag.LOC or CollisionFlag.LOC_PROJ_BLOCKER
        val c = SafespotFinder(flags).evaluate(0, player, mapOf(npc to setOf(npc)), 1, 10)
        assertFalse(c.npcs.single().los)
        assertFalse(c.safe)
    }

    @Test
    fun `player reachability stops at walls`() {
        val flags = room()
        for (x in 3200..3210) flags[x, 3210, 0] = CollisionFlag.BLOCK_WALK
        val reach = SafespotFinder(flags).reachable(0, player, Box(3195, 3195, 3215, 3225))
        assertTrue(Tile(3201, 3201) in reach)
        assertFalse(npc in reach)
    }

    @Test
    fun `wandering NPC can use a gap the spawn tile cannot`() {
        val flags = room()
        for (x in 3200..3209) flags[x, 3210, 0] = CollisionFlag.BLOCK_WALK // gap at x=3210
        val finder = SafespotFinder(flags)
        val spawn = Tile(3201, 3215)
        assertTrue(finder.evaluate(0, player, mapOf(spawn to setOf(spawn)), 1, 10).safe)

        val area = finder.wanderArea(0, spawn, 1, 9)
        assertTrue(Tile(3210, 3215) in area)
        assertFalse(Tile(3201, 3205) in area) // below the wall, beyond the radius
        assertFalse(finder.evaluate(0, player, mapOf(spawn to area), 1, 10).safe)
    }
}
