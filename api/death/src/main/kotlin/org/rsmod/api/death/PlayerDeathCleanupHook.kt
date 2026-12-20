package org.rsmod.api.death

import org.rsmod.game.entity.Player

public interface PlayerDeathCleanupHook {
    /** [safe] is decided at the death location, before respawn or any cleanup. */
    public fun cleanup(player: Player, safe: Boolean)
}
