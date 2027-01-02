package org.rsmod.content.skills.runecrafting.items

import org.rsmod.api.invtx.invDel
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.content.skills.runecrafting.BINDING_NECKLACE_CHARGES_VARP
import org.rsmod.content.skills.runecrafting.bindingNecklaceCharges
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.isType

object BindingNecklace {
    const val ITEM = "obj.magic_emerald_necklace"
    const val MAX_CHARGES = 16
    private const val LEGACY_CHARGE_VARP = "varp.generic_storage_65531"
    private const val LEGACY_CHARGE_SHIFT = 10
    private const val LEGACY_CHARGE_MASK = 0x1F shl LEGACY_CHARGE_SHIFT

    internal fun Player.migrateSavedCharges() {
        val packed = vars[LEGACY_CHARGE_VARP]
        val charges = (packed and LEGACY_CHARGE_MASK) ushr LEGACY_CHARGE_SHIFT
        if (charges == 0) return
        if (BINDING_NECKLACE_CHARGES_VARP !in vars) bindingNecklaceCharges = charges
        VarPlayerIntMapSetter.set(this, LEGACY_CHARGE_VARP, packed and LEGACY_CHARGE_MASK.inv())
    }

    fun Player.isWearing(): Boolean = ITEM in worn

    private fun Player.prepareChargesForUse() {
        if (bindingNecklaceCharges <= 0) {
            bindingNecklaceCharges = MAX_CHARGES
        }
    }

    fun ProtectedAccess.consumeChargeAfterCombo(): Boolean {
        if (!player.isWearing()) {
            return false
        }

        player.prepareChargesForUse()
        player.bindingNecklaceCharges--

        if (player.bindingNecklaceCharges <= 0) {
            disintegrateWornNecklace()
            return true
        }

        return true
    }

    private fun ProtectedAccess.disintegrateWornNecklace() {
        val slot = player.worn.indexOfFirst { obj -> obj != null && obj.isType(ITEM) }
        if (slot >= 0) {
            invDel(worn, ITEM, 1, slot = slot)
        }
        rebuildAppearance()
        mes("<col=7f007f>Your Binding necklace has disintegrated.</col>")
    }
}
