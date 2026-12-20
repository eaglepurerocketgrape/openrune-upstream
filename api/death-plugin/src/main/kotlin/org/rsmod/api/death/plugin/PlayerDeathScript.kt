package org.rsmod.api.death.plugin

import jakarta.inject.Inject
import org.rsmod.api.death.PlayerDeath
import org.rsmod.api.death.PlayerDeathStartingEvent
import org.rsmod.api.script.onPlayerQueueWithArgs
import org.rsmod.plugin.scripts.PluginScript
import org.rsmod.plugin.scripts.ScriptContext

public class PlayerDeathScript @Inject constructor(private val death: PlayerDeath) :
    PluginScript() {
    override fun ScriptContext.startup() {
        onPlayerQueueWithArgs<Int?>("queue.death") {
            val event = PlayerDeathStartingEvent(player, it.args)
            publish(event)
            if (!event.cancelled) death.death(this)
        }
    }
}
