@file:OptIn(UncheckedType::class)

package org.rsmod.api.droptable

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.types.InventoryServerType
import dev.openrune.types.util.UncheckedType
import dev.openrune.util.Wearpos
import java.nio.file.Files
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.rsmod.game.entity.Player
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory

@ResourceLock("ServerCacheManager")
class RingOfWealthTest {
    @ParameterizedTest
    @CsvSource(
        "obj.ring_of_wealth, false",
        "obj.ring_of_wealth_5, false",
        "obj.ring_of_wealth_4, false",
        "obj.ring_of_wealth_3, false",
        "obj.ring_of_wealth_2, false",
        "obj.ring_of_wealth_1, false",
        "obj.ring_of_wealth_i, true",
        "obj.ring_of_wealth_i5, true",
        "obj.ring_of_wealth_i4, true",
        "obj.ring_of_wealth_i3, true",
        "obj.ring_of_wealth_i2, true",
        "obj.ring_of_wealth_i1, true",
    )
    fun `wealth drop effects distinguish imbues but not charges`(ring: String, imbued: Boolean) {
        val player = player()
        player.worn[Wearpos.Ring.slot] = InvObj(ring.asRSCM(), 1)

        assertTrue(player.wearingRingOfWealth())
        assertFalse(nothingDrop().condition(player))
        assertEquals(imbued, player.wearingRingOfWealth(imbuedOnly = true))

        player.worn[Wearpos.Ring.slot] = null
        assertFalse(player.wearingRingOfWealth())
        assertFalse(player.wearingRingOfWealth(imbuedOnly = true))
        assertTrue(nothingDrop().condition(player))
    }

    @Test
    fun `a carried wealth ring does not affect drops`() {
        val player = player()
        player.inv[0] = InvObj("obj.ring_of_wealth_5".asRSCM(), 1)

        assertFalse(player.wearingRingOfWealth())
        assertFalse(player.wearingRingOfWealth(imbuedOnly = true))
        assertTrue(nothingDrop().condition(player))
    }

    @Test
    fun `an unrelated worn ring does not affect drops`() {
        val player = player()
        player.worn[Wearpos.Ring.slot] = InvObj("obj.gold_ring".asRSCM(), 1)

        assertFalse(player.wearingRingOfWealth())
        assertFalse(player.wearingRingOfWealth(imbuedOnly = true))
        assertTrue(nothingDrop().condition(player))
    }

    private fun player() = Player().apply {
        worn = Inventory(InventoryServerType(size = 14), arrayOfNulls(14))
        inv = Inventory(InventoryServerType(size = 28), arrayOfNulls(28))
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun cache() {
            val root = generateSequence(Path.of("").toAbsolutePath()) { it.parent }
                .first { Files.isRegularFile(it.resolve("game.yml")) }
            val revision = Files.readAllLines(root.resolve("game.yml"))
                .first { it.startsWith("revision:") }
                .substringAfter(':').trim().substringBefore('.').toInt()
            ServerCacheManager.init(revision).close()
        }
    }
}
