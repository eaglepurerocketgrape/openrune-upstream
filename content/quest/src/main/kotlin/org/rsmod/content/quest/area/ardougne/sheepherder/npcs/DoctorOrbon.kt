package org.rsmod.content.quest.area.ardougne.sheepherder.npcs

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.invtx.invTransaction
import org.rsmod.api.invtx.select
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.script.onOpNpc1
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.CLOTHING_PRICE
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.COINS
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.JACKET
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.ORBON
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.STAGE_CLOTHED
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.STAGE_STARTED
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.TROUSERS
import org.rsmod.content.quest.area.ardougne.sheepherder.canContinueSheepHerder
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Doctor Orbon, inside the East Ardougne church. Sells the plague jacket and trousers for 100
 * coins during the quest, and again, for whatever pieces are missing, if they are lost.
 */
class DoctorOrbon @Inject constructor(private val sheep: SheepHerderQuest) : PluginScript() {

    override fun ScriptContext.startup() {
        onOpNpc1(ORBON) { startDialogue(it.npc) { orbon() } }
    }

    private suspend fun Dialogue.orbon() {
        when (sheep.stage(player)) {
            0 -> beforeQuest()
            STAGE_STARTED -> firstVisit()
            STAGE_CLOTHED -> followUp()
            else -> afterQuest()
        }
    }

    private suspend fun Dialogue.beforeQuest() {
        // UNVERIFIED: Pre-quest dialogue.
        chatPlayer(happy, "Hello doctor.")
        chatNpc(
            neutral,
            "Good day. I'm afraid I'm rather busy with the plague, so I can't spare much time.",
        )
    }

    private suspend fun Dialogue.afterQuest() {
        // UNVERIFIED: Post-quest dialogue.
        chatPlayer(happy, "Hello doctor.")
        chatNpc(happy, "Hello again. I hear those sheep have been dealt with. Well done.")
    }

    private suspend fun Dialogue.firstVisit() {
        chatPlayer(
            neutral,
            "Hello doctor. I need to acquire some protective clothing so that I can dispose " +
                "of some diseased sheep.",
        )
        chatNpc(
            neutral,
            "Protective clothing? I'm afraid I only have the one suit which I made myself to " +
                "prevent infection from any contaminated patients I treat.",
        )
        chatNpc(
            neutral,
            "I suppose I could sell you this one and make myself another, but it would cost " +
                "you at least 100 gold so that I could afford a replacement.",
        )
        offerSuit(STAGE_STARTED)
    }

    private suspend fun Dialogue.followUp() {
        // UNVERIFIED: Follow-up mesanims.
        chatPlayer(neutral, "Hello again.")
        chatNpc(quiz, "Did you dispose of those infected sheep yet?")
        chatPlayer(neutral, "Not yet.")
        chatNpc(worried, "You should hurry, they could infect the entire town in a matter of a few days!")
        if (sheep.owns(player, JACKET) && sheep.owns(player, TROUSERS)) return
        chatNpc(
            quiz,
            "I notice you do not appear to have your protective clothing with you. Would you " +
                "care to buy some more? Same price as before.",
        )
        offerSuit(STAGE_CLOTHED)
    }

    private suspend fun Dialogue.offerSuit(stage: Int) {
        val firstSale = stage == STAGE_STARTED
        val decline = if (firstSale) "Sorry doc, that's too much." else "No, I don't need any more."
        if (!choice2("Okay, I'll take it.", true, decline, false)) {
            // UNVERIFIED: Decline mesanims.
            chatPlayer(neutral, decline)
            if (firstSale) {
                chatNpc(neutral, "I'm afraid it will cost me that much to replace. I cannot possibly sell it for less.")
            } else {
                chatNpc(neutral, "I suggest you go and retrieve your protective suit then. Trust me, you do not want to be infected.")
            }
            return
        }
        chatPlayer(neutral, "Okay, I'll take it.")
        if (!player.canContinueSheepHerder() || sheep.stage(player) != stage) return
        val pieces = listOf(JACKET, TROUSERS).filterNot { sheep.owns(player, it) }
        if (pieces.isEmpty()) {
            // UNVERIFIED: Already-owned dialogue.
            chatNpc(neutral, "You already have a protective suit.")
            return
        }
        val inventory = access.inv
        if (inventory.count(COINS) < CLOTHING_PRICE) {
            // UNVERIFIED: Insufficient-funds mesanims.
            chatPlayer(sad, "Oops, sorry, I don't have enough money.")
            chatNpc(
                neutral,
                "That's okay. Just don't go near those sheep. When you can find the money come back here.",
            )
            return
        }
        val sale = player.invTransaction(inventory) {
            val inv = select(inventory)
            delete {
                from = inv
                obj = COINS.asRSCM(RSCMType.OBJ)
                strictCount = CLOTHING_PRICE
            }
            for (piece in pieces) {
                insert {
                    into = inv
                    obj = piece.asRSCM(RSCMType.OBJ)
                    strictCount = 1
                }
            }
        }
        if (sale.failure) {
            // UNVERIFIED: Inventory-full mesanim.
            chatNpc(neutral, "You don't seem to have enough room to hold the protective suit. Come back when you do.")
            return
        }
        if (firstSale) sheep.quest.setQuestStage(access, STAGE_CLOTHED)
        if (pieces.size == 2) {
            doubleobjbox(
                JACKET,
                400,
                TROUSERS,
                400,
                "You give Doctor Orbon 100 coins. He hands over a protective suit.",
            )
        } else {
            // UNVERIFIED: Single-piece replacement presentation.
            objbox(pieces.single(), 400, "You give Doctor Orbon 100 coins. He hands over a replacement.")
        }
        chatNpc(neutral, "These should protect you from infection.")
    }
}
