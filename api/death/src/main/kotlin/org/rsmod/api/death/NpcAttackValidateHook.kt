package org.rsmod.api.death

import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

public fun interface NpcAttackValidateHook {
    public fun validate(player: Player, npc: Npc): NpcAttackValidateResult

    public val stopsApproach: Boolean
        get() = false
}

public sealed class NpcAttackValidateResult {
    public data object Pass : NpcAttackValidateResult()

    public data class Deny(
        val message: String,
        val dialogue: (suspend ProtectedAccess.() -> Unit)? = null,
    ) : NpcAttackValidateResult() {
        public suspend fun send(access: ProtectedAccess) {
            if (dialogue != null) {
                access.player.clearInteraction()
                access.player.abortRoute()
            }
            access.mes(message)
            dialogue?.invoke(access)
        }
    }

    /**
     * Allow attacking this npc in single-way combat even if the player is already engaged in PvN
     * combat (superior slayer monsters).
     */
    public data object BypassSingleWayPvnRestriction : NpcAttackValidateResult()
}
