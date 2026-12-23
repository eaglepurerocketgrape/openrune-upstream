package org.rsmod.content.bosses.hydra

import jakarta.inject.Inject
import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.NpcAttackValidateResult
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathDrops.Companion.DROP_DURATION_PVP_EXTERNAL
import org.rsmod.api.death.PlayerDeathDrops.Companion.DROP_DURATION_STANDARD
import org.rsmod.api.death.PlayerDeathDrops.Companion.PVP_REVEAL_DELAY
import org.rsmod.api.death.PlayerDeathDrops.Companion.standardKeepCount
import org.rsmod.api.death.PlayerDeathDrops.Companion.wildernessKeepCount
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerDeathPreDropHook
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.npc.hit.NpcHitpointsFloorHook
import org.rsmod.api.player.output.mes
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.hit.Hit
import org.rsmod.plugin.module.PluginModule

class HydraModule : PluginModule() {
    override fun bind() {
        addSetBinding<PlayerDeathHook>(HydraDeathHook::class.java)
        addSetBinding<PlayerDeathPreDropHook>(HydraDeathPileNotice::class.java)
        addSetBinding<NpcAttackValidateHook>(HydraAttackHook::class.java)
        addSetBinding<NpcHitpointsFloorHook>(HydraHitpointsFloor::class.java)
    }
}

internal class HydraDeathHook @Inject constructor(private val instances: InstanceManager) : PlayerDeathHook {
    override val priority: Int = 10

    override fun handleDeath(context: PlayerDeathContext): PlayerDeathHandling? {
        if (context.isUIM) return null
        val player = context.player
        if (instances.sessionForPlayer(player)?.key != HydraInstance.KEY) return null
        if (context.isPvpDeath) {
            return PlayerDeathHandling(
                keepCount = wildernessKeepCount(context.isSkulled, context.hasProtectItem),
                dropReceiver = context.killer ?: player,
                dropDuration = DROP_DURATION_PVP_EXTERNAL,
                revealDelay = PVP_REVEAL_DELAY,
                supplyPile = false,
                untradeableHandling = UntradeableHandling.DROP,
                dropCoords = HydraLair.OUTSIDE,
            )
        }
        // UNVERIFIED: an owner-only pile outside the lair replaces Orrvor's item retrieval service.
        return PlayerDeathHandling(
            keepCount = standardKeepCount(context.hasProtectItem),
            dropReceiver = player,
            dropDuration = DROP_DURATION_STANDARD,
            revealDelay = Int.MAX_VALUE,
            supplyPile = false,
            untradeableHandling = UntradeableHandling.DROP,
            dropCoords = HydraLair.OUTSIDE,
        )
    }
}

internal class HydraDeathPileNotice @Inject constructor(private val instances: InstanceManager) :
    PlayerDeathPreDropHook {
    override fun beforeDrops(player: Player) {
        if (instances.sessionForPlayer(player)?.key == HydraInstance.KEY) {
            // UNVERIFIED: this notice describes the alternate recovery mode.
            player.mes("If you lost any items, look for them south of the rocks outside the lair.")
        }
    }
}

internal class HydraAttackHook @Inject constructor(private val fights: HydraFights) : NpcAttackValidateHook {
    override val stopsApproach = true

    override fun validate(player: Player, npc: Npc): NpcAttackValidateResult {
        val fight = fights.fightFor(npc) ?: return NpcAttackValidateResult.Pass
        // UNVERIFIED: attack refusal messages (wiki requirements).
        if (!fight.started || fight.playerUid != player.uid || !fights.inLair(fight.session, player.coords)) {
            return NpcAttackValidateResult.Deny("You need to enter the chamber to attack the Hydra.")
        }
        if (!hasHydraTask(player, npc.type)) {
            return NpcAttackValidateResult.Deny("You need to be on a Hydra Slayer task to attack it.")
        }
        return NpcAttackValidateResult.Pass
    }
}

internal class HydraHitpointsFloor @Inject constructor(private val fights: HydraFights) : NpcHitpointsFloorHook {
    override fun floor(npc: Npc, hit: Hit): Int = fights.hitpointsFloor(npc)
}
