package org.rsmod.content.quest.area.ardougne.sheepherder.npcs

import jakarta.inject.Inject
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.script.onOpNpc1
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.FEED
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.HALGRIVE
import org.rsmod.content.quest.area.ardougne.sheepherder.SheepHerderQuest.Companion.STAGE_STARTED
import org.rsmod.content.quest.area.ardougne.sheepherder.canContinueSheepHerder
import org.rsmod.content.quest.manager.QuestProgressState
import org.rsmod.content.quest.manager.startQuestPrompt
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

/**
 * Councillor Halgrive, in the East Ardougne graveyard: starts Sheep Herder, hands out the poisoned
 * feed (again, if it is lost) and pays the 3,100 coins once all four sheep are burned.
 */
class CouncillorHalgrive @Inject constructor(private val sheep: SheepHerderQuest) : PluginScript() {

    override fun ScriptContext.startup() {
        onOpNpc1(HALGRIVE) { startDialogue(it.npc) { halgrive() } }
    }

    private suspend fun Dialogue.halgrive() {
        when (sheep.quest.questState(player)) {
            QuestProgressState.NOT_STARTED -> offer()
            QuestProgressState.IN_PROGRESS ->
                if (sheep.readyForPayment(player)) payment() else progress()
            QuestProgressState.FINISHED -> afterQuest()
        }
    }

    private suspend fun Dialogue.offer() {
        chatPlayer(neutral, "Hello. How are you?")
        chatNpc(sad, "I've been better.")
        if (!choice2("What's wrong?", true, "That's life for you.", false)) {
            // UNVERIFIED: Mesanims.
            chatPlayer(neutral, "That's life for you.")
            chatNpc(sad, "That's what concerns me... There might not be much life around here soon.")
            return
        }
        chatPlayer(quiz, "What's wrong?")
        chatNpc(
            confused,
            "You may or may not be aware, but a plague has spread across West Ardougne. Now, " +
                "so far, our efforts to contain it have been largely successful, for the most part.",
        )
        chatNpc(
            confused,
            "However, some sheep recently escaped from a farm near the city. When they were " +
                "found, we noticed that they were strangely discoloured, so we asked the mourners " +
                "to examine them.",
        )
        chatNpc(sad, "They believe that the sheep have become infected with the plague.")
        chatNpc(
            confused,
            "As the councillor responsible for public health and safety here in East Ardougne, " +
                "I am in charge of dealing with this problem.",
        )
        chatNpc(
            neutral,
            "We need someone to herd these sheep into a safe enclosure, kill them quickly and " +
                "cleanly and then dispose of the remains hygienically in a special incinerator.",
        )
        chatNpc(
            neutral,
            "Unfortunately, nobody wants to risk catching the plague, and I am unable to find " +
                "someone willing to undertake this mission for me.",
        )
        if (!startQuestPrompt(sheep.quest)) {
            // UNVERIFIED: Mesanims.
            chatPlayer(neutral, "That's not a job for me.")
            chatNpc(
                sad,
                "I do not blame you adventurer. It is not particularly pleasant work. My problem " +
                    "remains however. If you know of anyone suitable please send them this way; " +
                    "time is of the essence.",
            )
            return
        }
        chatPlayer(neutral, "I can do that for you.")
        chatNpc(
            happy,
            "You will? That is excellent news! Head to the enclosure we have set up on Farmer " +
                "Brumty's land to the north of the city; the four infected sheep should still be " +
                "somewhere in that vicinity.",
        )
        chatNpc(
            neutral,
            "Before you will be allowed to enter the enclosure, however, you must ensure you " +
                "have some kind of protective clothing to prevent contagion.",
        )
        chatPlayer(quiz, "Where can I find some protective clothing then?")
        chatNpc(
            neutral,
            "Doctor Orbon should have something suitable. You should be able to find him in " +
                "the chapel just north of here.",
        )
        chatNpc(
            neutral,
            "Please also take this poisoned sheep feed; we believe poisoning the sheep will " +
                "minimise the risk of airborne contamination, and is of course also more humane " +
                "to the sheep.",
        )
        if (!player.canContinueSheepHerder() || sheep.stage(player) != 0) return
        if (!giveFeed()) return

        sheep.resetSheep(player)
        sheep.quest.setQuestStage(access, STAGE_STARTED)
        feedBox()
        chatPlayer(neutral, "How will I know which sheep are infected?")
        chatNpc(
            sad,
            "The poor creatures have developed strangely discoloured wool and flesh. You " +
                "should have no trouble spotting them. There should be four in total.",
        )
    }

