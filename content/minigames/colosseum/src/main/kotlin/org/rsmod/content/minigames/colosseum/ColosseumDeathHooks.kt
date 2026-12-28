package org.rsmod.content.minigames.colosseum

import jakarta.inject.Inject
import org.rsmod.api.death.DeathGrave
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathDrops.Companion.DROP_DURATION_STANDARD
import org.rsmod.api.death.PlayerDeathDrops.Companion.PVP_REVEAL_DELAY
import org.rsmod.api.death.PlayerDeathDrops.Companion.standardKeepCount
import org.rsmod.api.death.PlayerDeathHandling
import org.rsmod.api.death.PlayerDeathHook
import org.rsmod.api.death.PlayerRespawnHook
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.table.InstanceSettingsRow
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

private fun colosseumKey(): String = InstanceSettingsRow.getRow(ColosseumInstance.SETTINGS_ROW).key

/** Dying in the Colosseum is dangerous: unprotected items go to a grave in the lobby. */
internal class ColosseumDeathHook
internal constructor(private val instances: InstanceManager, private val key: String) :
    PlayerDeathHook {
    @Inject constructor(instances: InstanceManager) : this(instances, colosseumKey())

    // Above StandardPvmDeathHook, which would otherwise handle every instance death.
    override val priority: Int = 10

    override fun handleDeath(context: PlayerDeathContext): PlayerDeathHandling? {
        if (!context.inInstance || context.isUIM) return null
        if (instances.sessionForPlayer(context.player)?.key != key) return null
        return PlayerDeathHandling(
            keepCount = standardKeepCount(context.hasProtectItem),
            dropReceiver = context.player,
            dropDuration = DROP_DURATION_STANDARD,
            revealDelay = PVP_REVEAL_DELAY,
            supplyPile = false,
            untradeableHandling = UntradeableHandling.KEEP,
            grave = DeathGrave(coords = ColosseumArena.GRAVE),
            dropCoords = ColosseumArena.GRAVE,
        )
    }
}

internal class ColosseumRespawnHook
internal constructor(
    private val instances: InstanceManager,
    private val runs: ColosseumRuns,
    private val key: String,
) : PlayerRespawnHook {
    @Inject
    constructor(
        instances: InstanceManager,
        runs: ColosseumRuns,
    ) : this(instances, runs, colosseumKey())

    override fun respawnCoords(player: Player): CoordGrid? {
        val session = instances.sessionForPlayer(player)?.takeIf { it.key == key } ?: return null
        runs.runFor(session)?.let { runs.forfeit(player, it) }
        return ColosseumArena.LOBBY
    }
}
