package org.rsmod.api.npc.aggression

import dev.openrune.TypedParamType
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.types.NpcServerType
import dev.openrune.util.Wearpos
import jakarta.inject.Inject
import org.rsmod.api.config.refs.params
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.type.getOrNull

public class ConditionalAggression @Inject constructor() : AggressionGate {
    private val garlicCocktail = "obj.garlic_cocktail".asRSCM()
    private val mainInventory = "inv.inv".asRSCM()

    override fun appliesTo(type: NpcServerType): Boolean =
        type.paramOrNull(params.aggro_faction) != null ||
            type.paramOrNull(params.aggro_if_goditem) != null ||
            type.paramOrNull(params.aggro_unless_greegree) != null ||
            type.paramOrNull(params.aggro_unless_vyre_gear) != null ||
            type.paramOrNull(params.aggro_unless_mourner_gear) != null ||
            type.paramOrNull(params.aggro_if_weapon) != null ||
            type.paramOrNull(params.aggro_if_armed) != null ||
            type.paramOrNull(params.aggro_unless_obj) != null

    override fun permitsAggression(npc: Npc, player: Player): Boolean {
        val type = npc.type
        val faction = type.paramOrNull(params.aggro_faction) ?: 0
        val provokingFactions = type.paramOrNull(params.aggro_if_goditem) ?: 0
        if (faction != 0 || provokingFactions != 0) {
            val wornFactions = player.wornFactions()
            if (wornFactions and faction != 0) return false
            if (provokingFactions != 0 && wornFactions and provokingFactions == 0) return false
        }

        if (type.paramOrNull(params.aggro_unless_greegree) == 1 &&
            getOrNull(player.worn[Wearpos.RightHand.slot])?.paramOrNull(params.greegree) == 1
        ) {
            return false
        }
        if (type.paramOrNull(params.aggro_unless_vyre_gear) == 1 &&
            player.wearsSet(params.vyre_noble, VYRE_SLOTS) &&
            !player.garlicOverridesDisguise(type)
        ) {
            return false
        }
        if (type.paramOrNull(params.aggro_unless_mourner_gear) == 1 &&
            player.wearsSet(params.mourner_gear, MOURNER_SLOTS)
        ) {
            return false
        }
        if (type.paramOrNull(params.aggro_if_weapon) == 1 &&
            player.worn[Wearpos.RightHand.slot] == null
        ) {
            return false
        }
        if (type.paramOrNull(params.aggro_if_armed) == 1 &&
            ARMED_SLOTS.none { player.worn[it.slot] != null }
        ) {
            return false
        }
        val cape = type.paramOrNull(params.aggro_unless_obj)
        return cape == null || player.worn[Wearpos.Back.slot]?.id != cape.id
    }

    override fun onAggression(npc: Npc, player: Player) {
        val saradomin = npc.type.paramOrNull(params.aggro_saradomin_text) ?: return
        val zamorak = npc.type.paramOrNull(params.aggro_zamorak_text) ?: return
        // UNVERIFIED: The faction shout plays on the tick the hunt picks the player (guess).
        // UNVERIFIED: The Saradomin line wins when items of both factions are worn (guess).
        npc.say(if (player.wornFactions() and SARADOMIN_FACTION != 0) saradomin else zamorak)
    }

    private fun Player.garlicOverridesDisguise(type: NpcServerType): Boolean =
        type.paramOrNull(params.aggro_unless_quest) == "quest_bloodmoonrises" &&
            invMap.backing[mainInventory]?.any { it?.id == garlicCocktail } == true

    private fun Player.wornFactions(): Int {
        var factions = 0
        for (obj in worn) {
            factions = factions or (getOrNull(obj)?.paramOrNull(params.godwars_faction) ?: 0)
        }
        return factions
    }

    private fun Player.wearsSet(param: TypedParamType<Int>, slots: Array<Wearpos>): Boolean =
        slots.all { getOrNull(worn[it.slot])?.paramOrNull(param) == 1 }

    private companion object {
        private const val SARADOMIN_FACTION = 1
        private val VYRE_SLOTS = arrayOf(Wearpos.Torso, Wearpos.Legs, Wearpos.Feet)
        private val MOURNER_SLOTS = arrayOf(
            Wearpos.Hat, Wearpos.Back, Wearpos.Torso, Wearpos.Legs, Wearpos.Hands, Wearpos.Feet,
        )
        private val ARMED_SLOTS = MOURNER_SLOTS + arrayOf(Wearpos.RightHand, Wearpos.LeftHand)
    }
}
