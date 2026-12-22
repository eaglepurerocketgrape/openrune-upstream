package org.rsmod.content.quest.area.ardougne.tribaltotem

import jakarta.inject.Inject
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.script.onIfClose
import org.rsmod.api.script.onIfModalButton
import org.rsmod.api.script.onOpLoc1
import org.rsmod.content.quest.util.swingThrough
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class HandelmortDoor @Inject constructor(private val locRepo: LocRepository) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1("loc.tribaltotemdoor") {
            if (coords.z > it.loc.coords.z) {
                swingThrough(locRepo, it.loc, OPEN_LEAF, "synth.door_open")
            } else {
                arriveDelay()
                mes("This door is securely locked.")
            }
        }
        onOpLoc1("loc.combodoor") {
            if (player.vars[UNLOCKED] != 0) {
                swingThrough(locRepo, it.loc, OPEN_LEAF, "synth.door_open")
            } else {
                openLock()
            }
        }
        for (dial in DIALS) {
            onIfModalButton(dial.left) { turn(dial, -1) }
            onIfModalButton(dial.right) { turn(dial, 1) }
        }
        onIfModalButton("component.tribal_door:tribalenter") { enter() }
        onIfModalButton("component.tribal_door:close") { ifCloseSub(INTERFACE) }
        onIfClose(INTERFACE) {
            if (player.vars[BUSY] != 0) VarPlayerIntMapSetter.set(player, BUSY, 0)
        }
    }

    private suspend fun ProtectedAccess.openLock() {
        arriveDelay()
        for (dial in DIALS) {
            if (player.vars[dial.varbit] == 0) vars[dial.varbit] = 1
        }
        ifOpenMainModal(INTERFACE)
        delay(1)
        if (player.ui.containsModal(INTERFACE)) vars[BUSY] = 1
    }

    private fun ProtectedAccess.turn(dial: Dial, step: Int) {
        val next = player.vars[dial.varbit] + step
        vars[dial.varbit] = next
        when (next) {
            0 -> vars[dial.varbit] = LETTERS
            LETTERS + 1 -> vars[dial.varbit] = 1
        }
    }

    private fun ProtectedAccess.enter() {
        if (DIALS.indices.any { player.vars[DIALS[it].varbit] != CODE[it] - 'A' + 1 }) {
            mes("This combination is incorrect.")
            return
        }
        vars[UNLOCKED] = 1
        mes("The combination seems correct!")
        vars[BUSY] = 0
        ifCloseSub(INTERFACE)
    }

    private class Dial(val varbit: String, val left: String, val right: String)

    private companion object {
        const val INTERFACE = "interface.tribal_door"
        const val BUSY = "varbit.busy"
        const val UNLOCKED = "varbit.tribal_totem_door_unlocked"
        const val OPEN_LEAF = "loc.inactiveposhdoor"
        const val CODE = "KURT"
        const val LETTERS = 26
        val DIALS =
            listOf(
                Dial("varbit.totemquest_combodoor_code1", "component.tribal_door:tribala_left", "component.tribal_door:tribala_right"),
                Dial("varbit.totemquest_combodoor_code2", "component.tribal_door:tribalb_left", "component.tribal_door:tribalb_right"),
                Dial("varbit.totemquest_combodoor_code3", "component.tribal_door:tribalc_left", "component.tribal_door:tribalc_right"),
                Dial("varbit.totemquest_combodoor_code4", "component.tribal_door:tribald_left", "component.tribal_door:tribald_right"),
            )
    }
}
