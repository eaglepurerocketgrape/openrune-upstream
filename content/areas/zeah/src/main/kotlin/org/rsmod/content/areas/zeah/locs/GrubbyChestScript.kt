package org.rsmod.content.areas.zeah.locs

import dtx.core.ArgMap
import jakarta.inject.Inject
import org.rsmod.api.droptable.DropTableRegistry
import org.rsmod.api.droptable.toDropList
import org.rsmod.api.player.events.LootSource
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.content.drops.LootDelivery
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

private const val GRUBBY_KEY = "obj.hosdun_grubby_key"

private const val CHEST_LOC = "loc.hosdun_grubby_chest"
private const val VARBIT_CHEST = "varbit.hosdun_chest_status"
private const val VARBIT_SKIP_WARNING = "varbit.hosdun_chest_warning"
private const val VARP_KC = "varp.kc_grubby_chest"
private const val WARNING_FREE_SLOTS = 11
private const val NO_KEY = "You don't have a key which can open this chest."

class GrubbyChestScript @Inject constructor(
    private val loot: LootDelivery,
    private val dropRegistry: DropTableRegistry,
) : PluginScript() {

    override fun ScriptContext.startup() {
        onOpLoc1(CHEST_LOC) { openChest() }
        onOpLoc2(CHEST_LOC) { checkCount() }
    }

    private suspend fun ProtectedAccess.openChest() {
        arriveDelay()

        if (invTotal(inv, GRUBBY_KEY) == 0) {
            mes(NO_KEY)
            return
        }

        val choice =
            if (inv.freeSpace() < WARNING_FREE_SLOTS && player.vars[VARBIT_SKIP_WARNING] == 0) {
                confirmOpen()
            } else {
                OpenChoice.Open
            }
        if (choice == OpenChoice.Cancel) return

        val table = checkNotNull(dropRegistry.forLoc(CHEST_LOC)) { "Missing Grubby Chest drop table." }
        if (!invDel(inv, GRUBBY_KEY).success) {
            mes(NO_KEY)
            return
        }
        if (choice == OpenChoice.OpenAndSkipWarning) {
            VarPlayerIntMapSetter.set(player, VARBIT_SKIP_WARNING, 1)
        }
        anim("seq.human_openchest")
        VarPlayerIntMapSetter.toggle(player, VARBIT_CHEST)
        mes("You find treasure and supplies within the chest.")

        VarPlayerIntMapSetter.set(player, VARP_KC, player.vars[VARP_KC] + 1)

        loot.give(player, LootSource.Loc(CHEST_LOC), table.roll(player, ArgMap()).toDropList())

        delay(1)
        VarPlayerIntMapSetter.toggle(player, VARBIT_CHEST)
    }

    private suspend fun ProtectedAccess.confirmOpen(): OpenChoice {
        // UNVERIFIED: Title line break and colour markup (wiki description).
        return choice3(
            "Open anyway",
            OpenChoice.Open,
            "Open anyway (do not show this again)",
            OpenChoice.OpenAndSkipWarning,
            "Do not open",
            OpenChoice.Cancel,
            title =
                "You do require at least 11 spaces in your inventory to loot this chest.<br>" +
                    "<col=ff0000>Any items you cannot hold will be dropped to the floor.</col>",
        )
    }

    private enum class OpenChoice {
        Open,
        OpenAndSkipWarning,
        Cancel,
    }

    private fun ProtectedAccess.checkCount() {
        val count = player.vars[VARP_KC]
        mes("You have opened the Grubby Chest $count ${if (count == 1) "time" else "times"}.")
    }
}
