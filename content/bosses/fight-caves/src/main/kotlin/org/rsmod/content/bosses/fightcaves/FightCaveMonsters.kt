package org.rsmod.content.bosses.fightcaves

import dev.openrune.ServerCacheManager
import jakarta.inject.Inject
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.bosses.spec.Condition
import org.rsmod.api.script.onNpcQueue
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class FightCaveMonsters
@Inject
internal constructor(private val deps: BossDeps, private val runs: FightCaveRuns) : PluginScript() {
    override fun ScriptContext.startup() {
        val canHeal = Condition.Custom { npc, _ -> runs.woundedNear(npc) != null }
        deps.extensionRegistry.register(MEJKOT_HEAL_HANDLER) { _, npc, _, _ -> runs.mejKotHeal(npc) }
        for (spec in fightCaveSpecs(canHeal)) {
            when (spec.npcTypes.first()) {
                FightCaveMonster.TzTokJad.npc ->
                    BossCombat.register(
                        this,
                        spec,
                        deps,
                        onHit = {
                            runs.recordJadImpact(npc)
                            val run = runs.runFor(npc) ?: return@register
                            if (!run.healersSummoned && npc.hitpoints in 1 until JAD_HEALER_THRESHOLD) {
                                runs.summonHealers(run, npc)
                            }
                        },
                    )
                JAD_HEALER ->
                    BossCombat.register(
                        this,
                        spec,
                        deps,
                        onHit = {
                            if (hit.isFromPlayer && npc.hitpoints > 0) {
                                runs.runFor(npc)?.let { runs.distractHealer(it, npc) }
                            }
                        },
                    )
                else -> BossCombat.register(this, spec, deps)
            }
            for (name in spec.npcTypes) {
                val type = checkNotNull(ServerCacheManager.getNpc(name)) { "Missing NPC type: $name" }
                onNpcQueue(type, "queue.death") { runs.onDeath(this) }
            }
        }
    }

    private companion object {
        const val JAD_HEALER_THRESHOLD = 150
    }
}
