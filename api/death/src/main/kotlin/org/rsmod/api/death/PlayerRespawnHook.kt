package org.rsmod.api.death

import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

public interface PlayerRespawnHook {
    public val isFallback: Boolean
        get() = false

    public val landingXRadius: Int
        get() = 2

    public fun respawnCoords(player: Player): CoordGrid?
}
