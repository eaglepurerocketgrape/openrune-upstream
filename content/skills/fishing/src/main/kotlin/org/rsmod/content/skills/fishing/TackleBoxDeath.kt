package org.rsmod.content.skills.fishing

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.ItemServerType
import org.rsmod.api.config.refs.params
import org.rsmod.api.death.PlayerDeathDrops.DeathDropResult
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathStorageHook
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.type.getInvObj

private val Player.emptyTackleBoxOnDeath by boolVarBit("varbit.emptyondeath_tacklebox")

class TackleBoxDeath : PlayerDeathStorageHook {
    override fun empty(
        player: Player,
        isPvpDeath: Boolean,
        selected: DeathDropResult,
        handling: PlayerDeathHandling,
    ): List<InvObj> {
        if (BOX !in player.inv) {
            return emptyList()
        }
        if (!isPvpDeath && !player.emptyTackleBoxOnDeath) {
            return emptyList()
        }
        val box = player.invMap.getOrPut(INV)
        val boxId = BOX.asRSCM(RSCMType.OBJ)
        val untradeablesToCoins = handling.untradeableHandling == UntradeableHandling.COINS
        // Above level 20 the box is kept even when unprotected, which does not save its tradeables.
        val protectedFrom = if (untradeablesToCoins) selected.protectedItems else selected.kept
        val boxProtected = isPvpDeath && protectedFrom.any { it.id == boxId }
        // Above level 20 Wilderness, the only PvP death that converts untradeables to coins.
        val keepsNonCombat = isPvpDeath && untradeablesToCoins
        val lost = mutableListOf<InvObj>()
        for (slot in box.indices) {
            val obj = box[slot] ?: continue
            val type = getInvObj(obj)
            // UNVERIFIED: A kept non-combat untradeable stays in the kept box (guess).
            // TODO: Combat untradeables break or turn into components above level 20 Wilderness.
            // TODO: Stored untradeables are still deleted where the death keeps all untradeables.
            val stays =
                if (keepsNonCombat && !type.tradeable) {
                    !hasCombatBonus(type)
                } else {
                    boxProtected && type.tradeable
                }
            if (!stays) {
                lost += obj
                box[slot] = null
            }
        }
        return lost
    }

    // UNVERIFIED: "Combat use" means a non-zero attack, defence, strength or prayer bonus (guess).
    private fun hasCombatBonus(type: ItemServerType): Boolean =
        COMBAT_BONUSES.any { (type.paramOrNull(it) ?: 0) != 0 }

    private companion object {
        const val BOX = "obj.tackle_box"
        const val INV = "inv.tackle_box"

        val COMBAT_BONUSES =
            listOf(
                params.attack_stab,
                params.attack_slash,
                params.attack_crush,
                params.attack_magic,
                params.attack_ranged,
                params.defence_stab,
                params.defence_slash,
                params.defence_crush,
                params.defence_magic,
                params.defence_ranged,
                params.melee_strength,
                params.ranged_strength,
                params.magic_damage,
                params.item_prayer_bonus,
            )
    }
}
