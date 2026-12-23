package org.rsmod.content.bosses.smokedevil

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import jakarta.inject.Inject
import jakarta.inject.Singleton
import org.rsmod.api.player.hat
import org.rsmod.content.slayer.requirements.SlayerRules
import org.rsmod.game.entity.Player

@Singleton
class SmokeProtection @Inject constructor() {
    private val maskId = "obj.gasmask".asRSCM(RSCMType.OBJ)
    private val gear =
        requireNotNull(SlayerRules.gear(requireNotNull(ServerCacheManager.getNpc("npc.smoke_devil"))))

    fun isProtected(player: Player): Boolean =
        player.hat?.id == maskId || SlayerRules.isProtected(player, gear)
}
