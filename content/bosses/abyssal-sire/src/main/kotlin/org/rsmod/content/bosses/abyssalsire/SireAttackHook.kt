package org.rsmod.content.bosses.abyssalsire

import jakarta.inject.Inject
import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.NpcAttackValidateResult
import org.rsmod.api.npc.hit.NpcHitpointsFloorHook
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.Hit
import org.rsmod.plugin.module.PluginModule

class SireAttackHook @Inject constructor(private val fights: SireFights) : NpcAttackValidateHook {
    override fun validate(player: Player, npc: Npc): NpcAttackValidateResult {
        val fight = fights.fightForTarget(npc) ?: return NpcAttackValidateResult.Pass
        if (!fights.canClaim(fight, player)) return NpcAttackValidateResult.Deny(BUSY_MESSAGE)
        return NpcAttackValidateResult.Pass
    }

    companion object {
        const val CLAIM_TICKS = 33

        // UNVERIFIED: chamber-busy message (port).
        const val BUSY_MESSAGE = "Someone else is already fighting the Abyssal Sire."
    }
}

class SireHitpointsFloor @Inject constructor(private val fights: SireFights) : NpcHitpointsFloorHook {
    override fun floor(npc: Npc, hit: Hit): Int = fights.hitpointsFloor(npc, hit)
}

class AbyssalSireModule : PluginModule() {
    override fun bind() {
        addSetBinding<NpcAttackValidateHook>(SireAttackHook::class.java)
        addSetBinding<NpcHitpointsFloorHook>(SireHitpointsFloor::class.java)
    }
}
