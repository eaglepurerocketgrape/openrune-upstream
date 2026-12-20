package org.rsmod.content.quest.area.coaltrucks.dwarfcannon

import dev.openrune.ServerCacheManager
import dev.openrune.definition.type.widget.IfEvent
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.ui.ifClose
import org.rsmod.api.player.ui.ifSetAnim
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.script.onIfModalButton
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpLocU
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.LAWGOF
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.SAFETY_ON
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.SPRING_SET
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.STAGE_CANNON_FIXED
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.STAGE_REPAIR_CANNON
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.TOOLKIT
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.TOOL_HOOK
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.TOOL_PLIERS
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.TOOL_TOOTHED
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.TOOL_VARBITS
import org.rsmod.events.EventBus
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.game.queue.WorldQueueList
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class CannonRepair
@Inject
constructor(
    private val dwarfCannon: DwarfCannonQuest,
    private val worldQueues: WorldQueueList,
    private val playerList: PlayerList,
    private val eventBus: EventBus,
) : PluginScript() {
    override fun ScriptContext.startup() {
        onOpLoc1(CAMP_CANNON) { inspectOrFire() }
        onOpLoc2(CAMP_CANNON) { refusePickup() }
        onOpLocU(CAMP_CANNON, TOOLKIT) { useToolkit() }
        onIfModalButton(TOOTHED_BUTTON) { selectTool(TOOL_TOOTHED) }
        onIfModalButton(PLIERS_BUTTON) { selectTool(TOOL_PLIERS) }
        onIfModalButton(HOOK_BUTTON) { selectTool(TOOL_HOOK) }
        onIfModalButton(SAFETY_SPOT) { fixSafety() }
        onIfModalButton(SPRING_SPOT) { fixSpring() }
        onIfModalButton(GEAR_SPOT) { testGear() }
    }

    suspend fun ProtectedAccess.inspectOrFire() {
        arriveDelay()
        val stage = dwarfCannon.stage(player)
        when {
            stage >= STAGE_CANNON_FIXED ->
                startDialogue { chatPlayer(happy, "This should work nicely now that I've fixed it.") }
            stage == STAGE_REPAIR_CANNON && TOOLKIT in inv ->
                startDialogue { chatPlayer(neutral, "I guess I'd better fix it with the toolkit I was given.") }
            else -> mesbox("The Black Guard sent Lawgof this cannon to help defend the mines against the goblins.")
        }
    }

    suspend fun ProtectedAccess.refusePickup() {
        arriveDelay()
        startDialogue {
            chatNpcSpecific(
                "Captain Lawgof",
                LAWGOF,
                angry,
                "What do you think you're doing, trooper! Did I give you orders to move that cannon? " +
                    "No! Well then don't!",
            )
        }
    }

    private suspend fun ProtectedAccess.useToolkit() {
        arriveDelay()
        when (dwarfCannon.stage(player)) {
            STAGE_REPAIR_CANNON -> if (TOOLKIT in inv) openRepair()
            in STAGE_CANNON_FIXED..Int.MAX_VALUE -> mes("The cannon is already working.")
            else -> mes("Nothing interesting happens.")
        }
    }

    private fun ProtectedAccess.openRepair() {
        ifOpenMainModal(INTERFACE)
        for (button in BUTTONS) {
            ifSetEvents(button, 0..0, IfEvent.Op1)
        }
        if (vars[SPRING_SET] != 0) showMechanism(player, IDLE_WITH_SPRING_ANIM)
        if (selectedTool() != null) showTools()
    }

    private fun ProtectedAccess.selectTool(tool: String) {
        if (!canRepair()) return
        for (varbit in TOOL_VARBITS) {
            VarPlayerIntMapSetter.set(player, varbit, if (varbit == tool) 1 else 0)
        }
        showTools()
    }

    private fun ProtectedAccess.selectedTool(): String? = TOOL_VARBITS.firstOrNull { vars[it] != 0 }

    private fun ProtectedAccess.canRepair(): Boolean =
        dwarfCannon.stage(player) == STAGE_REPAIR_CANNON && TOOLKIT in inv

    private fun ProtectedAccess.showTools() {
        ifSetModel(TOOTHED_BUTTON, if (vars[TOOL_TOOTHED] != 0) TOOTHED_SELECTED else TOOTHED_MODEL)
        ifSetModel(PLIERS_BUTTON, if (vars[TOOL_PLIERS] != 0) PLIERS_SELECTED else PLIERS_MODEL)
        ifSetModel(HOOK_BUTTON, if (vars[TOOL_HOOK] != 0) HOOK_SELECTED else HOOK_MODEL)
    }

    private fun ProtectedAccess.fixSafety() {
        if (!canRepair()) return
        val tool = selectedTool() ?: return noTool()
        if (tool != TOOL_PLIERS) {
            return wrongTool()
        }
        if (vars[SAFETY_ON] != 0) return
        VarPlayerIntMapSetter.set(player, SAFETY_ON, 1)
        val spring = vars[SPRING_SET] != 0
        showMechanism(player, if (spring) SAFETY_OFF_WITH_SPRING_ANIM else SAFETY_ON_ANIM)
    }

    private fun ProtectedAccess.fixSpring() {
        if (!canRepair()) return
        val tool = selectedTool() ?: return noTool()
        if (tool != TOOL_HOOK) {
            return wrongTool()
        }
        if (vars[SPRING_SET] != 0) return
        VarPlayerIntMapSetter.set(player, SPRING_SET, 1)
        showMechanism(player, ATTACH_SPRING_ANIM)
    }

    private fun ProtectedAccess.testGear() {
        if (!canRepair()) return
        val tool = selectedTool() ?: return noTool()
        if (tool != TOOL_TOOTHED) {
            return wrongTool()
        }
        if (vars[SAFETY_ON] == 0 || vars[SPRING_SET] == 0) {
            showMechanism(player, WORK_WITHOUT_SPRING_ANIM)
            // UNVERIFIED: Incomplete repair message (guess).
            mes("The gear turns, but the firing mechanism still isn't working properly.")
            return
        }
        dwarfCannon.advanceTo(this, STAGE_CANNON_FIXED)
        mes("Well done! You've fixed the cannon! Better go and tell Captain Lawgof.")
        showMechanism(player, WORK_WITH_SPRING_ANIM)
        val uid = player.uid
        worldQueues.add(4) {
            val repairer = uid.resolve(playerList) ?: return@add
            if (repairer.ui.containsModal(INTERFACE)) repairer.ifClose(eventBus)
        }
    }

    private fun ProtectedAccess.noTool() {
        // UNVERIFIED: No tool selected message (guess).
        mes("You need to choose a tool to use first.")
    }

    private fun ProtectedAccess.wrongTool() {
        // UNVERIFIED: Wrong tool message (guess).
        mes("That tool doesn't fit this part.")
    }

    private fun showMechanism(player: Player, seq: String) {
        player.ifSetAnim(MECHANISM, ServerCacheManager.getAnim(seq.asRSCM(RSCMType.SEQ)))
    }

    companion object {
        const val CAMP_CANNON = "loc.mcannon_cannon_multiloc"
        const val INTERFACE = "interface.mcannon_interface"

        const val TOOTHED_BUTTON = "component.mcannon_interface:mcannon_tool1"
        const val PLIERS_BUTTON = "component.mcannon_interface:mcannon_tool2"
        const val HOOK_BUTTON = "component.mcannon_interface:mcannon_tool3"
        const val SAFETY_SPOT = "component.mcannon_interface:mcannon_safety"
        const val SPRING_SPOT = "component.mcannon_interface:mcannon_spring"
        const val GEAR_SPOT = "component.mcannon_interface:mcannon_gear"
        const val MECHANISM = "component.mcannon_interface:mcannon_firing_mechanism"

        private val TOOTHED_SELECTED = "models.mcannon_tool_toothed_selected".asRSCM()
        private val TOOTHED_MODEL = "models.mcannon_tool_toothed".asRSCM()
        private val PLIERS_SELECTED = "models.mcannon_tool_pliers_selected".asRSCM()
        private val PLIERS_MODEL = "models.mcannon_tool_pliers".asRSCM()
        private val HOOK_SELECTED = "models.mcannon_tool_hook_selected".asRSCM()
        private val HOOK_MODEL = "models.mcannon_tool_hook".asRSCM()

        val BUTTONS =
            listOf(TOOTHED_BUTTON, PLIERS_BUTTON, HOOK_BUTTON, SAFETY_SPOT, SPRING_SPOT, GEAR_SPOT)

        const val IDLE_WITH_SPRING_ANIM = "seq.mcannon_interface_gun_idle_with_spring"
        const val SAFETY_ON_ANIM = "seq.mcannon_interface_gun_safety_on"
        const val SAFETY_OFF_WITH_SPRING_ANIM = "seq.mcannon_interface_gun_safety_off_with_spring"
        const val ATTACH_SPRING_ANIM = "seq.mcannon_interface_gun_attach_spring"
        const val WORK_WITHOUT_SPRING_ANIM = "seq.mcannon_interface_gun_work_without_spring"
        const val WORK_WITH_SPRING_ANIM = "seq.mcannon_interface_gun_work_with_spring"
    }
}
