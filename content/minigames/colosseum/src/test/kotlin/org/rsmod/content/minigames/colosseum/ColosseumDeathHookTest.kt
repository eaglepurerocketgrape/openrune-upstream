package org.rsmod.content.minigames.colosseum

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.rsmod.api.death.PlayerDeathContext
import org.rsmod.api.death.PlayerDeathHandlingResolver
import org.rsmod.api.death.UntradeableHandling
import org.rsmod.api.death.plugin.StandardPvmDeathHook
import org.rsmod.api.instances.InstanceManager
import org.rsmod.api.instances.InstanceSession
import org.rsmod.api.player.ironman.PlayerGamemode
import org.rsmod.game.entity.Player

class ColosseumDeathHookTest {
    private val player = Player()

    private fun context(inInstance: Boolean = true, hasProtectItem: Boolean = false) =
        PlayerDeathContext(
            player = player,
            coords = ColosseumArena.SOL,
            inWilderness = false,
            wildernessLevel = 0,
            inRevenantCaves = false,
            inInstance = inInstance,
            isSkulled = false,
            hasProtectItem = hasProtectItem,
            recentPvpDamage = false,
            gamemode = PlayerGamemode.NORMAL,
            killer = null,
        )

    private fun manager(key: String?): InstanceManager =
        mockk { every { sessionForPlayer(player) } returns key?.let { mockk<InstanceSession> { every { this@mockk.key } returns it } } }

    private fun resolver(manager: InstanceManager) =
        PlayerDeathHandlingResolver(
            setOf(StandardPvmDeathHook(), ColosseumDeathHook(manager, "colosseum")),
            emptySet(),
        )

    @Test
    fun `colosseum deaths put lost items in a lobby grave and keep protected ones`() {
        val handling = resolver(manager("colosseum")).resolve(context(hasProtectItem = true))
        assertEquals(ColosseumArena.GRAVE, handling.grave?.coords)
        assertEquals(4, handling.keepCount)
        assertEquals(UntradeableHandling.KEEP, handling.untradeableHandling)
    }

    @Test
    fun `deaths outside the colosseum are unchanged`() {
        for (key in listOf("other", null)) {
            val manager = manager(key)
            val baseline = PlayerDeathHandlingResolver(setOf(StandardPvmDeathHook()), emptySet())
            assertEquals(baseline.resolve(context()), resolver(manager).resolve(context()))
        }
        assertNull(ColosseumDeathHook(manager("colosseum"), "colosseum").handleDeath(context(inInstance = false)))
        assertNotNull(ColosseumDeathHook(manager("colosseum"), "colosseum").handleDeath(context()))
    }
}
