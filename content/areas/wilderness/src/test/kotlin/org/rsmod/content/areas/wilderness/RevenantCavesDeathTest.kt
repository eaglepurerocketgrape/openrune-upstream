package org.rsmod.content.areas.wilderness

import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.player.ironman.PlayerGamemode
import org.rsmod.map.CoordGrid

class RevenantCavesDeathTest {
    @ParameterizedTest(name = "skulled={0}, protect item={1} keeps {2}")
    @CsvSource("true,false,0", "true,true,1", "false,false,3", "false,true,4")
    fun `a death without player damage uses the skulled keep count`(
        skulled: Boolean,
        protectItem: Boolean,
        kept: Int,
    ) {
        val handling =
            WildernessDeathHook()
                .handleDeath(
                    PlayerDeathContext(
                        player = mockk(),
                        coords = CoordGrid(3200, 10100, 0),
                        inWilderness = true,
                        wildernessLevel = 23,
                        inRevenantCaves = true,
                        inInstance = false,
                        isSkulled = skulled,
                        hasProtectItem = protectItem,
                        recentPvpDamage = false,
                        gamemode = PlayerGamemode.NORMAL,
                        killer = null,
                    )
                )
        assertEquals(kept, handling?.keepCount)
        assertNull(handling?.dropReceiver)
    }
}
