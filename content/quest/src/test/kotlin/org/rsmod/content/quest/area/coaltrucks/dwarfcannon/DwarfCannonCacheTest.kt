package org.rsmod.content.quest.area.coaltrucks.dwarfcannon

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import dev.openrune.types.varp.baseVar
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.STAGE_CANNON_FIXED
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.STAGE_COMPLETE
import org.rsmod.content.quest.area.coaltrucks.dwarfcannon.DwarfCannonQuest.Companion.STAGE_FIND_GILOB

@ResourceLock("ServerCacheManager")
class DwarfCannonCacheTest {
    @Test
    fun `the quest stage fits the varp slice that controls quest scenery`() {
        val progress = checkNotNull(ServerCacheManager.getVarbit("varbit.dwarf_cannon_progress"))
        assertEquals("varp.mcannon".asRSCM(RSCMType.VARP), progress.baseVar.id)
        assertEquals(0, progress.startBit)
        assertEquals(3, progress.endBit)

        val railing = checkNotNull(ServerCacheManager.getObject("loc.mcannon_railing1_multiloc"))
        assertEquals(-1, railing.multiVarp)
        val remains = checkNotNull(ServerCacheManager.getObject("loc.mcannonremains_multiloc"))
        val cannon = checkNotNull(ServerCacheManager.getObject("loc.mcannon_cannon_multiloc"))
        assertEquals(progress.baseVar.id, remains.multiVarp)
        assertEquals(progress.baseVar.id, cannon.multiVarp)
        val working = "loc.dwarf_multicannon1".asRSCM(RSCMType.LOC)
        for (stage in 0..STAGE_COMPLETE) {
            assertEquals(stage == STAGE_FIND_GILOB, (remains.multiLoc.getOrNull(stage) ?: -1) >= 0)
            assertEquals(stage >= STAGE_CANNON_FIXED, (cannon.multiLoc.getOrNull(stage) ?: cannon.multiDefault) == working)
        }
    }

    private companion object {
        @BeforeAll
        @JvmStatic
        fun loadCache() {
            ServerCacheManager.init(240).close()
        }
    }
}
