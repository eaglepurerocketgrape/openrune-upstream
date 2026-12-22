package org.rsmod.content.quest.area.ardougne.tribaltotem

import jakarta.inject.Inject
import org.rsmod.api.player.output.spam
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.loc.LocRepository
import org.rsmod.api.script.onOpLoc1
import org.rsmod.api.script.onOpLoc2
import org.rsmod.api.script.onOpLocU
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.ADDRESS_LABEL
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.LABEL_PLACED
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.MANSION_ENTERED
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.SEWER_LANDING
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.STAIRS_TOP
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.STARTED
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.TOTEM
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.TRAP_KNOWN
import org.rsmod.content.quest.area.ardougne.tribaltotem.TribalTotemQuest.Companion.TRAP_THIEVING_LEVEL
import org.rsmod.game.inv.isType
import org.rsmod.game.loc.BoundLocInfo
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class TribalTotemLocs
@Inject
constructor(private val tribalTotem: TribalTotemQuest, private val locRepo: LocRepository) :
    PluginScript() {

    private val quest
        get() = tribalTotem.quest

    override fun ScriptContext.startup() {
        onOpLoc2(LABEL_CRATE) { investigateLabelCrate() }
        onOpLoc2(BLOCK_CRATE) { investigateBlockCrate() }
        onOpLocU(BLOCK_CRATE, ADDRESS_LABEL) { replaceLabel(it.invSlot) }
        onOpLocU(BLOCK_CRATE) { mes("Nothing interesting happens.") }

        onOpLoc1(STAIRS) { climbStairs() }
        onOpLoc2(STAIRS) { investigateStairs() }

        onOpLoc1(CLOSED_CHEST) { openChest(it.loc) }
        onOpLoc1(OPEN_CHEST) { searchChest(it.loc) }
        onOpLoc2(OPEN_CHEST) { closeChest(it.loc) }
    }

    private suspend fun ProtectedAccess.investigateLabelCrate() {
        arriveDelay()
        val stage = tribalTotem.stage(player)
        val hasLabel = inv.contains(ADDRESS_LABEL)
        when {
            stage == STARTED && !hasLabel -> {
                if (invAdd(inv, ADDRESS_LABEL).failure) {
                    // UNVERIFIED: No-room message (existing inventory convention).
                    mes("You don't have enough inventory space.")
                    return
                }
                mesbox(
                    "There is a label on this crate. It says: $LABEL_TEXT You carefully peel it " +
                        "off and take it."
                )
            }
            stage == 0 -> mesbox("There is a label on this crate. It says: $LABEL_TEXT")
            else ->
                mesbox("You can see the gluey outline from where you peeled the address label off.")
        }
    }

    private suspend fun ProtectedAccess.investigateBlockCrate() {
        arriveDelay()
        mesbox("There is a label on this crate. It says;")
        if (tribalTotem.stage(player) < LABEL_PLACED) {
            mesbox(
                "Senior Patents Clerk, Chamber of Invention, The Wizards' Tower, Misthalin. " +
                    "The crate is securely fastened shut and ready for delivery."
            )
        } else {
            mesbox("To Lord Handelmort, Handelmort Mansion, Ardougne.")
        }
    }

    private suspend fun ProtectedAccess.replaceLabel(slot: Int) {
        arriveDelay()
        val stage = tribalTotem.stage(player)
        if (stage >= LABEL_PLACED) {
            mesbox("You have already replaced the delivery address label.")
            return
        }
        val label = inv[slot] ?: return
        if (stage != STARTED || !label.isType(ADDRESS_LABEL)) return
        mesbox(
            "You carefully place the delivery address label over the existing label, covering " +
                "it completely."
        )
        if (tribalTotem.stage(player) != STARTED || invDel(inv, ADDRESS_LABEL, slot = slot).failure) {
            return
        }
        quest.setQuestStage(this, LABEL_PLACED)
        startDialogue { chatPlayer(happy, "Now I just need someone to deliver it for me.") }
    }

    private suspend fun ProtectedAccess.climbStairs() {
        arriveDelay()
        if (player.vars[TRAP_KNOWN] == 0) {
            mes("As you climb the stairs you hear a click...")
            // UNVERIFIED: Trap fall delay and presentation (wiki description).
            delay(2)
            telejump(SEWER_LANDING)
            mes("You have fallen through a trap!")
            return
        }
        mes("You climb up the stairs.")
        telejump(STAIRS_TOP)
    }

    private suspend fun ProtectedAccess.investigateStairs() {
        arriveDelay()
        if (stat("stat.thieving") < TRAP_THIEVING_LEVEL) {
            mes("You don't find anything interesting.")
            return
        }
        vars[TRAP_KNOWN] = 1
        mesbox(
            "Your trained senses as a thief enable you to see that there is a trap in these " +
                "stairs. You make a note of its location for future reference when using " +
                "these stairs."
        )
    }

    private suspend fun ProtectedAccess.openChest(chest: BoundLocInfo) {
        if (!locRepo.findLoc(chest.coords, CLOSED_CHEST)) return
        player.spam("You open the chest.")
        val walkedUp = player.hasMovedPreviousCycle
        if (walkedUp) {
            arriveDelay()
            if (!locRepo.findLoc(chest.coords, CLOSED_CHEST)) return
            vars[BUSY] = 1
        }
        try {
            anim("seq.human_openchest")
            soundSynth("synth.chest_open")
            delay(1)
        } finally {
            if (walkedUp) vars[BUSY] = 0
        }
        if (locRepo.findLoc(chest.coords, CLOSED_CHEST)) {
            locRepo.change(chest, OPEN_CHEST, CHEST_TICKS)
        }
    }

    private suspend fun ProtectedAccess.closeChest(chest: BoundLocInfo) {
        arriveDelay()
        if (locRepo.findLoc(chest.coords, OPEN_CHEST)) shutChest(chest)
    }

    private fun ProtectedAccess.shutChest(chest: BoundLocInfo) {
        soundSynth("synth.chest_close")
        locRepo.change(chest, CLOSED_CHEST, CHEST_TICKS)
    }

    private suspend fun ProtectedAccess.searchChest(chest: BoundLocInfo) {
        arriveDelay()
        if (!locRepo.findLoc(chest.coords, OPEN_CHEST)) return
        if (tribalTotem.stage(player) != MANSION_ENTERED || inv.contains(TOTEM)) {
            mes("The chest is empty.")
            return
        }
        if (invAdd(inv, TOTEM).failure) {
            // UNVERIFIED: No-room message (existing inventory convention).
            mes("You don't have enough inventory space.")
            return
        }
        anim("seq.human_closechest")
        soundSynth("synth.chest_close")
        delay(1)
        if (locRepo.findLoc(chest.coords, OPEN_CHEST)) {
            locRepo.change(chest, CLOSED_CHEST, CHEST_TICKS)
        }
        vars[BUSY] = 1
        try {
            objbox(TOTEM, "Inside the chest you find the tribal totem.")
        } finally {
            vars[BUSY] = 0
        }
    }

    private companion object {
        const val LABEL_CRATE = "loc.horncrate"
        const val BLOCK_CRATE = "loc.teleportcrate"
        const val STAIRS = "loc.totemtrapstairs"
        const val CLOSED_CHEST = "loc.totemshutchest"
        const val OPEN_CHEST = "loc.totemopenchest"
        const val BUSY = "varbit.busy"

        // UNVERIFIED: Chest auto-close duration (existing chest convention).
        const val CHEST_TICKS = 100
        const val LABEL_TEXT = "<col=0000ff>Lord Handelmort, Handelmort Mansion, Ardougne</col>"
    }
}
