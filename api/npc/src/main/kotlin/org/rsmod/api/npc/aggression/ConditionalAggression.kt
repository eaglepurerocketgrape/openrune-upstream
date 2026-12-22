package org.rsmod.api.npc.aggression

import dev.openrune.TypedParamType
import dev.openrune.util.Wearpos
import jakarta.inject.Inject
import org.rsmod.api.config.refs.params
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.game.type.getOrNull

public class ConditionalAggression @Inject constructor() : AggressionGate {
    override fun permitsAggression(npc: Npc, player: Player): Boolean {
        val type = npc.type
        val faction = type.paramOrNull(params.aggro_faction) ?: 0
        val provokingFactions = type.paramOrNull(params.aggro_if_goditem) ?: 0
        if (faction != 0 || provokingFactions != 0) {
            var wornFactions = 0
            for (obj in player.worn) {
                wornFactions = wornFactions or (getOrNull(obj)?.paramOrNull(params.godwars_faction) ?: 0)
            }
            if (wornFactions and faction != 0) return false
            if (provokingFactions != 0 && wornFactions and provokingFactions == 0) return false
        }

        if (type.paramOrNull(params.aggro_unless_greegree) == 1 &&
            getOrNull(player.worn[Wearpos.RightHand.slot])?.paramOrNull(params.greegree) == 1
        ) {
            return false
        }
        if (type.paramOrNull(params.aggro_unless_vyre_gear) == 1 &&
            player.wearsSet(params.vyre_noble, VYRE_SLOTS)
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

    private fun Player.wearsSet(param: TypedParamType<Int>, slots: Array<Wearpos>): Boolean =
        slots.all { getOrNull(worn[it.slot])?.paramOrNull(param) == 1 }

    private companion object {
        private val VYRE_SLOTS = arrayOf(Wearpos.Torso, Wearpos.Legs, Wearpos.Feet)
        private val MOURNER_SLOTS = arrayOf(
            Wearpos.Hat, Wearpos.Back, Wearpos.Torso, Wearpos.Legs, Wearpos.Hands, Wearpos.Feet,
        )
        private val ARMED_SLOTS = MOURNER_SLOTS + arrayOf(Wearpos.RightHand, Wearpos.LeftHand)
    }
}
