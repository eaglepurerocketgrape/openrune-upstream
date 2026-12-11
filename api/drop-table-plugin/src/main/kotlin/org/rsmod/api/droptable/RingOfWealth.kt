package org.rsmod.api.droptable

import dev.openrune.util.Wearpos
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.isType

public fun Player.wearingRingOfWealth(imbuedOnly: Boolean = false): Boolean {
    val ring = worn[Wearpos.Ring.slot] ?: return false
    return ring.isType("obj.ring_of_wealth_i") ||
        ring.isType("obj.ring_of_wealth_i5") ||
        ring.isType("obj.ring_of_wealth_i4") ||
        ring.isType("obj.ring_of_wealth_i3") ||
        ring.isType("obj.ring_of_wealth_i2") ||
        ring.isType("obj.ring_of_wealth_i1") ||
        (!imbuedOnly &&
            (ring.isType("obj.ring_of_wealth") ||
                ring.isType("obj.ring_of_wealth_5") ||
                ring.isType("obj.ring_of_wealth_4") ||
                ring.isType("obj.ring_of_wealth_3") ||
                ring.isType("obj.ring_of_wealth_2") ||
                ring.isType("obj.ring_of_wealth_1")))
}
