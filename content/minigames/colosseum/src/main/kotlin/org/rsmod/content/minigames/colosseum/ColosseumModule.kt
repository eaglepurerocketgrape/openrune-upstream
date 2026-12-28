package org.rsmod.content.minigames.colosseum

import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerRespawnHook
import org.rsmod.plugin.module.PluginModule

class ColosseumModule : PluginModule() {
    override fun bind() {
        addSetBinding<PlayerRespawnHook>(ColosseumRespawnHook::class.java)
        addSetBinding<PlayerDeathHook>(ColosseumDeathHook::class.java)
    }
}
