package org.rsmod.content.areas.city.portsarim.travel

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.util.Wearpos
import org.rsmod.api.config.refs.params
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onOpNpc3
import org.rsmod.game.inv.InvObj
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class EntranaFerryScript : PluginScript() {
    override fun ScriptContext.startup() {
        for (monk in SARIM_MONKS) {
            onOpNpc1(monk) { startDialogue(it.npc) { offerPassage() } }
            onOpNpc3(monk) { startDialogue(it.npc) { searchAndBoard(quick = true) } }
        }
        for (monk in ENTRANA_MONKS) {
            onOpNpc1(monk) { startDialogue(it.npc) { offerReturn() } }
            onOpNpc3(monk) { sailToPortSarim() }
        }
    }

    private suspend fun Dialogue.offerPassage() {
        chatNpc(
            quiz,
            "Do you seek passage to holy Entrana? If so, you must leave your weaponry and armour " +
                "behind. This is Saradomin's will.",
        )
        val ready =
            choice2(
                "No, not right now.",
                false,
                "Yes, okay, I'm ready to go.",
                true,
                title = "What would you like to say?",
            )
        if (!ready) {
            chatPlayer(neutral, "No, not right now.")
            chatNpc(neutral, "Very well.")
            return
        }
        chatPlayer(happy, "Yes, okay, I'm ready to go.")
        chatNpc(neutral, "Very well. One moment please.")
        searchAndBoard(quick = false)
    }

    private suspend fun Dialogue.searchAndBoard(quick: Boolean) {
        if (!quick) {
            mesbox("The monk quickly searches you.")
        }
        if (access.carriesWeaponsOrArmour()) {
            chatNpc(
                angry,
                "NO WEAPONS OR ARMOUR are permitted on holy Entrana AT ALL. We will not allow you " +
                    "to travel there in breach of mighty Saradomin's edict.",
            )
            chatNpc(
                neutral,
                "Do not try and deceive us again. Come back when you have laid down your " +
                    "Zamorakian instruments of death.",
            )
            return
        }
        if (quick) {
            access.mes("After a quick search, the monk smiles at you and allows you to board.")
        } else {
            chatNpc(neutral, "All is satisfactory. You may board the boat now.")
        }
        access.sailTo(ENTRANA, "Entrana", route = 1, ticks = 14, inspectGear = true)
    }

    private suspend fun Dialogue.offerReturn() {
        chatNpc(quiz, "Do you wish to leave holy Entrana?")
        if (!choice2("Yes, I'm ready to go.", true, "Not just yet.", false)) {
            chatPlayer(neutral, "Not just yet.")
            return
        }
        chatPlayer(happy, "Yes, I'm ready to go.")
        chatNpc(neutral, "Okay, let's board...")
        access.sailToPortSarim()
    }

    private suspend fun ProtectedAccess.sailToPortSarim() =
        sailTo(PORT_SARIM, "Port Sarim", route = 2, ticks = 15, inspectGear = false)

    private suspend fun ProtectedAccess.sailTo(
        deck: CoordGrid,
        destination: String,
        route: Int,
        ticks: Int,
        inspectGear: Boolean,
    ) {
        ifClose()
        val origin = coords
        midiJingle("jingle.sailing_journey")
        ifOpenMainModal("interface.ship_journey", colour = 2760198, transparency = 0)
        runClientScript("clientscript.[clientscript,script1131]".asRSCM(RSCMType.CLIENTSCRIPT), route)
        try {
            delay(ticks)
            if (coords != origin || player.hitpoints == 0 || player.pendingShutdown ||
                player.pendingLogout || player.clientDisconnected.get()
            ) {
                return
            }
            if (inspectGear && carriesWeaponsOrArmour()) {
                mes("The monk will not allow you to bring weapons or armour to Entrana.")
                return
            }
            telejump(deck)
        } finally {
            ifCloseSub("interface.ship_journey")
        }
        if (coords == deck) {
            mesbox("The ship arrives at $destination.")
        }
    }

    private fun ProtectedAccess.carriesWeaponsOrArmour(): Boolean =
        inv.any { it != null && it.isWeaponOrArmour() } ||
            worn.any { it != null && it.isWeaponOrArmour() }

    private fun InvObj.isWeaponOrArmour(): Boolean {
        val type = ServerCacheManager.getItem(id) ?: return false
        if (type.wearpos1 == -1 || type.wearpos1 in ALLOWED_SLOTS) {
            return false
        }
        return COMBAT_BONUSES.any { (type.paramOrNull(it) ?: 0) != 0 }
    }

    private companion object {
        val SARIM_MONKS = listOf("npc.shipmonk", "npc.shipmonk1_b", "npc.shipmonk1_c")
        val ENTRANA_MONKS = listOf("npc.shipmonk2", "npc.shipmonk2_b", "npc.shipmonk2_c")
        val ENTRANA = CoordGrid(2834, 3331, 1)
        val PORT_SARIM = CoordGrid(3048, 3231, 1)
        val ALLOWED_SLOTS = setOf(Wearpos.Front.slot, Wearpos.Ring.slot)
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
            )
    }
}
