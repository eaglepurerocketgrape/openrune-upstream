package org.rsmod.api.death

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

class PlayerRespawnPointTest {
    @Test
    fun `special death hooks take precedence but do not run for preference lookups`() {
        val preferred = CoordGrid(3094, 3469)
        val special = CoordGrid(3087, 3488)
        var specialCalls = 0
        val preferenceHook = object : PlayerRespawnHook {
            override val isFallback = true

            override fun respawnCoords(player: Player): CoordGrid = preferred
        }
        val specialHook = object : PlayerRespawnHook {
            override fun respawnCoords(player: Player): CoordGrid {
                specialCalls++
                return special
            }
        }
        val point = PlayerRespawnPoint(setOf(preferenceHook, specialHook))
        val player = Player()

        assertEquals(preferred, point.coords(player))
        assertEquals(0, specialCalls)
        assertEquals(special, point.hooked(player))
        assertEquals(1, specialCalls)
    }
}
