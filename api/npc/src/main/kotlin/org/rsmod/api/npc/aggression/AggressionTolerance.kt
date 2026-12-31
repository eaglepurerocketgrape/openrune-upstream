package org.rsmod.api.npc.aggression

import dev.openrune.ServerCacheManager
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.hook.PlayerPostTickHook
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.api.player.vars.intVarp
import org.rsmod.game.entity.Npc
import org.rsmod.game.entity.Player
import org.rsmod.map.CoordGrid

@Singleton
public class AggressionTolerance @Inject constructor() : PlayerPostTickHook {
    private val exemptTypes =
        checkNotNull(ServerCacheManager.getEnum("enum.aggression_tolerance_exempt")).values.keys
    private val countdownVarp =
        checkNotNull(ServerCacheManager.getVarp("varp.aggression_tolerance_start"))

    public fun isTolerant(npc: Npc, player: Player): Boolean {
        if (npc.type.id in exemptTypes || npc.visType.id in exemptTypes) {
            return false
        }
        val countdown = player.vars[countdownVarp]
        if (countdown == 0) {
            // UNVERIFIED: Initial default region centre (wiki describes no placement rule).
            player.newerCentre = player.coords.packed + 1
            VarPlayerIntMapSetter.set(player, countdownVarp, COUNTDOWN_START)
        }
        return countdown == COUNTDOWN_DONE
    }

    override fun onPostTick(player: Player) {
        val countdown = player.vars[countdownVarp]
        if (countdown == 0) {
            return
        }
        val intermediate = player.lastProcessedCoord
        val exitedOnStep = player.pendingStepCount > 1 && intermediate != CoordGrid.NULL &&
            updateCentre(player, intermediate)
        if (updateCentre(player, player.coords) || exitedOnStep || countdown == COUNTDOWN_DONE) {
            return
        }
        // Positive values belong to the old world clock, so count from the first online tick.
        val next = if (countdown > 0) COUNTDOWN_START + 1 else countdown + 1
        // The save reads this server-only varp; the setter would queue one save per tick.
        player.vars.backing[countdownVarp.id] = next
    }

    private fun updateCentre(player: Player, coords: CoordGrid): Boolean {
        val newer = player.newerCentre
        if (coords.inSquare(newer) || coords.inSquare(player.olderCentre)) {
            return false
        }
        player.olderCentre = newer
        player.newerCentre = coords.packed + 1
        VarPlayerIntMapSetter.set(player, countdownVarp, COUNTDOWN_START)
        return true
    }

    private fun CoordGrid.inSquare(centre: Int): Boolean =
        centre != 0 && chebyshevDistance(CoordGrid(centre - 1)) <= REGION_RADIUS

    public companion object {
        public const val TOLERANCE_TICKS: Int = 1000

        private const val COUNTDOWN_DONE = -1
        private const val COUNTDOWN_START = COUNTDOWN_DONE - TOLERANCE_TICKS
        private const val REGION_RADIUS: Int = 10
    }
}

private var Player.newerCentre: Int by intVarp("varp.aggression_tolerance_anchor")
private var Player.olderCentre: Int by intVarp("varp.aggression_tolerance_older_centre")
