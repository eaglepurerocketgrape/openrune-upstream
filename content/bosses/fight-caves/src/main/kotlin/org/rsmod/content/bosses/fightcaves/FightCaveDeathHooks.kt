package org.rsmod.content.bosses.fightcaves

import jakarta.inject.Inject
import org.rsmod.api.death.PlayerRespawnHook
import org.rsmod.api.death.PlayerSafeDeathHook
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.table.InstanceSettingsRow
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

internal class FightCaveDeathHooks
@Inject
constructor(private val instances: InstanceManager) : PlayerRespawnHook, PlayerSafeDeathHook {
    private val caveKey = InstanceSettingsRow.getRow(FightCaveInstance.SETTINGS_ROW).key

    override fun respawnCoords(player: Player): CoordGrid? =
        FightCaveArena.OUTSIDE.takeIf { isSafeDeath(player) }

    override fun isSafeDeath(player: Player): Boolean =
        instances.sessionForPlayer(player)?.key == caveKey
}
