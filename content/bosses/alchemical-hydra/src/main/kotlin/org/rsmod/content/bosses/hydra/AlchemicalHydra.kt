package org.rsmod.content.bosses.hydra

import dev.openrune.ServerCacheManager
import jakarta.inject.Inject
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.death.NpcDeath
import org.rsmod.api.npc.access.StandardNpcAccess
import org.rsmod.api.script.onNpcQueue
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class AlchemicalHydra
@Inject
internal constructor(
    private val deps: BossDeps,
    private val fights: HydraFights,
    private val npcDeath: NpcDeath,
) : PluginScript() {
    override fun ScriptContext.startup() {
        BossCombat.register(
            this,
            hydraSpec(),
            deps,
            onModifyHit = { fights.onIncomingHit(npc, hit) },
            onHit = { if (hit.damage > 0) fights.onDamage(npc) },
        )
        deps.extensionRegistry.register(HYDRA_NEXT_ACTION) { _, npc, target, _ ->
            fights.nextAction(npc, target)
        }
        onNpcQueue(npcType(HydraPhase.Enraged.npc), DEATH) { hydraDeath(this) }
    }

    private suspend fun hydraDeath(access: StandardNpcAccess) {
        val npc = access.npc
        val fight = fights.fightFor(npc) ?: return
        access.noneMode()
        access.hideAllOps()
        access.anim(STAGE_DEATH_SEQ)
        access.delay(STAGE_DEATH_TICKS)
        npc.transmog(npcType(FINAL_DEATH), Int.MAX_VALUE)
        access.anim(FINAL_DEATH_SEQ)
        access.delay(FINAL_DEATH_TICKS)
        val hero = access.findHero(deps.playerList)
        val oldDuration = hero?.lootDropDuration
        if (hero != null) hero.lootDropDuration = LOOT_TICKS
        try {
            npcDeath.spawnDrops(access, npc.coords.translate(3, 3))
        } finally {
            if (hero != null) hero.lootDropDuration = oldDuration
        }
        fights.remove(npc)
        deps.npcRepo.del(npc, Int.MAX_VALUE)
        fights.respawnLater(fight)
    }

    private fun npcType(name: String) = checkNotNull(ServerCacheManager.getNpc(name))

    private companion object {
        const val DEATH = "queue.death"
        const val FINAL_DEATH = "npc.hydraboss_finaldeath"
        const val STAGE_DEATH_SEQ = "seq.hydra_stage_4_death"
        const val FINAL_DEATH_SEQ = "seq.hydra_death"
        const val STAGE_DEATH_TICKS = 3
        const val FINAL_DEATH_TICKS = 7
        const val LOOT_TICKS = 18000
    }
}
