package org.rsmod.api.player.interact

import jakarta.inject.Singleton
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj

/** Content-side interception of the equipment `Op1` click, run after the worn obj check. */
public fun interface WornOp1Hook {
    /** Returns `true` to consume the click, skipping the stock unequip. */
    public fun consume(player: Player, wornSlot: Int, obj: InvObj): Boolean
}

@Singleton
public class WornOp1Hooks {
    private val hooks = ArrayList<WornOp1Hook>()

    public fun add(hook: WornOp1Hook) {
        hooks += hook
    }

    public fun consume(player: Player, wornSlot: Int, obj: InvObj): Boolean =
        hooks.any { it.consume(player, wornSlot, obj) }
}
