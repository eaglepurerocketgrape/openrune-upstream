package org.rsmod.content.skills.herblore

import com.google.inject.AbstractModule
import dev.openrune.ServerCacheManager
import dev.openrune.rscm.RSCM.asRSCM
import dev.openrune.rscm.RSCMType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.rsmod.api.inv.HeldUOpScript
import org.rsmod.api.inv.storage.PlayerItemStorageModule
import org.rsmod.api.invtx.InvTransactionsScript
import org.rsmod.api.player.interact.HeldUInteractions
import org.rsmod.api.player.ui.IfOverlayButtonT
import org.rsmod.api.testing.GameTestState
import org.rsmod.api.testing.scope.GameTestScope
import org.rsmod.game.inv.InvObj
import org.rsmod.game.ui.Component

@Execution(ExecutionMode.SAME_THREAD)
class CrushingEventsTest {
    @Test
    fun GameTestState.`guam crushes on the input tick then after two and three ticks in a full pack`() =
        crushingTest {
            val initialXp = player.statMap.getFineXP("stat.herblore")
            useItems(0, 1)
            for (crushed in listOf(1, 1, 2, 2, 2, 3, 3, 3, 3, 3)) {
                advance()
                assertGuam(crushed)
            }
            assertEquals(1, player.inv.physicalCount("obj.pestle_and_mortar"))
            assertEquals(initialXp, player.statMap.getFineXP("stat.herblore"))
        }

    @Test
    fun GameTestState.`guam used on pestle stops on interruption`() = crushingTest {
        useItems(1, 0)
        advance()
        assertGuam(1)
        player.ifClose()
        advance(6)
        assertGuam(1)
    }

    @Test
    fun GameTestState.`using guam again mid-grind replaces the pending repeat`() = crushingTest {
        useItems(0, 1)
        advance()
        assertGuam(1)
        useItems(0, 2)
        advance()
        assertGuam(2)
        // The replaced repeat was due here.
        advance()
        assertGuam(2)
        advance()
        assertGuam(3)
    }

    @Test
    fun GameTestState.`guam crushing stops when the pestle is removed`() =
        crushingTest {
            useItems(1, 0)
            advance()
            assertGuam(1)
            player.inv[0] = null
            advance(6)
            assertGuam(1)
        }

    @Test
    fun GameTestState.`guam crushing stops when the remaining leaves are removed`() = crushingTest {
        useItems(1, 0)
        advance()
        assertGuam(1)
        for (slot in 1..3) {
            if (player.inv[slot]?.id == "obj.guam_leaf".asRSCM(RSCMType.OBJ)) player.inv[slot] = null
        }
        advance(6)
        assertEquals(1, player.inv.physicalCount("obj.ground_guam"))
        assertEquals(0, player.inv.physicalCount("obj.guam_leaf"))
        assertMessageNotSent("You don't have enough inventory space.")
    }

    private fun GameTestState.crushingTest(block: GameTestScope.() -> Unit) =
        runInjectedGameTest(
            HeldUInteractions::class,
            object : AbstractModule() {
                override fun configure() {
                    install(HerbloreModule())
                    install(PlayerItemStorageModule())
                }
            },
            CrushingEvents::class,
            HeldUOpScript::class,
            InvTransactionsScript::class,
        ) { _ ->
            player.clearInv()
            player.inv[0] = InvObj("obj.pestle_and_mortar")
            for (slot in 1..3) player.inv[slot] = InvObj("obj.guam_leaf")
            for (slot in 4..27) player.inv[slot] = InvObj("obj.spade")
            block()
        }

    private fun GameTestScope.useItems(first: Int, second: Int) {
        val items = Component("component.inventory:items".asRSCM(RSCMType.COMPONENT))
        val firstType = checkNotNull(ServerCacheManager.getItem(checkNotNull(player.inv[first]).id))
        val secondType = checkNotNull(ServerCacheManager.getItem(checkNotNull(player.inv[second]).id))
        eventBus.publish(
            IfOverlayButtonT(player, first, firstType, second, secondType, items, items)
        )
    }

    private fun GameTestScope.assertGuam(crushed: Int) {
        assertEquals(crushed, player.inv.physicalCount("obj.ground_guam"))
        assertEquals(3 - crushed, player.inv.physicalCount("obj.guam_leaf"))
        assertEquals(24, player.inv.physicalCount("obj.spade"))
    }
}
