package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.MesAnimType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.dialogue.Dialogue
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.BouncerDefeated
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.CellKeys
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.HasKeys
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.InCustody
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KhazardFight
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OgreDefeated
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SammyFreed
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.ScorpionDefeated
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Opponent
import org.rsmod.game.entity.Npc
import org.rsmod.game.map.Direction

/**
 * The arena scenes: freeing Sammy, the four fights and what follows each of them. The kill that
 * ends a fight is written to the player's state by [FightArenaFights] before any scene here runs,
 * so a scene that is interrupted is picked up again by [returnToArena] from the saved stage. A
 * scene that does not finish closes the arena and puts the player back outside.
 *
 * Camera work, fades between scene parts and the movement of the cutscene npcs are not
 * reproduced; the text and the order of events follow the reference recording and wiki
 * transcript.
 */
@Singleton
class FightArenaScenes
@Inject
constructor(private val quest: FightArenaQuest, private val site: ArenaSite) {

    /**
     * Sammy's cell is opened with the keys. The keys are only taken, and the stage only moves on,
     * once the player has been through the whole introduction inside their private arena.
     */
    suspend fun ProtectedAccess.freeSammyWithDialogue() {
        if (!holdsKeys()) {
            return
        }
        startDialogue { sammyKeys() }
        ifCloseChat()
        // UNVERIFIED: the guard-change cutscene is replaced by a short pause (guess)
        delay(4)
        if (!holdsKeys()) {
            return
        }
        startDialogue { sammyCoastClear() }
        ifCloseChat()
        if (!holdsKeys()) {
            return
        }
        arenaVisit { openingScene() }
    }

    private fun ProtectedAccess.holdsKeys(): Boolean =
        quest.stage(player) == HasKeys && player.inv.count(CellKeys) > 0

    private suspend fun Dialogue.sammyKeys() {
        chatPlayer(happy, "Sammy look, I have the keys.")
        sammy(happy, "Wow! Please hurry and set me free.")
        chatPlayer(
            neutral,
            "We'll need to wait for the guards to change shift, but don't worry, you'll be out " +
                "soon...",
        )
    }

    private suspend fun Dialogue.sammyCoastClear() {
        chatPlayer(neutral, "Alright, the coast is clear.")
        chatPlayer(neutral, "Now, let's get you out of here.")
        sammy(sad, "Not yet! We need to find my dad!")
        chatPlayer(shocked, "Sammy, wait!")
    }

    /** Back into the arena for whatever the saved quest stage calls for. */
    suspend fun ProtectedAccess.returnToArena() {
        when (quest.stage(player)) {
            SammyFreed ->
                arenaVisit {
                    populate(withKhazard = false)
                    beginFight(Opponent.Ogre)
                }
            OgreDefeated -> arenaVisit { custodyScene() }
            InCustody ->
                if (player.arenaScorpionIntro) {
                    arenaVisit {
                        populate(withKhazard = true)
                        beginFight(Opponent.Scorpion)
                    }
                } else {
                    // Hengrad's talk leads into the introduction, see backToArena.
                    sendToCell()
                }
            ScorpionDefeated ->
                arenaVisit {
                    populate(withKhazard = true)
                    bouncerIntro()
                    beginFight(Opponent.Bouncer)
                }
            BouncerDefeated -> arenaVisit { khazardConfrontation() }
            KhazardFight ->
                if (!player.arenaKhazardBeaten) {
                    arenaVisit { beginFight(Opponent.General) }
                }
        }
    }

    /** An arena opponent has fallen to the player; the kill itself is already saved. */
    suspend fun ProtectedAccess.opponentDefeated(opponent: Opponent) {
        if (!site.isInside(player)) {
            return
        }
        scene {
            when (opponent) {
                Opponent.Ogre -> custodyScene()
                Opponent.Scorpion -> scorpionDefeated()
                Opponent.Bouncer -> khazardConfrontation()
                Opponent.General -> generalDefeated()
            }
        }
    }

    /** Hengrad has said his piece: the scorpion is next. */
    suspend fun ProtectedAccess.backToArena() {
        arenaVisit {
            populate(withKhazard = true)
            scorpionIntro()
            beginFight(Opponent.Scorpion)
        }
    }

    suspend fun ProtectedAccess.leaveArena() {
        site.leave(this, FightArenaPlaces.ArenaExit)
    }

    /** Guards drag a player who left in the middle of the jail scene back to their cell. */
    suspend fun ProtectedAccess.sendToCell() {
        site.leave(this, FightArenaPlaces.HengradCell)
    }

    /** Enters a fresh arena and runs [block]; a [block] that does not finish closes the arena. */
    private suspend inline fun ProtectedAccess.arenaVisit(block: ProtectedAccess.() -> Unit) {
        if (site.enter(this)) {
            scene(block)
        }
    }

    private inline fun ProtectedAccess.scene(block: ProtectedAccess.() -> Unit) {
        var finished = false
        try {
            block()
            finished = true
        } finally {
            if (!finished) {
                site.abort(player, mapClock)
            }
        }
    }

    private suspend fun ProtectedAccess.openingScene() {
        delay(2)
        site.spawn(player, SammyType, FightArenaPlaces.SammyArena)
        site.spawn(player, JustinType, FightArenaPlaces.JustinArena)
        startDialogue { sammy(shocked, "Quick, help him!") }
        ifCloseChat()
        val ogre = site.spawn(player, OgreCutsceneType, FightArenaPlaces.OgreCutscene)
        // UNVERIFIED: how long the cage-opening and the ogre's charge last (guess)
        delay(4)
        ogre?.let(site::remove)
        // The keys and the stage change together, with no suspension in between.
        if (!holdsKeys() || invDel(player.inv, CellKeys).failure) {
            site.abort(player, mapClock)
            return
        }
        quest.advanceTo(this, SammyFreed)
        beginFight(Opponent.Ogre)
    }

    /** Puts the real, attackable opponent into the arena and sets it on the player. */
    private fun ProtectedAccess.beginFight(opponent: Opponent) {
        val (type, at) =
            when (opponent) {
                Opponent.Ogre -> OgreType to FightArenaPlaces.OgreFight
                Opponent.Scorpion -> ScorpionType to FightArenaPlaces.ScorpionFight
                Opponent.Bouncer -> BouncerType to FightArenaPlaces.BouncerFight
                Opponent.General -> GeneralType to FightArenaPlaces.GeneralFight
            }
        // A setup that was cut short and is retried must not field a second opponent.
        if (propsOf(type).isNotEmpty()) {
            return
        }
        val face = if (opponent == Opponent.General) Direction.South else Direction.West
        val npc = site.spawn(player, type, at, face) ?: return
        site.engage(npc, player)
    }

    /** The onlookers the cache shows in the arena at the player's stage, none of them hostile. */
    private fun ProtectedAccess.populate(withKhazard: Boolean) {
        site.spawn(player, SammyType, FightArenaPlaces.SammyArena)
        if (withKhazard) {
            site.spawn(player, GeneralPropType, FightArenaPlaces.GeneralArena)
            site.spawn(player, JustinType, FightArenaPlaces.JustinKhazard)
            site.spawn(player, FamilyGuardType, FightArenaPlaces.FamilyGuard)
        } else {
            site.spawn(player, JustinType, FightArenaPlaces.JustinArena)
        }
    }

    /** Khazard has the ogre's conqueror taken to the cells; the stage moves on on arrival. */
    private suspend fun ProtectedAccess.custodyScene() {
        delay(3)
        site.spawn(player, GeneralCutsceneType, FightArenaPlaces.GeneralArena)
        site.spawn(player, GuardCutsceneType, FightArenaPlaces.ArenaGuardCutscene)
        site.spawn(player, GuardCutsceneTwoType, FightArenaPlaces.ArenaGuardCutsceneTwo)
        startDialogue { khazardTakesThePlayer() }
        ifCloseChat()
        try {
            site.leave(this, FightArenaPlaces.HengradCell)
        } finally {
            if (player.coords == FightArenaPlaces.HengradCell) {
                quest.advanceTo(player, InCustody)
            }
        }
    }

    private suspend fun Dialogue.khazardTakesThePlayer() {
        khazard(
            quiz,
            "Well, well, well, you seem to be in quite the rush. Do you have somewhere else to " +
                "be?",
        )
        sammy(sad, "Oh no...")
        chatPlayer(angry, "General Khazard, I presume?")
        khazard(
            neutral,
            "You presume correct. I must say, I sense a great air of defiance to you. Does my " +
                "appearance not fill you with fear?",
        )
        chatPlayer(angry, "I've seen worse.")
        khazard(neutral, "How arrogant. No matter though, you will come to learn.")
        khazard(
            neutral,
            "Now, despite your entertaining show, the two individuals you are attempting to " +
                "leave with are my property.",
        )
        chatPlayer(angry, "They belong to nobody!")
        khazard(
            happy,
            "Ha! Well if their freedom is so valuable to you, how about a trade? Fight in my " +
                "arena, and if you win, I'll let them go.",
        )
        chatPlayer(angry, "And what if I refuse your offer?")
        // UNVERIFIED: wiki varies the pronoun by gender, "them" used (wiki description)
        khazard(
            happy,
            "Well... I wasn't actually giving you a choice. Guards, take them to the cells.",
        )
    }

    /** Khazard's introduction to the scorpion fight, once; the flag is saved after it ends. */
    private suspend fun ProtectedAccess.scorpionIntro() {
        if (player.arenaScorpionIntro) {
            return
        }
        startDialogue {
            khazard(
                happy,
                "Now watch closely, friends. I fear this may be where your protector dies.",
            )
            justin(sad, "Ignore him! You can do it!")
        }
        ifCloseChat()
        val scorpion = site.spawn(player, ScorpionCutsceneType, FightArenaPlaces.ScorpionFight)
        // UNVERIFIED: how long the scorpion's walk into the arena lasts (guess)
        delay(4)
        scorpion?.let(site::remove)
        player.arenaScorpionIntro = true
    }

    private suspend fun ProtectedAccess.scorpionDefeated() {
        delay(2)
        populate(withKhazard = true)
        bouncerIntro()
        beginFight(Opponent.Bouncer)
    }

    /** Khazard's introduction to Bouncer, once; the flag is saved after it ends. */
    private suspend fun ProtectedAccess.bouncerIntro() {
        if (player.arenaBouncerIntro) {
            return
        }
        startDialogue {
            khazard(
                happy,
                "Impressive, but now for a proper challenge. Time for my puppy. Bring on Bouncer!",
            )
        }
        ifCloseChat()
        val bouncer = site.spawn(player, BouncerCutsceneType, FightArenaPlaces.BouncerFight)
        // UNVERIFIED: how long Bouncer's walk into the arena lasts (guess)
        delay(4)
        bouncer?.let(site::remove)
        player.arenaBouncerIntro = true
    }

    /**
     * After Bouncer: Khazard lets the Servils go and comes for the player. The stage moves on
     * to [KhazardFight] when the Servils are led out.
     */
    private suspend fun ProtectedAccess.khazardConfrontation() {
        if (quest.stage(player) == BouncerDefeated) {
            delay(2)
            startDialogue { khazardTurnsOnThePlayer() }
            ifCloseChat()
            site.npcsOf(player).toList().forEach(site::remove)
            player.arenaKhazardIntro = true
            quest.advanceTo(this, KhazardFight)
        }
        beginFight(Opponent.General)
    }

    private suspend fun Dialogue.khazardTurnsOnThePlayer() {
        khazard(angry, "Bouncer! No!")
        khazard(angry, "You monster! You'll pay for what you've done!")
        chatPlayer(
            angry,
            "I only did what you asked. I fought in your arena. Now let the Servils go.",
        )
        khazard(
            angry,
            "Fine! I am not a coward who makes false promises. I have no need of them anyway. " +
                "You on the other hand, won't be going anywhere.",
        )
        khazard(
            angry,
            "Guard, escort the Servils out. I'll take great pleasure in dealing with this one " +
                "myself!",
        )
        sammy(sad, "Don't try to fight him! Just run!")
    }

    /** The optional fight: Khazard's defeat is already saved, the quest stage stays put. */
    private suspend fun ProtectedAccess.generalDefeated() {
        delay(1)
        // UNVERIFIED: dialogue expressions (wiki description)
        startDialogue {
            khazard(neutral, "Going somewhere?")
            chatPlayer(shocked, "But... I killed you!")
            khazard(
                laugh,
                "Ha! Arrogant fool! You think you can kill me? I am General Khazard! My power is " +
                    "absolute!",
            )
            khazard(
                neutral,
                "Now, part of me would very much like to kill you for what you've done today, " +
                    "but let it be known that I am not without generosity.",
            )
            khazard(
                neutral,
                "You proved yourself in battle against me. That is something few can boast of. " +
                    "For that, you may leave. However, if you ever oppose me again, I won't " +
                    "hesitate to wipe you from existence!",
            )
            khazard(
                neutral,
                "Now go. I have business to attend to elsewhere that is far more important than " +
                    "you.",
            )
        }
        ifCloseChat()
        site.leave(this, FightArenaPlaces.ArenaExit)
    }

    private fun ProtectedAccess.propsOf(type: String): List<Npc> =
        site.npcsOf(player).filter { it.type.id == type.asRSCM(RSCMType.NPC) }

    private suspend fun Dialogue.khazard(mesanim: MesAnimType, text: String) =
        chatNpcSpecific("General Khazard", GeneralHead, mesanim, text)

    private suspend fun Dialogue.sammy(mesanim: MesAnimType, text: String) =
        chatNpcSpecific("Sammy Servil", SammyHead, mesanim, text)

    private suspend fun Dialogue.justin(mesanim: MesAnimType, text: String) =
        chatNpcSpecific("Justin Servil", JustinType, mesanim, text)

    companion object {
        const val SammyType = "npc.sammy_servil_vis_noop"
        const val SammyHead = "npc.sammy_servil_vis"
        const val JustinType = "npc.justin_servil_vis"
        const val GeneralHead = "npc.general_khazard_vis"
        const val GeneralPropType = "npc.general_khazard_vis"
        const val GeneralCutsceneType = "npc.general_khazard_cutscene"
        const val GeneralType = "npc.general_khazard"
        const val FamilyGuardType = "npc.arena_guard_family_vis"
        const val GuardCutsceneType = "npc.arena_guard4_cutscene"
        const val GuardCutsceneTwoType = "npc.arena_guard5_cutscene"
        const val OgreCutsceneType = "npc.arena_ogre_cutscene"
        const val ScorpionCutsceneType = "npc.arena_scorpion_cutscene"
        const val BouncerCutsceneType = "npc.arena_bouncer_cutscene"
        const val OgreType = "npc.arena_ogre"
        const val ScorpionType = "npc.arena_scorpion"
        const val BouncerType = "npc.arena_bouncer"
    }
}
