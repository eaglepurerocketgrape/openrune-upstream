package org.rsmod.content.other.multicannon

import dev.openrune.ServerCacheManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.api.player.vars.VarPlayerIntMapSetter
import org.rsmod.game.entity.Player

@ResourceLock("ServerCacheManager")
class DwarfMulticannonFiringVarTest {
    @Test
    fun `starting and stopping firing preserves quest progress in the packed varp`() {
        val player = Player()
        VarPlayerIntMapSetter.set(player, "varbit.mcannon_railing2_fixed", 1)
        VarPlayerIntMapSetter.set(player, "varbit.mcannonmulti_tool2", 1)
        VarPlayerIntMapSetter.set(player, "varbit.mcannon_safety_on", 1)
        val repairState = player.vars["varp.mcannonmulti"]

        player.setCannonFiring(true)
        assertEquals(repairState or (1 shl 20), player.vars["varp.mcannonmulti"])

        player.setCannonFiring(false)
        assertEquals(repairState, player.vars["varp.mcannonmulti"])
    }

    private companion object {
        @JvmStatic
        @BeforeAll
        fun loadCache() {
            ServerCacheManager.init(240).close()
        }
    }
}
