package org.rsmod.content.quest.area.ardougne.fightarena

import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.protect.ProtectedAccess
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.content.quest.manager.ItemRewardDisplay
import org.rsmod.content.quest.manager.QuestScript
import org.rsmod.content.quest.manager.rewards
import org.rsmod.game.entity.Player
import org.rsmod.plugin.scripts.ScriptContext

@Singleton
class FightArenaQuest @Inject constructor() :
    QuestScript(
        "quest_fightarena",
        "varp.arenaquest",
        rewards {
            xp("stat.attack", ATTACK_XP_REWARD)
            xp("stat.thieving", THIEVING_XP_REWARD)
            item("obj.coins", COIN_REWARD, label = "1,000 Coins")
        },
        ItemRewardDisplay(KHAZARD_PLATEMAIL, zoom = 400),
        questVarbit = "varbit.fight_arena_progress",
    ) {

    override fun ScriptContext.init() {
        check(quest.maxSteps == COMPLETE) {
            "Fight Arena end state is ${quest.maxSteps} in the cache dbrow, " +
                "but the script completes at $COMPLETE."
        }
    }

    fun stage(player: Player): Int = quest.getQuestStage(player)

    fun advanceTo(access: ProtectedAccess, stage: Int) {
        if (stage(access.player) < stage) {
            quest.setQuestStage(access, stage)
        }
    }

    fun advanceTo(player: Player, stage: Int) {
        if (player.arenaStage < stage) player.arenaStage = stage
    }

    fun finish(access: ProtectedAccess): Boolean = quest.setQuestStage(access, COMPLETE)

    fun nextOpponent(stage: Int): Opponent? =
        when (stage) {
            SAMMY_FREED -> Opponent.Ogre
            IN_CUSTODY -> Opponent.Scorpion
            SCORPION_DEFEATED -> Opponent.Bouncer
            KHAZARD_FIGHT -> Opponent.General
            else -> null
        }

    override fun subTitle(): String =
        "talking to <col=800000>Lady Servil</col> west of the <col=800000>Ardougne " +
            "Monastery</col>, just outside the north-east corner of the " +
            "<col=800000>Gnome Maze</col>."

    // UNVERIFIED: Quest journal text at every stage (wiki description).
    override fun questLog(player: ProtectedAccess) =
        questJournal(player) {
            val p = player.player
            val stage = stage(p)
            description(
                "<red>Lady Servil</red>'s husband <red>Justin</red> and son <red>Sammy</red> " +
                    "have been seized by <red>General Khazard</red>'s men and forced to fight " +
                    "in his arena. I have agreed to rescue them."
            )
            objective(
                "Khazard's guards will only let their own kind into the arena. There is a " +
                    "<red>chest</red> of guard armour in the north-eastern house south of the " +
                    "monastery."
            ) {
                visibleWhen { stage == STARTED }
            }
            objective(
                "I have the <red>Khazard armour</red>. If I wear the helmet and platebody the " +
                    "<red>door guards</red> should let me into the arena's prison."
            ) {
                visibleWhen { stage == ARMOUR_TAKEN && !p.arenaMetSammy }
            }
            objective(
                "I am inside the prison wearing a disguise. <red>Sammy</red> is in the " +
                    "northernmost cell of the east wing, and I should ask him how to get the " +
                    "keys."
            ) {
                visibleWhen { stage == ARMOUR_TAKEN && p.wearingKhazardArmour && !p.arenaMetSammy }
            }
            objective(
                "Sammy says the <red>Head Guard</red> holds the cell keys. He sits in the " +
                    "south-eastern corner of the prison, by the stairs."
            ) {
                visibleWhen { stage == ARMOUR_TAKEN && p.arenaMetSammy }
            }
            objective(
                "The Head Guard longs for a <red>Khali brew</red>, which sends a drinker to " +
                    "sleep. The <red>barman</red> west of the prison sells it for 5 coins."
            ) {
                visibleWhen { stage == HEAD_GUARD_BRIEFED }
                hasItem("khali_brew", "I have a Khali brew to give the Head Guard.")
                    .preserveObjective(strikeObjective = false)
            }
            objective(
                "The Head Guard is dozing and I have the <red>cell keys</red>. I should free " +
                    "<red>Sammy</red>."
            ) {
                visibleWhen { stage == HAS_KEYS }
            }
            objective(
                "I freed Sammy and followed him into the arena, where an <red>ogre</red> was " +
                    "attacking his father."
            ) {
                visibleWhen { stage == SAMMY_FREED }
            }
            objective(
                "I beat the ogre. <red>General Khazard</red> wants to speak to me."
            ) {
                visibleWhen { stage == OGRE_DEFEATED }
            }
            objective(
                "<red>General Khazard</red> had me thrown into a cell. " +
                    "<red>Hengrad</red>, who shares it, might have something to say."
            ) {
                visibleWhen { stage == IN_CUSTODY && !p.arenaScorpionIntro }
            }
            objective(
                "Khazard has set a <red>scorpion</red> on me. I have to win my way through his " +
                    "arena to free the Servils."
            ) {
                visibleWhen { stage == IN_CUSTODY && p.arenaScorpionIntro }
            }
            objective(
                "The scorpion is dead, and now the arena's champion, <red>Bouncer</red>, is " +
                    "after me."
            ) {
                visibleWhen { stage == SCORPION_DEFEATED }
            }
            objective(
                "I killed Bouncer. <red>General Khazard</red> is furious and has come for me " +
                    "himself, though he released the Servils. I can fight him, or leave through " +
                    "the arena door."
            ) {
                visibleWhen { stage == BOUNCER_DEFEATED || stage == KHAZARD_FIGHT && !p.arenaKhazardBeaten }
            }
            objective(
                "The Servils are free. I should tell <red>Lady Servil</red>."
            ) {
                visibleWhen { stage == KHAZARD_FIGHT }
            }
        }

    // UNVERIFIED: Completed journal text (wiki description).
    override fun completedLog(player: ProtectedAccess): String =
        completionJournal(player) {
            line(
                "Lady Servil asked me to rescue her husband Justin and her son Sammy from " +
                    "General Khazard's fight arena."
            )
            line(
                "I borrowed a set of Khazard guard armour, got the Head Guard drunk on Khali " +
                    "brew for his keys and freed Sammy."
            )
            line(
                "I fought off a Khazard ogre, a Khazard scorpion and the hellhound Bouncer to " +
                    "win the Servils' freedom, and Lady Servil rewarded me."
            )
        }

    enum class Opponent {
        Ogre,
        Scorpion,
        Bouncer,
        General,
    }

    companion object {
        const val STARTED = 1
        const val ARMOUR_TAKEN = 2
        const val HEAD_GUARD_BRIEFED = 3
        const val HAS_KEYS = 5
        const val SAMMY_FREED = 6
        const val OGRE_DEFEATED = 8
        const val IN_CUSTODY = 9
        const val SCORPION_DEFEATED = 10
        const val BOUNCER_DEFEATED = 11
        const val KHAZARD_FIGHT = 12
        const val COMPLETE = 14

        const val ATTACK_XP_REWARD = 12175.0
        const val THIEVING_XP_REWARD = 2175.0
        const val COIN_REWARD = 1000
        const val KEY_PRICE = 5
        const val BEER_PRICE = 2

        private var Player.arenaStage by intVarBit("varbit.fight_arena_progress")

        const val COINS = "obj.coins"
        const val KHAZARD_HELMET = "obj.khazard_helmet"
        const val KHAZARD_PLATEMAIL = "obj.khazard_platemail"
        const val CELL_KEYS = "obj.khazard_cellkeys"
        const val KHALI_BREW = "obj.khali_brew"
    }
}
