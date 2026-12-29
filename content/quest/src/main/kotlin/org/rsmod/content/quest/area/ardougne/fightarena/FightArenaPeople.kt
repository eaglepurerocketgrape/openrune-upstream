package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.NpcServerType
import jakarta.inject.Inject
import org.rsmod.api.invtx.add
import org.rsmod.api.invtx.delete
import org.rsmod.api.invtx.invTransaction
import org.rsmod.api.invtx.select
import org.rsmod.api.npc.interact.AiPlayerInteractions
import org.rsmod.api.npc.opPlayer2
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.output.npcAnimSpecific
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.api.script.onOpNpc1
import org.rsmod.api.script.onOpNpcU
import org.rsmod.api.table.QuestRow
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.ARMOUR_TAKEN
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.BEER_PRICE
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.BOUNCER_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.CELL_KEYS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.COINS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.HAS_KEYS
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.HEAD_GUARD_BRIEFED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.IN_CUSTODY
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KEY_PRICE
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHALI_BREW
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHAZARD_FIGHT
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OGRE_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SAMMY_FREED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.STARTED
import org.rsmod.content.quest.manager.QuestProgressState
import org.rsmod.content.quest.manager.menu
import org.rsmod.content.quest.manager.startQuestPrompt
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

// TODO(content): Correct mesanims. The dialogue is from the wiki transcript.
class FightArenaPeople
@Inject
constructor(
    private val quest: FightArenaQuest,
    private val scenes: FightArenaScenes,
    private val aiInteractions: AiPlayerInteractions,
    private val objRepo: ObjRepository,
) : PluginScript() {

    override fun ScriptContext.startup() {
        for (name in GUARDS + TALK_NPCS) {
            check(npcType(name).actions.getOpOrNull(0) == "Talk-to") { "$name cannot be talked to" }
        }
        for (name in FIGHTERS) {
            check(npcType(name).actions.getOpOrNull(1) == "Attack") { "$name cannot be fought" }
        }
        val brew =
            ServerCacheManager.getItem(KHALI_BREW.asRSCM(RSCMType.OBJ))
                ?: error("Missing obj: $KHALI_BREW")
        onOpNpcU(npcType(HEAD_GUARD), brew) { giveBrew(it.npc) }

        onOpNpc1(LADY_SERVIL) { startDialogue(it.npc) { ladyServil() } }
        onOpNpc1(SAMMY) { startDialogue(it.npc) { sammy() } }
        onOpNpc1(HEAD_GUARD) { startDialogue(it.npc) { headGuard() } }
        onOpNpc1(LAZY_GUARD) { startDialogue(it.npc) { lazyGuard() } }
        for (guard in GUARDS) {
            onOpNpc1(guard) { startDialogue(it.npc) { guard(it.npc) } }
        }
        onOpNpc1(DOOR_GUARD_WEST) { startDialogue(it.npc) { doorGuard() } }
        onOpNpc1(DOOR_GUARD_EAST) { startDialogue(it.npc) { doorGuard() } }
        onOpNpc1(BARMAN) { startDialogue(it.npc) { barman() } }
        onOpNpc1(HENGRAD) { startDialogue(it.npc) { hengrad() } }
        onOpNpc1(SPECTATOR) { startDialogue(it.npc) { spectator() } }
        onOpNpc1(JOE) { startDialogue(it.npc) { prisoner("Kelvin", KELVIN) } }
        onOpNpc1(KELVIN) { startDialogue(it.npc) { prisoner("Joe", JOE) } }
        onOpNpc1(SLAVE) { startDialogue(it.npc) { slave() } }
        onOpNpc1(SLAVE_TWO) { startDialogue(it.npc) { slave() } }
    }

    private fun npcType(name: String): NpcServerType =
        ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC)) ?: error("Missing npc: $name")

    private suspend fun ProtectedAccess.giveBrew(npc: Npc) {
        if (!canTakeBrew(player)) {
            mes("Nothing interesting happens.")
            return
        }
        startDialogue(npc) { headGuardBrew() }
    }

    private fun canTakeBrew(player: Player): Boolean =
        player.wearingKhazardArmour &&
            quest.stage(player) == HEAD_GUARD_BRIEFED &&
            player.inv.count(KHALI_BREW) > 0

    private val Dialogue.stage: Int
        get() = quest.stage(player)

    private val Dialogue.disguised: Boolean
        get() = player.wearingKhazardArmour

    /* Lady Servil */

    private suspend fun Dialogue.ladyServil() {
        when (quest.quest.questState(player)) {
            QuestProgressState.NOT_STARTED -> ladyServilStart()
            QuestProgressState.FINISHED -> ladyServilAfter()
            QuestProgressState.IN_PROGRESS ->
                when (stage) {
                    STARTED -> ladyServilStarted()
                    ARMOUR_TAKEN -> ladyServilArmour()
                    HEAD_GUARD_BRIEFED,
                    HAS_KEYS -> ladyServilInside()
                    in SAMMY_FREED until KHAZARD_FIGHT -> ladyServilFreedSammy()
                    else -> ladyServilReward()
                }
        }
    }

    private suspend fun Dialogue.ladyServilStart() {
        chatPlayer(neutral, "Hi there. Looks like you're in some trouble.")
        chatNpc(
            sad,
            "The cart? That's the least of my problems. I've got to find my family...",
        )
        val recommended = QuestRow.getRow(quest.quest.rowID).recommendedCombat ?: 0
        if (player.combatLevel < recommended) {
            mesbox(
                "Before starting this quest, be aware that your combat level is lower than the " +
                    "recommended level of $recommended."
            )
        }
        if (!startQuestPrompt(quest.quest)) {
            chatPlayer(neutral, "Well I hope it works out. Good luck.")
            return
        }
        chatPlayer(quiz, "Your family? Can I help?")
        chatNpc(sad, "You'd be willing to?")
        chatPlayer(neutral, "Of course. Tell me what happened.")
        chatNpc(
            sad,
            "Well, I'm Lady Servil. I was travelling to Ardougne with my husband, Justin, and " +
                "son, Sammy, when our cart broke on some rocks.",
        )
        chatNpc(
            sad,
            "Some of General Khazard's men spotted us and offered to help, but they demanded " +
                "my husband and son fight in their arena first! We said no, but they took them " +
                "anyway!",
        )
        chatPlayer(quiz, "General Khazard?")
        chatNpc(
            sad,
            "He's a menace! This entire area is under the control of him and his mercenary " +
                "group, the Khazard Army. They prey on the weak and vulnerable, making them " +
                "fight in that arena of theirs, all for entertainment!",
        )
        chatPlayer(shocked, "That's horrible! How are they able to get away with it?")
        chatNpc(
            sad,
            "The authorities don't care. Khazard's men just pay them off if they ever come to " +
                "investigate.",
        )
        quest.quest.setQuestStage(access, STARTED)
        chatPlayer(
            neutral,
            "Well they won't stop me. I'm going to try my best to find your family.",
        )
        chatNpc(
            sad,
            "Thank you. They'll be somewhere inside the arena. I'll be waiting here for you.",
        )
    }

    private suspend fun Dialogue.ladyServilStarted() {
        chatNpc(
            sad,
            "Adventurer, please... bring back my family. They'll be somewhere inside the arena.",
        )
        chatPlayer(neutral, "Don't worry, I'll find them.")
    }

    private suspend fun Dialogue.ladyServilArmour() {
        chatPlayer(neutral, "Hello Lady Servil.")
        chatNpc(quiz, "Have you had any luck with freeing my family?")
        chatPlayer(
            neutral,
            "I've managed to get a guard's uniform, hopefully I can infiltrate the arena.",
        )
        chatNpc(sad, "Please hurry.")
    }

    private suspend fun Dialogue.ladyServilInside() {
        chatPlayer(neutral, "Lady Servil, I have managed to infiltrate General Khazard's arena.")
        chatNpc(quiz, "And my family?")
        chatPlayer(neutral, "I'm working on it.")
        chatNpc(sad, "Please hurry.")
    }

    private suspend fun Dialogue.ladyServilFreedSammy() {
        chatPlayer(neutral, "Lady Servil, I freed your son, but he went to help your husband.")
        chatNpc(shocked, "No! Please, you have to help them!")
    }

    private suspend fun Dialogue.ladyServilReward() {
        chatPlayer(neutral, "Lady Servil.")
        chatNpc(shocked, "You're alive! I feared General Khazard would have killed you!")
        if (player.arenaKhazardBeaten) {
            chatPlayer(neutral, "He tried, but I was able to defeat him.")
            chatNpc(shocked, "You killed General Khazard?")
            chatPlayer(
                neutral,
                "I thought I had at first, but it seems he is not that easy to kill.",
            )
            chatNpc(neutral, "Well, at least you're alive.")
        } else {
            chatPlayer(neutral, "He tried, but I escaped.")
            chatNpc(
                happy,
                "Thank goodness. I'd have never forgiven myself if you'd have died saving my " +
                    "family.",
            )
        }
        chatNpc(
            happy,
            "Now, you'll be pleased to know that my son and husband are safe and recovering at " +
                "home. Without you they would certainly be dead. Thank you, for everything.",
        )
        chatPlayer(happy, "It's not a problem.")
        chatNpc(happy, "Please, take this payment. It's the least you deserve.")
        if (!quest.finish(access)) {
            // UNVERIFIED: the refusal when the coins do not fit (wiki description)
            chatNpc(
                sad,
                "Oh dear, you don't have room for your payment. Make some space in your pack and " +
                    "come back to me.",
            )
        }
    }

    private suspend fun Dialogue.ladyServilAfter() {
        chatPlayer(neutral, "Hello, Lady Servil.")
        chatNpc(
            happy,
            "Hello there. My husband and son are resting while I wait for the cart fixer.",
        )
        chatPlayer(neutral, "Well I hope it doesn't take too long.")
        chatNpc(happy, "I'm sure it won't. Thanks again for everything.")
    }

    /* Sammy, in his cell */

    private suspend fun Dialogue.sammy() {
        if (stage >= SAMMY_FREED) {
            return
        }
        if (stage == HAS_KEYS && player.inv.count(CELL_KEYS) > 0) {
            with(scenes) { access.freeSammyWithDialogue() }
            return
        }
        if (!player.arenaMetSammy) {
            chatPlayer(quiz, "Hello. Are you Sammy?")
            chatNpc(worried, "Please... don't hurt me.")
            chatPlayer(
                neutral,
                "Don't worry, I'm here to help. Where do they keep the keys?",
            )
            chatNpc(neutral, "The Head Guard has them. He's the one with the big sword.")
            player.arenaMetSammy = true
            chatPlayer(neutral, "Don't lose heart, I'll be back.")
            return
        }
        chatPlayer(neutral, "Hello, Sammy.")
        chatNpc(quiz, "Hello. Do you have the keys?")
        chatPlayer(sad, "Not yet.")
        chatNpc(
            neutral,
            "Please hurry. The Head Guard has them. He's the one with the big sword.",
        )
    }

    /* The guards */

    private suspend fun Dialogue.headGuard() {
        if (!disguised || stage < ARMOUR_TAKEN) {
            if (stage >= HAS_KEYS) {
                chatNpc(
                    drunk,
                    "Thish areash resh... restricted! We don't like strangersh... 'specially " +
                        "ones who sway. Oooh!",
                )
            } else {
                chatNpc(angry, "This area is restricted. Leave now!")
            }
            return
        }
        when {
            stage >= HAS_KEYS -> headGuardDrunk()
            stage >= HEAD_GUARD_BRIEFED && player.inv.count(KHALI_BREW) > 0 -> {
                chatPlayer(neutral, "Hello again.")
                chatNpc(
                    bored,
                    "What a boring day. You'd think the slaves would be more entertaining.",
                )
                headGuardBrew()
            }
            stage >= HEAD_GUARD_BRIEFED -> {
                chatPlayer(neutral, "Hello again.")
                chatNpc(
                    bored,
                    "What a boring day. You'd think the slaves would be more entertaining.",
                )
                chatPlayer(quiz, "Not long now until you get a break though, right?")
                chatNpc(
                    happy,
                    "Too right! Then it's straight to the bar for a nice Khali brew.",
                )
            }
            else -> headGuardFirstTalk()
        }
    }

    private suspend fun Dialogue.headGuardFirstTalk() {
        chatPlayer(happy, "Long live General Khazard!")
        chatNpc(confused, "Er... yes... quite right. Did you need something?")
        chatPlayer(happy, "Just checking if you have any orders for me.")
        chatNpc(
            bored,
            "Not right now. Things are all very boring at the moment. What I'd give to be over " +
                "at the bar having a nice Khali brew...",
        )
        chatPlayer(happy, "Khali brew? Can't say I've ever had one.")
        quest.advanceTo(access, HEAD_GUARD_BRIEFED)
        chatNpc(
            happy,
            "Oh, nothing beats them! Mind you, don't make the mistake of having too many. Last " +
                "time I did, I ended up falling straight to sleep.",
        )
        chatPlayer(happy, "Good to know, thanks.")
    }

    private suspend fun Dialogue.headGuardBrew() {
        chatPlayer(quiz, "Do you still fancy a drink?")
        chatNpc(quiz, "I really shouldn't...")
        chatPlayer(quiz, "Are you sure?")
        chatNpc(neutral, "Oh... okay then, but just the one.")
        access.objbox(
            KHALI_BREW,
            zoom = 400,
            text =
                "You hand a bottle of Khali brew to the Head Guard and he quickly drinks it all.",
            afterLog = {
                npc?.let { player.npcAnimSpecific(it, "seq.human_eat".asRSCM(RSCMType.SEQ)) }
                access.soundSynth("synth.liquid")
            },
        )
        chatNpc(drunk, "That is some gooood stuff... yeah... wooh, yeah!")
        chatPlayer(quiz, "Are you alright?")
        chatNpc(drunk, "Yeesshh! Oooh, maybe I sshould relax for a while.")
        chatPlayer(happy, "Good idea. I'll look after the prisoners.")
        chatNpc(
            drunk,
            "Yeesh... that shounds reasonable. Here, take the keysch. Any trouble, you give... " +
                "you give 'em a good beating.",
        )
        // The brew leaves and the keys arrive in one transaction, so a failed swap moves nothing.
        if (!canTakeBrew(player) || !exchange(coins = 0, take = KHALI_BREW, give = CELL_KEYS)) {
            // UNVERIFIED: the refusal when the brew, disguise or stage is gone before the exchange
            // (guess)
            access.mes("You no longer have the Khali brew.")
            return
        }
        quest.advanceTo(access, HAS_KEYS)
        objbox(CELL_KEYS, "The Head Guard gives you some keys.")
        chatPlayer(happy, "Don't worry, I'll keep them in line.")
    }

    private fun Dialogue.exchange(
        coins: Int,
        take: String?,
        give: String,
        commit: Boolean = true,
    ): Boolean {
        val transaction =
            player.invTransaction(player.inv, autoCommit = false) {
                val target = select(player.inv)
                if (coins > 0) delete(target, COINS.asRSCM(RSCMType.OBJ), coins)
                if (take != null) delete(target, take.asRSCM(RSCMType.OBJ), count = 1)
                add(target, give.asRSCM(RSCMType.OBJ), count = 1)
            }
        if (transaction.failure) return false
        if (commit) transaction.commitAll()
        return true
    }

    private suspend fun Dialogue.headGuardDrunk() {
        chatPlayer(neutral, if (needsSpareKeys()) "Hi, er... I lost the keys." else "Hello there.")
        if (!needsSpareKeys()) {
            chatNpc(
                drunk,
                "Pleash... leave me alone. Did the walls always shway soooo much?",
            )
            return
        }
        chatNpc(
            drunk,
            "What? You're foolish... and I'm all drunk. Here... takes my shpare shh... set!",
        )
        if (!needsSpareKeys()) return
        access.invAddOrDrop(objRepo, CELL_KEYS)
        objbox(CELL_KEYS, "The Head Guard gives you some keys.")
    }

    private fun Dialogue.needsSpareKeys(): Boolean =
        stage == HAS_KEYS &&
            player.inv.count(CELL_KEYS) == 0 &&
            // A spare set still on the floor is not handed out twice.
            !objRepo.containsOwned(CELL_KEYS, player)

    private suspend fun Dialogue.lazyGuard() {
        chatPlayer(neutral, "Hello.")
        if (stage < ARMOUR_TAKEN) {
            chatNpc(quiz, "Can I help you?")
            chatPlayer(neutral, "I'm not sure.")
            chatNpc(
                neutral,
                "Well I'm off-duty right now, so why don't you go and bother someone else.",
            )
            return
        }
        chatNpc(angry, "Despicable thieving scum!")
        chatPlayer(quiz, "What happened?")
        if (disguised) {
            chatNpc(angry, "Someone came in and stole my armour!")
            chatPlayer(shocked, "Oh no! I'll let you know if I see anyone suspicious...")
        } else {
            chatNpc(angry, "None of your business. Clear off!")
        }
    }

    private suspend fun Dialogue.guard(npc: Npc) {
        if (stage >= BOUNCER_DEFEATED) {
            chatPlayer(neutral, "Hello.")
            chatNpc(angry, "You! You're the one who killed Bouncer.")
            npc.say("Die you monster!")
            npc.opPlayer2(player, aiInteractions)
            return
        }
        chatPlayer(neutral, "Hello.")
        if (!disguised) {
            chatNpc(angry, "What are you doing here? Leave at once!")
            return
        }
        when (access.random.of(4)) {
            0 -> chatNpc(neutral, "There should be some good fights today.")
            1 -> chatNpc(angry, "Keep an eye out for anything suspicious.")
            2 -> chatNpc(neutral, "I think I'll head to the bar on my next break.")
            else -> chatNpc(bored, "Don't bother me while I'm on duty.")
        }
    }

    private suspend fun Dialogue.doorGuard() {
        chatPlayer(neutral, "Hello.")
        val state = quest.quest.questState(player)
        if (state == QuestProgressState.FINISHED && !quest.canReturnToArena(player)) {
            val them =
                when (player.appearance.subjectPronoun()) {
                    "He" -> "him"
                    "She" -> "her"
                    else -> "them"
                }
            chatNpc(
                angry,
                "You're $them! The one who murdered the General's pet. Leave this place at once!",
            )
            return
        }
        if (state == QuestProgressState.NOT_STARTED && !disguised) {
            chatNpc(angry, "What do you want?")
            chatPlayer(quiz, "Can I go in there?")
            chatNpc(
                angry,
                "Of course not! You have to be one of us, and you're clearly not. Now get out of " +
                    "here.",
            )
            return
        }
        if (quest.canReturnToArena(player)) {
            chatNpc(neutral, "So you're back for more are you? General Khazard will be pleased.")
            when {
                stage == OGRE_DEFEATED -> with(scenes) { access.returnToArena() }
                stage == IN_CUSTODY && !player.arenaScorpionIntro ->
                    with(scenes) { access.sendToCell() }
                choice2("Yes.", true, "No.", false, title = "Return to the arena?") ->
                    with(scenes) { access.returnToArena() }
            }
            return
        }
        if (disguised) {
            chatNpc(quiz, "Are you new? I've never seen you around here before.")
            chatPlayer(happy, "You could say that. Long live General Khazard!")
            chatNpc(neutral, "Er... yeah...")
        } else {
            // UNVERIFIED: the door guard's reply to a player without the armour (guess)
            chatNpc(
                angry,
                "Oi! You can't come in here. This place is for Khazard guards only. Clear off!",
            )
        }
    }

    /* Barman, Hengrad and the rest */

    private suspend fun Dialogue.barman() {
        chatPlayer(neutral, "Hello.")
        chatNpc(happy, "Hi, what can I get you? We have a range of quality brews.")
        while (true) {
            val options = buildList {
                add("I'll have a beer please." to Drink.Beer)
                if (stage >= HEAD_GUARD_BRIEFED) add("I'd like a Khali Brew please." to Drink.Brew)
                add("Got any news?" to Drink.News)
                add("I'm good, thanks." to Drink.Nothing)
            }
            when (menu(options)) {
                Drink.Beer -> {
                    chatPlayer(neutral, "I'll have a beer please.")
                    buyBeer()
                    return
                }
                Drink.Brew -> {
                    chatPlayer(happy, "I'd like a Khali Brew please.")
                    buyBrew()
                    return
                }
                Drink.News -> {
                    chatPlayer(quiz, "Got any news?")
                    chatNpc(
                        neutral,
                        "Not really, but if you want to see some action, keep an eye on the " +
                            "arena. I've seen some grand battles in my time. Ogres, goblins and " +
                            "even dragons have fought there.",
                    )
                    chatNpc(neutral, "Now, can I get you something?")
                }
                Drink.Nothing -> {
                    chatPlayer(neutral, "I'm good, thanks.")
                    return
                }
            }
        }
    }

    private suspend fun Dialogue.buyBrew() {
        if (player.inv.count(COINS) < KEY_PRICE) {
            chatNpc(neutral, "That'll be five gold coins please.")
            chatPlayer(sad, "Oh, I don't have enough money with me.")
            return
        }
        // Paying may empty the coin slot, so exactly one slot's worth of room is needed in all.
        if (!exchange(KEY_PRICE, take = null, give = KHALI_BREW, commit = false)) {
            chatNpc(neutral, "That'll be five gold coins please.")
            chatPlayer(sad, "Oh, I don't have enough room for one.")
            return
        }
        chatNpc(
            neutral,
            "That'll be five coins. I suggest lying down before you drink it. " +
                "That way you have less distance to collapse.",
        )
        // UNVERIFIED: a purchase that no longer fits after the price line moves nothing (guess)
        if (!exchange(KEY_PRICE, take = null, give = KHALI_BREW)) {
            refusePurchase(KEY_PRICE)
            return
        }
        objbox(KHALI_BREW, "The barman gives you a Khali brew in exchange for five coins.")
    }

    private suspend fun Dialogue.buyBeer() {
        chatNpc(neutral, "That'll be two coins.")
        if (!exchange(BEER_PRICE, take = null, give = BEER)) {
            refusePurchase(BEER_PRICE)
            return
        }
        objbox(BEER, "The barman gives you a beer in exchange for two coins.")
    }

    private suspend fun Dialogue.refusePurchase(price: Int) {
        if (player.inv.count(COINS) < price) {
            chatPlayer(sad, "Oh, I don't have enough money with me.")
        } else {
            chatPlayer(sad, "Oh, I don't have enough room for one.")
        }
    }

    private suspend fun Dialogue.hengrad() {
        if (stage == IN_CUSTODY && !player.arenaScorpionIntro) {
            with(scenes) {
                hengradJailTalk()
                access.backToArena()
            }
            return
        }
        chatPlayer(neutral, if (stage >= IN_CUSTODY) "Hello again." else "Hello there.")
        when {
            stage >= IN_CUSTODY -> {
                // The jail talk is over: only the line for a player who got out of a fight.
                chatNpc(
                    shocked,
                    "I don't know how you managed to escape, but you may not be as lucky next " +
                        "time. Get out of here while you can.",
                )
            }
            else -> hengradEarly()
        }
    }

    private suspend fun Dialogue.hengradEarly() {
        chatNpc(
            quiz,
            if (disguised) "Hmm... You don't seem like a real guard to me. Who are you?"
            else "You're not a guard. What are you doing in here?",
        )
        // UNVERIFIED: which stage switches the player's answer (wiki lists both, undated)
        if (stage < HEAD_GUARD_BRIEFED) {
            chatPlayer(
                shifty,
                if (disguised) "No one important. I'm looking for the Servil family."
                else "I'm looking for the Servil family.",
            )
            chatNpc(
                neutral,
                "I've seen them in here, but my advice to you is to leave them. Whatever plan " +
                    "you have will only end with you in a cell as well.",
            )
        } else {
            chatPlayer(shifty, if (disguised) "No one important." else "Nothing important.")
            chatNpc(neutral, "If you say so.")
        }
    }

    private suspend fun Dialogue.spectator() {
        chatPlayer(neutral, "Hello.")
        when {
            stage >= BOUNCER_DEFEATED ->
                chatNpc(happy, "Hey, you're the one who beat Bouncer! Amazing!")
            stage >= OGRE_DEFEATED ->
                chatNpc(happy, "Hey, you're the one from the arena! That was some great fighting!")
            stage >= ARMOUR_TAKEN && stage < SAMMY_FREED ->
                chatNpc(
                    happy,
                    "Hello there. I hear the Servil family are fighting soon. Should be very " +
                        "entertaining.",
                )
            stage == STARTED -> {
                chatNpc(quiz, "Hello, stranger. Are you here for the fight arena?")
                chatPlayer(neutral, "I suppose I am.")
                chatNpc(quiz, "Anything in particular?")
                chatPlayer(neutral, "Just visiting some friends.")
                chatNpc(
                    quiz,
                    "Inside? Are you sure about that? Only Khazard guards are allowed in there. " +
                        "Unless you know where to get some of their armour, you won't be " +
                        "visiting anyone.",
                )
            }
            else ->
                chatNpc(
                    happy,
                    (if (disguised) "Hello there." else "Hello, stranger.") +
                        " I hear Khazard's got some great fights lined up today. I can't wait!",
                )
        }
    }

    private suspend fun Dialogue.prisoner(other: String, otherType: String) {
        // UNVERIFIED: which stage switches between the two captured variants (wiki, undated)
        if (stage < HEAD_GUARD_BRIEFED) {
            chatPlayer(quiz, "Do either of you know of the Servil family?")
            if (disguised) {
                chatNpc(angry, "If we did, why would we tell a guard?")
                chatNpcSpecific(other, otherType, angry, "Until our last breath, our every action will be against Khazard. Never will we help you.")
                chatNpc(angry, "I spit on Khazard, and all who do his bidding.")
            } else {
                chatNpc(sad, "I've heard of them, but if your hope is to help them, I fear you may be too late.")
                chatNpcSpecific(other, otherType, worried, "You should leave while you can. If the guards get you, you'll be in here next.")
            }
            return
        }
        chatPlayer(quiz, "Are you okay?")
        val line =
            if (disguised) {
                listOf(
                    "Get away! One day we'll have our revenge on you all!",
                    "Spare us your fake pity. I spit on Khazard, and all who do his bidding.",
                )
            } else {
                listOf(
                    "You're not safe here, traveller. Leave while you still can.",
                    "You're brave coming in here. If the guards get you, you'll be the next one in a cell.",
                )
            }
        chatNpc(if (disguised) angry else worried, line[access.random.of(2)])
    }

    private suspend fun Dialogue.slave() {
        // UNVERIFIED: which stage switches the player's opening line (wiki, undated)
        chatPlayer(
            neutral,
            if (stage < HEAD_GUARD_BRIEFED) "Hello there. I'm looking for the Servil family."
            else "Hello there.",
        )
        if (disguised) {
            chatNpc(sad, "Please leave me alone.")
            return
        }
        if (stage < HEAD_GUARD_BRIEFED) {
            chatNpc(sad, "I've never heard of them.")
            return
        }
        when (access.random.of(4)) {
            0 -> chatNpc(sad, "Why am I here?")
            1 -> chatNpc(sad, "Please leave me alone.")
            2 -> chatNpc(sad, "What did I do to deserve this?")
            else -> chatNpc(worried, "You're not safe here. Leave while you can.")
        }
    }

    private enum class Drink {
        Beer,
        Brew,
        News,
        Nothing,
    }

    private companion object {
        const val LADY_SERVIL = "npc.lady_servil_vis"
        const val SAMMY = "npc.sammy_servil_vis"
        const val HEAD_GUARD = "npc.arena_guard2"
        const val LAZY_GUARD = "npc.arena_guard3"
        const val DOOR_GUARD_WEST = "npc.arena_guard_door_1"
        const val DOOR_GUARD_EAST = "npc.arena_guard_door_2"
        const val BARMAN = "npc.khazard_barman"
        const val HENGRAD = "npc.hengrad"
        const val SPECTATOR = "npc.arena_spectator"
        const val JOE = "npc.fightslave_joe"
        const val KELVIN = "npc.fightslave_kelvin"
        const val SLAVE = "npc.fightslave"
        const val SLAVE_TWO = "npc.fightslave_2"
        const val BEER = "obj.beer"

        val TALK_NPCS =
            listOf(
                LADY_SERVIL,
                SAMMY,
                HEAD_GUARD,
                LAZY_GUARD,
                DOOR_GUARD_WEST,
                DOOR_GUARD_EAST,
                BARMAN,
                HENGRAD,
                SPECTATOR,
                JOE,
                KELVIN,
                SLAVE,
                SLAVE_TWO,
            )

        val FIGHTERS =
            listOf(
                FightArenaScenes.OGRE,
                FightArenaScenes.SCORPION,
                FightArenaScenes.BOUNCER,
                FightArenaScenes.GENERAL,
            )

        val GUARDS =
            listOf(
                "npc.arena_guard1",
                "npc.arena_guard4",
                "npc.arena_guard5",
                "npc.arena_guard6",
                "npc.arena_guard7",
            )
    }
}
