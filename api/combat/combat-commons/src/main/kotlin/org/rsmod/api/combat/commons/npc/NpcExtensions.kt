package org.rsmod.api.combat.commons.npc

import dev.openrune.rscm.RSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.ItemServerType
import dev.openrune.types.NpcMode
import jakarta.inject.Inject
import kotlin.math.max
import org.rsmod.api.combat.commons.types.MeleeAttackType
import org.rsmod.api.config.constants
import org.rsmod.api.config.refs.params
import org.rsmod.api.npc.apNpc2
import org.rsmod.api.npc.apPlayer2
import org.rsmod.api.npc.hit.NpcDamageContributor
import org.rsmod.api.npc.interact.AiNpcInteractions
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.npc.isInCombat
import org.rsmod.api.npc.isValidTarget
import org.rsmod.api.npc.opNpc2
import org.rsmod.api.npc.opPlayer2
import org.rsmod.api.npc.vars.intVarn
import org.rsmod.api.npc.vars.typePlayerUidVarn
import org.rsmod.api.player.isValidTarget
import org.rsmod.api.repo.npc.NpcRepository
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.interact.InteractionOp
import org.rsmod.map.zone.ZoneGrid
import org.rsmod.map.zone.ZoneKey

private var Npc.lastCombat: Int by intVarn("varn.lastcombat")
private var Npc.aggressivePlayer by typePlayerUidVarn("varn.aggressive_player")
private var Npc.attackingPlayer by typePlayerUidVarn("varn.attacking_player")

public fun Npc.canRetaliate(): Boolean {
    if (ignoreCombatInteractions || pvpInterruptionUntil > currentMapClock) {
        return false
    }
    if (actionDelay + constants.combat_activecombat_delay < currentMapClock) {
        return true
    }
    return when (mode) {
        NpcMode.OpPlayer2,
        NpcMode.ApPlayer2,
        NpcMode.OpNpc2,
        NpcMode.ApNpc2,
        NpcMode.PlayerEscape -> false
        else -> true
    }
}

public fun Npc.queueCombatRetaliate(source: Player, delay: Int = 1) {
    queue("queue.com_retaliate_player", delay)
    aggressivePlayer = source.uid
    lastCombat = max(lastCombat, currentMapClock)
}

/** Runs when a hit lands, so allies answer a projectile attack on impact rather than on launch. */
public class NpcCallForHelp @Inject constructor(private val npcRepo: NpcRepository) :
    NpcDamageContributor {
    override fun onPlayerDamageNpc(
        npc: Npc,
        source: Player,
        damage: Int,
        directAttack: Boolean,
    ) {
        // The hit carries this because another player can retarget the npc while it is in flight.
        if (!directAttack) return
        // UNVERIFIED: Call-for-help range (guess).
        val range = npc.visType.paramOrNull(params.aggro_call_help) ?: return
        if (range <= 0 || !source.isValidTarget()) return

        val zoneRadius = (range + ZoneGrid.LENGTH - 1) / ZoneGrid.LENGTH
        val call = npc.visType.paramOrNull(params.aggro_call_help_text)
        for (ally in npcRepo.findAll(ZoneKey.from(npc.coords), zoneRadius)) {
            if (ally === npc || ally.visType.id != npc.visType.id) continue
            if (ally.coords.chebyshevDistance(npc.coords) > range) continue
            if (!ally.isValidTarget() || ally.hasInteraction() || ally.isInCombat()) continue
            if (!ally.canRetaliate()) continue
            if (!source.isWithinDistance(ally.spawnCoords, ally.aggressionRange())) continue
            if ("queue.com_retaliate_player" in ally.queueList) continue

            ally.queueCombatRetaliate(source)
            if (call != null) ally.say(call)
        }
    }
}

public fun Npc.queueCombatRetaliate(source: Npc, delay: Int = 1) {
    queue("queue.com_retaliate_npc", delay, source.uid)
}

public fun Npc.combatDefaultRetaliate(source: Npc, interactions: AiNpcInteractions) {
    if (!canRetaliate()) {
        return
    }
    actionDelay = currentMapClock + (attackRate() / 2)
    attackNpc(source, interactions)
}

public fun Npc.attackNpc(target: Npc, interactions: AiNpcInteractions) {
    if (attackRange > 1) {
        apNpc2(target, interactions)
    } else {
        opNpc2(target, interactions)
    }
}

public fun Npc.combatDefaultRetaliate(interactions: AiPlayerInteractions) {
    if (!canRetaliate()) {
        return
    }
    val target = interactions.resolvePlayer(aggressivePlayer) ?: return
    attackingPlayer = target.uid
    actionDelay = currentMapClock + (attackRate() / 2)
    retaliate(target, interactions, ap = shouldRetaliateAp(interactions, target))
}

public fun Npc.combatDefaultRetaliateOp(interactions: AiPlayerInteractions) {
    if (!canRetaliate()) {
        return
    }
    val target = interactions.resolvePlayer(aggressivePlayer) ?: return
    attackingPlayer = target.uid
    actionDelay = currentMapClock + (attackRate() / 2)
    retaliate(target, interactions, ap = false)
}

public fun Npc.combatDefaultRetaliateAp(interactions: AiPlayerInteractions) {
    if (!canRetaliate()) {
        return
    }
    val target = interactions.resolvePlayer(aggressivePlayer) ?: return
    attackingPlayer = target.uid
    actionDelay = currentMapClock + (attackRate() / 2)
    retaliate(target, interactions, ap = true)
}

private fun Npc.shouldRetaliateAp(interactions: AiPlayerInteractions, target: Player): Boolean {
    if (attackRange <= 1) {
        return false
    }
    return interactions.apTrigger(this, target, InteractionOp.Op2) != null
}

public fun Npc.isDarkLured(): Boolean = vars["varn.dark_lure_end_clock"] > currentMapClock

private fun Npc.retaliate(target: Player, interactions: AiPlayerInteractions, ap: Boolean) {
    when {
        hitpoints <= param(params.retreat) && !isDarkLured() -> {
            playerEscape(target)
        }
        visType.wanderRange > 0 && !target.isWithinDistance(spawnCoords, aggressionRange()) -> {
            playerEscape(target)
        }
        ap -> {
            apPlayer2(target, interactions)
        }
        else -> {
            opPlayer2(target, interactions)
        }
    }
}

public fun Npc.combatPlayDefendAnim(clientDelay: Int = 0) {
    val defendAnim = visType.paramOrNull(params.defend_anim)
    if (defendAnim != null) {
        anim(RSCM.getReverseMapping(RSCMType.SEQ, defendAnim.id), delay = clientDelay)
    }
}

public fun Npc.combatPlayDefendSpot(ammo: ItemServerType?, clientDelay: Int) {
    val type = ammo ?: return
    if (!type.isCategoryType("category.javelin")) {
        return
    }
    spotanim("spotanim.ballista_special", delay = clientDelay, height = 146)
}

public fun Npc.attackRate(): Int = visType.param(params.attackrate)

public fun Npc.meleeAttackType(): MeleeAttackType {
    val category = visType.paramOrNull(params.npc_attack_type) ?: return MeleeAttackType.Crush
    return when {
        category.isType("category.attacktype_stab") -> MeleeAttackType.Stab
        category.isType("category.attacktype_slash") -> MeleeAttackType.Slash
        else -> MeleeAttackType.Crush
    }
}

public fun Npc.aggressionRange(): Int = visType.maxRange + attackRange

public fun Npc.resolveCombatXpMultiplier(): Double = combatXpMultiplier / 1000.0
