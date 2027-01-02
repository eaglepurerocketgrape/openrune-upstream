package org.rsmod.api.npc.aggression

import dev.openrune.types.NpcServerType
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

public interface AggressionGate {
    public fun appliesTo(type: NpcServerType): Boolean

    public fun permitsAggression(npc: Npc, player: Player): Boolean

    /** The hunt of a gated type picked [player]. */
    public fun onAggression(npc: Npc, player: Player) {}
}
