package org.rsmod.content.bosses.smokedevil

import jakarta.inject.Inject
import org.rsmod.api.bosses.runtime.BossCombat
import org.rsmod.api.bosses.runtime.BossDeps
import org.rsmod.api.combat.commons.npc.NpcAttackOverrideHook
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

class ThermonuclearSmokeDevil
@Inject
constructor(
    private val deps: BossDeps,
    private val attackOverrides: Set<NpcAttackOverrideHook>,
) : PluginScript() {
    override fun ScriptContext.startup() {
        deps.extensionRegistry.register(SMOKE_GEAR_EFFECT) { ctx ->
            for (hook in attackOverrides) hook.override(ctx.npc, ctx.target)
        }
        BossCombat.register(this, thermySpec(), deps)
    }
}
