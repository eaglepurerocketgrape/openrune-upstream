package org.rsmod.content.quest.area.ardougne.sheepherder.npcs

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.invtx.invTransaction
import org.rsmod.api.invtx.select
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.script.onOpNpc1
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepColour
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.BRUMTY
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.STAGE_STARTED
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepState
import org.rsmod.content.quest.area.ardougne.sheepherder.canContinueSheepHerder
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Farmer Brumty, beside his enclosure. Warns about the infection and points to the cattleprod, and
 * hands back the remains of any sheep that has been fed but whose bones have since gone missing.
 */
class FarmerBrumty @Inject constructor(private val sheep: SheepHerderQuest) : PluginScript() {

    override fun ScriptContext.startup() {
        onOpNpc1(BRUMTY) { startDialogue(it.npc) { brumty() } }
    }

    private suspend fun Dialogue.brumty() {
        when {
            sheep.stage(player) == STAGE_STARTED -> {
                // UNVERIFIED: Mesanims.
                chatPlayer(
                    neutral,
                    "Hello there. I've spoken to Councillor Halgrive. He has asked me to round " +
                        "up your sheep and slaughter them.",
                )
                chatNpc(
                    sad,
                    "Well, I always knew someone would have to. Make sure you're careful about " +
                        "it; there should be a cattleprod in the barn you can use to herd up the sheep.",
                )
            }
            sheep.isActive(player) -> {
                // UNVERIFIED: Mesanims.
                chatPlayer(neutral, "Hello there.")
                chatNpc(
                    neutral,
                    "Hello adventurer. Be careful herding those sheep; I don't think they've " +
                        "wandered far, but if you touch them you risk getting infected.",
                )
                chatNpc(
                    neutral,
                    "I suggest you use the cattleprod from the barn over there to herd them, " +
                        "that way you won't have to touch them directly and risk infection.",
                )
                if (SheepColour.entries.any { lostBones(it) }) returnBones()
            }
            else -> {
                // UNVERIFIED: Out-of-quest dialogue.
                chatPlayer(happy, "Hello there.")
                chatNpc(neutral, "Hello adventurer.")
            }
        }
    }

    private suspend fun Dialogue.returnBones() {
        // UNVERIFIED: Lost-bone recovery dialogue and presentation.
        if (!choice2("I've lost some sheep bones.", true, "I'll be careful.", false)) {
            chatPlayer(neutral, "I'll be careful.")
            return
        }
        chatPlayer(sad, "I've lost some sheep bones.")
        chatNpc(
            neutral,
            "I gathered up what you left lying around. I wasn't going to touch them without " +
                "gloves, mind.",
        )
        if (!player.canContinueSheepHerder() || !sheep.isActive(player)) return
        val bones = SheepColour.entries.filter { lostBones(it) }
        if (bones.isEmpty()) return
        val inventory = access.inv
        val transaction = player.invTransaction(inventory) {
            val inv = select(inventory)
            for (colour in bones) {
                insert {
                    into = inv
                    obj = colour.bones.asRSCM(RSCMType.OBJ)
                    strictCount = 1
                }
            }
        }
        if (transaction.failure) {
            chatNpc(neutral, "You've not got enough room to hold the bones. Come back when you do.")
            return
        }
        access.mes("Farmer Brumty gives you the ${bones.joinToString { it.label }} sheep's bones.")
    }

    private fun Dialogue.lostBones(colour: SheepColour): Boolean =
        sheep.state(player, colour) == SheepState.BONES && !sheep.owns(player, colour.bones)
}
