package org.rsmod.api.death

import org.rsmod.events.UnboundEvent
import org.rsmod.game.entity.Player
import org.rsmod.game.entity.player.PlayerEvent

public class PlayerDeathStartingEvent(
    override val player: Player,
    public val queuedAt: Int?,
    public var cancelled: Boolean = false,
) : UnboundEvent, PlayerEvent
