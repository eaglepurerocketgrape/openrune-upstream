package org.rsmod.content.bosses.dukesucellus

import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.ResourceLock
import org.rsmod.game.inv.InvObj
import org.rsmod.game.inv.Inventory

@ResourceLock("ServerCacheManager")
class DukeExitSuppliesTest {
    @Test
    fun `exit removes every preparation stack from a full inventory and preserves other items`() {
        val type = checkNotNull(ServerCacheManager.getInventory("inv.inv".asRSCM()))
        val inv = Inventory(type, arrayOfNulls(28))
        for (slot in inv.indices) inv[slot] = InvObj("obj.pestle_and_mortar", 1)
        inv[4] = InvObj("obj.iron_pickaxe", 1)
        inv[7] = InvObj("obj.duke_sucellus_mushroom_3", 2)
        inv[8] = InvObj("obj.duke_sucellus_mushroom_1", 3)
        val prep = mapOf(
            0 to InvObj("obj.duke_sucellus_potion_1_3", 4),
            3 to InvObj("obj.duke_sucellus_mushroom_3_ground", 12),
            9 to InvObj("obj.duke_sucellus_mushroom_1_ground", 5),
            16 to InvObj("obj.duke_sucellus_salt", Int.MAX_VALUE),
            27 to InvObj("obj.duke_sucellus_potion_1_3", 1),
        )
        prep.forEach { (slot, item) -> inv[slot] = item }
        val expected = inv.indices.map { slot -> if (slot in prep) null else inv[slot] }
        val script = DukeSucellusInstance(mockk(), mockk(), mockk(), mockk(), mockk())
        val clear = DukeSucellusInstance::class.java
            .getDeclaredMethod("clearPrepItems", Inventory::class.java)
            .apply { isAccessible = true }

        repeat(2) {
            clear.invoke(script, inv)
            assertEquals(expected, inv.objs.toList())
        }
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun cache() {
            ServerCacheManager.init(240).close()
        }
    }
}