    private suspend fun Dialogue.progress() {
        val stage = sheep.stage(player)
        // UNVERIFIED: Follow-up mesanims other than the opening question.
        if (sheep.isActive(player)) {
            askAboutSheep()
            chatPlayer(neutral, "Uh... yeah... not quite just yet...")
            chatNpc(
                worried,
                "Not quite's not good enough. It is vital you catch, kill, and incinerate all " +
                    "four sheep as quickly as possible. Each second they are free, the risk of " +
                    "further contagion increases.",
            )
            chatPlayer(neutral, "Okay, I'll get to it.")
        } else {
            chatNpc(
                worried,
                "Please... please find and dispose of those four diseased sheep as quickly as " +
                    "possible. Every second the risk of contamination grows! If you need some " +
                    "protective clothing, speak to Doctor Orbon in the chapel just north of here.",
            )
        }

        if (sheep.owns(player, FEED)) {
            if (stage == STAGE_STARTED) chatPlayer(neutral, "I'll do my best sir.")
            return
        }
        // UNVERIFIED: Repeat the feed replacement exchange after obtaining the suit.
        chatPlayer(neutral, "Some more sheep poison would be appreciated...")
        chatNpc(neutral, "Certainly adventurer. Please hurry!")
        if (!player.canContinueSheepHerder() || sheep.stage(player) != stage) return
        if (sheep.readyForPayment(player) || sheep.owns(player, FEED)) return
        if (giveFeed()) feedBox()
    }

    private suspend fun Dialogue.giveFeed(): Boolean {
        if (access.invAdd(access.inv, FEED, ignoreVirtualStorage = true).success) return true
        // UNVERIFIED: Inventory-full dialogue.
        chatNpc(neutral, "I've more here, but you've nowhere to put it. Make some space first.")
        return false
    }

    private suspend fun Dialogue.feedBox() {
        objbox(FEED, 400, "The councillor gives you some poisoned sheep feed.")
    }

    private suspend fun Dialogue.askAboutSheep() {
        chatNpc(quiz, "Have you managed to find and dispose of those four sheep yet?")
    }

    private suspend fun Dialogue.payment() {
        askAboutSheep()
        chatPlayer(neutral, "Yes, I have.")
        if (!sheep.quest.canReceiveItemRewards(access)) {
            paymentNoRoom()
            return
        }
        chatNpc(
            neutral,
            "Excellent work adventurer! Please let me reimburse you the 100 gold it cost you " +
                "to purchase your protective clothing.",
        )
        chatNpc(
            neutral,
            "And in recognition of your service to the public health of Ardougne, please accept " +
                "this further 3000 coins as a reward.",
        )
        if (!player.canContinueSheepHerder() || !sheep.readyForPayment(player)) return
        val completed = sheep.quest.completeQuest(access) {
            if (FEED in inv) invDel(inv, FEED, 1, ignoreVirtualStorage = true)
            sheep.resetSheep(player)
        }
        if (!completed) paymentNoRoom()
    }

    private suspend fun Dialogue.paymentNoRoom() {
        // UNVERIFIED: Inventory-full dialogue.
        chatNpc(
            neutral,
            "Excellent! But you've no room for your payment. Make a little space in your " +
                "pack and come back to me.",
        )
    }

    private suspend fun Dialogue.afterQuest() {
        // UNVERIFIED: Post-quest dialogue.
        chatNpc(
            happy,
            "Ah, hello again. Thanks to you those poor sheep are gone and the town is a good " +
                "deal safer.",
        )
    }
}
