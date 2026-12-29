package org.rsmod.content.quest.area.ardougne.fightarena

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.player.output.ClientScripts
import org.rsmod.api.player.stat.hitpoints
import org.rsmod.api.script.onNpcQueue
import org.rsmod.api.script.onPlayerQueue
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.BOUNCER_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.KHAZARD_FIGHT
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.OGRE_DEFEATED
import org.rsmod.content.quest.area.ardougne.fightarena.FightArenaQuest.Companion.SCORPION_DEFEATED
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
                OGRE_DEFEATED -> Opponent.Ogre
                SCORPION_DEFEATED -> Opponent.Scorpion
                BOUNCER_DEFEATED -> Opponent.Bouncer
                KHAZARD_FIGHT -> Opponent.General.takeIf { player.arenaKhazardBeaten }
                else -> null
            }
            if (defeated != null) with(scenes) { opponentDefeated(defeated) }
        }
        for ((name, opponent) in OPPONENTS) {
            val type =
                ServerCacheManager.getNpc(name.asRSCM(RSCMType.NPC)) ?: error("Missing npc: $name")
            onNpcQueue(type, "queue.death") { slain(opponent) }
        }
    }

    private suspend fun StandardNpcAccess.slain(opponent: Opponent) {
        if (!site.owns(npc)) {
            death.deathWithDrops(this)
            return
        }
        val hero = findHero(playerList)?.takeIf { it.hitpoints > 0 && site.owns(it, npc) }
        val visit = hero?.let(site::visit)
        val type = npc.visType.id
        death.deathNoDrops(this)
        if (hero == null || !hero.isSlotAssigned || hero.hitpoints <= 0) {
            return
        }
        if (site.visit(hero) != visit || !site.isInside(hero) || !record(hero, opponent)) {
            return
        }
        if (opponent != Opponent.General) {
            ClientScripts.lootTrackerAddNpcSource(hero, type, mapClock, LOOT_SOURCE_NPC)
        }
        // The next scene can be interrupted or its launch refused.
        hero.strongQueue(OPPONENT_DEFEATED, 1)
    }

    private fun record(hero: Player, opponent: Opponent): Boolean {
        if (quest.nextOpponent(quest.stage(hero)) != opponent) {
            return false
        }
        when (opponent) {
            Opponent.Ogre -> quest.advanceTo(hero, OGRE_DEFEATED)
            Opponent.Scorpion -> quest.advanceTo(hero, SCORPION_DEFEATED)
            Opponent.Bouncer -> quest.advanceTo(hero, BOUNCER_DEFEATED)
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
        const val LOOT_SOURCE_NPC = 1

        val OPPONENTS =
            listOf(
                FightArenaScenes.OGRE to Opponent.Ogre,
                FightArenaScenes.SCORPION to Opponent.Scorpion,
                FightArenaScenes.BOUNCER to Opponent.Bouncer,
                FightArenaScenes.GENERAL to Opponent.General,
            )
    }
}
