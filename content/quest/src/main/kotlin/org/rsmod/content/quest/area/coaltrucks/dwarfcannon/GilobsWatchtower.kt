package org.rsmod.content.quest.area.coaltrucks.dwarfcannon

import jakarta.inject.Inject
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.script.onOpLoc1
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.REMAINS
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.STAGE_FIND_GILOB
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.STAGE_WATCHTOWER
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class GilobsWatchtower @Inject constructor(private val dwarfCannon: DwarfCannonQuest) : PluginScript() {

    override fun ScriptContext.startup() {
        onOpLoc1(REMAINS_LOC) { takeRemains() }
        onOpLoc1(UPPER_LADDER) { climbUp() }
    }

    private suspend fun ProtectedAccess.takeRemains() {
        arriveDelay()
        if (dwarfCannon.stage(player) != STAGE_FIND_GILOB) {
            return
        }
        if (dwarfCannon.ownsItem(this, REMAINS)) {
            startDialogue { chatPlayer(confused, "What? Carrying one set of Dwarf remains is enough...") }
            return
        }
        startDialogue { chatPlayer(neutral, "I had better take these remains.") }
        if (invAdd(inv, REMAINS).failure) {
            // UNVERIFIED: Full-inventory message (guess).
            mes("You don't have enough inventory space.")
        }
    }

    private suspend fun ProtectedAccess.climbUp() {
        arriveDelay()
        anim(CLIMB_ANIM)
        delay(1)
        telejump(TOWER_TOP)
        if (player.coords == TOWER_TOP && dwarfCannon.stage(player) == STAGE_WATCHTOWER) {
            dwarfCannon.advanceTo(this, STAGE_FIND_GILOB)
        }
    }

    private companion object {
        const val REMAINS_LOC = "loc.mcannonremains_multiloc"
        const val UPPER_LADDER = "loc.mcannonladder"

        val TOWER_TOP = CoordGrid(2569, 3443, 2)
        const val CLIMB_ANIM = "seq.human_reachforladder"
    }
}
