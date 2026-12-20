package org.rsmod.content.quest.area.ardougne.hazeelcult

import org.rsmod.api.death.NpcAttackValidateHook
import org.rsmod.api.death.NpcDeathKillHook
import org.rsmod.plugin.module.PluginModule

class HazeelCultModule : PluginModule() {
    override fun bind() {
        bindInstance<HazeelCultAlomoneDeath>()
        addSetBinding<NpcDeathKillHook>(HazeelCultAlomoneDeath::class.java)
        addSetBinding<NpcAttackValidateHook>(HazeelCultAlomoneDeath::class.java)
    }
}
