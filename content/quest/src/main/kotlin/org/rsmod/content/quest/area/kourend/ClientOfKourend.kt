package org.rsmod.content.quest.area.kourend

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import jakarta.inject.Inject
import java.util.Locale
import kotlin.math.abs
import org.rsmod.api.invtx.add
import org.rsmod.api.invtx.invTransaction
import org.rsmod.api.invtx.select
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.output.npcAnimSpecific
import org.rsmod.api.player.output.npcSpotanimSpecific
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.script.onOpHeld1
import org.rsmod.api.script.onOpHeldU
import org.rsmod.content.quest.manager.ItemRewardDisplay
import org.rsmod.content.quest.manager.QuestRequirements
import org.rsmod.content.quest.manager.QuestScript
import org.rsmod.content.quest.manager.rewards
import org.rsmod.content.quest.manager.startQuestPrompt
import org.rsmod.content.quest.manager.withLampSkill
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.map.CoordGrid
import org.rsmod.plugin.scripts.ScriptContext

class ClientOfKourend @Inject constructor(private val objRepo: ObjRepository) :
    QuestScript(
        QuestKey,
        "varp.veos_quest",
        rewards {
            extra("2 Antique Lamps")
            extra("Kourend Castle Teleport")
            extra("Kharedst's Memoirs")
        },
        ItemRewardDisplay(Quill, zoom = 400),
        questVarbit = PROGRESS,
    ) {

    private val quillType = checkNotNull(ServerCacheManager.getItem(Quill))
    private val glassType = checkNotNull(ServerCacheManager.getItem(BrokenGlass))
    private val completionItems = listOf(InvObj(Lamp, 1), InvObj(Lamp, 1), InvObj(Memoirs, 1))

    override fun ScriptContext.init() {
        check(quest.maxSteps == CompleteStage) {
            "Client of Kourend end state is ${quest.maxSteps} in the cache dbrow, " +
                "but the script completes at $CompleteStage."
        }

        for (feather in Feathers) {
            onOpHeldU(feather, Scroll) { attuneQuill(feather, it.firstSlot, it.secondSlot) }
        }
        onOpHeldU(Quill, Scroll) {
            startDialogue {
                // UNVERIFIED: duplicate-quill box model and zoom (wiki transcript)
                objbox(Quill, "You can't create another quill... by using the quill on the scroll.")
            }
        }
        onOpHeld1(Orb) { activateOrb(it.slot) }
        onOpHeld1(Lamp) { rubLamp(it.slot) }
    }

    override fun subTitle(): String =
        "talking to <col=800000>Veos</col> on the docks of <col=800000>Port Piscarilius</col>."

    override fun questLog(player: ProtectedAccess) =
        questJournal(player) {
            val progress = stage(access.player)
            if (progress == NotStartedStage) {
                // UNVERIFIED: opening the unstarted quest's log (wiki description)
                line("I can start this quest by ${subTitle()}")
                return@questJournal
            }
            if (progress == StartedStage) {
                line(
                    "I have agreed to help Veos and his Mysterious Client gather information on " +
                        "the five cities of Great Kourend. $JOURNAL_SCROLL"
                )
                line("I should speak to the General Store Owners of:")
                for (store in KourendStore.entries) {
                    if (talkedTo(access.player, store)) strike(store.city) else line(store.city)
                }
                return@questJournal
            }
            strike(JOURNAL_START)
            if (progress == InfoGatheredStage) {
                line(
                    "$JOURNAL_INTERVIEWS I should head back to Veos and let him know that I've " +
                        "completed my task."
                )
                return@questJournal
            }
            strike(JOURNAL_INTERVIEWS)
            when (progress) {
                ItemsReturnedStage -> line("$JOURNAL_RETURN I should ask him what it is.")
                OrbStage -> line(JOURNAL_ORB)
                else -> {
                    strike(JOURNAL_ORB)
                    if (progress == OrbActivatedStage) {
                        line("$JOURNAL_ACTIVATED I should return to Veos and let him know what happened.")
                    } else {
                        strike(JOURNAL_ACTIVATED)
                        line("$JOURNAL_REVEAL I should talk to him to find out what's going on.")
                    }
                }
            }
        }

    // UNVERIFIED: the completed journal after using exactly one lamp (stages 7 and 9 agree)
    override fun completedLog(player: ProtectedAccess): String =
        completionJournal(player) {
            line(JOURNAL_START)
            line(JOURNAL_INTERVIEWS)
            line(JOURNAL_ORB)
            line(JOURNAL_ACTIVATED)
            line("$JOURNAL_REVEAL The Mysterious Client thanked me for my help and had Veos reward me.")
        }

    private fun stage(player: Player): Int = quest.getQuestStage(player)

    private fun ProtectedAccess.setStage(stage: Int) {
        quest.setQuestStage(this, stage)
    }

    fun talkedTo(player: Player, store: KourendStore): Boolean =
        player.vars[store.talkedVarbit] != 0

    fun veosTopic(player: Player): String? =
        when {
            quest.isQuestCompleted(player) -> LostSomething
            stage(player) > NotStartedStage -> TalkAboutClient
            QuestRequirements.hasCompleted(player, XMarksTheSpotKey) -> AnyQuests
            else -> null
        }

    suspend fun Dialogue.veosPiscariliusQuest() {
        when (stage(player)) {
            NotStartedStage -> offerQuest()
            StartedStage -> clientCheckIn()
            InfoGatheredStage -> {
                chatPlayer(quiz, TalkAboutClient)
                returnInformation()
            }
            ItemsReturnedStage,
            OrbStage -> orbCheckIn()
            OrbActivatedStage,
            RevealStage -> revealClient()
            else -> reclaimRewards()
        }
    }

    private suspend fun Dialogue.offerQuest() {
        chatPlayer(quiz, AnyQuests)
        chatNpc(shifty, "As a matter of fact, ${player.displayName}, I do.")
        chatNpc(
            shifty,
            "I have a client from the mainland who's interested in learning a bit more about " +
                "Kourend. They've asked me to gather some information on the five cities for them.",
        )
        chatNpc(
            shifty,
            "I was just going to do it myself, but as you're quite new around here, this might " +
                "be a good opportunity for you to get to know the kingdom a bit better.",
        )
        chatNpc(shifty, "So what do you say?")
        if (!startQuestPrompt(quest)) {
            // UNVERIFIED: decline chathead animations (wiki transcript)
            chatPlayer(neutral, "I'm busy at the moment, actually. Not now.")
            chatNpc(neutral, "Very well. Do come back if you wish to help out my client.")
            return
        }
        chatPlayer(quiz, "Sounds interesting! How can I help?")
        if (access.invAdd(access.inv, Scroll).failure) {
            // UNVERIFIED: initial handout with no inventory space (quest invariant)
            mesbox("You need a free inventory space to take the enchanted scroll.")
            return
        }
        access.setStage(StartedStage)
        objbox(Scroll, 400, "Veos hands you an enchanted scroll.")
        chatNpc(neutral, "Take this scroll.")
        describeTask()
        chatNpc(
            quiz,
            "That scroll is special. When written on with a particular type of quill, my client " +
                "will see what you're writing without anything being seen on the scroll itself.",
        )
        chatPlayer(quiz, "Wait, wait! I'm not spying for somebody am I?")
        chatNpc(
            shifty,
            "Not exactly... My client simply wishes to keep their 'knowledge gathering' on the down low.",
        )
        chatPlayer(quiz, "That seems fair. Who should I speak to in order to find out more about the cities?")
        chatNpc(
            neutral,
            "There's many a man and woman who could give you the information you need, but " +
                "general store owners in each city will likely be your best bet.",
        )
        chatNpc(neutral, "They should know enough about their cities, and always seem up for a chat.")
        chatPlayer(quiz, "Good call. What about this special quill you mentioned?")
        chatNpc(
            neutral,
            "Simply touching a normal feather onto the paper should synchronise their magical " +
                "ability to work together. You don't need any ink.",
        )
        chatPlayer(quiz, "Right, I'll return to you when I have the information your client needs.")
        chatNpc(shifty, "See you soon.")
    }

    private suspend fun Dialogue.describeTask() {
        chatNpc(
            shifty,
            "My client is interested in the hierarchy and general social organisation of Great " +
                "Kourend. Especially when it comes to how it differs from the mainland.",
        )
    }

    private suspend fun Dialogue.clientCheckIn() {
        // UNVERIFIED: reminder and scroll recovery chathead animations (wiki transcript)
        chatPlayer(quiz, TalkAboutClient)
        val lost =
            choice2(
                "What am I meant to be doing, again?",
                false,
                LostSomething,
                true,
            )
        if (lost) {
            chatPlayer(sad, LostSomething)
            replaceScroll()
            return
        }
        chatPlayer(confused, "What am I meant to be doing, again?")
        describeTask()
        chatNpc(
            quiz,
            "That scroll I given to you is special. When written on with a particular type of " +
                "quill, my client will see what you're writing without anything being seen on the scroll itself.",
        )
        chatNpc(
            neutral,
            "Speak to the general store owners of each city. They should have enough knowledge " +
                "of their own city to pry out of them what you need, and they always seem up for a chat.",
        )
        chatNpc(neutral, "Remember: simply use a feather on the scroll to attune it as a quill.")
        chatPlayer(happy, "Thanks, Veos!")
    }

    private suspend fun Dialogue.replaceScroll() {
        if (player.inv.count(Scroll) > 0) {
            chatNpc(
                laugh,
                "You already have your scroll, ${player.displayName}, I can literally see it " +
                    "peeking out of your backpack...",
            )
            return
        }
        if (access.invAdd(access.inv, Scroll).failure) {
            chatNpc(
                neutral,
                "I'll be happy to provide you with another scroll, ${player.displayName}, though " +
                    "I'm afraid you don't seem to have any room in your backpack! Return to me when you have.",
            )
            return
        }
        // UNVERIFIED: scroll replacement box zoom (wiki transcript)
        objbox(Scroll, 400, "Veos hands you back an enchanted scroll.")
        chatNpc(
            happy,
            "Worry not, ${player.displayName}, I have many of those scrolls. Luckily, due to the " +
                "way it works, you haven't lost any information on it!",
        )
        chatNpc(
            neutral,
            "Remember, if you still need to create a quill, simply attune a feather by using it on the scroll.",
        )
        chatPlayer(happy, "Thanks, Veos!")
    }

    private suspend fun Dialogue.returnInformation() {
        chatPlayer(neutral, "I have gathered information from all of the cities.")
        chatPlayer(
            worried,
            "I could hear a voice, Veos... in my head! As if it whispered in my ear to return to you!",
        )
        chatNpc(shifty, "Yes, I heard it too... They mentioned that your task was complete.")
        if (player.inv.count(Scroll) > 0 || player.inv.count(Quill) > 0) {
            chatNpc(shifty, "Let me take those items off your hands.")
        }
        val scrollHeld = player.inv.count(Scroll) > 0
        val quillHeld = player.inv.count(Quill) > 0
        access.revoke(Scroll)
        access.revoke(Quill)
        val removed = "Veos removes the items he gave you from your backpack."
        when {
            scrollHeld && quillHeld -> doubleobjbox(Scroll, 400, Quill, 400, removed)
            // UNVERIFIED: removal presentation when only one item is carried (wiki transcript)
            scrollHeld -> objbox(Scroll, 400, removed)
            quillHeld -> objbox(Quill, 400, removed)
        }
        chatPlayer(
            angry,
            "That reminds me, Veos! I didn't sign up to this! I wasn't told that my mind would " +
                "be entered. And what about the possibility of severely damaging my hand?",
        )
        chatNpc(
            shifty,
            "If it makes you feel any better, my client sends their apologies. It wasn't " +
                "intentional. Needless to say, something you said provoked emotion...",
        )
        chatNpc(shifty, "Namely...")
        chatNpc(shifty, "The Dark Altar...")
        chatPlayer(
            angry,
            "If I knew mentioning the Dark Altar would upset them so much, I'd have not written " +
                "that bit of information down!",
        )
        chatNpc(
            shifty,
            "Well that's just the thing, ${player.displayName}. My client is pleased you found " +
                "such information. Tell me... Would you be willing to do one last thing for them?",
        )
        access.setStage(ItemsReturnedStage)
        chatPlayer(quiz, "Well, I don't necessarily believe I have much of a choice!")
        chatPlayer(quiz, "What should I do now?")
        chatNpc(shifty, "I'm certainly glad you're able to assist once again.")
        chatNpc(happy, "My client will be most pleased.")
        if (giveOrb()) orbInstructions()
    }

    private suspend fun Dialogue.orbCheckIn() {
        // UNVERIFIED: reminder and orb recovery chathead animations (wiki transcript)
        chatPlayer(quiz, TalkAboutClient)
        val topic =
            choice3(
                "So what exactly is it your client now wants me to do?",
                OrbTopic.Task,
                LostSomething,
                OrbTopic.Lost,
                "Goodbye.",
                OrbTopic.Leave,
            )
        when (topic) {
            OrbTopic.Task -> {
               chatPlayer(quiz, "So what exactly is it your client now wants me to do?")
               val hadOrb = player.inv.count(Orb) > 0
               if (!giveOrb()) return
               if (!hadOrb) {
                   // UNVERIFIED: replacement orb box zoom (wiki transcript)
                   objbox(Orb, 400, "Veos hands you an enchanted orb.")
                   chatNpc(neutral, "Take this orb.")
               }
               orbInstructions()
            }
            OrbTopic.Lost -> {
                chatPlayer(sad, LostSomething)
                replaceOrb()
            }
            OrbTopic.Leave -> chatPlayer(neutral, "Goodbye.")
        }
    }

    private suspend fun Dialogue.orbInstructions() {
        chatNpc(
            shifty,
            "My client requires... another simple task. They assure me that it will be the last. " +
                "Take this orb. You must activate it beside the Dark Altar, north of Arceuus.",
        )
        chatPlayer(quiz, "Can I ask why I would do that?")
        chatNpc(shifty, "It's best you don't.")
        chatPlayer(neutral, "Well, can't argue with that! I'll return when I'm done!")
    }

    private suspend fun Dialogue.giveOrb(): Boolean {
        if (player.inv.count(Orb) == 0 && access.invAdd(access.inv, Orb).failure) {
            // UNVERIFIED: initial orb handout with no inventory space (quest invariant)
            chatNpc(
                neutral,
                "I'll be happy to provide you with another orb, ${player.displayName}, though " +
                    "I'm afraid you don't seem to have any room in your backpack! Return to me when you have room.",
            )
            return false
        }
        if (stage(player) == ItemsReturnedStage) access.setStage(OrbStage)
        return true
    }

    private suspend fun Dialogue.replaceOrb() {
        if (player.inv.count(Orb) > 0) {
            chatNpc(
                laugh,
                "You already have the orb, ${player.displayName}, I can literally see it peeking " +
                    "out of your backpack...",
            )
            return
        }
        if (!giveOrb()) return
        // UNVERIFIED: replacement orb box zoom (wiki transcript)
        objbox(Orb, 400, "Veos hands you another mysterious orb.")
        chatNpc(
            neutral,
            "Please be more careful, ${player.displayName}. Remember to return to me when you " +
                "have used the orb in the area.",
        )
        chatPlayer(happy, "Thanks, Veos!")
    }

    private suspend fun Dialogue.revealClient() {
        chatPlayer(quiz, TalkAboutClient)
        chatPlayer(angry, "Veos, enough is enough! I've suffered through enough. Exploding orbs and burning quills...")
        chatNpc(quiz, "${player.displayName}? What are you talking about?")
        chatPlayer(angry, "You know darn well what I'm talking about!")
        chatNpc(
            quiz,
            "${player.displayName}, I haven't spoken with you since bringing you to Kourend, " +
                "I have no idea what you're on ab--",
        )
        access.setStage(RevealStage)
        val veos = checkNotNull(npc)
        player.npcAnimSpecific(veos, "seq.urn_search_bit".asRSCM())
        chatNpc(worried, "ARGH!")
        player.npcSpotanimSpecific(veos, "spotanim.skeleton_killerwatt_electricshock".asRSCM())
        player.npcAnimSpecific(veos, "seq.human_killerwatt_electricshock".asRSCM())
        chatPlayer(
            worried,
            "Veos, this isn't funny anymore... Are you alright? I did all that your client asked of me...",
        )
        client("Indeed you have.")
        chatPlayer(worried, "Uhm... Veos?")
        client("You have done well. For that, you have my thanks.")
        chatPlayer(angry, "Who are you? What have you done with Veos?")
        client("You need not fear for him. I will ensure no harm<br><col=000080>comes his way.")
        client("As for who I am... Well, that is of no importance.")
        chatPlayer(angry, "I have a right to know!")
        client("Knowledge can be a curse. Sometimes, it is better to<br><col=000080>remain unaware.")
        client(
            "Now, time to release this mind back to consciousness...<br>" +
                "<col=000080>Don't worry, I'll make sure he rewards you. After all,<br>" +
                "<col=000080>you've been very useful to me...",
        )
        if (!quest.completeQuest(access, additionalRewards = completionItems)) {
            // UNVERIFIED: full-inventory reward refusal (quest invariant)
            mesbox("You need three free inventory spaces to receive your rewards.")
            return
        }
        access.revoke(Orb)
    }

    private suspend fun Dialogue.client(text: String) {
        chatNpcSpecific(ClientName, ClientChathead, shifty, "<col=000080>$text</col>")
    }

    private suspend fun Dialogue.reclaimRewards() {
        // UNVERIFIED: reward recovery animations and lamp-only cases (wiki transcript)
        chatPlayer(sad, LostSomething)
        chatNpc(confused, "But I haven't given you anything recently.")
        chatPlayer(neutral, "Yes you did. You gave me a reward for helping your client.")
        chatNpc(confused, "Client? I don't...")
        mesbox("Veos suddenly jumps.")
        chatNpc(
            neutral,
            "Ah I remember now. Apologies friend, my mind isn't what it once was.",
        )
        val memoirs = !player.owns(Memoirs) && !player.owns(BookOfTheDead)
        val unaccounted = (CompleteStage + LampCount - stage(player) - player.ownedCount(Lamp)).coerceAtLeast(0)
        val onGround = if (unaccounted > 0) objRepo.countOwned(Lamp, player, unaccounted) else 0
        val lamps = unaccounted - onGround
        if (!memoirs && lamps == 0) {
            chatNpc(
                neutral,
                "I do remember rewarding you. I'm afraid I don't have anything else for you though.",
            )
            return
        }
        val result = player.invTransaction(access.inv) {
            val into = select(access.inv)
            if (memoirs) add(into, Memoirs.asRSCM(), 1)
            if (lamps > 0) add(into, Lamp.asRSCM(), lamps)
        }
        if (result.failure) {
            chatNpc(neutral, "You don't have enough room in your backpack.")
            return
        }
        chatNpc(happy, "I do have some things for you. Enjoy!")
    }

    fun storeTopic(player: Player, store: KourendStore): String? {
        if (stage(player) != StartedStage || talkedTo(player, store)) {
            return null
        }
        return "Can I ask you about ${store.city}?"
    }

    suspend fun Dialogue.storeInterview(store: KourendStore) {
        if (storeTopic(player, store) == null) {
            return
        }
        when (store) {
            KourendStore.Piscarilius -> leenzInterview()
            KourendStore.Arceuus -> regathInterview()
            KourendStore.Lovakengj -> muntyInterview()
            KourendStore.Shayzien -> jenniferInterview()
            KourendStore.Hosidius -> horaceInterview()
        }
    }

    private fun Dialogue.hasWritingKit(): Boolean {
        if (player.inv.count(Scroll) > 0 && player.inv.count(Quill) > 0) {
            return true
        }
        access.mes(
            "You require the Enchanted Scroll Veos gave you and an Enchanted Quill before " +
                "gathering information from the shopkeepers."
        )
        return false
    }

    private suspend fun Dialogue.interview(
        provides: String,
        toDo: String,
        onProvides: suspend Dialogue.() -> Unit,
        onToDo: suspend Dialogue.() -> Unit,
    ) {
        while (true) {
            if (choice2(provides, true, toDo, false)) {
                onProvides()
            } else {
                onToDo()
                return
            }
        }
    }

    private suspend fun Dialogue.jotDown(store: KourendStore): Boolean {
        if (storeTopic(player, store) == null || !hasWritingKit()) return false
        val last = KourendStore.entries.all { it == store || talkedTo(player, it) }
        VarPlayerIntMapSetter.set(player, store.talkedVarbit, 1)
        if (last) {
            access.setStage(InfoGatheredStage)
            val message = "As you jot down the final information on ${store.city}, you hear a mysterious whisper in your ear."
            access.mes("$message<br>'Return to Veos...'")
            mesbox("$message 'Return to Veos...'")
        } else {
            val note = when (store) {
                KourendStore.Hosidius -> "the information Horace had to say about Hosidius."
                KourendStore.Piscarilius ->
                    "all of the information Leenz had to say about Port Piscarilius... With slightly less poetry."
                else -> "all of the information ${store.keeper} had to say about ${store.city}."
            }
            doubleobjbox(Scroll, 400, Quill, 400, "You jot down $note")
        }
        return true
    }

    // TODO(content): Correct mesanims. The dialogue is from the wiki transcript.
    private suspend fun Dialogue.leenzInterview() {
        chatPlayer(quiz, "Can I ask you about Port Piscarilius?")
        chatNpc(
            happy,
            "If it's Piscarilius information you seek, it's in my brain that you must peek!",
        )
        if (!hasWritingKit()) {
            chatPlayer(
                sad,
                "I'm sorry, I was hoping to write this all down but I don't have the correct " +
                    "equipment! Can you hold that rhyme?",
            )
            chatNpc(
                happy,
                "If there's one thing, that I do best, it's waiting patiently, for my guests!",
            )
            return
        }
        interview(
            "What is it that Port Piscarilius provides for Kourend?",
            "What is there to do in Port Piscarilius?",
            onProvides = {
                chatPlayer(
                    happy,
                    "You're certainly a chirpy woman! What is it that Port Piscarilius provides " +
                        "for Great Kourend?",
                )
                chatNpc(
                    happy,
                    "Within Port Piscarilius, you'll find, great fisherman, traders, pirates and I. " +
                        "All lead, by our ruthless leader, Shauna Piscarilius, none yet to supersede her.",
                )
                chatNpc(
                    happy,
                    "No surprise if you meet her, her tactics are ruthless. Her demeanour renders, " +
                        "all pirates toothless.",
                )
                chatNpc(
                    happy,
                    "Our great shore and trading, have treasures to be found, providing export " +
                        "and fish, in quantities abound.",
                )
            },
            onToDo = {
                chatPlayer(quiz, "What is there to do in Port Piscarilius?")
                chatNpc(
                    happy,
                    "Our shore is brimming, with gold from the sea, the most loyal of our people, " +
                        "are handed the key. We'll let you stand on our shores and collect, the " +
                        "great anglerfish; other only... covet?",
                )
                if (!jotDown(KourendStore.Piscarilius)) return@interview
                chatPlayer(happy, "Hang on a second... that last one didn't rhyme too well!")
                chatNpc(
                    angry,
                    "Listen here pal, you don't mess with people in Port Piscarilius. Do you " +
                        "want happy rhyming Leenz, or angry, gruff and pain-inflicting Leenz?",
                )
                chatPlayer(worried, "Happy rhyming Leenz, please! Thanks for your help!")
                chatNpc(happy, "Anytime, my adventuring friend, enjoy your time in Great Kourend!")
            },
        )
    }

    private suspend fun Dialogue.regathInterview() {
        chatPlayer(quiz, "Can I ask you about Arceuus?")
        chatNpc(
            shifty,
            "This city holds knowledge many would deem unsafe to share. Why should I be so trusting to you?",
        )
        chatPlayer(shifty, "Well, I'm a...")
        chatPlayer(quiz, "Uhm...")
        chatPlayer(
            happy,
            "A journalist! Yes, a journalist from the mainland. I want to let the wider world " +
                "know of how this incredible city works.",
        )
        chatNpc(quiz, "Someone willing to share knowledge of our great city to many others?")
        chatNpc(
            shifty,
            "Very well, then. The rest of the world could certainly do with learning about our great library.",
        )
        if (!hasWritingKit()) {
            chatPlayer(
                sad,
                "I was hoping to write this all down but I don't have the correct equipment! I'll be back in a tick!",
            )
            chatNpc(
                neutral,
                "You're not a very good journalist if you forget your equipment. Very well, then. I'll await your return.",
            )
            return
        }
        interview(
            "So what exactly is it the people Arceuus bring to Great Kourend?",
            "What is there to do in Arceuus?",
            onProvides = {
                chatPlayer(quiz, "So what exactly is it the people Arceuus bring to Great Kourend?")
                chatNpc(
                    neutral,
                    "Arceuus is filled with literary and magical scholars. Lead by the great " +
                        "Trobin Arceuus. As a leader, he assists in pushing the limit of our " +
                        "knowledge surrounding magical abilities, souls and the crafting of runic energy.",
                )
                chatNpc(
                    neutral,
                    "He cares not for petty control, focusing instead on the expansion of knowledge within Great Kourend.",
                )
            },
            onToDo = {
                chatPlayer(quiz, "What is there to do in Arceuus?")
                chatNpc(
                    shifty,
                    "Our library is something to behold, but the millennia of knowledge found " +
                        "there - runic, magical and religious - are but small findings compared to the power of the Dark Altar.",
                )
                chatNpc(
                    shifty,
                    "Through its power, we have great knowledge of life and death. This knowledge could be yours as well.",
                )
                access.say("ARGH!")
                access.anim("seq.urn_search_bit")
                doubleobjbox(
                    Scroll,
                    400,
                    Quill,
                    400,
                    "Your quill and scroll glow, causing a seething pain to run through your hand and arm.",
                )
                chatNpc(shifty, "What is the matter, journalist?")
                chatPlayer(worried, "I... I don't know.")
                chatPlayer(shifty, "I must have caught my finger with the quill. Apologies; please continue.")
                chatNpc(
                    shifty,
                    "Very well. As mentioned, rewards on offer within our city are priceless. " +
                        "The sharing of our magical research is but child's play compared to the knowledge of Blood and Soul runecrafting.",
                )
                if (!jotDown(KourendStore.Arceuus)) return@interview
                chatPlayer(happy, "Thanks for your help!")
                chatNpc(
                    shifty,
                    "You're welcome. Spread the word of this great city with the new knowledge " +
                        "you have gained, and perhaps be more careful with how you hold your scroll in the future...",
                )
            },
        )
    }

    private suspend fun Dialogue.muntyInterview() {
        chatPlayer(quiz, "Can I ask you about Lovakengj?")
        chatNpc(
            happy,
            "Why I'd be happy to have a chat! I do enjoy talking about this great city of ours.",
        )
        if (!hasWritingKit()) {
            chatPlayer(
                sad,
                "Oh dear, excuse me, I was hoping to write this all down but I don't have the " +
                    "correct equipment! I'll be back in a tick!",
            )
            chatNpc(happy, "Very well, I look forward to chatting with you!")
            return
        }
        interview(
            "What is it that Lovakengj provides for Great Kourend?",
            "What is there to do in Lovakengj?",
            onProvides = {
                chatPlayer(quiz, "What is it that Lovakengj provides for Great Kourend?")
                chatNpc(
                    happy,
                    "Lovakengj is filled with incredibly skilled blacksmiths. Under the leadership " +
                        "of Vulcana Lovakengj, our intelligent material saving skills make us the finest blacksmiths in the land.",
                )
                chatNpc(
                    happy,
                    "Armours, weaponry, tools and structures - our city supplies Kourend with all " +
                        "of these to the finest standards known to Dwarf and Human alike.",
                )
            },
            onToDo = {
                chatPlayer(quiz, "What is there to do in Lovakengj?")
                chatNpc(
                    neutral,
                    "Well creating dynamite and mining in the sulphur mine isn't a pretty job, but someone has to do it!",
                )
                chatNpc(
                    happy,
                    "We also make the armour worn by the very soldiers of the Shayzien Army here, not to mention the Blast Mine.",
                )
                chatNpc(happy, "The rewards able to be reaped in our city are nothing to be scoffed at!")
                if (!jotDown(KourendStore.Lovakengj)) return@interview
                chatPlayer(happy, "Thanks for your help!")
                chatNpc(happy, "Anytime! Come back soon!")
            },
        )
    }

    private suspend fun Dialogue.jenniferInterview() {
        chatPlayer(quiz, "Can I ask you about Shayzien?")
        chatNpc(
            happy,
            "Well I could give you some info if that's all yer wantin'. Gets lonely in 'ere " +
                "while me mates are out there fightin' the good war!",
        )
        if (!hasWritingKit()) {
            chatPlayer(
                sad,
                "Apologies, I was hoping to write this all down but I don't have the correct equipment!",
            )
            chatNpc(
                laugh,
                "Well ye canne remember everything I 'ave to say about this wee 'ouse without " +
                    "that, can you? Come back when yer 'ead's not all fried!",
            )
            return
        }
        interview(
            "What is it that Shayzien provides for Great Kourend?",
            "What is there to do in Shayzien?",
            onProvides = {
                chatPlayer(quiz, "What is it that Shayzien provides for Great Kourend?")
                chatNpc(
                    happy,
                    "Phwoar, what don' we do? This place is filled with officers and the like. " +
                        "Lead by our rig'rous leader Shiro Shayzien, 'e ensures ultimate justice and safety for the entirety of Great Kourend.",
                )
                chatNpc(
                    neutral,
                    "Our soldiers fight off the constant threat of the lizardman, while our " +
                        "'ighly trained medics 'eal them from battle. Strict in combat trainin' " +
                        "and discipline. Law, order and defence. These are the words we live by!",
                )
            },
            onToDo = {
                chatPlayer(quiz, "What is there to do in Shayzien?")
                chatNpc(
                    happy,
                    "It ain't all pretty 'ere, but if you 'elp our soldiers and tackle some organised " +
                        "crime... you'll soon find that the spoils o' war are grand.",
                )
                if (!jotDown(KourendStore.Shayzien)) return@interview
                chatPlayer(happy, "Thanks for your help!")
                chatNpc(happy, "That's alright petal, you go'un and have fun.")
            },
        )
    }

    private suspend fun Dialogue.horaceInterview() {
        chatPlayer(quiz, "Can I ask you about Hosidius?")
        chatNpc(
            happy,
            "Well, well my friend! I've lived in this great and glorious city all of my life. " +
                "I'd be happy to share with you anything you'd like to know!",
        )
        if (!hasWritingKit()) {
            chatPlayer(
                sad,
                "Oh dear, I'm sorry. I was hoping to write this all down but I don't have the " +
                    "correct equipment! Can you hold that thought?",
            )
            chatNpc(happy, "Absolutely. I'm always up for a chat with any of my new patrons!")
            return
        }
        interview(
            "What is it that Hosidius provides for Great Kourend?",
            "What is there to do in Hosidius?",
            onProvides = {
                chatPlayer(quiz, "What is it that Hosidius provides for Great Kourend?")
                chatNpc(
                    happy,
                    "Hosidius is filled with keen and skilled farmers alike! Lead by the incredibly " +
                        "efficient Kandur Hosidius, his intelligent resourcefulness ensures optimal agricultural production.",
                )
                chatNpc(
                    happy,
                    "Our fields stretch as far as the eye can see. With incredible teamwork and " +
                        "group efforts, the ability to provide Great Kourend's people with food " +
                        "and herbal supplies is quite literally the fruits of our labour.",
                )
            },
            onToDo = {
                chatPlayer(quiz, "What is there to do in Hosidius?")
                chatNpc(
                    happy,
                    "Our personal kitchens and farming patches are lovely. That being said, the " +
                        "real gems of Hosidius are the vinery and Tithe farm. Both are world class!",
                )
                if (!jotDown(KourendStore.Hosidius)) return@interview
                chatPlayer(happy, "Thanks for your help, Horace!")
                chatNpc(happy, "Anytime, friend! Feel free to pop along if you ever need any wares!")
            },
        )
    }

    private suspend fun ProtectedAccess.attuneQuill(feather: String, featherSlot: Int, scrollSlot: Int) {
        if (stage(player) != StartedStage) {
            mes("Nothing interesting happens.")
            return
        }
        val selectedFeather = inv[featherSlot] ?: return
        if (selectedFeather.id != feather.asRSCM() || inv[scrollSlot]?.id != Scroll.asRSCM()) return
        if (player.owns(Quill)) {
            startDialogue {
                // UNVERIFIED: duplicate-quill presentation when the quill is stored elsewhere
                if (inv.count(Quill) == 0) {
                    mesbox("You already have an enchanted quill. Retrieve it before making another.")
                } else {
                    objbox(
                        Quill,
                        "You already have an Enchanted quill in your backpack. There's no need to make another.",
                    )
                }
            }
            return
        }
        val swapped =
            if (selectedFeather.count == 1) invReplaceSlot(inv, featherSlot, 1, quillType)
            else invReplace(inv, featherSlot, 1, quillType)
        if (swapped.failure) {
            // UNVERIFIED: attunement refusal with a full backpack (quest invariant)
            mes("You need a free inventory space to make the enchanted quill.")
            return
        }
        startDialogue {
            doubleobjbox(
                Scroll,
                400,
                Quill,
                400,
                "You attune the feather to the enchanted scroll, creating an enchanted quill.",
            )
        }
    }

    private suspend fun ProtectedAccess.activateOrb(slot: Int) {
        if (stage(player) != OrbStage) {
            mes("Nothing interesting happens.")
            return
        }
        if (!nearDarkAltar(player.coords)) {
            startDialogue {
                // UNVERIFIED: out-of-range box model and zoom (wiki transcript)
                objbox(Orb, 400, "The orb doesn't seem to respond here. Try moving closer to the Dark Altar.")
            }
            return
        }
        if (inv[slot]?.id != Orb.asRSCM()) return
        anim("seq.wanted_crystal_ball_scan")
        spotanim("spotanim.wanted_crystal_ball_scan_spotanim", height = 92)
        soundSynth("synth.wanted_scan")
        delay(2)
        if (stage(player) != OrbStage || !nearDarkAltar(player.coords) || inv[slot]?.id != Orb.asRSCM()) return
        if (invReplaceSlot(inv, slot, 1, glassType).failure) return
        setStage(OrbActivatedStage)
        say("Argh!")
        soundSynth("synth.glass_break")
        mes("You hear a whisper in your ear.<br>'Return... to Veos. My thanks...'")
        startDialogue {
            objbox(BrokenGlass, 400, "The orb shatters after being held in the air.")
            mesbox("You hear a whisper in your ear. <col=000080>'Return... to Veos. My thanks...'</col>")
            chatPlayer(angry, "I really wish I would be warned about these things earlier...")
        }
    }

    private suspend fun ProtectedAccess.rubLamp(slot: Int) {
        if (stage(player) !in CompleteStage until CompleteStage + LampCount) return
        withLampSkill("Choose the stat you wish to be advanced!") { stat ->
            val progress = stage(player)
            if (progress !in CompleteStage until CompleteStage + LampCount) return@withLampSkill
            if (invDel(inv, Lamp, slot = slot).failure) return@withLampSkill
            VarPlayerIntMapSetter.set(player, PROGRESS, progress + 1)
            val gained = "%,d".format(Locale.US, statAdvance(stat, LampXp))
            val skill = checkNotNull(ServerCacheManager.getStats(stat)).displayName
                .replaceFirstChar { it.uppercase() }
            soundSynth("synth.found_gem")
            mesbox(
                "<col=0000ff>Your wish has been granted!</col><br>" +
                    "You have been awarded $gained $skill experience!"
            )
        }
    }

    private fun ProtectedAccess.revoke(obj: String) {
        val held = inv.count(obj)
        if (held > 0) invDel(inv, obj, held, strict = false)
        for (name in STORED_INVS) {
            val storage = player.invMap[name] ?: continue
            val count = storage.count(obj)
            if (count > 0) invDel(storage, obj, count, strict = false)
        }
    }

    private fun Player.owns(obj: String): Boolean = ownedCount(obj) > 0 || objRepo.containsOwned(obj, this)

    private fun Player.ownedCount(obj: String): Int =
        inv.count(obj) + worn.count(obj) + STORED_INVS.sumOf { invMap[it]?.count(obj) ?: 0 }

    private fun nearDarkAltar(coords: CoordGrid): Boolean =
        coords.level == DarkAltar.level &&
            abs(coords.x - DarkAltar.x) <= DarkAltarRadius &&
            abs(coords.z - DarkAltar.z) <= DarkAltarRadius

    private enum class OrbTopic {
        Task,
        Lost,
        Leave,
    }

    private companion object {
        private const val QuestKey = "quest_clientofkourend"
        private const val XMarksTheSpotKey = "quest_xmarksthespot"
        private const val PROGRESS = "varbit.veos_progress"

        private const val JOURNAL_SCROLL =
            "To gather the information, Veos gave me an Enchanted Scroll and taught me how to " +
                "make an Enchanted Quill. Veos suggested I gather the information by talking to " +
                "the General Store Owners of each city."
        private const val JOURNAL_START =
            "I agreed to help Veos and his Mysterious Client gather information on the five cities " +
                "of Great Kourend. $JOURNAL_SCROLL"
        private const val JOURNAL_INTERVIEWS =
            "I spoke to all of the General Store Owners. While speaking with the Arceuus Store " +
                "Owner, the Dark Altar was mentioned. The mention of this caused the Enchanted " +
                "Quill to glow and damage my hand."
        private const val JOURNAL_RETURN =
            "I returned to Veos who informed me that his Mysterious Client had another task for me."
        private const val JOURNAL_ORB =
            "$JOURNAL_RETURN Veos gave me a Mysterious Orb and asked me to activate it next to the Dark Altar."
        private const val JOURNAL_ACTIVATED =
            "I activated the Mysterious Orb near the Dark Altar and it exploded with power."
        private const val JOURNAL_REVEAL =
            "I returned to Veos to let him know what had happened but he had no memory of the " +
                "previous events. Suddenly, his eyes glowed red and his body was taken over by " +
                "his Mysterious Client."

        private const val NotStartedStage = 0
        private const val StartedStage = 1
        private const val InfoGatheredStage = 2
        private const val ItemsReturnedStage = 3
        private const val OrbStage = 4
        private const val OrbActivatedStage = 5
        private const val RevealStage = 6
        private const val CompleteStage = 7

        private const val Scroll = "obj.veos_scroll"
        private const val Quill = "obj.veos_quill"
        private const val Orb = "obj.veos_orb"
        private const val Lamp = "obj.veos_lamp"
        private const val Memoirs = "obj.veos_kharedsts_memoirs"
        private const val BookOfTheDead = "obj.book_of_the_dead"
        private const val BrokenGlass = "obj.broken_glass"
        private val STORED_INVS = listOf("inv.bank", "inv.gravestone", "inv.death_permanent")

        // UNVERIFIED: coloured feather attunement presentation (wiki description)
        private val Feathers =
            listOf(
                "obj.feather",
                "obj.hunting_stripy_bird_feather",
                "obj.hunting_jungle_feather",
                "obj.hunting_polar_feather",
                "obj.hunting_desert_feather",
                "obj.hunting_woodland_feather",
                "obj.hunting_eagle_feather",
            )

        private const val AnyQuests = "Have you got any quests for me?"
        private const val TalkAboutClient = "Let's talk about your client..."
        private const val LostSomething = "I've lost something you've given me."

        private const val ClientName = "Veos' Client"
        private const val ClientChathead = "npc.veos_controlled"

        private const val LampCount = 2
        private const val LampXp = 500.0

        // UNVERIFIED: exact activation boundary (wiki description)
        private val DarkAltar = CoordGrid(1716, 3883, 0)
        private const val DarkAltarRadius = 10
    }
}
