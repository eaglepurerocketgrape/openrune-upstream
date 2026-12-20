package org.rsmod.content.bosses.fightcaves

import jakarta.inject.Inject
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.invtx.invAddOrDrop
import org.rsmod.api.player.midiJingle
import org.rsmod.api.player.output.ClientScripts
import org.rsmod.api.player.output.mes
import org.rsmod.api.player.vars.boolVarBit
import org.rsmod.api.player.vars.intVarBit
import org.rsmod.api.repo.obj.ObjRepository
import org.rsmod.content.interfaces.collectionlog.CollectionLog
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player

private var Player.fightCavesVeteran by boolVarBit("varbit.ca_task_jad_killcount_1_completed")
private var Player.combatTaskPoints by intVarBit("varbit.ca_points")
private var Player.eliteCombatTasks by intVarBit("varbit.ca_total_tasks_completed_elite")
private var Player.jadCombatTasks by intVarBit("varbit.ca_total_tasks_completed_jad")

internal class FightCaveRewards
@Inject
constructor(private val npcDeath: NpcDeath, private val objRepo: ObjRepository) {
    fun creditJad(npc: Npc) {
        // UNVERIFIED: pet delivery tick; use the ordinary kill roll at accepted victory.
        val kill = npcDeath.spawnDrops(npc, FightCaveArena.OUTSIDE) ?: return
        completeVeteran(kill.hero)
    }

    fun grant(player: Player, wavesCompleted: Int) {
        if (wavesCompleted == FightCaveWaves.FINAL_WAVE) {
            player.invAddOrDrop(objRepo, FIRE_CAPE, coords = FightCaveArena.OUTSIDE)
            CollectionLog.grant(player, FIRE_CAPE)
        }
        val tokkul = FightCaveWaves.tokkulFor(wavesCompleted)
        if (tokkul > 0) {
            player.invAddOrDrop(objRepo, TOKKUL, tokkul, coords = FightCaveArena.OUTSIDE)
        }
    }

    private fun completeVeteran(player: Player) {
        if (player.fightCavesVeteran) return
        player.fightCavesVeteran = true
        player.eliteCombatTasks++
        player.combatTaskPoints += VETERAN_POINTS
        player.jadCombatTasks++
        player.mes(
            "CA_ID:147|Congratulations, you've completed an elite combat task: " +
                "@ach_comp@Fight Caves Veteran</col> ($VETERAN_POINTS points)."
        )
        if (player.vars["varbit.ca_task_popup"] == 0) {
            ClientScripts.notificationDisplay(
                player,
                "Combat Task Completed!",
                "Task Completed: <col=ffffff>Fight Caves Veteran</col> ($VETERAN_POINTS points)",
                0xe0d19d,
            )
        }
        player.midiJingle("jingle.arena_wave_complete", lengthMillis = 4974)
    }

    private companion object {
        const val FIRE_CAPE = "obj.tzhaar_cape_fire"
        const val TOKKUL = "obj.tzhaar_token"
        const val VETERAN_POINTS = 4
    }
}
