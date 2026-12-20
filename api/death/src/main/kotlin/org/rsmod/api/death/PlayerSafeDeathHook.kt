package org.rsmod.api.death

import org.rsmod.game.entity.Player

public fun interface PlayerSafeDeathHook {
    public fun isSafeDeath(player: Player): Boolean
}
