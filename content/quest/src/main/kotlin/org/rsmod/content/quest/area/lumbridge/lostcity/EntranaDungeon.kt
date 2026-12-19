package org.rsmod.content.quest.area.lumbridge.lostcity

import dev.openrune.util.Wearpos
import org.rsmod.api.config.refs.params
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.player.stat.prayerLvl
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpNpc1
import org.rsmod.game.inv.InvObj
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.game.type.getInvObj
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class EntranaDungeon : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1("loc.entranaladdertop") { climbDown(it.loc) }
        onOpNpc1(CAVE_MONK) { startDialogue(it.npc) { warning() } }
    }

    private suspend fun ProtectedAccess.climbDown(ladder: BoundLocInfo) {
        arriveDelay()
        faceLoc(ladder)
        if (refuseWeapons()) return

        val origin = coords
        var proceed = false
        startDialogue { proceed = warning() }
        if (!proceed || coords != origin || player.hitpoints == 0 || player.pendingShutdown ||
            player.pendingLogout || player.clientDisconnected.get() || refuseWeapons()
        ) {
            return
        }
        telejump(DUNGEON_ARRIVAL)
        if (coords != DUNGEON_ARRIVAL) return
        mes("You climb down the ladder.")
        val drain = player.prayerLvl * 95 / 100
        if (drain > 0) statSub("stat.prayer", constant = drain, percent = 0)
    }

    private fun ProtectedAccess.refuseWeapons(): Boolean {
        val armed = inv.any { it != null && it.isWeapon() } ||
            worn[Wearpos.RightHand.slot]?.isWeapon() == true
        if (armed) {
            // UNVERIFIED: the wiki requires an unarmed descent; the ejection route and dialogue are not captured.
            mes("You can't climb down the ladder while carrying a weapon.")
        }
        return armed
    }

    private fun InvObj.isWeapon(): Boolean {
        val type = getInvObj(this)
        return type.wearpos1 == Wearpos.RightHand.slot &&
            WEAPON_BONUSES.any { (type.paramOrNull(it) ?: 0) != 0 }
    }

    private suspend fun Dialogue.warning(): Boolean {
        warn(
            "Be careful going in there! You are unarmed, and there is much evilness lurking " +
                "down there! The evilness seems to block off our contact with our gods,",
        )
        warn(
            "so our prayers seem to have less effect down there. Oh, also, you won't be able " +
                "to come back this way -  This ladder only goes one way!",
        )
        warn("The only exit from the caves below is a portal which leads only to the deepest wilderness!")
        val proceed = choice2(DECLINE, false, ACCEPT, true)
        chatPlayer(neutral, if (proceed) ACCEPT else DECLINE)
        return proceed
    }

    private suspend fun Dialogue.warn(text: String) {
        if (npc == null) chatNpcSpecific("Cave monk", CAVE_MONK, worried, text)
        else chatNpc(worried, text)
    }

    private companion object {
        const val CAVE_MONK = "npc.cave_monk"
        const val DECLINE = "I don't think I'm strong enough to enter then."
        const val ACCEPT = "Well that is a risk I will have to take."
        val DUNGEON_ARRIVAL = CoordGrid(2822, 9774, 0)
        val WEAPON_BONUSES = listOf(
            params.attack_stab,
            params.attack_slash,
            params.attack_crush,
            params.attack_magic,
            params.attack_ranged,
            params.melee_strength,
            params.ranged_strength,
            params.magic_damage,
        )
    }
}
