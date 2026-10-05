package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.script.onNpcQueue
import org.rsmod.api.script.onPlayerQueue
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.BouncerDefeated
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KhazardFight
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OgreDefeated
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.ScorpionDefeated
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Opponent
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.PlayerList
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class FightArenaFights
@Inject
constructor(
    private val quest: FightArenaQuest,
    private val scenes: FightArenaScenes,
    private val site: ArenaSite,
    private val death: NpcDeath,
    private val playerList: PlayerList,
) : PluginScript() {

    override fun ScriptContext.startup() {
        onPlayerQueue(OPPONENT_DEFEATED) {
            val defeated = when (quest.stage(player)) {
                OgreDefeated -> Opponent.Ogre
                ScorpionDefeated -> Opponent.Scorpion
                BouncerDefeated -> Opponent.Bouncer
                KhazardFight -> Opponent.General.takeIf { player.arenaKhazardBeaten }
                else -> null
            }
            if (defeated != null) with(scenes) { opponentDefeated(defeated) }
        }
        for ((name, opponent) in Opponents) {
            val type =
                ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC)) ?: error("Missing npc: $name")
            onNpcQueue(type, "queue.death") { slain(opponent) }
        }
    }

    private suspend fun StandardNpcAccess.slain(opponent: Opponent) {
        val privateFight = site.owns(npc)
        val hero = findHero(playerList)?.takeIf { it.hitpoints > 0 && site.owns(it, npc) }
        // The next scene can be interrupted or its launch refused.
        val recorded = hero != null && record(hero, opponent)
        if (privateFight && (hero == null || opponent == Opponent.General || opponent == Opponent.Scorpion)) {
            death.deathNoDrops(this)
        } else {
            death.deathWithDrops(this)
        }
        if (hero != null && recorded && hero.hitpoints > 0 && site.isInside(hero)) {
            hero.strongQueue(OPPONENT_DEFEATED, 1)
        }
    }

    private fun record(hero: Player, opponent: Opponent): Boolean {
        if (quest.nextOpponent(quest.stage(hero)) != opponent) {
            return false
        }
        when (opponent) {
            Opponent.Ogre -> quest.advanceTo(hero, OgreDefeated)
            Opponent.Scorpion -> quest.advanceTo(hero, ScorpionDefeated)
            Opponent.Bouncer -> quest.advanceTo(hero, BouncerDefeated)
            // The optional fight leaves the stage alone; it only must not be fought again.
            Opponent.General -> {
                if (hero.arenaKhazardBeaten) {
                    return false
                }
                hero.arenaKhazardBeaten = true
            }
        }
        return true
    }

    private companion object {
        const val OPPONENT_DEFEATED = "queue.fight_arena_opponent_defeated"

        val Opponents =
            listOf(
                FightArenaScenes.OgreType to Opponent.Ogre,
                FightArenaScenes.ScorpionType to Opponent.Scorpion,
                FightArenaScenes.BouncerType to Opponent.Bouncer,
                FightArenaScenes.GeneralType to Opponent.General,
            )
    }
}
