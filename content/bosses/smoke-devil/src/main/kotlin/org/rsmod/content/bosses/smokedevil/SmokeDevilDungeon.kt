package org.rsmod.content.bosses.smokedevil

import jakarta.inject.Inject
import org.rsmod.api.player.dialogue.mesanims
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.content.travel.maptransports.MapTransportTable
import org.rsmod.game.entity.PlayerList
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class SmokeDevilDungeon
@Inject
constructor(
    private val protection: SmokeProtection,
    private val transports: MapTransportTable,
    private val players: PlayerList,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1("loc.smokedevil_cave_entrance") { enter(it.vis.id) }
        onOpLoc2("loc.slayer_cave_smokedevil_boss_entrance") { peek() }
    }

    private suspend fun ProtectedAccess.enter(locId: Int) {
        arriveDelay()
        if (!protection.isProtected(player)) {
            chatNpcSpecific(
                "Breive",
                "npc.smoke_devil_guardian",
                mesanims.confused,
                "Hey, you don't <col=0000ff>*cough*</col> wanna go in there without<br>" +
                    "<col=0000ff>*cough*</col> some kind of protection from the smoke. Your<br>" +
                    "lungs aren't as tough as <col=0000ff>*wheeze*</col> mine.",
            )
            if (!choice2("Enter anyway.", true, "Stay outside.", false)) return
        }
        with(transports) { travel(locId, op = 1) }
    }

    private fun ProtectedAccess.peek() {
        val inside = players.count {
            it !== player && it.canProcess && !it.pendingLogout && inLair(it.coords)
        }
        // UNVERIFIED: Peek text (fork dialogue).
        mes(
            if (inside == 1) "You peek inside and see 1 adventurer."
            else "You peek inside and see $inside adventurers."
        )
    }

    internal companion object {
        const val AREA = "area.yanille_underground"

        // UNVERIFIED: Peek counting bounds (fork geometry).
        private fun inLair(tile: CoordGrid): Boolean =
            tile.level == 0 && tile.x in 2350..2377 && tile.z in 9438..9460
    }
}
